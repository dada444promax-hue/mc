package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * RBJ Audio EQ Cookbook Biquad filter (direct form I, stereo-safe state).
 */
class BiquadFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var x1L = 0f; private var x2L = 0f; private var y1L = 0f; private var y2L = 0f
    private var x1R = 0f; private var x2R = 0f; private var y1R = 0f; private var y2R = 0f

    fun reset() {
        x1L = 0f; x2L = 0f; y1L = 0f; y2L = 0f
        x1R = 0f; x2R = 0f; y1R = 0f; y2R = 0f
    }

    fun configure(type: String, sampleRate: Int, freqHz: Float, q: Float = 1.0f, gainDb: Float = 0f) {
        val sr = sampleRate.toDouble().coerceAtLeast(1000.0)
        val fc = freqHz.toDouble().coerceIn(10.0, sr * 0.48)
        val w0 = 2.0 * PI * fc / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.toDouble().coerceAtLeast(0.05))
        val a = 10.0.pow(gainDb / 40.0)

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

        b0 = (cb0 / ca0).toFloat()
        b1 = (cb1 / ca0).toFloat()
        b2 = (cb2 / ca0).toFloat()
        a1 = (ca1 / ca0).toFloat()
        a2 = (ca2 / ca0).toFloat()
    }

    fun processMono(x: Float): Float {
        val y = b0 * x + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
        x2L = x1L; x1L = x; y2L = y1L; y1L = y
        return y
    }

    fun processLeft(x: Float): Float {
        val y = b0 * x + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
        x2L = x1L; x1L = x; y2L = y1L; y1L = y
        return y
    }

    fun processRight(x: Float): Float {
        val y = b0 * x + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R
        x2R = x1R; x1R = x; y2R = y1R; y1R = y
        return y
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
        var l = inL
        var r = inR
        if (eq.on) {
            for (i in 0 until 10) {
                l = filters[i].processLeft(l)
                r = filters[i].processRight(r)
            }
        }
        val mg = dbToGain(eq.masterDb)
        outPair[0] = softLimit(l * mg, 0.72f)
        outPair[1] = softLimit(r * mg, 0.72f)
    }
}

private class CombFilter(size: Int) {
    private val buf = FloatArray(size.coerceAtLeast(16))
    private var idx = 0
    private var store = 0f

    fun reset() {
        buf.fill(0f)
        idx = 0
        store = 0f
    }

    fun process(input: Float, feedback: Float, damp: Float): Float {
        val out = buf[idx]
        store = out * (1f - damp) + store * damp
        buf[idx] = input + store * feedback
        idx = (idx + 1) % buf.size
        return out
    }
}

private class AllPassFilter(size: Int) {
    private val buf = FloatArray(size.coerceAtLeast(16))
    private var idx = 0

    fun reset() {
        buf.fill(0f)
        idx = 0
    }

    fun process(input: Float, gain: Float = 0.5f): Float {
        val delayed = buf[idx]
        val out = -input + delayed
        buf[idx] = input + delayed * gain
        idx = (idx + 1) % buf.size
        return out
    }
}

private class StereoDelayLine(maxSeconds: Float, private val sampleRate: Int) {
    private val size = (sampleRate * maxSeconds).toInt().coerceAtLeast(1024)
    private val bufL = FloatArray(size)
    private val bufR = FloatArray(size)
    private var writeIdx = 0

    fun reset() {
        bufL.fill(0f)
        bufR.fill(0f)
        writeIdx = 0
    }

    fun write(l: Float, r: Float) {
        bufL[writeIdx] = l
        bufR[writeIdx] = r
        writeIdx = (writeIdx + 1) % size
    }

    fun readLeft(delaySamples: Float): Float = readInterpolated(bufL, delaySamples)
    fun readRight(delaySamples: Float): Float = readInterpolated(bufR, delaySamples)

    private fun readInterpolated(buf: FloatArray, delaySamples: Float): Float {
        val clamped = delaySamples.coerceIn(1f, (size - 2).toFloat())
        var readPos = writeIdx - clamped
        while (readPos < 0f) readPos += size
        val i0 = readPos.toInt() % size
        val i1 = (i0 + 1) % size
        val frac = readPos - floor(readPos)
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }
}

/**
 * Full MC SoundLab Echo FX Bus (Anti-clipping tuned):
 * - Reverb (Hall Schroeder Tank with Pre-Delay, Damping, Width)
 * - Reverb 2 (Plate/Shimmer Tank with Pre-Delay, Shimmer brightness, Width)
 * - Tape Delay (Analog Delay with Wow/Flutter LFO, Saturation, Stereo Spread)
 * - Trance Delay (BPM-Synced Ping-Pong Delay with Filter Cutoff & Rhythm Gate)
 */
class EchoFxBus(private val sampleRate: Int) {
    private val srScale = sampleRate / 44100f

