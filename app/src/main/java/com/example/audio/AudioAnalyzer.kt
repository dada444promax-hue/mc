package com.example.audio

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object AudioAnalyzer {

    fun analyze(buffer: AudioBuffer, onProgress: (String) -> Unit): AnalysisResult {
        val sr = buffer.sampleRate
        val targetSr = 22050
        val stepRatio = sr.toDouble() / targetSr.toDouble()
        val monoLen = (buffer.frameCount / stepRatio).toInt().coerceAtLeast(1)
        val mono = FloatArray(monoLen)
        for (i in 0 until monoLen) {
            val idx = (i * stepRatio).toInt().coerceIn(0, buffer.frameCount - 1)
            mono[i] = (buffer.left[idx] + buffer.right[idx]) * 0.5f
        }

        val numBins = ceil(buffer.duration * HOME_PPS).toInt().coerceAtLeast(1)
        val spc = targetSr.toDouble() / HOME_PPS
        val bands = ArrayList<BandPeaks>(STUDIO_BANDS.size)

        var onsets: List<OnsetMarker> = emptyList()
        var segments: List<SongSegment> = emptyList()

        for (i in STUDIO_BANDS.indices) {
            onProgress("ANALYZING ${i + 1}/6")
            val b = STUDIO_BANDS[i]
            val filtered = if (b.filterType != null) {
                val filter = BiquadFilter()
                filter.configure(b.filterType, targetSr, b.freqHz, b.q)
                FloatArray(monoLen) { idx -> filter.processMono(mono[idx]) }
            } else {
                mono
            }

            val mn = FloatArray(numBins)
            val mx = FloatArray(numBins)
            val rm = FloatArray(numBins)
            var gmax = 1e-5f

            for (c in 0 until numBins) {
                val a = (c * spc).toInt().coerceIn(0, monoLen - 1)
                val z = ((c + 1) * spc).toInt().coerceIn(a + 1, monoLen)
                var lo = 0f
                var hi = 0f
                var sq = 0f
                for (j in a until z) {
                    val v = filtered[j]
                    if (v < lo) lo = v
                    if (v > hi) hi = v
                    sq += v * v
                }
                mn[c] = lo
                mx[c] = hi
                rm[c] = sqrt(sq / max(1, z - a))
                val m = max(-lo, hi)
                if (m > gmax) gmax = m
            }

            bands.add(BandPeaks(mn, mx, rm, gmax))
            if (i == 0) segments = findSegments(rm)
            if (i == 1) onsets = findOnsets(rm)
        }

        onProgress("SPECTRUM")
        val spectrogram = buildSpectrogram(mono, targetSr)

        val masterAvg = average(bands[0].rms)
        val noiseAvg = average(bands[5].rms)
        val noiseStatus = if (noiseAvg / max(1e-6f, masterAvg) > 0.03f) "DETECTED" else "LOW SIGNAL"

        return AnalysisResult(
            bands = bands,
            onsets = onsets,
            segments = segments,
            spectrogram = spectrogram,
            noiseStatus = noiseStatus
        )
    }

    private fun average(arr: FloatArray): Float {
        if (arr.isEmpty()) return 0f
        var sum = 0.0
        for (v in arr) sum += v
        return (sum / arr.size).toFloat()
    }

    private fun findOnsets(rm: FloatArray): List<OnsetMarker> {
        val n = rm.size
        val e = FloatArray(n)
        val o = FloatArray(n)
        var mx = 1e-9f
        for (i in 0 until n) {
            var s = 0f; var c = 0
            for (k in -3..3) {
                val j = i + k
                if (j in 0 until n) {
                    s += rm[j]; c++
                }
            }
            e[i] = s / max(1, c)
        }
        for (i in 0 until n) {
            var s = 0f; var c = 0
            for (k in 1..24) {
                val j = i - k
                if (j >= 0) {
                    s += e[j]; c++
                }
            }
            val diff = max(0f, e[i] - if (c > 0) s / c else 0f)
            o[i] = diff
            if (diff > mx) mx = diff
        }
        val out = mutableListOf<OnsetMarker>()
        var last = -1_000_000
        val minGap = (HOME_PPS * 0.16).toInt()
        for (i in 2 until n - 2) {
            if (o[i] > mx * 0.2f &&
                o[i] >= o[i - 1] && o[i] >= o[i + 1] &&
                o[i] >= o[i - 2] && o[i] >= o[i + 2] &&
                i - last > minGap
            ) {
                out.add(OnsetMarker(i.toDouble() / HOME_PPS, min(1f, o[i] / mx)))
                last = i
            }
        }
        return out
    }

    private fun findSegments(rm: FloatArray): List<SongSegment> {
        val dur = rm.size.toDouble() / HOME_PPS
        val step = HOME_PPS / 2
        val m = rm.size / step
        if (m < 6) return listOf(SongSegment(0.0, dur))
        val en = FloatArray(m)
        val nov = FloatArray(m)
        val w = 4
        var mx = 1e-9f
        for (i in 0 until m) {
            var s = 0f
            for (j in 0 until step) s += rm[i * step + j]
            en[i] = s / step
        }
        for (i in w until m - w) {
            var a = 0f; var b = 0f
            for (k in 1..w) {
                a += en[i - k]
                b += en[i + k - 1]
            }
            nov[i] = abs(b - a) / w
            if (nov[i] > mx) mx = nov[i]
        }
        val cand = mutableListOf<Int>()
        for (i in w until m - w) {
            if (nov[i] > mx * 0.25f && nov[i] >= nov[i - 1] && nov[i] >= nov[i + 1]) {
                cand.add(i)
            }
        }
        cand.sortByDescending { nov[it] }
        val cuts = mutableListOf<Int>()
        for (c in cand) {
            if (cuts.size >= 6) break
            if (cuts.all { abs(it - c) >= 12 }) cuts.add(c)
        }
        cuts.sort()
        val points = listOf(0.0) + cuts.map { it * 0.5 } + listOf(dur)
        return (0 until points.size - 1).map { SongSegment(points[it], points[it + 1]) }
    }

    private fun buildSpectrogram(data: FloatArray, sr: Int): Bitmap? {
        val n = 512
        val nb = 40
        val sp = 40
        val hop = max(1, sr / sp)
        val cols = ((data.size - n) / hop).coerceIn(1, 2400)
        if (data.size < n) return null

        val win = FloatArray(n) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / (n - 1))).toFloat() }
        val re = FloatArray(n)
        val im = FloatArray(n)
        val edges = IntArray(nb + 1) { b ->
            max(1, (n / 2.0).pow(b.toDouble() / nb).roundToInt())
        }

        val vals = FloatArray(cols * nb)
        var mxDb = -200f

        for (c in 0 until cols) {
            val offset = c * hop
            for (i in 0 until n) {
                re[i] = (if (offset + i < data.size) data[offset + i] else 0f) * win[i]
                im[i] = 0f
            }
            fft(re, im)
            for (b in 0 until nb) {
                val a = edges[b].coerceIn(0, n / 2 - 1)
                val z = max(a + 1, edges[b + 1]).coerceAtMost(n / 2)
                var q = 0f
                for (k in a until z) q += hypot(re[k], im[k])
                val db = (20.0 * log10((q / max(1, z - a)) + 1e-7)).toFloat()
                vals[c * nb + b] = db
                if (db > mxDb) mxDb = db
            }
        }

        val pixels = IntArray(cols * nb)
        for (c in 0 until cols) {
            for (b in 0 until nb) {
                val t = ((vals[c * nb + b] - (mxDb - 75f)) / 75f).coerceIn(0f, 1f)
                pixels[(nb - 1 - b) * cols + c] = colorMap(t)
            }
        }
        return Bitmap.createBitmap(pixels, cols, nb, Bitmap.Config.ARGB_8888)
    }

    private fun colorMap(t: Float): Int {
        val stops = arrayOf(
            intArrayOf(4, 2, 18),
            intArrayOf(75, 12, 125),
            intArrayOf(190, 40, 95),
            intArrayOf(250, 125, 20),
            intArrayOf(255, 240, 90)
        )
        val f = t * 4f
        val i = min(3, floor(f).toInt())
        val u = f - i
        val a = stops[i]
        val b = stops[i + 1]
        val r = (a[0] + (b[0] - a[0]) * u).toInt().coerceIn(0, 255)
        val g = (a[1] + (b[1] - a[1]) * u).toInt().coerceIn(0, 255)
        val bl = (a[2] + (b[2] - a[2]) * u).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, bl)
    }

    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            val half = len shr 1
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until half) {
                    val a = i + k
                    val b = a + half
                    val vr = re[b] * cr - im[b] * ci
                    val vi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - vr
                    im[b] = im[a] - vi
                    re[a] += vr
                    im[a] += vi
                    val nc = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nc
                }
                i += len
            }
            len = len shl 1
        }
    }
}
