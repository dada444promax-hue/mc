package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class MeterSnapshot(
    val left: Float = 0f,
    val right: Float = 0f,
    val echoIn: Float = 0f,
    val echoOut: Float = 0f,
    val scope: FloatArray = FloatArray(128)
)

class StudioAudioEngine(private val sampleRate: Int = STUDIO_SAMPLE_RATE) {
    private val bufferMap = ConcurrentHashMap<String, AudioBuffer>()

    @Volatile var homeBuffer: AudioBuffer? = null
    @Volatile var homeListenBand: Int = 0
    @Volatile var editTracks: List<EditTrack> = emptyList()
    @Volatile var mixerOn: Boolean = true
    @Volatile var mixerMaster: Float = 10f
    @Volatile var echoState: EchoFxState = EchoFxState()
    @Volatile var panSettings: PanSettings = PanSettings()
    @Volatile var masterRack: MasterRackState = MasterRackState()
    @Volatile var vocalState: VocalStudioState = VocalStudioState()
    @Volatile var bpm: Int = 120
    @Volatile var metronomeOn: Boolean = false
    @Volatile var monitorOn: Boolean = false

    @Volatile var isPlaying: Boolean = false
        private set
    @Volatile var isEditMode: Boolean = false
        private set
    @Volatile var positionSec: Double = 0.0
    @Volatile var isRecording: Boolean = false
        private set
    @Volatile var recDurationSec: Double = 0.0
        private set

    // Live metering
    @Volatile private var vuL = 0f
    @Volatile private var vuR = 0f
    private val echoBus = EchoFxBus(sampleRate)
    private val panProcessor = SpatialPanProcessor(sampleRate)
    private val vocalProc = VocalStudioProcessor(sampleRate)
    private val masterRackProc = MasterRackProcessor(sampleRate)
    private val homeBandFilter = BiquadFilter()
    private val clipEqMap = ConcurrentHashMap<String, TenBandEqProcessor>()

    private var playbackThread: Thread? = null
    private val playFlag = AtomicBoolean(false)

    private var recordThread: Thread? = null
    private val recFlag = AtomicBoolean(false)
    private var liveRecBands: Array<LiveBandStats> = Array(6) { LiveBandStats() }
    private var liveRecPeaks = mutableListOf<Float>()

    private var lastHomeBand = -1

    // Metronome synth state
    private var metLastBeat = -1
    private var metRemain = 0
    private var metPhase = 0.0
    private var metFreq = 1100.0

    fun putBuffer(buffer: AudioBuffer) {
        bufferMap[buffer.id] = buffer
    }

    fun getBuffer(id: String): AudioBuffer? = bufferMap[id]

    fun clearBuffers() {
        bufferMap.clear()
        clipEqMap.clear()
        homeBuffer = null
    }

    fun removeUnusedBuffers(usedIds: Set<String>) {
        bufferMap.keys.retainAll(usedIds)
    }

    fun getAllBuffers(): Map<String, AudioBuffer> = bufferMap.toMap()

    fun getEditEndSec(): Double =
        editTracks.maxOfOrNull { tr ->
            tr.clips.maxOfOrNull { it.startSec + it.lengthSec } ?: 0.0
        } ?: 0.0

    fun getMeterSnapshot(): MeterSnapshot {
        val ring = FloatArray(128)
        val wIdx = echoBus.scopeWriteIdx
        for (i in 0 until 128) {
            ring[i] = echoBus.scopeRing[(wIdx + i) and 127]
        }
        return MeterSnapshot(
            left = vuL,
            right = vuR,
            echoIn = echoBus.inPeak,
            echoOut = echoBus.outPeak,
            scope = ring
        )
    }

