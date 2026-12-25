package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.min

object AudioDecoder {

    fun queryDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio"
        } catch (_: Exception) {
            "Audio"
        }
    }

    fun decodeUri(context: Context, uri: Uri, targetSampleRate: Int = STUDIO_SAMPLE_RATE): AudioBuffer? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null
            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            val decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            var srcSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else targetSampleRate
            var srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2

            val leftChunks = ArrayList<FloatArray>()
            val rightChunks = ArrayList<FloatArray>()
            var totalFrames = 0
            // Cap max length to 12 minutes to keep memory safe on mobile devices
            val maxFrames = targetSampleRate * 60 * 12

            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf: ByteBuffer? = decoder.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    decoder.queueInputBuffer(
                                        inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    decoder.queueInputBuffer(
                                        inIdx, 0, sampleSize, extractor.sampleTime, 0
                                    )
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = decoder.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val shortCount = bufferInfo.size / 2
                                val channels = srcChannels.coerceAtLeast(1)
                                val frames = shortCount / channels
                                if (frames > 0 && totalFrames < maxFrames) {
                                    val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    val l = FloatArray(frames)
                                    val r = FloatArray(frames)
                                    for (f in 0 until frames) {
                                        val sL = sb.get(f * channels) / 32768f
                                        val sR = if (channels > 1) sb.get(f * channels + 1) / 32768f else sL
                                        l[f] = sL
                                        r[f] = sR
                                    }
                                    leftChunks.add(l)
                                    rightChunks.add(r)
                                    totalFrames += frames
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            } finally {
                decoder.stop()
                decoder.release()
            }

            if (totalFrames <= 0) return null
            val rawL = FloatArray(totalFrames)
            val rawR = FloatArray(totalFrames)
            var offset = 0
            for (i in leftChunks.indices) {
                val l = leftChunks[i]
                val r = rightChunks[i]
                System.arraycopy(l, 0, rawL, offset, l.size)
                System.arraycopy(r, 0, rawR, offset, r.size)
                offset += l.size
            }

            val finalL: FloatArray
            val finalR: FloatArray
            if (srcSampleRate != targetSampleRate && srcSampleRate > 0) {
                val ratio = srcSampleRate.toDouble() / targetSampleRate.toDouble()
                val outLen = min(maxFrames, (totalFrames / ratio).toInt().coerceAtLeast(1))
                finalL = resampleLinear(rawL, outLen, ratio)
                finalR = resampleLinear(rawR, outLen, ratio)
            } else {
                finalL = rawL
                finalR = rawR
            }

            AudioBuffer(
                id = "b_" + UUID.randomUUID().toString().take(8),
                sampleRate = targetSampleRate,
                left = finalL,
                right = finalR
            )
        } catch (_: Exception) {
            null
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun resampleLinear(src: FloatArray, outLen: Int, ratio: Double): FloatArray {
        val dst = FloatArray(outLen)
        val lastIdx = src.size - 1
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx = pos.toInt()
            if (idx >= lastIdx) {
                dst[i] = src[lastIdx]
            } else {
                val frac = (pos - idx).toFloat()
                dst[i] = src[idx] + (src[idx + 1] - src[idx]) * frac
            }
        }
        return dst
    }

    fun encodeWavBytes(buffer: AudioBuffer): ByteArray {
        val numFrames = buffer.frameCount
        val dataSize = numFrames * 4 // stereo 16-bit
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1) // PCM format
        header.putShort(2) // stereo
        header.putInt(buffer.sampleRate)
        header.putInt(buffer.sampleRate * 4)
        header.putShort(4) // block align
        header.putShort(16) // bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        out.write(header.array())

        val chunkFrames = 4096
        val pcmBuf = ByteBuffer.allocate(chunkFrames * 4).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos < numFrames) {
            val count = min(chunkFrames, numFrames - pos)
            pcmBuf.clear()
            for (i in 0 until count) {
                val l = (buffer.left[pos + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                val r = (buffer.right[pos + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                pcmBuf.putShort(l)
                pcmBuf.putShort(r)
            }
            out.write(pcmBuf.array(), 0, count * 4)
            pos += count
        }
        return out.toByteArray()
    }

    fun encodeWav24Bytes(buffer: AudioBuffer): ByteArray {
        val numFrames = buffer.frameCount
        val bytesPerFrame = 6 // stereo 24-bit (3 bytes per sample)
        val dataSize = numFrames * bytesPerFrame
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1) // PCM format
        header.putShort(2) // stereo
        header.putInt(buffer.sampleRate)
        header.putInt(buffer.sampleRate * bytesPerFrame)
        header.putShort(bytesPerFrame.toShort()) // block align
        header.putShort(24) // bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        out.write(header.array())

        val chunkFrames = 4096
        val pcmBytes = ByteArray(chunkFrames * bytesPerFrame)
        var pos = 0
        while (pos < numFrames) {
            val count = min(chunkFrames, numFrames - pos)
            var b = 0
            for (i in 0 until count) {
                val lInt = (buffer.left[pos + i].coerceIn(-1f, 1f) * 8388607f).toInt()
                val rInt = (buffer.right[pos + i].coerceIn(-1f, 1f) * 8388607f).toInt()
                pcmBytes[b++] = (lInt and 0xFF).toByte()
                pcmBytes[b++] = ((lInt shr 8) and 0xFF).toByte()
                pcmBytes[b++] = ((lInt shr 16) and 0xFF).toByte()
                pcmBytes[b++] = (rInt and 0xFF).toByte()
                pcmBytes[b++] = ((rInt shr 8) and 0xFF).toByte()
                pcmBytes[b++] = ((rInt shr 16) and 0xFF).toByte()
            }
            out.write(pcmBytes, 0, count * bytesPerFrame)
            pos += count
        }
        return out.toByteArray()
    }
}