    // Hall Reverb
    private val r1PreDelay = StereoDelayLine(0.35f, sampleRate)
    private val r1CombsL = arrayOf(1557, 1617, 1491, 1422).map { CombFilter((it * srScale).toInt()) }
    private val r1CombsR = arrayOf(1580, 1640, 1514, 1445).map { CombFilter((it * srScale).toInt()) }
    private val r1ApL = AllPassFilter((225 * srScale).toInt())
    private val r1ApR = AllPassFilter((248 * srScale).toInt())
    private val r1Damp = BiquadFilter()

    // Plate Reverb 2
    private val r2PreDelay = StereoDelayLine(0.4f, sampleRate)
    private val r2CombsL = arrayOf(1867, 2053, 2251, 2399).map { CombFilter((it * srScale).toInt()) }
    private val r2CombsR = arrayOf(1891, 2081, 2273, 2423).map { CombFilter((it * srScale).toInt()) }
    private val r2ApL = AllPassFilter((347 * srScale).toInt())
    private val r2ApR = AllPassFilter((373 * srScale).toInt())
    private val r2ShimDelay = StereoDelayLine(0.15f, sampleRate)
    private val r2ShimFilter = BiquadFilter()

    // Tape Delay
    private val tapeDelay = StereoDelayLine(2.2f, sampleRate)
    private val tapeTone = BiquadFilter()
    private var tapeLfoPhase = 0.0

    // Trance Sync Delay
    private val tranceDelay = StereoDelayLine(2.2f, sampleRate)
    private val tranceFilter = BiquadFilter()
    private var gatePhase = 0.0

    @Volatile var inPeak = 0f
    @Volatile var outPeak = 0f
    val scopeRing = FloatArray(128)
    @Volatile var scopeWriteIdx = 0

    private var lastDampHz = -1f
    private var lastTranceHz = -1f

    init {
        r2ShimFilter.configure("highpass", sampleRate, 2200f, 0.7f)
        tapeTone.configure("lowpass", sampleRate, 3000f, 0.7f)
        tranceFilter.configure("lowpass", sampleRate, 3600f, 0.7f)
    }

    fun reset() {
        r1PreDelay.reset(); r1CombsL.forEach { it.reset() }; r1CombsR.forEach { it.reset() }
        r1ApL.reset(); r1ApR.reset(); r1Damp.reset()
        r2PreDelay.reset(); r2CombsL.forEach { it.reset() }; r2CombsR.forEach { it.reset() }
        r2ApL.reset(); r2ApR.reset(); r2ShimDelay.reset(); r2ShimFilter.reset()
        tapeDelay.reset(); tapeTone.reset()
        tranceDelay.reset(); tranceFilter.reset()
        tapeLfoPhase = 0.0; gatePhase = 0.0
    }

