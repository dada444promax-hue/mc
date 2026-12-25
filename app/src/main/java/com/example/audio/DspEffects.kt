package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * RBJ Audio EQ Cookbook Biquad filter (NaN-safe, stereo-safe state).
 */
class BiquadFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var x1L = 0f; private var x2L = 0f; private var y1L = 0f; private var y2L = 0f
    private var x1R = 0f; private var x2R = 0f; private var y1R = 0f; private var y2R = 0f

    private var lastType = ""
    private var lastFreq = -1f
    private var lastQ = -1f
    private var lastGain = -999f

    fun reset() {
        x1L = 0f; x2L = 0f; y1L = 0f; y2L = 0f
        x1R = 0f; x2R = 0f; y1R = 0f; y2R = 0f
    }

    fun configure(type: String, sampleRate: Int, freqHz: Float, q: Float = 1.0f, gainDb: Float = 0f) {
        if (type == lastType && abs(freqHz - lastFreq) < 0.5f && abs(q - lastQ) < 0.01f && abs(gainDb - lastGain) < 0.02f) {
            return
        }
        lastType = type; lastFreq = freqHz; lastQ = q; lastGain = gainDb

        val sr = sampleRate.toDouble().coerceAtLeast(8000.0)
        val fc = freqHz.toDouble().coerceIn(15.0, sr * 0.47)
        val w0 = 2.0 * PI * fc / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val safeQ = q.toDouble().coerceIn(0.08, 24.0)
        val alpha = sinW0 / (2.0 * safeQ)
        val a = 10.0.pow(gainDb.toDouble().coerceIn(-36.0, 36.0) / 40.0)

        var cb0 = 1.0; var cb1 = 0.0; var cb2 = 0.0
        var ca0 = 1.0; var ca1 = 0.0; var ca2 = 0.0

        when (type) {
            "lowpass" -> {
                cb0 = (1.0 - cosW0) * 0.5
                cb1 = 1.0 - cosW0
                cb2 = cb0
                ca0 = 1.0 + alpha
                ca1 = -2.0 * cosW0
                ca2 = 1.0 - alpha
            }
            "highpass" -> {
                cb0 = (1.0 + cosW0) * 0.5
                cb1 = -(1.0 + cosW0)
                cb2 = cb0
                ca0 = 1.0 + alpha
                ca1 = -2.0 * cosW0
                ca2 = 1.0 - alpha
            }
            "bandpass" -> {
                cb0 = alpha
                cb1 = 0.0
                cb2 = -alpha
                ca0 = 1.0 + alpha
                ca1 = -2.0 * cosW0
                ca2 = 1.0 - alpha
            }
            "notch" -> {
                cb0 = 1.0
                cb1 = -2.0 * cosW0
                cb2 = 1.0
                ca0 = 1.0 + alpha
                ca1 = -2.0 * cosW0
                ca2 = 1.0 - alpha
            }
            "peaking" -> {
                cb0 = 1.0 + alpha * a
                cb1 = -2.0 * cosW0
                cb2 = 1.0 - alpha * a
                ca0 = 1.0 + alpha / a
                ca1 = -2.0 * cosW0
                ca2 = 1.0 - alpha / a
            }
            "lowshelf" -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                cb0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                cb1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                cb2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                ca0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                ca1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                ca2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
            "highshelf" -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                cb0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                cb1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                cb2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                ca0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                ca1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                ca2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
        }

        if (abs(ca0) < 1e-12) ca0 = 1.0
        b0 = (cb0 / ca0).toFloat()
        b1 = (cb1 / ca0).toFloat()
        b2 = (cb2 / ca0).toFloat()
        a1 = (ca1 / ca0).toFloat()
        a2 = (ca2 / ca0).toFloat()
    }

    fun processMono(x: Float): Float = processLeft(x)

    fun processLeft(raw: Float): Float {
        val x = sanitizeAudio(raw)
        var y = b0 * x + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
        if (!y.isFinite() || abs(y) < 1e-24f) y = 0f
        x2L = x1L; x1L = x; y2L = y1L; y1L = y.coerceIn(-16f, 16f)
        return y1L
    }

    fun processRight(raw: Float): Float {
        val x = sanitizeAudio(raw)
        var y = b0 * x + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R
        if (!y.isFinite() || abs(y) < 1e-24f) y = 0f
        x2R = x1R; x1R = x; y2R = y1R; y1R = y.coerceIn(-16f, 16f)
        return y1R
    }

    fun magnitudeAt(freqHz: Float, sampleRate: Int): Float {
        val w = 2.0 * PI * freqHz.coerceIn(10f, sampleRate * 0.49f) / sampleRate
        val cw = cos(w)
        val c2w = cos(2.0 * w)
        val sw = sin(w)
        val s2w = sin(2.0 * w)
        val numRe = b0 + b1 * cw + b2 * c2w
        val numIm = -(b1 * sw + b2 * s2w)
        val denRe = 1.0 + a1 * cw + a2 * c2w
        val denIm = -(a1 * sw + a2 * s2w)
        val num = numRe * numRe + numIm * numIm
        val den = (denRe * denRe + denIm * denIm).coerceAtLeast(1e-12)
        return sqrt(num / den).toFloat()
    }
}

