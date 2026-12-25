package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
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

    fun isLikelyVideo(context: Context, uri: Uri, displayName: String): Boolean {
        val mime = try { context.contentResolver.getType(uri) } catch (_: Exception) { null }
        if (mime?.startsWith("video/") == true) return true
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return ext in setOf("mp4", "mkv", "mov", "avi", "3gp", "webm", "flv", "m4v", "ts")
    }

    /**
     * Bulletproof decoder for BOTH audio files and audio extraction from video files.
     * Supports 16-bit PCM and 32-bit float PCM decoders, uses 3-tier URI opening
     * (direct -> AssetFileDescriptor -> temp cache copy), and protects against OOM/crashes.
     */
    fun decodeUriDetailed(
        context: Context,
        uri: Uri,
        targetSampleRate: Int = STUDIO_SAMPLE_RATE
    ): DecodeResult {
        val name = queryDisplayName(context, uri)
        val looksVideo = isLikelyVideo(context, uri, name)
        var tempCopy: File? = null
        val extractor = MediaExtractor()

        return try {
            var opened = false
            // Tier 1: Direct ContentResolver URI
            try {
                extractor.setDataSource(context, uri, null)
                opened = true
            } catch (_: Exception) {
            }

            // Tier 2: FileDescriptor
            if (!opened) {
                try {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                        opened = true
                    }
                } catch (_: Exception) {
                }
            }

            // Tier 3: Safe temp file copy (handles WhatsApp / Cloud / virtual SAF providers)
            if (!opened) {
                val ext = name.substringAfterLast('.', if (looksVideo) "mp4" else "bin")
                    .replace(Regex("[^a-zA-Z0-9]"), "").ifBlank { "bin" }.take(6)
                val tmp = File(context.cacheDir, "imp_${System.currentTimeMillis()}.$ext")
                tempCopy = tmp
                val input = context.contentResolver.openInputStream(uri)
                    ?: return DecodeResult(error = "File could not be read", isVideo = looksVideo)
                input.use { src ->
                    FileOutputStream(tmp).use { dst ->
                        val buf = ByteArray(64 * 1024)
                        var copied = 0L
                        val maxBytes = 250L * 1024L * 1024L // 250 MB safety cap
                        while (true) {
                            val r = src.read(buf)
                            if (r <= 0) break
                            copied += r
                            if (copied > maxBytes) {
                                return DecodeResult(error = "File too large (max 250 MB)", isVideo = looksVideo)
                            }
                            dst.write(buf, 0, r)
                        }
                    }
                }
                if (tmp.length() <= 0L) {
                    return DecodeResult(error = "Selected file is empty", isVideo = looksVideo)
                }
                extractor.setDataSource(tmp.absolutePath)
                opened = true
            }

            if (!opened) {
                return DecodeResult(error = "Cannot open file source", isVideo = looksVideo)
            }

            var audioTrackIndex = -1
            var hasVideoTrack = looksVideo
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) hasVideoTrack = true
                if (audioTrackIndex < 0 && mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                val msg = if (hasVideoTrack) "This video has no audio track" else "No audio stream found"
                return DecodeResult(error = msg, isVideo = hasVideoTrack)
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: return DecodeResult(error = "Unsupported audio codec", isVideo = hasVideoTrack)

            val decoder = try {
                MediaCodec.createDecoderByType(mime)
            } catch (_: Exception) {
                return DecodeResult(error = "Codec not supported on device", isVideo = hasVideoTrack)
            }

            var srcSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else targetSampleRate
            var srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            // Cap to 8 minutes to stay completely crash-free on mid/low-RAM phones
            val maxFrames = targetSampleRate * 60 * 8
            val leftChunks = ArrayList<FloatArray>()
            val rightChunks = ArrayList<FloatArray>()
            var totalSrcFrames = 0

            try {
                decoder.configure(format, null, null, 0)
                decoder.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var stallRounds = 0

                while (!outputDone && stallRounds < 300) {
                    var progressed = false

                    if (!inputDone) {
                        val inIdx = try { decoder.dequeueInputBuffer(10_000L) } catch (_: Exception) { -1 }
                        if (inIdx >= 0) {
                            val inBuf: ByteBuffer? = try { decoder.getInputBuffer(inIdx) } catch (_: Exception) { null }
                            if (inBuf != null) {
                                inBuf.clear()
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    decoder.queueInputBuffer(
                                        inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                                    decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                }
                                progressed = true
                            }
                        }
                    }

                    val outIdx = try { decoder.dequeueOutputBuffer(bufferInfo, 10_000L) } catch (_: Exception) { -1 }
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = decoder.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                            progressed = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = try { decoder.getOutputBuffer(outIdx) } catch (_: Exception) { null }
                            if (outBuf != null && bufferInfo.size > 0) {
                                val safeOffset = bufferInfo.offset.coerceIn(0, outBuf.capacity())
                                val safeLimit = (safeOffset + bufferInfo.size).coerceIn(safeOffset, outBuf.capacity())
                                outBuf.position(safeOffset)
                                outBuf.limit(safeLimit)
                                val bytesAvail = outBuf.remaining()
                                val channels = srcChannels.coerceAtLeast(1)
                                val maxSrcCap = (maxFrames.toLong() * srcSampleRate / targetSampleRate).toInt().coerceAtLeast(1)

                                if (totalSrcFrames < maxSrcCap) {
                                    if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                        val floatCount = bytesAvail / 4
                                        val frames = floatCount / channels
                                        if (frames > 0) {
                                            val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                            val l = FloatArray(frames)
                                            val r = FloatArray(frames)
                                            for (f in 0 until frames) {
                                                val sL = sanitizeAudio(fb.get(f * channels))
                                                val sR = if (channels > 1) sanitizeAudio(fb.get(f * channels + 1)) else sL
                                                l[f] = sL.coerceIn(-1f, 1f)
                                                r[f] = sR.coerceIn(-1f, 1f)
                                            }
                                            leftChunks.add(l)
                                            rightChunks.add(r)
                                            totalSrcFrames += frames
                                        }
                                    } else {
                                        val shortCount = bytesAvail / 2
                                        val frames = shortCount / channels
                                        if (frames > 0) {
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
                                            totalSrcFrames += frames
                                        }
                                    }
                                }
                            }
                            try { decoder.releaseOutputBuffer(outIdx, false) } catch (_: Exception) {}
                            progressed = true
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }

                    if (progressed) stallRounds = 0 else stallRounds++
                }
            } finally {
                try { decoder.stop() } catch (_: Exception) {}
                try { decoder.release() } catch (_: Exception) {}
            }

            if (totalSrcFrames <= 0) {
                return DecodeResult(error = "Could not decode audio samples", isVideo = hasVideoTrack)
            }

            // Stream-resample directly from chunks to avoid allocating duplicate huge arrays
            val ratio = srcSampleRate.toDouble() / targetSampleRate.toDouble()
            val outLen = min(maxFrames, (totalSrcFrames / ratio).toInt().coerceAtLeast(1))
            val finalL = FloatArray(outLen)
            val finalR = FloatArray(outLen)

            if (srcSampleRate == targetSampleRate) {
                var dstOff = 0
                for (i in leftChunks.indices) {
                    val l = leftChunks[i]
                    val r = rightChunks[i]
                    val copyLen = min(l.size, outLen - dstOff)
                    if (copyLen <= 0) break
                    System.arraycopy(l, 0, finalL, dstOff, copyLen)
                    System.arraycopy(r, 0, finalR, dstOff, copyLen)
                    dstOff += copyLen
                }
            } else {
                // Build cumulative prefix table for O(1)-ish chunk lookup
                val chunkStarts = IntArray(leftChunks.size + 1)
                var acc = 0
                for (i in leftChunks.indices) {
                    chunkStarts[i] = acc
                    acc += leftChunks[i].size
                }
                chunkStarts[leftChunks.size] = acc
                var cIdx = 0
                val lastGlobal = (totalSrcFrames - 1).coerceAtLeast(0)

                fun sampleAt(globalIdx: Int, leftArr: Boolean): Float {
                    val g = globalIdx.coerceIn(0, lastGlobal)
                    while (cIdx + 1 < leftChunks.size && g >= chunkStarts[cIdx + 1]) cIdx++
                    while (cIdx > 0 && g < chunkStarts[cIdx]) cIdx--
                    val local = (g - chunkStarts[cIdx]).coerceIn(0, leftChunks[cIdx].lastIndex)
                    return if (leftArr) leftChunks[cIdx][local] else rightChunks[cIdx][local]
                }

                for (i in 0 until outLen) {
                    val pos = i * ratio
                    val idx = pos.toInt()
                    val frac = (pos - idx).toFloat()
                    if (idx >= lastGlobal) {
                        finalL[i] = sampleAt(lastGlobal, true)
                        finalR[i] = sampleAt(lastGlobal, false)
                    } else {
                        val l0 = sampleAt(idx, true)
                        val l1 = sampleAt(idx + 1, true)
                        val r0 = sampleAt(idx, false)
                        val r1 = sampleAt(idx + 1, false)
                        finalL[i] = l0 + (l1 - l0) * frac
                        finalR[i] = r0 + (r1 - r0) * frac
                    }
                }
            }

            leftChunks.clear()
            rightChunks.clear()

            DecodeResult(
                buffer = AudioBuffer(
                    id = "b_" + UUID.randomUUID().toString().take(8),
                    sampleRate = targetSampleRate,
                    left = finalL,
                    right = finalR
                ),
                error = null,
                isVideo = hasVideoTrack
            )
        } catch (_: OutOfMemoryError) {
            DecodeResult(error = "Audio is too long for device memory", isVideo = looksVideo)
        } catch (e: Exception) {
            DecodeResult(error = "Format not supported", isVideo = looksVideo)
        } finally {
            try { extractor.release() } catch (_: Exception) {}
            try { tempCopy?.delete() } catch (_: Exception) {}
        }
    }

    fun decodeUri(context: Context, uri: Uri, targetSampleRate: Int = STUDIO_SAMPLE_RATE): AudioBuffer? =
        decodeUriDetailed(context, uri, targetSampleRate).buffer

    fun encodeWavBytes(buffer: AudioBuffer): ByteArray {
        val numFrames = buffer.frameCount
        val dataSize = numFrames * 4
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(2)
        header.putInt(buffer.sampleRate)
        header.putInt(buffer.sampleRate * 4)
        header.putShort(4)
        header.putShort(16)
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
                val l = (sanitizeAudio(buffer.left[pos + i]).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                val r = (sanitizeAudio(buffer.right[pos + i]).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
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
        val bytesPerFrame = 6
        val dataSize = numFrames * bytesPerFrame
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(2)
        header.putInt(buffer.sampleRate)
        header.putInt(buffer.sampleRate * bytesPerFrame)
        header.putShort(bytesPerFrame.toShort())
        header.putShort(24)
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
                val lInt = (sanitizeAudio(buffer.left[pos + i]).coerceIn(-1f, 1f) * 8388607f).toInt()
                val rInt = (sanitizeAudio(buffer.right[pos + i]).coerceIn(-1f, 1f) * 8388607f).toInt()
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