    fun processFrame(
        inL: Float,
        inR: Float,
        state: EchoFxState,
        bpm: Int,
        outPair: FloatArray
    ) {
        val m1 = state.modules[EchoModuleId.REVERB]!!
        val m2 = state.modules[EchoModuleId.REVERB2]!!
        val m3 = state.modules[EchoModuleId.TAPE]!!
        val m4 = state.modules[EchoModuleId.TRANCE]!!
        val activeId = state.activeModule

        val r1On = m1.on && !m1.mute && (activeId == null || activeId == EchoModuleId.REVERB)
        val r2On = m2.on && !m2.mute && (activeId == null || activeId == EchoModuleId.REVERB2)
        val tOn = m3.on && !m3.mute && (activeId == null || activeId == EchoModuleId.TAPE)
        val trOn = m4.on && !m4.mute && (activeId == null || activeId == EchoModuleId.TRANCE)
        val activeCount = (if (r1On) 1 else 0) + (if (r2On) 1 else 0) +
            (if (tOn) 1 else 0) + (if (trOn) 1 else 0)
        val scale = if (activeCount > 1) 1f / sqrt(activeCount.toFloat()) else 1f

        val cur = activeId?.let { state.modules[it] }
        val inGain = cur?.let { (it.input / 100f) * 0.8f } ?: 0.75f
        val dryGain = if (cur != null) {
            if (cur.on && !cur.mute) max(0.45f, 1f - (cur.mix / 100f) * 0.45f) else 1f
        } else 0.85f
        val outGain = (cur?.let { (it.output / 100f) * 0.85f } ?: 0.85f) *
            (cur?.let { (it.vol / 100f) * 0.85f } ?: 0.85f)

        val xL = inL * inGain
        val xR = inR * inGain
        val curInPk = max(abs(xL), abs(xR))
        if (curInPk > inPeak) inPeak = curInPk else inPeak *= 0.9995f

        var sumL = xL * dryGain
        var sumR = xR * dryGain

        // 1. Hall Reverb
        if (r1On) {
            if (abs(m1.damp - lastDampHz) > 50f) {
                r1Damp.configure("lowpass", sampleRate, m1.damp.coerceIn(800f, 14000f), 0.7f)
                lastDampHz = m1.damp
            }
            val send = (m1.level / 100f) * 0.45f * scale
            r1PreDelay.write(xL * send, xR * send)
            val preSamp = (m1.preDelay / 1000f) * sampleRate
            val pdL = r1PreDelay.readLeft(preSamp)
            val pdR = r1PreDelay.readRight(preSamp)
            val fb = (0.62f + (m1.decay / 9.0f) * 0.28f).coerceIn(0.4f, 0.92f)
            val dampAmt = (1f - (m1.damp / 12000f)).coerceIn(0.08f, 0.65f)
            var rvL = 0f; var rvR = 0f
            for (c in r1CombsL) rvL += c.process(pdL, fb, dampAmt)
            for (c in r1CombsR) rvR += c.process(pdR, fb, dampAmt)
            rvL = r1Damp.processLeft(r1ApL.process(rvL * 0.25f))
            rvR = r1Damp.processRight(r1ApR.process(rvR * 0.25f))
            val wet = (m1.mix / 100f) * 0.55f * scale
            val width = (m1.width / 100f).coerceIn(0f, 1.5f)
            sumL += rvL * wet
            sumR += (rvR * width + rvL * (1f - min(1f, width))) * wet
        }

        // 2. Plate Reverb 2 with Shimmer
        if (r2On) {
            val send = (m2.level / 100f) * 0.4f * scale
            r2PreDelay.write(xL * send, xR * send)
            val preSamp = (m2.preDelay / 1000f) * sampleRate
            val pdL = r2PreDelay.readLeft(preSamp)
            val pdR = r2PreDelay.readRight(preSamp)
            val fb = (0.68f + (m2.decay / 11.0f) * 0.26f).coerceIn(0.45f, 0.94f)
            var rvL = 0f; var rvR = 0f
            for (c in r2CombsL) rvL += c.process(pdL, fb, 0.14f)
            for (c in r2CombsR) rvR += c.process(pdR, fb, 0.14f)
            rvL = r2ApL.process(rvL * 0.25f)
            rvR = r2ApR.process(rvR * 0.25f)
            r2ShimDelay.write(pdL, pdR)
            val shSamp = 0.042f * sampleRate
            val shL = r2ShimFilter.processLeft(r2ShimDelay.readLeft(shSamp)) * (m2.shimmer / 260f)
            val shR = r2ShimFilter.processRight(r2ShimDelay.readRight(shSamp)) * (m2.shimmer / 260f)
            val wet = (m2.mix / 100f) * 0.5f * scale
            val width = (m2.width / 120f).coerceIn(0f, 1.6f)
            sumL += (rvL + shL) * wet
            sumR += (rvR * width + shR) * wet
        }

        // 3. Tape Delay with Wow / Flutter & Drive
        if (tOn) {
            val send = (m3.level / 100f) * 0.35f * scale
            tapeLfoPhase += 1.8 / sampleRate
            if (tapeLfoPhase >= 1.0) tapeLfoPhase -= 1.0
            val lfo = sin(2.0 * PI * tapeLfoPhase).toFloat() * (m3.wow / 100f) * 0.003f
            val baseDel = ((m3.timeMs / 1000f) + lfo).coerceIn(0.03f, 1.8f) * sampleRate
            val delL = tapeTone.processLeft(tapeDelay.readLeft(baseDel))
            val delR = tapeTone.processRight(tapeDelay.readRight(baseDel * (0.98f + (m3.spread / 100f) * 0.04f)))
            val driveAmt = 1f + (m3.drive / 100f) * 2.2f
            val fb = min(0.68f, m3.feedback / 100f)
            tapeDelay.write(
                tanh((xL * send + delL * fb) * driveAmt),
                tanh((xR * send + delR * fb) * driveAmt)
            )
            val wet = (m3.mix / 100f) * 0.5f * scale
            val spread = m3.spread / 100f
            sumL += delL * wet * 0.85f
            sumR += delR * wet * (0.3f + spread * 0.6f)
        }

        // 4. Trance Sync Ping-Pong Delay with Filter & Gate
        if (trOn) {
            if (abs(m4.filterHz - lastTranceHz) > 50f) {
                tranceFilter.configure("lowpass", sampleRate, m4.filterHz.coerceIn(400f, 14000f), 0.7f)
                lastTranceHz = m4.filterHz
            }
            val send = (m4.level / 100f) * 0.35f * scale
            val beats = FX_DIV_BEATS[m4.div] ?: 0.5f
            val syncSec = (beats * (60f / bpm.coerceAtLeast(40))).coerceIn(0.08f, 1.6f)
            val dL = tranceFilter.processLeft(tranceDelay.readLeft(syncSec * sampleRate))
            val dR = tranceFilter.processRight(tranceDelay.readRight(syncSec * 0.5f * sampleRate))
            val fb = min(0.65f, m4.feedback / 100f)
            val pp = m4.pingPong / 100f
            tranceDelay.write(
                xL * send + dR * fb * pp + dL * fb * (1f - pp),
                xR * send + dL * fb
            )
            gatePhase += 4.0 / sampleRate
            if (gatePhase >= 1.0) gatePhase -= 1.0
            val gateGain = 0.85f + sin(2.0 * PI * gatePhase).toFloat() * (m4.gate / 100f) * 0.25f
            val wet = (m4.mix / 100f) * 0.45f * scale * gateGain
            sumL += dL * wet
            sumR += dR * wet
        }

        val oL = softLimit(sumL * outGain, 0.75f)
        val oR = softLimit(sumR * outGain, 0.75f)
        outPair[0] = oL
        outPair[1] = oR

        val curOutPk = max(abs(oL), abs(oR))
        if (curOutPk > outPeak) outPeak = curOutPk else outPeak *= 0.9995f
        val idx = scopeWriteIdx
        scopeRing[idx] = (oL + oR) * 0.5f
        scopeWriteIdx = (idx + 1) and 127
    }
}

