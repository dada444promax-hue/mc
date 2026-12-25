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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object AudioExporter {

    data class Progress(
        val percent: Int,
        val stage: String,
        val elapsedSec: Double,
        val durationSec: Double,
        val spectrum: List<Float>,
        val fileSizeLabel: String = ""
    )

    fun exportEditedAudio(
        context: Context,
        buffer: AudioBuffer,
        title: String,
        format: AudioExportFormat,
        includeFx: Boolean,
        normalize: Boolean,
        fxSlots: List<FlFxSlot>,
        masterChannel: MasterChannelState,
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

        val procL = try { FloatArray(frames) } catch (_: OutOfMemoryError) { return null }
        val procR = try { FloatArray(frames) } catch (_: OutOfMemoryError) { return null }

        val fftN = 256
        val re = FloatArray(fftN)
        val im = FloatArray(fftN)
        val win = FloatArray(fftN) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / (fftN - 1))).toFloat() }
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

        val rack = FlFxRackProcessor(sr)
        val fxPair = FloatArray(2)
        val masterGain = if (masterChannel.muted) 0f else levelToGain(masterChannel.volumeLevel) * masterChannel.inputGainKnob
        val mPan = masterChannel.panKnob.coerceIn(-1f, 1f)
        val mPanL = cos((mPan + 1f) * PI.toFloat() * 0.25f) * 1.414f
        val mPanR = sin((mPan + 1f) * PI.toFloat() * 0.25f) * 1.414f
        val stepChunk = (sr / 15).coerceAtLeast(1024)

        for (i in 0 until frames) {
            if (i % stepChunk == 0) {
                if (isCancelled()) return null
                val pct = ((i.toLong() * 60L) / frames).toInt().coerceIn(1, 60)
                val stage = if (includeFx && fxSlots.any { it.enabled }) {
                    "RENDERING FL FX RACK (${fxSlots.count { it.enabled }} ON)"
                } else {
                    "PREPARING CLEAN AUDIO"
                }
                if (i > 0) updateSpectrum(i - stepChunk)
                onProgress(Progress(pct, stage, i.toDouble() / sr, dur, specBars.toList()))
            }

            if (includeFx) {
                val tSec = i.toDouble() / sr
                rack.processFrame(buffer.left[i], buffer.right[i], fxSlots, bpm, tSec, fxPair)
                procL[i] = softLimit(fxPair[0] * masterGain * mPanL, 0.94f)
                procR[i] = softLimit(fxPair[1] * masterGain * mPanR, 0.94f)
            } else {
                procL[i] = sanitizeAudio(buffer.left[i]).coerceIn(-1f, 1f)
                procR[i] = sanitizeAudio(buffer.right[i]).coerceIn(-1f, 1f)
            }
        }

        if (isCancelled()) return null

        var rendered = AudioBuffer(buffer.id + "_exp", sr, procL, procR)
        if (normalize) {
            onProgress(Progress(68, "NORMALIZING LOUDNESS (-0.8 dB)", dur * 0.7, dur, specBars.toList()))
            rendered = normalizeBuffer(rendered, 0.912f)
        }

        if (isCancelled()) return null
        onProgress(Progress(78, "ENCODING ${format.label}", dur * 0.85, dur, specBars.toList()))

        val tempFile = File(context.cacheDir, outFileName)
        return try {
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
            savedPath to sizeLabel
        } catch (_: Throwable) {
            null
        } finally {
            try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
        }
    }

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
                            val l = (sanitizeAudio(buffer.left[idx]).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            val r = (sanitizeAudio(buffer.right[idx]).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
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
        } catch (_: Throwable) {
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
