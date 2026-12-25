package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

object AudioExporter {

    data class Progress(
        val percent: Int,
        val stage: String,
        val elapsedSec: Double,
        val durationSec: Double,
        val spectrum: List<Float>,
        val fileSizeLabel: String = ""
    )

    /**
     * Renders and saves edited audio (NO video) in the selected studio format:
     * - WAV 16-bit PCM (CD lossless)
     * - WAV 24-bit PCM (Studio Master lossless)
     * - M4A AAC 256 kbps (High quality compact audio)
     */
    fun exportEditedAudio(
        context: Context,
        buffer: AudioBuffer,
        title: String,
        format: AudioExportFormat,
        includeFx: Boolean,
        normalize: Boolean,
        echoState: EchoFxState,
        panSettings: PanSettings,
        masterRack: MasterRackState,
        vocalState: VocalStudioState,
        bpm: Int,
        isCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit
    ): Pair<String, String>? {
        val frames = buffer.frameCount
        if (frames <= 0) return null
        val sr = buffer.sampleRate
        val dur = buffer.duration

        val safeTitle = title.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
            .trim()
            .ifBlank { "MusicStudioMix" }
            .take(28)
        val outFileName = "${safeTitle}_${System.currentTimeMillis() % 100000}.${format.ext}"

        val procL = FloatArray(frames)
        val procR = FloatArray(frames)

        val fftN = 256
        val re = FloatArray(fftN)
        val im = FloatArray(fftN)
        val win = FloatArray(fftN) { i -> (0.5 - 0.5 * cos(2.0 * Math.PI * i / (fftN - 1))).toFloat() }
        val specBars = FloatArray(48)

        fun updateSpectrum(sampleIdx: Int) {
            for (i in 0 until fftN) {
                val idx = sampleIdx + i
                val s = if (idx < frames) (procL[idx] + procR[idx]) * 0.5f else 0f
                re[i] = s * win[i]
                im[i] = 0f
            }
            AudioAnalyzer.fft(re, im)
            for (i in 0 until 48) {
                val bin = ((i / 48.0).pow(1.6) * 90).toInt().coerceIn(1, fftN / 2 - 1)
                val mag = (hypot(re[bin], im[bin]) / (fftN * 0.12f)).coerceIn(0f, 1f)
                specBars[i] = mag * 0.65f + specBars[i] * 0.35f
            }
        }

        // Stage 1: Process audio through Echo FX + Spatial L/R + Master Rack (Noise Remove, Tone, Comp, Width, Vol, Limiter)
        val fx = EchoFxBus(sr)
        val panProc = SpatialPanProcessor(sr)
        val vocalProc = VocalStudioProcessor(sr)
        val rackProc = MasterRackProcessor(sr)
        val fxSendScale = (masterRack.fxSend / 100f).coerceIn(0f, 1.5f)
        val vpPair = FloatArray(2)
        val fxPair = FloatArray(2)
        val panPair = FloatArray(2)
        val rackPair = FloatArray(2)
        val stepChunk = (sr / 15).coerceAtLeast(1024)

        for (i in 0 until frames) {
            if (i % stepChunk == 0) {
                if (isCancelled()) return null
                val pct = ((i.toLong() * 60L) / frames).toInt().coerceIn(1, 60)
                val stage = if (includeFx && (masterRack.noiseRemoveOn || vocalState.on)) {
                    "VOCAL POLISH • FX • NOISE CLEAN"
                } else if (includeFx) {
                    "PROCESSING STUDIO FX & RACK"
                } else {
                    "PREPARING CLEAN AUDIO"
                }
                if (i > 0) updateSpectrum(i - stepChunk)
                onProgress(Progress(pct, stage, i.toDouble() / sr, dur, specBars.toList()))
            }

            if (includeFx) {
                val tSec = i.toDouble() / sr
                var sigL = buffer.left[i]
                var sigR = buffer.right[i]
                if (vocalState.on) {
                    vocalProc.processStereo(sigL, sigR, vocalState, vpPair)
                    sigL = vpPair[0]
                    sigR = vpPair[1]
                }
                fx.processFrame(sigL, sigR, echoState, bpm, fxPair)
                val fxL = sigL + (fxPair[0] - sigL) * fxSendScale
                val fxR = sigR + (fxPair[1] - sigR) * fxSendScale
                panProc.processFrame(fxL, fxR, panSettings, tSec, panPair)
                rackProc.processFrame(panPair[0], panPair[1], masterRack, rackPair)
                procL[i] = if (masterRack.limiterOn) softLimit(rackPair[0], 0.92f) else rackPair[0].coerceIn(-1f, 1f)
                procR[i] = if (masterRack.limiterOn) softLimit(rackPair[1], 0.92f) else rackPair[1].coerceIn(-1f, 1f)
            } else {
                procL[i] = buffer.left[i].coerceIn(-1f, 1f)
                procR[i] = buffer.right[i].coerceIn(-1f, 1f)
            }
        }

        if (isCancelled()) return null

        var rendered = AudioBuffer(buffer.id + "_exp", sr, procL, procR)

        // Stage 2: Optional peak normalization (-0.8 dBFS clean loudness)
        if (normalize) {
            onProgress(Progress(68, "NORMALIZING LOUDNESS (-0.8 dB)", dur * 0.7, dur, specBars.toList()))
            rendered = normalizeBuffer(rendered, 0.912f)
        }

        if (isCancelled()) return null

        // Stage 3: Encode selected audio format
        onProgress(Progress(78, "ENCODING ${format.label}", dur * 0.85, dur, specBars.toList()))

        val tempFile = File(context.cacheDir, outFileName)
        try {
            val encodedOk = when (format) {
                AudioExportFormat.WAV_16 -> {
                    tempFile.writeBytes(AudioDecoder.encodeWavBytes(rendered))
                    true
                }
                AudioExportFormat.WAV_24 -> {
                    tempFile.writeBytes(AudioDecoder.encodeWav24Bytes(rendered))
                    true
                }
                AudioExportFormat.M4A_AAC -> {
                    val aacOk = encodeM4aAac(rendered, tempFile, isCancelled)
                    if (!aacOk && !isCancelled()) {
                        // Graceful fallback to lossless 16-bit WAV
                        val wavName = "${safeTitle}_${System.currentTimeMillis() % 100000}.wav"
                        val wavTemp = File(context.cacheDir, wavName)
                        wavTemp.writeBytes(AudioDecoder.encodeWavBytes(rendered))
                        val sizeStr = formatFileSize(wavTemp.length())
                        val savedWav = saveToMusic(context, wavTemp, wavName, "audio/wav")
                        wavTemp.delete()
                        onProgress(Progress(100, "SAVED WAV (FALLBACK)", dur, dur, specBars.toList(), sizeStr))
                        return savedWav to sizeStr
                    }
                    aacOk
                }
            }

            if (!encodedOk || isCancelled() || !tempFile.exists() || tempFile.length() == 0L) {
                return null
            }

            val sizeLabel = formatFileSize(tempFile.length())
            onProgress(Progress(94, "SAVING TO MUSIC FOLDER", dur * 0.96, dur, specBars.toList(), sizeLabel))
            val savedPath = saveToMusic(context, tempFile, outFileName, format.mimeType)
            onProgress(Progress(100, "AUDIO SAVED • ${format.label}", dur, dur, specBars.toList(), sizeLabel))
            return savedPath to sizeLabel
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    /**
     * Audio-only M4A/AAC encoder (256 kbps stereo) using lazy MediaMuxer start to guarantee zero MPEG4Writer errors.
     */
    private fun encodeM4aAac(buffer: AudioBuffer, outFile: File, isCancelled: () -> Boolean): Boolean {
        val sr = buffer.sampleRate
        val frames = buffer.frameCount
        if (frames <= 0) return false

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var samplesWritten = 0
        var lastPtsUs = -1L

        return try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 256_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = aCodec
            aCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()

            val info = MediaCodec.BufferInfo()
            var trackIndex = -1
            var inputDone = false
            var outputDone = false
            var cursor = 0
            var stallRounds = 0

            while (!outputDone && stallRounds < 80) {
                if (isCancelled()) return false
                var madeProgress = false

                while (!inputDone) {
                    val inIdx = aCodec.dequeueInputBuffer(5_000L)
                    if (inIdx < 0) break
                    val inBuf = aCodec.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    val maxSamples = (inBuf.remaining() / 4).coerceAtMost(1024)
                    val remaining = frames - cursor
                    if (remaining <= 0) {
                        aCodec.queueInputBuffer(
                            inIdx, 0, 0,
                            (cursor.toLong() * 1_000_000L) / sr,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        inputDone = true
                        madeProgress = true
                    } else {
                        val count = min(maxSamples, remaining)
                        val pts = (cursor.toLong() * 1_000_000L) / sr
                        for (i in 0 until count) {
                            val idx = cursor + i
                            val l = (buffer.left[idx].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            val r = (buffer.right[idx].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            inBuf.put((l.toInt() and 0xFF).toByte())
                            inBuf.put(((l.toInt() shr 8) and 0xFF).toByte())
                            inBuf.put((r.toInt() and 0xFF).toByte())
                            inBuf.put(((r.toInt() shr 8) and 0xFF).toByte())
                        }
                        aCodec.queueInputBuffer(inIdx, 0, count * 4, pts, 0)
                        cursor += count
                        madeProgress = true
                    }
                }

                while (!outputDone) {
                    val outIdx = aCodec.dequeueOutputBuffer(info, if (inputDone) 5_000L else 0L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            val mx = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            muxer = mx
                            trackIndex = mx.addTrack(aCodec.outputFormat)
                            mx.start()
                            muxerStarted = true
                        }
                        madeProgress = true
                    } else if (outIdx >= 0) {
                        val outBuf = aCodec.getOutputBuffer(outIdx)
                        val mx = muxer
                        if (outBuf != null && info.size > 0 && muxerStarted && mx != null &&
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val safePts = if (info.presentationTimeUs <= lastPtsUs) lastPtsUs + 1L else info.presentationTimeUs
                            lastPtsUs = safePts
                            val adj = MediaCodec.BufferInfo()
                            adj.set(info.offset, info.size, safePts, info.flags)
                            mx.writeSampleData(trackIndex, outBuf, adj)
                            samplesWritten++
                        }
                        aCodec.releaseOutputBuffer(outIdx, false)
                        madeProgress = true
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            break
                        }
                    }
                }

                if (madeProgress) stallRounds = 0 else stallRounds++
            }

            val valid = muxerStarted && samplesWritten > 0
            val mx = muxer
            if (mx != null) {
                if (valid) {
                    try { mx.stop() } catch (_: Exception) {}
                }
                try { mx.release() } catch (_: Exception) {}
                muxer = null
                muxerStarted = false
            }
            valid && outFile.exists() && outFile.length() > 0L
        } catch (_: Exception) {
            false
        } finally {
            val mx = muxer
            if (mx != null) {
                try { mx.release() } catch (_: Exception) {}
                muxer = null
            }
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            codec = null
        }
    }

    private fun formatFileSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%d KB".format((bytes / 1024L).coerceAtLeast(1L))
        else -> "$bytes B"
    }

    private fun saveToMusic(context: Context, file: File, fileName: String, mime: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/MusicStudioPro")
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
                return "Music/MusicStudioPro/$fileName"
            }
        }
        val destDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        destDir.mkdirs()
        val dest = File(destDir, fileName)
        file.copyTo(dest, overwrite = true)
        return dest.name
    }
}