class TenBandEqProcessor(private val sampleRate: Int) {
    private val filters = Array(10) { BiquadFilter() }
    private var lastEq: EqSettings? = null

    fun reset() {
        filters.forEach { it.reset() }
        lastEq = null
    }

    fun update(eq: EqSettings) {
        if (eq == lastEq) return
        lastEq = eq
        for (i in 0 until 10) {
            val type = when (i) {
                0 -> "lowshelf"
                9 -> "highshelf"
                else -> "peaking"
            }
            val gain = if (eq.on) eq.gainsDb.getOrElse(i) { 0f } else 0f
            filters[i].configure(type, sampleRate, EQ_FREQS[i], 1.1f, gain)
        }
    }

    fun processStereo(inL: Float, inR: Float, eq: EqSettings, outPair: FloatArray) {
        update(eq)
        var l = sanitizeAudio(inL)
        var r = sanitizeAudio(inR)
        if (eq.on) {
            for (i in 0 until 10) {
                l = filters[i].processLeft(l)
                r = filters[i].processRight(r)
            }
            val g = dbToGain(eq.masterDb)
            l *= g
            r *= g
        }
        outPair[0] = sanitizeAudio(l)
        outPair[1] = sanitizeAudio(r)
    }
}

/**
 * Clean, natural microphone capture chain (DC blocker + gentle 65 Hz rumble HPF + soft limiter).
 */
class MicEnhancer(private val sampleRate: Int) {
    private val hpf = BiquadFilter()
    private var prevX = 0f
    private var prevY = 0f

    init {
        hpf.configure("highpass", sampleRate, 65f, 0.707f)
    }

    fun processSample(raw: Float): Float {
        val x = sanitizeAudio(raw)
        val dc = x - prevX + 0.995f * prevY
        prevX = x
        prevY = dc
        val clean = hpf.processMono(dc) * 1.12f
        return softLimit(clean, 0.92f)
    }
}

fun softLimit(x: Float, ceiling: Float = 0.92f): Float {
    val s = sanitizeAudio(x)
    val a = abs(s)
    if (a <= ceiling * 0.85f) return s
    val knee = ceiling * 0.85f
    val excess = (a - knee) / (1f - knee).coerceAtLeast(0.01f)
    val limited = knee + (ceiling - knee) * tanh(excess * 1.4f)
    return if (s >= 0f) limited else -limited
}

fun normalizeBuffer(buffer: AudioBuffer, targetPeak: Float = 0.912f): AudioBuffer {
    val n = buffer.frameCount
    if (n <= 0) return buffer
    var peak = 1e-6f
    for (i in 0 until n) {
        val al = abs(sanitizeAudio(buffer.left[i]))
        val ar = abs(sanitizeAudio(buffer.right[i]))
        if (al > peak) peak = al
        if (ar > peak) peak = ar
    }
    val gain = (targetPeak / peak).coerceIn(0.1f, 16f)
    val outL = FloatArray(n) { sanitizeAudio(buffer.left[it] * gain).coerceIn(-1f, 1f) }
    val outR = FloatArray(n) { sanitizeAudio(buffer.right[it] * gain).coerceIn(-1f, 1f) }
    return AudioBuffer(buffer.id, buffer.sampleRate, outL, outR)
}

fun linToDb(v: Float): Float {
    val a = abs(v)
    if (!a.isFinite() || a < 1e-5f) return -80f
    return (20.0 * kotlin.math.log10(a.toDouble())).toFloat().coerceIn(-80f, 12f)
}

fun midiNoteName(freqHz: Float, a4Hz: Float = 440f): Pair<String, Float> {
    if (!freqHz.isFinite() || freqHz < 45f || freqHz > 2200f) return "--" to 0f
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val midiF = 69.0 + 12.0 * kotlin.math.log2(freqHz.toDouble() / a4Hz.toDouble())
    val midi = kotlin.math.round(midiF).toInt()
    val cents = ((midiF - midi) * 100.0).toFloat().coerceIn(-50f, 50f)
    val name = names[((midi % 12) + 12) % 12]
    val octave = (midi / 12) - 1
    return "$name$octave" to cents
}