data class PanCalcResult(
    val sL: Float,
    val sR: Float,
    val mL: Float,
    val mR: Float,
    val fc: Float,
    val x: Float,
    val y: Float
)

object SpatialPanner {
    private val zw = mutableListOf(0f)
    private var zState = 20260
    private var zSide = 1f

    private fun zRand(): Float {
        zState += 0x6D2B79F5
        var t = (zState xor (zState ushr 15)) * (1 or zState)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296f
    }

    private fun zExtend(n: Int) {
        while (zw.size < n) {
            val c = 1 + (zRand() * 3).toInt()
            for (k in 0 until c) {
                zw.add(zSide * 0.95f)
                if (k < c - 1) zw.add(zSide * 0.2f)
            }
            zSide = -zSide
        }
    }

    private fun zigX(t: Double, sec: Float): Float {
        val q = (t.coerceAtLeast(0.0) / (sec / 4.0)).toFloat()
        val i = floor(q).toInt()
        val u = q - i
        zExtend(i + 3)
        return zw[i] + (zw[i + 1] - zw[i]) * ((1.0 - cos(PI * u)) * 0.5).toFloat()
    }

    fun calc(pan: PanSettings, timeSec: Double): PanCalcResult {
        if (!pan.on) return PanCalcResult(1f, 1f, 0f, 0f, 20000f, 0f, 0f)
        val l = levelToGain(pan.left)
        val r = levelToGain(pan.right)
        if (pan.mode == 0) return PanCalcResult(l, r, 0f, 0f, 20000f, 0f, 0f)

        val deep = when (pan.mode) {
            3 -> 0f
            8 -> 1f
            16 -> 1.4f
            32 -> 1.8f
            64 -> 0.6f
            else -> 0f
        }
        val isZig = pan.mode == 64
        val sec = pan.secPerRound.coerceAtLeast(0.5f)
        val th = 2.0 * PI * timeSec.coerceAtLeast(0.0) / sec
        val x = if (isZig) zigX(timeSec, sec) else sin(th).toFloat()
        val y = if (deep > 0f) cos(if (isZig) th / 2.0 else th).toFloat() else 0f
        val f = if (deep > 0f) (y + 1f) * 0.5f else 1f
        val a = (x + 1f) * (PI.toFloat() / 4f)
        val dg = if (deep > 0f) 1f - (1f - f) * 0.22f * deep else 1f
        val fc = if (deep > 0f) (2200.0 * 9.0.pow(f.toDouble().pow(0.8))).toFloat() else 20000f
        return PanCalcResult(
            sL = 0f,
            sR = 0f,
            mL = cos(a) * 1.3f * dg * l,
            mR = sin(a) * 1.3f * dg * r,
            fc = fc,
            x = x,
            y = y
        )
    }
}

class SpatialPanProcessor(private val sampleRate: Int) {
    private val depthFilter = BiquadFilter()
    private var lastFc = -1f

    fun reset() {
        depthFilter.reset()
        lastFc = -1f
    }

    fun processFrame(inL: Float, inR: Float, pan: PanSettings, timeSec: Double, outPair: FloatArray) {
        val g = SpatialPanner.calc(pan, timeSec)
        if (pan.on && pan.mode > 0) {
            if (abs(g.fc - lastFc) > 80f) {
                depthFilter.configure("lowpass", sampleRate, g.fc.coerceIn(500f, 20000f), 0.6f)
                lastFc = g.fc
            }
            val mono = depthFilter.processMono((inL + inR) * 0.5f)
            outPair[0] = softLimit(mono * g.mL, 0.8f)
            outPair[1] = softLimit(mono * g.mR, 0.8f)
        } else {
            outPair[0] = softLimit(inL * g.sL, 0.8f)
            outPair[1] = softLimit(inR * g.sR, 0.8f)
        }
    }
}