    fun startPlayback(editMode: Boolean, fromSec: Double, onFinish: () -> Unit) {
        stopPlayback()
        isEditMode = editMode
        positionSec = fromSec.coerceAtLeast(0.0)
        val duration = if (editMode) getEditEndSec() else (homeBuffer?.duration ?: 0.0)
        if (duration <= 0.01) return
        if (positionSec >= duration - 0.05) positionSec = 0.0

        echoBus.reset()
        panProcessor.reset()
        vocalProc.reset()
        masterRackProc.reset()
        homeBandFilter.reset()
        lastHomeBand = -1
        metLastBeat = -1
        metRemain = 0

        playFlag.set(true)
        isPlaying = true

        playbackThread = Thread {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val blockFrames = 512
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(max(minBuf, blockFrames * 8))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            val shortBuf = ShortArray(blockFrames * 2)
            val mixL = FloatArray(blockFrames)
            val mixR = FloatArray(blockFrames)
            val eqPair = FloatArray(2)
            val echoPair = FloatArray(2)
            val panPair = FloatArray(2)

            var framePos = (positionSec * sampleRate).toLong()
            var finishedNaturally = false

            try {
                track.play()
                while (playFlag.get()) {
                    val curTracks = editTracks
                    val curDur = if (editMode) getEditEndSec() else (homeBuffer?.duration ?: 0.0)
                    val endFrame = (curDur * sampleRate).toLong()
                    if (framePos >= endFrame) {
                        finishedNaturally = true
                        break
                    }

                    mixL.fill(0f)
                    mixR.fill(0f)

                    if (!editMode) {
                        val hb = homeBuffer
                        if (hb != null) {
                            val bIdx = homeListenBand
                            if (bIdx != lastHomeBand) {
                                homeBandFilter.reset()
                                val def = STUDIO_BANDS.getOrNull(bIdx)
                                if (def?.filterType != null) {
                                    homeBandFilter.configure(def.filterType, sampleRate, def.freqHz, def.q)
                                }
                                lastHomeBand = bIdx
                            }
                            val useFilter = STUDIO_BANDS.getOrNull(bIdx)?.filterType != null
                            for (i in 0 until blockFrames) {
                                val fi = (framePos + i).toInt()
                                if (fi < hb.frameCount) {
                                    val l = hb.left[fi]
                                    val r = hb.right[fi]
                                    if (useFilter) {
                                        mixL[i] = homeBandFilter.processLeft(l)
                                        mixR[i] = homeBandFilter.processRight(r)
                                    } else {
                                        mixL[i] = l
                                        mixR[i] = r
                                    }
                                }
                            }
                        }
                    } else {
                        val curMixOn = mixerOn
                        val mGain = if (curMixOn) levelToGain(mixerMaster) else 1f
                        for (tr in curTracks) {
                            val tg = getTrackGain(tr, curTracks, curMixOn)
                            if (tg <= 0.0001f) continue
                            for (clip in tr.clips) {
                                val buf = bufferMap[clip.bufferId] ?: continue
                                val cStart = (clip.startSec * sampleRate).toLong()
                                val cEnd = ((clip.startSec + clip.lengthSec) * sampleRate).toLong()
                                if (framePos + blockFrames <= cStart || framePos >= cEnd) continue
                                val cOff = (clip.offsetSec * sampleRate).toLong()
                                val eqProc = clipEqMap.getOrPut(clip.id) { TenBandEqProcessor(sampleRate) }
                                val cGain = clip.volume * tg * mGain
                                for (i in 0 until blockFrames) {
                                    val globalF = framePos + i
                                    if (globalF in cStart until cEnd) {
                                        val srcIdx = (cOff + (globalF - cStart)).toInt()
                                        if (srcIdx in 0 until buf.frameCount) {
                                            eqProc.processStereo(buf.left[srcIdx], buf.right[srcIdx], clip.eq, eqPair)
                                            mixL[i] += eqPair[0] * cGain
                                            mixR[i] += eqPair[1] * cGain
                                        }
                                    }
                                }
                            }
                        }
                    }

                    var pkL = 0f
                    var pkR = 0f
                    val curEcho = echoState
                    val curPan = panSettings
                    val curRack = masterRack
                    val curVocal = vocalState
                    val curBpm = bpm
                    val curMet = metronomeOn
                    val fxSendScale = (curRack.fxSend / 100f).coerceIn(0f, 1.5f)
                    val vocalPair = FloatArray(2)
                    val rackPair = FloatArray(2)

                    for (i in 0 until blockFrames) {
                        val tSec = (framePos + i).toDouble() / sampleRate
                        var outL = mixL[i]
                        var outR = mixR[i]

                        // Silky Vocal Beautification Chain (works on both Home & Edit audio)
                        if (curVocal.on) {
                            vocalProc.processStereo(outL, outR, curVocal, vocalPair)
                            outL = vocalPair[0]
                            outR = vocalPair[1]
                        }

                        if (editMode) {
                            echoBus.processFrame(outL, outR, curEcho, curBpm, echoPair)
                            val fxL = outL + (echoPair[0] - outL) * fxSendScale
                            val fxR = outR + (echoPair[1] - outR) * fxSendScale
                            panProcessor.processFrame(fxL, fxR, curPan, tSec, panPair)
                            outL = panPair[0]
                            outR = panPair[1]
                        } else {
                            // Keep echo meter active with home signal preview
                            echoBus.inPeak = max(echoBus.inPeak * 0.9995f, max(abs(outL), abs(outR)))
                            echoBus.outPeak = echoBus.inPeak
                        }

                        // Apply FL-style Master Rack (Noise Remove, Tone EQ, Bass Boost, Stereo Width, Comp, Volume, Limiter)
                        masterRackProc.processFrame(outL, outR, curRack, rackPair)
                        outL = rackPair[0]
                        outR = rackPair[1]

                        if (curMet) {
                            val click = nextMetronomeSample(tSec, curBpm)
                            outL += click
                            outR += click
                        }

                        val limL = if (curRack.limiterOn) softLimit(outL, 0.9f) else outL.coerceIn(-1f, 1f)
                        val limR = if (curRack.limiterOn) softLimit(outR, 0.9f) else outR.coerceIn(-1f, 1f)
                        if (abs(limL) > pkL) pkL = abs(limL)
                        if (abs(limR) > pkR) pkR = abs(limR)

                        shortBuf[i * 2] = (limL.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        shortBuf[i * 2 + 1] = (limR.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    }

                    vuL = if (pkL > vuL) pkL else max(pkL, vuL * 0.86f)
                    vuR = if (pkR > vuR) pkR else max(pkR, vuR * 0.86f)

                    track.write(shortBuf, 0, blockFrames * 2)
                    framePos += blockFrames
                    positionSec = framePos.toDouble() / sampleRate
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
                isPlaying = false
                playFlag.set(false)
                vuL = 0f; vuR = 0f
                if (finishedNaturally) {
                    positionSec = 0.0
                    onFinish()
                }
            }
        }.apply {
            name = "StudioAudioThread"
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun nextMetronomeSample(timeSec: Double, curBpm: Int): Float {
        val spb = 60.0 / curBpm.coerceIn(40, 240)
        val beatIdx = (timeSec / spb).toInt()
        if (beatIdx != metLastBeat) {
            metLastBeat = beatIdx
            metFreq = if (beatIdx % 4 == 0) 1600.0 else 1100.0
            metRemain = (sampleRate * 0.055).toInt()
            metPhase = 0.0
        }
        if (metRemain <= 0) return 0f
        metRemain--
        val env = metRemain.toFloat() / (sampleRate * 0.055f)
        val wave = if (sin(2.0 * PI * metPhase) >= 0) 1f else -1f
        metPhase += metFreq / sampleRate
        return wave * env * 0.22f
    }

    fun stopPlayback() {
        playFlag.set(false)
        isPlaying = false
        playbackThread?.let { t ->
            if (t != Thread.currentThread()) {
                try {
                    t.join(250)
                } catch (_: InterruptedException) {
                }
            }
        }
        playbackThread = null
        vuL = 0f
        vuR = 0f
    }

    fun seekTo(sec: Double) {
        val dur = if (isEditMode) getEditEndSec() else (homeBuffer?.duration ?: 0.0)
        positionSec = sec.coerceIn(0.0, max(0.0, dur))
        if (isPlaying) {
            val em = isEditMode
            startPlayback(em, positionSec) {}
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        onLiveUpdate: (bands: List<BandPeaks>, editPeaks: FloatArray, durationSec: Double) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        if (isRecording) return false
        stopPlayback()

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            onError("MICROPHONE UNAVAILABLE")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("MICROPHONE PERMISSION REQUIRED")
            return false
        }

        liveRecBands = Array(6) { LiveBandStats() }
        liveRecPeaks = mutableListOf()
        recDurationSec = 0.0
        recFlag.set(true)
        isRecording = true

        val chunks = ArrayList<FloatArray>()
        recordThread = Thread {
            val enhancer = MicEnhancer(sampleRate)
            val recNoiseReducer = NoiseReducer(sampleRate)
            val nrPair = FloatArray(2)
            val lp = FloatArray(6)
            val alphas = floatArrayOf(250f, 500f, 1800f, 2500f, 3500f, 5000f)
                .map { (1.0 - exp(-2.0 * PI * it / sampleRate)).toFloat() }
            val bv = FloatArray(6)
            val spc = sampleRate.toDouble() / HOME_PPS
            val editBlk = sampleRate / EDIT_PPS
            var acc = 0.0
            var cn = 0
            var editCnt = 0
            var editPeak = 0f
            var totalSamples = 0L
            var lastUiMs = 0L

            val readBuf = ShortArray(2048)
            var monitorTrack: AudioTrack? = null
            val monBuf = ShortArray(4096)

            try {
                recorder.startRecording()
                if (monitorOn) {
                    val mMin = AudioTrack.getMinBufferSize(
                        sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(4096)
                    monitorTrack = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                .build()
                        )
                        .setBufferSizeInBytes(mMin)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build().apply { play() }
                }

                while (recFlag.get()) {
                    val n = recorder.read(readBuf, 0, readBuf.size)
                    if (n <= 0) continue
                    val flt = FloatArray(n)
                    val curRack = masterRack
                    var pk = 0f
                    for (i in 0 until n) {
                        val raw = readBuf[i] / 32768f
                        var s = enhancer.processSample(raw)
                        if (curRack.noiseRemoveOn) {
                            recNoiseReducer.processStereo(s, s, curRack.noiseRemoveStrength, nrPair)
                            s = nrPair[0]
                        }
                        flt[i] = s
                        val av = abs(s)
                        if (av > pk) pk = av

                        for (k in 0 until 6) lp[k] += alphas[k] * (s - lp[k])
                        bv[0] = s
                        bv[1] = lp[0]
                        bv[2] = s - lp[3]
                        bv[3] = s - lp[5]
                        bv[4] = lp[2] - lp[1]
                        bv[5] = s - lp[4]
                        for (k in 0 until 6) liveRecBands[k].accumulate(bv[k])
                        cn++
                        acc += 1.0
                        if (acc >= spc) {
                            acc -= spc
                            for (k in 0 until 6) liveRecBands[k].flush(cn)
                            cn = 0
                        }

                        if (av > editPeak) editPeak = av
                        if (++editCnt >= editBlk) {
                            liveRecPeaks.add(editPeak)
                            editPeak = 0f
                            editCnt = 0
                        }

                        if (monitorOn) {
                            val ms = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            monBuf[i * 2] = ms
                            monBuf[i * 2 + 1] = ms
                        }
                    }
                    chunks.add(flt)
                    totalSamples += n
                    recDurationSec = totalSamples.toDouble() / sampleRate
                    vuL = pk
                    vuR = pk

                    if (monitorOn && monitorTrack != null) {
                        monitorTrack.write(monBuf, 0, n * 2)
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastUiMs > 85L) {
                        lastUiMs = now
                        val bp = liveRecBands.map { it.toBandPeaks() }
                        val ep = liveRecPeaks.toFloatArray()
                        onLiveUpdate(bp, ep, recDurationSec)
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { recorder.stop() } catch (_: Exception) {}
                recorder.release()
                try { monitorTrack?.stop(); monitorTrack?.release() } catch (_: Exception) {}
                vuL = 0f; vuR = 0f
                lastRecordedChunks = chunks
                lastRecordedLength = totalSamples.toInt()
            }
        }.apply {
            name = "StudioRecordThread"
            start()
        }
        return true
    }

    @Volatile private var lastRecordedChunks: List<FloatArray> = emptyList()
    @Volatile private var lastRecordedLength: Int = 0

    fun stopRecording(): AudioBuffer? {
        if (!isRecording) return null
        recFlag.set(false)
        isRecording = false
        recordThread?.let {
            try { it.join(600) } catch (_: InterruptedException) {}
        }
        recordThread = null

        val len = lastRecordedLength
        if (len < (sampleRate * 0.2).toInt()) {
            lastRecordedChunks = emptyList()
            lastRecordedLength = 0
            return null
        }
        val data = FloatArray(len)
        var offset = 0
        for (c in lastRecordedChunks) {
            val copyLen = c.size.coerceAtMost(len - offset)
            if (copyLen > 0) {
                System.arraycopy(c, 0, data, offset, copyLen)
                offset += copyLen
            }
        }
        lastRecordedChunks = emptyList()
        lastRecordedLength = 0

        val buf = AudioBuffer(
            id = "rec_" + UUID.randomUUID().toString().take(8),
            sampleRate = sampleRate,
            left = data.copyOf(),
            right = data.copyOf()
        )
        putBuffer(buf)
        return buf
    }

    /**
     * Offline mixdown render of the multi-track edit timeline (including EQ, Mixer, Echo FX & L/R Pan).
     */
    fun renderMixdown(
        tracks: List<EditTrack>,
        mixOn: Boolean,
        mixMaster: Float,
        echo: EchoFxState,
        pan: PanSettings,
        curBpm: Int
    ): AudioBuffer? {
        val endSec = tracks.maxOfOrNull { tr ->
            tr.clips.maxOfOrNull { it.startSec + it.lengthSec } ?: 0.0
        } ?: 0.0
        if (endSec <= 0.05) return null
        val tailSec = 2.0
        val totalFrames = ceil((endSec + tailSec) * sampleRate).toInt().coerceAtLeast(1)
        val outL = FloatArray(totalFrames)
        val outR = FloatArray(totalFrames)

        val mGain = if (mixOn) levelToGain(mixMaster) else 1f
        val eqPair = FloatArray(2)

        for (tr in tracks) {
            val tg = getTrackGain(tr, tracks, mixOn)
            if (tg <= 0.0001f) continue
            for (clip in tr.clips) {
                val buf = bufferMap[clip.bufferId] ?: continue
                val cStart = (clip.startSec * sampleRate).toInt().coerceAtLeast(0)
                val cLen = (clip.lengthSec * sampleRate).toInt().coerceAtLeast(0)
                val cOff = (clip.offsetSec * sampleRate).toInt().coerceAtLeast(0)
                val eqProc = TenBandEqProcessor(sampleRate)
                val cGain = clip.volume * tg * mGain
                for (i in 0 until cLen) {
                    val dst = cStart + i
                    val src = cOff + i
                    if (dst >= totalFrames || src >= buf.frameCount) break
                    eqProc.processStereo(buf.left[src], buf.right[src], clip.eq, eqPair)
                    outL[dst] += eqPair[0] * cGain
                    outR[dst] += eqPair[1] * cGain
                }
            }
        }

        val fx = EchoFxBus(sampleRate)
        val pp = SpatialPanProcessor(sampleRate)
        val vp = VocalStudioProcessor(sampleRate)
        val rackProc = MasterRackProcessor(sampleRate)
        val curRack = masterRack
        val curVocal = vocalState
        val fxSendScale = (curRack.fxSend / 100f).coerceIn(0f, 1.5f)
        val vpPair = FloatArray(2)
        val fxPair = FloatArray(2)
        val panPair = FloatArray(2)
        val rackPair = FloatArray(2)
        for (i in 0 until totalFrames) {
            val tSec = i.toDouble() / sampleRate
            var sigL = outL[i]
            var sigR = outR[i]
            if (curVocal.on) {
                vp.processStereo(sigL, sigR, curVocal, vpPair)
                sigL = vpPair[0]
                sigR = vpPair[1]
            }
            fx.processFrame(sigL, sigR, echo, curBpm, fxPair)
            val fxL = sigL + (fxPair[0] - sigL) * fxSendScale
            val fxR = sigR + (fxPair[1] - sigR) * fxSendScale
            pp.processFrame(fxL, fxR, pan, tSec, panPair)
            rackProc.processFrame(panPair[0], panPair[1], curRack, rackPair)
            outL[i] = if (curRack.limiterOn) softLimit(rackPair[0], 0.9f) else rackPair[0]
            outR[i] = if (curRack.limiterOn) softLimit(rackPair[1], 0.9f) else rackPair[1]
        }

        return AudioBuffer(
            id = "mix_" + UUID.randomUUID().toString().take(8),
            sampleRate = sampleRate,
            left = outL,
            right = outR
        ).also { putBuffer(it) }
    }

    fun release() {
        stopPlayback()
        if (isRecording) stopRecording()
    }
}

private class LiveBandStats {
    var lo = 0f
    var hi = 0f
    var sq = 0f
    val mn = mutableListOf<Float>()
    val mx = mutableListOf<Float>()
    val rm = mutableListOf<Float>()
    var gmax = 1e-5f

    fun accumulate(x: Float) {
        if (x < lo) lo = x
        if (x > hi) hi = x
        sq += x * x
    }

    fun flush(count: Int) {
        val m = max(-lo, hi)
        mn.add(lo)
        mx.add(hi)
        rm.add(sqrt(sq / count.coerceAtLeast(1)))
        if (m > gmax) gmax = m
        lo = 0f; hi = 0f; sq = 0f
    }

    fun toBandPeaks(): BandPeaks = BandPeaks(
        min = mn.toFloatArray(),
        max = mx.toFloatArray(),
        rms = rm.toFloatArray(),
        globalMax = gmax
    )
}