/**
 * Clean, natural mic capture conditioner:
 * - DC-offset blocker + gentle 65 Hz sub-rumble filter (removes bumps/wind without coloring voice)
 * - Natural headroom gain (1.15x) with transparent high-knee soft limiter (no harsh boost or distortion)
 */
class MicEnhancer(sampleRate: Int) {
    private val hp = BiquadFilter().apply { configure("highpass", sampleRate, 65f, 0.707f) }
    private var dcPrevX = 0f
    private var dcPrevY = 0f
    private val dcCoeff = 0.9965f

    fun reset() {
        hp.reset()
        dcPrevX = 0f
        dcPrevY = 0f
    }

    fun processSample(x: Float): Float {
        // Gentle DC blocker
        val dcOut = x - dcPrevX + dcCoeff * dcPrevY
        dcPrevX = x
        dcPrevY = dcOut
        // Gentle sub-rumble cut only — keeps natural vocal tone
        val clean = hp.processMono(dcOut)
        return softLimit(clean * 1.15f, 0.92f)
    }
}

/**
 * Multi-stage studio Noise Reducer (stereo-safe):
 * - 80 Hz rumble high-pass
 * - Subtle 50 Hz / 60 Hz hum notch filters
 * - Adaptive noise-floor tracker with smooth downward expander (no harsh gating chops)
 * - Dynamic hiss low-pass filter that attenuates high-frequency background hiss during quiet moments
 */
class NoiseReducer(private val sampleRate: Int) {
    private val rumbleHp = BiquadFilter().apply { configure("highpass", sampleRate, 80f, 0.707f) }
    private val hum50 = BiquadFilter().apply { configure("notch", sampleRate, 50f, 10f) }
    private val hum60 = BiquadFilter().apply { configure("notch", sampleRate, 60f, 10f) }
    private var env = 0f
    private var noiseFloor = 0.008f
    private var gainSmoothed = 1f
    private var hissLpL = 0f
    private var hissLpR = 0f

    private val envAttack = (1.0 - exp(-1.0 / (0.004 * sampleRate))).toFloat()
    private val envRelease = (1.0 - exp(-1.0 / (0.065 * sampleRate))).toFloat()
    private val gainAttack = (1.0 - exp(-1.0 / (0.005 * sampleRate))).toFloat()
    private val gainRelease = (1.0 - exp(-1.0 / (0.090 * sampleRate))).toFloat()
    private val floorAdaptUp = (1.0 - exp(-1.0 / (2.5 * sampleRate))).toFloat()
    private val floorAdaptDown = (1.0 - exp(-1.0 / (0.045 * sampleRate))).toFloat()

    fun reset() {
        rumbleHp.reset()
        hum50.reset()
        hum60.reset()
        env = 0f
        noiseFloor = 0.008f
        gainSmoothed = 1f
        hissLpL = 0f
        hissLpR = 0f
    }

    fun processStereo(inL: Float, inR: Float, strengthPct: Float, outPair: FloatArray) {
        val st = (strengthPct / 100f).coerceIn(0f, 1f)
        if (st <= 0.001f) {
            outPair[0] = inL
            outPair[1] = inR
            return
        }

        // Remove low rumble and AC mains hum
        val clL = hum60.processLeft(hum50.processLeft(rumbleHp.processLeft(inL)))
        val clR = hum60.processRight(hum50.processRight(rumbleHp.processRight(inR)))

        // Blend cleaned filters based on strength
        var l = inL + (clL - inL) * st
        var r = inR + (clR - inR) * st

        // Adaptive envelope & noise floor tracking
        val level = max(abs(l), abs(r))
        env += (level - env) * if (level > env) envAttack else envRelease
        if (env < noiseFloor) {
            noiseFloor += (env - noiseFloor) * floorAdaptDown
        } else {
            noiseFloor += (min(env, 0.03f) - noiseFloor) * floorAdaptUp
        }
        val floorEst = noiseFloor.coerceIn(0.002f, 0.045f)
        val openThresh = floorEst * (2.0f + st * 2.2f)
        val minGain = (1f - st * 0.88f).coerceIn(0.08f, 1f)

        val targetGain = if (env >= openThresh) {
            1f
        } else {
            val ratio = (env / openThresh.coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
            minGain + (1f - minGain) * (ratio * ratio)
        }
        gainSmoothed += (targetGain - gainSmoothed) * if (targetGain > gainSmoothed) gainAttack else gainRelease

        // Dynamic hiss low-pass (only gently darkens quiet background hiss)
        val hissAlpha = 0.25f + 0.72f * gainSmoothed
        hissLpL += hissAlpha * (l - hissLpL)
        hissLpR += hissAlpha * (r - hissLpR)
        val hissBlend = (1f - gainSmoothed) * st * 0.65f
        l = l + (hissLpL - l) * hissBlend
        r = r + (hissLpR - r) * hissBlend

        outPair[0] = l * gainSmoothed
        outPair[1] = r * gainSmoothed
    }
}

/**
 * Complete FL Studio-style Master Output Rack Processor:
 * - Real-time Noise Remove
 * - 3-band musical Tone EQ (Low / Mid / High) + Bass Boost toggle
 * - Stereo Width (M/S processing) + Stereo Enhance toggle
 * - Smooth soft-knee Compressor (clean punch & loudness leveling)
 * - Master Volume fader + Mute + clean brickwall/soft Limiter
 */
class MasterRackProcessor(private val sampleRate: Int) {
    private val noiseReducer = NoiseReducer(sampleRate)
    private val lowShelf = BiquadFilter()
    private val midPeak = BiquadFilter()
    private val highShelf = BiquadFilter()
    private val nrPair = FloatArray(2)

    private var lastLow = Float.NaN
    private var lastMid = Float.NaN
    private var lastHigh = Float.NaN

    // Smooth compressor state
    private var compEnv = 0f
    private val compAtk = (1.0 - exp(-1.0 / (0.012 * sampleRate))).toFloat()
    private val compRel = (1.0 - exp(-1.0 / (0.140 * sampleRate))).toFloat()
    private var smoothGain = 1f

    fun reset() {
        noiseReducer.reset()
        lowShelf.reset()
        midPeak.reset()
        highShelf.reset()
        compEnv = 0f
        smoothGain = 1f
        lastLow = Float.NaN
        lastMid = Float.NaN
        lastHigh = Float.NaN
    }

    fun processFrame(inL: Float, inR: Float, rack: MasterRackState, outPair: FloatArray) {
        var l = inL
        var r = inR

        // 1. Noise Remove
        if (rack.noiseRemoveOn) {
            noiseReducer.processStereo(l, r, rack.noiseRemoveStrength, nrPair)
            l = nrPair[0]
            r = nrPair[1]
        }

        // 2. Tone EQ + Bass Boost
        val effLow = (rack.lowDb + if (rack.bassBoostOn) 4.0f else 0f).coerceIn(-12f, 14f)
        val effMid = rack.midDb.coerceIn(-12f, 12f)
        val effHigh = rack.highDb.coerceIn(-12f, 12f)
        if (effLow != lastLow) {
            lowShelf.configure("lowshelf", sampleRate, 140f, 0.75f, effLow)
            lastLow = effLow
        }
        if (effMid != lastMid) {
            midPeak.configure("peaking", sampleRate, 1100f, 0.9f, effMid)
            lastMid = effMid
        }
        if (effHigh != lastHigh) {
            highShelf.configure("highshelf", sampleRate, 5500f, 0.75f, effHigh)
            lastHigh = effHigh
        }
        if (abs(effLow) > 0.05f) {
            l = lowShelf.processLeft(l)
            r = lowShelf.processRight(r)
        }
        if (abs(effMid) > 0.05f) {
            l = midPeak.processLeft(l)
            r = midPeak.processRight(r)
        }
        if (abs(effHigh) > 0.05f) {
            l = highShelf.processLeft(l)
            r = highShelf.processRight(r)
        }

        // 3. M/S Stereo Width + Stereo Enhance
        val width = ((rack.stereoWidth / 100f) + if (rack.stereoEnhanceOn) 0.35f else 0f).coerceIn(0f, 2.2f)
        if (abs(width - 1f) > 0.02f) {
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f * width
            l = mid + side
            r = mid - side
        }

        // 4. Smooth soft-knee Compressor
        if (rack.compressorOn) {
            val pk = max(abs(l), abs(r))
            compEnv += (pk - compEnv) * if (pk > compEnv) compAtk else compRel
            val thresh = 0.20f // ~ -14 dBFS
            val compGain = if (compEnv > thresh) {
                (thresh + (compEnv - thresh) * 0.32f) / compEnv
            } else 1f
            val makeup = 1.28f
            l *= compGain * makeup
            r *= compGain * makeup
        }

        // 5. Master Volume Fader (smoothed to prevent zipper noise) + Mute
        val targetVol = if (rack.muted) 0f else levelToGain(rack.volumeLevel)
        smoothGain += (targetVol - smoothGain) * 0.008f
        l *= smoothGain
        r *= smoothGain

        // 6. Clean Master Limiter (transparent peak protection)
        if (rack.limiterOn) {
            outPair[0] = softLimit(l, 0.88f)
            outPair[1] = softLimit(r, 0.88f)
        } else {
            outPair[0] = l.coerceIn(-1f, 1f)
            outPair[1] = r.coerceIn(-1f, 1f)
        }
    }
}

fun softLimit(x: Float, knee: Float = 0.8f): Float {
    val a = abs(x)
    val y = if (a < knee) a else knee + (1f - knee) * tanh((a - knee) / (1f - knee))
    return if (x < 0f) -y else y
}

fun normalizeBuffer(buffer: AudioBuffer, targetPeak: Float = 0.912f): AudioBuffer {
    var peak = 0f
    for (i in 0 until buffer.frameCount) {
        val a = max(abs(buffer.left[i]), abs(buffer.right[i]))
        if (a > peak) peak = a
    }
    if (peak < 1e-5f) return buffer
    val gain = (targetPeak / peak).coerceIn(0.25f, 8.0f)
    val l = FloatArray(buffer.frameCount) { (buffer.left[it] * gain).coerceIn(-1f, 1f) }
    val r = FloatArray(buffer.frameCount) { (buffer.right[it] * gain).coerceIn(-1f, 1f) }
    return AudioBuffer(buffer.id, buffer.sampleRate, l, r)
}

fun applyFadeBuffer(buffer: AudioBuffer, fadeIn: Boolean, fadeSec: Double = 1.5): AudioBuffer {
    val n = buffer.frameCount
    val fadeFrames = (buffer.sampleRate * fadeSec).toInt().coerceIn(1, n)
    val l = buffer.left.copyOf()
    val r = buffer.right.copyOf()
    for (i in 0 until fadeFrames) {
        val u = i.toFloat() / fadeFrames
        // Smooth cosine fade curve
        val env = if (fadeIn) (0.5f - 0.5f * cos(PI * u).toFloat()) else (0.5f + 0.5f * cos(PI * u).toFloat())
        val idx = if (fadeIn) i else n - fadeFrames + i
        l[idx] *= env
        r[idx] *= env
    }
    return AudioBuffer(buffer.id, buffer.sampleRate, l, r)
}

fun reverseBuffer(buffer: AudioBuffer): AudioBuffer {
    val n = buffer.frameCount
    val l = FloatArray(n) { buffer.left[n - 1 - it] }
    val r = FloatArray(n) { buffer.right[n - 1 - it] }
    return AudioBuffer(buffer.id, buffer.sampleRate, l, r)
}

fun applyNoiseReductionBuffer(buffer: AudioBuffer, strengthPct: Float): AudioBuffer {
    val n = buffer.frameCount
    val nr = NoiseReducer(buffer.sampleRate)
    val outL = FloatArray(n)
    val outR = FloatArray(n)
    val pair = FloatArray(2)
    for (i in 0 until n) {
        nr.processStereo(buffer.left[i], buffer.right[i], strengthPct, pair)
        outL[i] = softLimit(pair[0], 0.92f)
        outR[i] = softLimit(pair[1], 0.92f)
    }
    return AudioBuffer(buffer.id, buffer.sampleRate, outL, outR)
}

/**
 * Silky Studio Vocal Beautification Processor:
 * - Built-in gentle adaptive Noise Clean
 * - Warmth low-shelf (210 Hz) for full chest tone
 * - Subtle boxiness dip (360 Hz) for clean transparency
 * - Clarity presence peak (3.2 kHz) for crisp articulation
 * - Dynamic De-Esser (6.5 kHz sidechain) to soften harsh 's'/'sh' sibilance
 * - Condenser Air shelf (10 kHz) for studio sparkle
 * - Opto-style gentle smooth compressor for balanced effortless voice
 */
class VocalStudioProcessor(private val sampleRate: Int) {
    private val noiseReducer = NoiseReducer(sampleRate)
    private val warmthShelf = BiquadFilter()
    private val mudDip = BiquadFilter()
    private val clarityPeak = BiquadFilter()
    private val airShelf = BiquadFilter()
    private val sibDetect = BiquadFilter().apply { configure("bandpass", sampleRate, 6500f, 1.8f) }
    private val sibCut = BiquadFilter()
    private val nrPair = FloatArray(2)

    private var lastWarm = Float.NaN
    private var lastClar = Float.NaN
    private var lastAir = Float.NaN
    private var sibEnv = 0f
    private var lastDeEssDb = 0f
    private var optoEnv = 0f

    private val sibAtk = (1.0 - exp(-1.0 / (0.002 * sampleRate))).toFloat()
    private val sibRel = (1.0 - exp(-1.0 / (0.045 * sampleRate))).toFloat()
    private val optoAtk = (1.0 - exp(-1.0 / (0.018 * sampleRate))).toFloat()
    private val optoRel = (1.0 - exp(-1.0 / (0.180 * sampleRate))).toFloat()

    init {
        mudDip.configure("peaking", sampleRate, 360f, 1.2f, -1.6f)
        sibCut.configure("peaking", sampleRate, 6500f, 2.2f, 0f)
    }

    fun reset() {
        noiseReducer.reset()
        warmthShelf.reset()
        mudDip.reset()
        clarityPeak.reset()
        airShelf.reset()
        sibDetect.reset()
        sibCut.reset()
        sibEnv = 0f
        lastDeEssDb = 0f
        optoEnv = 0f
        lastWarm = Float.NaN
        lastClar = Float.NaN
        lastAir = Float.NaN
    }

    fun processStereo(inL: Float, inR: Float, vocal: VocalStudioState, outPair: FloatArray) {
        if (!vocal.on) {
            outPair[0] = inL
            outPair[1] = inR
            return
        }

        var l = inL
        var r = inR

        // 1. Optional gentle vocal noise clean
        if (vocal.noiseClean > 2f) {
            noiseReducer.processStereo(l, r, vocal.noiseClean * 0.9f, nrPair)
            l = nrPair[0]
            r = nrPair[1]
        }

        // 2. Update gentle musical tone shelves
        if (abs(vocal.warmth - lastWarm) > 0.5f) {
            warmthShelf.configure("lowshelf", sampleRate, 210f, 0.72f, (vocal.warmth / 100f) * 5.2f)
            lastWarm = vocal.warmth
        }
        if (abs(vocal.clarity - lastClar) > 0.5f) {
            clarityPeak.configure("peaking", sampleRate, 3200f, 0.85f, (vocal.clarity / 100f) * 4.8f)
            lastClar = vocal.clarity
        }
        if (abs(vocal.air - lastAir) > 0.5f) {
            airShelf.configure("highshelf", sampleRate, 10000f, 0.707f, (vocal.air / 100f) * 5.0f)
            lastAir = vocal.air
        }

        // Subtle mud cut keeps voice clear when warmth or clarity is engaged
        val mudAmt = ((vocal.warmth + vocal.clarity) / 200f).coerceIn(0f, 1f)
        val ml = mudDip.processLeft(l)
        val mr = mudDip.processRight(r)
        l += (ml - l) * mudAmt * 0.7f
        r += (mr - r) * mudAmt * 0.7f

        if (vocal.warmth > 1f) {
            l = warmthShelf.processLeft(l)
            r = warmthShelf.processRight(r)
        }
        if (vocal.clarity > 1f) {
            l = clarityPeak.processLeft(l)
            r = clarityPeak.processRight(r)
        }
        if (vocal.air > 1f) {
            l = airShelf.processLeft(l)
            r = airShelf.processRight(r)
        }

        // 3. Dynamic De-Esser (tames harsh 's' / 'sh' sibilance smoothly)
        if (vocal.deEss > 2f) {
            val sib = abs(sibDetect.processMono((l + r) * 0.5f))
            sibEnv += (sib - sibEnv) * if (sib > sibEnv) sibAtk else sibRel
            val thresh = 0.045f - (vocal.deEss / 100f) * 0.025f
            val over = (sibEnv - thresh).coerceAtLeast(0f)
            val cutDb = -(over * 95f * (vocal.deEss / 100f)).coerceIn(0f, 6.5f)
            if (abs(cutDb - lastDeEssDb) > 0.35f) {
                sibCut.configure("peaking", sampleRate, 6500f, 2.2f, cutDb)
                lastDeEssDb = cutDb
            }
            l = sibCut.processLeft(l)
            r = sibCut.processRight(r)
        }

        // 4. Opto-style gentle smooth vocal compressor
        if (vocal.smoothComp > 2f) {
            val amt = (vocal.smoothComp / 100f).coerceIn(0f, 1f)
            val pk = max(abs(l), abs(r))
            optoEnv += (pk - optoEnv) * if (pk > optoEnv) optoAtk else optoRel
            val thresh = 0.24f - amt * 0.11f
            val ratioSlope = 1f - amt * 0.62f
            val gain = if (optoEnv > thresh) {
                (thresh + (optoEnv - thresh) * ratioSlope) / optoEnv
            } else 1f
            val makeup = 1f + amt * 0.34f
            l *= gain * makeup
            r *= gain * makeup
        }

        outPair[0] = softLimit(l, 0.90f)
        outPair[1] = softLimit(r, 0.90f)
    }
}

fun applyVocalStudioBuffer(buffer: AudioBuffer, vocal: VocalStudioState): AudioBuffer {
    val n = buffer.frameCount
    val vp = VocalStudioProcessor(buffer.sampleRate)
    val activeVocal = vocal.copy(on = true)
    val outL = FloatArray(n)
    val outR = FloatArray(n)
    val pair = FloatArray(2)
    for (i in 0 until n) {
        vp.processStereo(buffer.left[i], buffer.right[i], activeVocal, pair)
        outL[i] = softLimit(pair[0], 0.92f)
        outR[i] = softLimit(pair[1], 0.92f)
    }
    return AudioBuffer(buffer.id, buffer.sampleRate, outL, outR)
}
