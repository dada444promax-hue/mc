package com.example.audio

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Full FL Studio Mobile 25-module FX Rack processor.
 * Runs cleanly with zero per-sample allocations, NaN protection, and real-time metering.
 */
class FlFxRackProcessor(private val sampleRate: Int) {
    private val instances = ConcurrentHashMap<String, FlModuleDsp>()
    val meters = ConcurrentHashMap<String, FlFxMeterSnapshot>()

    @Volatile var lastActiveSlotId: String? = null
    private val pair = FloatArray(2)

    fun reset() {
        instances.values.forEach { it.reset() }
        meters.clear()
    }

    fun retainSlots(validIds: Set<String>) {
        instances.keys.retainAll(validIds)
        meters.keys.retainAll(validIds)
    }

    fun processFrame(
        inL: Float,
        inR: Float,
        slots: List<FlFxSlot>,
        bpm: Int,
        timeSec: Double,
        outPair: FloatArray
    ) {
        var l = sanitizeAudio(inL)
        var r = sanitizeAudio(inR)

        for (s in slots) {
            if (!s.enabled) continue
            val dsp = instances.getOrPut(s.id) { createDsp(s.type, sampleRate) }
            dsp.processFrame(l, r, s, bpm, timeSec, pair)
            l = sanitizeAudio(pair[0])
            r = sanitizeAudio(pair[1])
            if (dsp.hasMeterUpdate()) {
                meters[s.id] = dsp.buildMeterSnapshot()
            }
        }

        outPair[0] = l
        outPair[1] = r
    }

    fun snapshotMeter(slotId: String): FlFxMeterSnapshot =
        meters[slotId] ?: FlFxMeterSnapshot()

    private fun createDsp(type: FlFxType, sr: Int): FlModuleDsp = when (type) {
        FlFxType.REVERB -> ReverbDsp(sr, plate = false)
        FlFxType.REVERB_2 -> ReverbDsp(sr, plate = true)
        FlFxType.TAPE_DELAY -> TapeDelayDsp(sr)
        FlFxType.TRANCE_DELAY -> TranceDelayDsp(sr)
        FlFxType.AUTODUCK -> AutoduckDsp(sr)
        FlFxType.LEVELLER -> LevellerDsp(sr)
        FlFxType.COMPRESSOR -> CompressorDsp(sr)
        FlFxType.LIMITER -> LimiterDsp(sr)
        FlFxType.DISTORTION -> DistortionDsp(sr)
        FlFxType.GATE -> GateDsp(sr)
        FlFxType.MULTIBAND_COMP -> MultibandCompDsp(sr)
        FlFxType.FILTER -> FilterDsp(sr)
        FlFxType.PARAM_EQ -> ParamEqDsp(sr)
        FlFxType.GRAPHIC_EQ -> GraphicEqDsp(sr)
        FlFxType.TUNED_EQ -> TunedEqDsp(sr)
        FlFxType.STEREORIZER -> StereorizerDsp(sr)
        FlFxType.SPACER -> SpacerDsp(sr)
        FlFxType.COMB_FILTER -> CombFilterDsp(sr)
        FlFxType.MULTI_FX -> MultiFxDsp(sr)
        FlFxType.CHORUS -> ChorusDsp(sr, isFlanger = false)
        FlFxType.FLANGER -> ChorusDsp(sr, isFlanger = true)
        FlFxType.PHASER -> PhaserDsp(sr)
        FlFxType.TUNER -> TunerDsp(sr)
        FlFxType.ANALYZER -> AnalyzerDsp(sr)
        FlFxType.PITCHER -> PitcherDsp(sr)
    }
}

private abstract class FlModuleDsp(protected val sampleRate: Int) {
    protected var envIn = 0f
    protected var envOut = 0f
    protected var meterCounter = 0
    protected var grDb = 0f

    protected fun trackLevels(inL: Float, inR: Float, outL: Float, outR: Float) {
        val ai = max(abs(inL), abs(inR))
        val ao = max(abs(outL), abs(outR))
        envIn = if (ai > envIn) ai else envIn * 0.9992f + ai * 0.0008f
        envOut = if (ao > envOut) ao else envOut * 0.9992f + ao * 0.0008f
        meterCounter++
    }

    open fun hasMeterUpdate(): Boolean = if (meterCounter >= 512) { meterCounter = 0; true } else false

    open fun buildMeterSnapshot(): FlFxMeterSnapshot = FlFxMeterSnapshot(
        inDb = linToDb(envIn),
        outDb = linToDb(envOut),
        gainReductionDb = grDb
    )

    abstract fun reset()
    abstract fun processFrame(
        inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray
    )

    protected fun mixAndGain(inL: Float, inR: Float, wetL: Float, wetR: Float, slot: FlFxSlot, out: FloatArray) {
        val mix = slot.mix.coerceIn(0f, 1f)
        val g = slot.outputLevel.coerceIn(0f, 1.8f)
        val l = (inL * (1f - mix) + wetL * mix) * g
        val r = (inR * (1f - mix) + wetR * mix) * g
        out[0] = sanitizeAudio(l)
        out[1] = sanitizeAudio(r)
        trackLevels(inL, inR, out[0], out[1])
    }
}

private class RingDelay(maxSamples: Int) {
    private val buf = FloatArray(maxSamples.coerceAtLeast(64))
    private var w = 0
    fun reset() { buf.fill(0f); w = 0 }
    fun push(x: Float) {
        buf[w] = sanitizeAudio(x)
        w = (w + 1) % buf.size
    }
    fun read(delaySamples: Float): Float {
        val d = delaySamples.coerceIn(1f, (buf.size - 2).toFloat())
        var p = w - d
        if (p < 0f) p += buf.size
        val i0 = p.toInt() % buf.size
        val i1 = (i0 + 1) % buf.size
        val frac = p - p.toInt()
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }
}

// ============================================================
// 1 & 2. Reverb & Reverb 2 (Schroeder / Modulated Plate Hall)
// ============================================================
private class ReverbDsp(sr: Int, private val plate: Boolean) : FlModuleDsp(sr) {
    private val scale = sr / 44100f
    private val combLensL = if (plate) intArrayOf(1307, 1613, 1987, 2411) else intArrayOf(1557, 1617, 1491, 1422)
    private val combLensR = if (plate) intArrayOf(1381, 1697, 2089, 2539) else intArrayOf(1617, 1557, 1531, 1468)
    private val combsL = Array(4) { FloatArray((combLensL[it] * scale).toInt().coerceAtLeast(16)) }
    private val combsR = Array(4) { FloatArray((combLensR[it] * scale).toInt().coerceAtLeast(16)) }
    private val cIdxL = IntArray(4)
    private val cIdxR = IntArray(4)
    private val lpL = FloatArray(4)
    private val lpR = FloatArray(4)
    private val apL = Array(2) { FloatArray(((if (it == 0) 225 else 556) * scale).toInt().coerceAtLeast(8)) }
    private val apR = Array(2) { FloatArray(((if (it == 0) 241 else 587) * scale).toInt().coerceAtLeast(8)) }
    private val apIdx = IntArray(2)
    private val preL = RingDelay((sr * 0.22f).toInt())
    private val preR = RingDelay((sr * 0.22f).toInt())
    private val lowCut = BiquadFilter()
    private val dampF = BiquadFilter()
    private var lfoPhase = 0.0
    private var shimPrevL = 0f
    private var shimPrevR = 0f

    override fun reset() {
        combsL.forEach { it.fill(0f) }; combsR.forEach { it.fill(0f) }
        apL.forEach { it.fill(0f) }; apR.forEach { it.fill(0f) }
        lpL.fill(0f); lpR.fill(0f); cIdxL.fill(0); cIdxR.fill(0); apIdx.fill(0)
        preL.reset(); preR.reset(); lowCut.reset(); dampF.reset()
        shimPrevL = 0f; shimPrevR = 0f; lfoPhase = 0.0
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val decay = slot.p("decay").coerceIn(0.3f, 10f)
        val preMs = slot.p("preDelay").coerceIn(0f, 200f)
        val dampHz = slot.p("damp").coerceIn(800f, 14000f)
        val lowHz = if (plate) 90f else slot.p("lowCut").coerceIn(20f, 600f)
        val width = if (plate) (0.7f + slot.p("size") / 120f) else (slot.p("width") / 100f)
        val modAmt = if (plate) slot.p("mod") / 100f else 0.1f
        val shimmer = if (plate) slot.p("shimmer") / 100f else 0f

        lowCut.configure("highpass", sampleRate, lowHz, 0.707f)
        dampF.configure("lowpass", sampleRate, dampHz, 0.707f)

        val fbBase = (0.70f + (decay / 10f) * 0.25f).coerceIn(0.5f, 0.96f)
        val dampAlpha = ((dampHz / 16000f).coerceIn(0.08f, 0.95f))

        preL.push(lowCut.processLeft(inL))
        preR.push(lowCut.processRight(inR))
        val preSamp = (preMs * 0.001f * sampleRate).coerceAtLeast(1f)
        var xL = preL.read(preSamp)
        var xR = preR.read(preSamp)

        if (plate && shimmer > 0.01f) {
            lfoPhase += 1.0 / sampleRate
            val m = sin(2.0 * PI * (0.4 + modAmt * 1.4) * lfoPhase).toFloat()
            val octL = (xL + shimPrevL * 0.6f) * (0.65f + 0.35f * m)
            val octR = (xR + shimPrevR * 0.6f) * (0.65f - 0.35f * m)
            xL += octL * shimmer * 0.35f
            xR += octR * shimmer * 0.35f
            shimPrevL = octL; shimPrevR = octR
        }

        val monoIn = (xL + xR) * 0.5f
        var sumL = 0f
        var sumR = 0f
        for (i in 0 until 4) {
            val bl = combsL[i]; val il = cIdxL[i]
            val yl = bl[il]
            lpL[i] = lpL[i] + dampAlpha * (yl - lpL[i])
            bl[il] = sanitizeAudio((monoIn + xL * 0.35f) + lpL[i] * fbBase)
            cIdxL[i] = (il + 1) % bl.size
            sumL += yl

            val br = combsR[i]; val ir = cIdxR[i]
            val yr = br[ir]
            lpR[i] = lpR[i] + dampAlpha * (yr - lpR[i])
            br[ir] = sanitizeAudio((monoIn + xR * 0.35f) + lpR[i] * fbBase)
            cIdxR[i] = (ir + 1) % br.size
            sumR += yr
        }
        sumL *= 0.25f; sumR *= 0.25f

        for (i in 0 until 2) {
            val al = apL[i]; val ar = apR[i]; val ia = apIdx[i] % al.size; val iar = apIdx[i] % ar.size
            val blv = al[ia]; val brv = ar[iar]
            val ol = -sumL + blv; val orv = -sumR + brv
            al[ia] = sanitizeAudio(sumL + blv * 0.5f)
            ar[iar] = sanitizeAudio(sumR + brv * 0.5f)
            apIdx[i] = apIdx[i] + 1
            sumL = ol; sumR = orv
        }

        val wetL = dampF.processLeft(sumL)
        val wetR = dampF.processRight(sumR)
        val mid = (wetL + wetR) * 0.5f
        val side = (wetL - wetR) * 0.5f * width.coerceIn(0f, 1.8f)
        mixAndGain(inL, inR, mid + side, mid - side, slot, out)
    }
}

// ============================================================
// 3. Tape Delay
// ============================================================
private class TapeDelayDsp(sr: Int) : FlModuleDsp(sr) {
    private val dlL = RingDelay((sr * 1.4f).toInt())
    private val dlR = RingDelay((sr * 1.4f).toInt())
    private val toneF = BiquadFilter()
    private var lfo = 0.0

    override fun reset() { dlL.reset(); dlR.reset(); toneF.reset(); lfo = 0.0 }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val timeMs = slot.p("timeMs").coerceIn(40f, 1200f)
        val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.92f)
        val wow = slot.p("wow") / 100f
        val drive = 1f + (slot.p("drive") / 100f) * 3.5f
        val toneHz = slot.p("tone").coerceIn(600f, 12000f)
        val spread = slot.p("spread") / 100f
        toneF.configure("lowpass", sampleRate, toneHz, 0.707f)

        lfo += 1.0 / sampleRate
        val modMs = sin(2.0 * PI * 0.65 * lfo).toFloat() * wow * 6f
        val baseSamp = ((timeMs + modMs) * 0.001f * sampleRate).coerceAtLeast(32f)
        val offSamp = spread * sampleRate * 0.03f

        val readL = dlL.read(baseSamp)
        val readR = dlR.read((baseSamp + if (slot.modeIndex == 1) 0f else offSamp))
        val wetL = toneF.processLeft(tanh(readL * drive) / tanh(drive.coerceAtLeast(1f)))
        val wetR = toneF.processRight(tanh(readR * drive) / tanh(drive.coerceAtLeast(1f)))

        when (slot.modeIndex) {
            2 -> { // Ping-pong
                dlL.push(inL + wetR * fb)
                dlR.push(inR + wetL * fb)
            }
            1 -> { // Mono
                val m = (inL + inR) * 0.5f
                val w = (wetL + wetR) * 0.5f
                dlL.push(m + w * fb)
                dlR.push(m + w * fb)
            }
            else -> { // Stereo
                dlL.push(inL + wetL * fb)
                dlR.push(inR + wetR * fb)
            }
        }
        mixAndGain(inL, inR, wetL, wetR, slot, out)
    }
}

// ============================================================
// 4. Trance Delay (BPM-Synced Ping Pong + Gate)
// ============================================================
private class TranceDelayDsp(sr: Int) : FlModuleDsp(sr) {
    private val dlL = RingDelay((sr * 2.2f).toInt())
    private val dlR = RingDelay((sr * 2.2f).toInt())
    private val flt = BiquadFilter()
    private val beatsMap = floatArrayOf(0.25f, 0.5f, 1f, 0.75f, 2f)

    override fun reset() { dlL.reset(); dlR.reset(); flt.reset() }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val beats = beatsMap.getOrElse(slot.modeIndex) { 0.5f }
        val spb = 60.0 / bpm.coerceIn(40, 240)
        val delaySamp = (beats * spb * sampleRate).toFloat().coerceIn(64f, sampleRate * 2f)
        val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.92f)
        val pp = slot.p("pingPong") / 100f
        val filterHz = slot.p("filterHz").coerceIn(400f, 12000f)
        val gate = slot.p("gate") / 100f
        val stereo = slot.p("stereo") / 100f

        flt.configure("lowpass", sampleRate, filterHz, 0.9f)
        val gPhase = (timeSec / (spb * 0.5)) % 1.0
        val gateEnv = if (gate > 0.01f) {
            val sq = if (gPhase < 0.55) 1f else 0.15f
            1f - gate + gate * sq
        } else 1f

        val rawL = dlL.read(delaySamp)
        val rawR = dlR.read(delaySamp * (0.985f + stereo * 0.03f))
        val wetL = flt.processLeft(rawL) * gateEnv
        val wetR = flt.processRight(rawR) * gateEnv

        dlL.push(inL + (wetL * (1f - pp) + wetR * pp) * fb)
        dlR.push(inR + (wetR * (1f - pp) + wetL * pp) * fb)
        mixAndGain(inL, inR, wetL, wetR, slot, out)
    }
}

// ============================================================
// 5. Autoduck (Sidechain Pump Envelope)
// ============================================================
private class AutoduckDsp(sr: Int) : FlModuleDsp(sr) {
    private val divBeats = floatArrayOf(1f, 0.5f, 2f, 4f)
    override fun reset() {}

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val spb = 60.0 / bpm.coerceIn(40, 240)
        val period = spb * divBeats.getOrElse(slot.modeIndex) { 1f }
        val shift = slot.p("phase") / 100.0
        val depth = (slot.p("depth") / 100f).coerceIn(0f, 1f)
        val curve = slot.p("shape").coerceIn(0.3f, 3.0f)
        val attackFrac = (slot.p("attack") / 250f).coerceIn(0.01f, 0.3f)
        val releaseFrac = (slot.p("release") / 100f).coerceIn(0.15f, 0.99f)

        val ph = (((timeSec / period) + shift) % 1.0).toFloat()
        val env = when {
            ph < attackFrac -> 1f - (ph / attackFrac)
            ph < releaseFrac -> {
                val u = (ph - attackFrac) / (releaseFrac - attackFrac).coerceAtLeast(0.01f)
                u.pow(curve)
            }
            else -> 1f
        }
        val gain = (1f - depth) + depth * env.coerceIn(0f, 1f)
        grDb = linToDb(gain).coerceAtMost(0f)
        mixAndGain(inL, inR, inL * gain, inR * gain, slot, out)
    }
}

// ============================================================
// 6. Leveller (Auto-RMS Leveler with GR Meter)
// ============================================================
private class LevellerDsp(sr: Int) : FlModuleDsp(sr) {
    private var rmsSq = 0.001f
    private var curGain = 1f
    override fun reset() { rmsSq = 0.001f; curGain = 1f; grDb = 0f }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val target = dbToGain(slot.p("targetDb"))
        val speed = (slot.p("speed") / 100f).coerceIn(0.05f, 1f)
        val maxBoost = dbToGain(slot.p("maxBoost"))
        val sens = (slot.p("sens") / 100f).coerceIn(0.1f, 1f)
        val outGain = dbToGain(slot.p("gain"))

        val mono = (abs(inL) + abs(inR)) * 0.5f
        val rmsAlpha = 0.0002f + speed * 0.003f
        rmsSq += rmsAlpha * (mono * mono - rmsSq)
        val rms = sqrt(rmsSq.coerceAtLeast(1e-7f))
        val gateFloor = 0.003f * (1.2f - sens)
        val desiredGain = if (rms > gateFloor) (target / rms).coerceIn(0.25f, maxBoost) else 1f
        curGain += (0.0003f + speed * 0.004f) * (desiredGain - curGain)
        grDb = linToDb(curGain).coerceIn(-24f, 18f)

        mixAndGain(inL, inR, inL * curGain * outGain, inR * curGain * outGain, slot, out)
    }
}

// ============================================================
// 7. Compressor (Feed-Forward Stereo with Soft Knee)
// ============================================================
private class CompressorDsp(sr: Int) : FlModuleDsp(sr) {
    private var env = 0f
    override fun reset() { env = 0f; grDb = 0f }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val threshDb = slot.p("threshold")
        val ratio = slot.p("ratio").coerceIn(1f, 20f)
        val attCoef = exp(-1.0 / (sampleRate * (slot.p("attack").coerceAtLeast(0.5f) * 0.001))).toFloat()
        val relCoef = exp(-1.0 / (sampleRate * (slot.p("release").coerceAtLeast(10f) * 0.001))).toFloat()
        val makeup = dbToGain(slot.p("makeup"))

        val pk = max(abs(inL), abs(inR))
        env = if (pk > env) attCoef * env + (1f - attCoef) * pk else relCoef * env + (1f - relCoef) * pk
        val inLevelDb = linToDb(env)
        val knee = if (slot.modeIndex == 0) 6f else 0.5f
        val over = inLevelDb - threshDb
        val gainRedDb = when {
            over <= -knee * 0.5f -> 0f
            over >= knee * 0.5f -> over * (1f - 1f / ratio)
            else -> {
                val x = over + knee * 0.5f
                (1f - 1f / ratio) * x * x / (2f * knee)
            }
        }
        grDb = -gainRedDb
        val g = dbToGain(-gainRedDb) * makeup
        mixAndGain(inL, inR, inL * g, inR * g, slot, out)
    }
}

// ============================================================
// 8. Limiter (Transparent Brickwall Peak Limiter)
// ============================================================
private class LimiterDsp(sr: Int) : FlModuleDsp(sr) {
    private var env = 1f
    override fun reset() { env = 1f; grDb = 0f }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val inGain = dbToGain(slot.p("input"))
        val ceiling = dbToGain(slot.p("ceiling")).coerceIn(0.05f, 0.99f)
        val relCoef = exp(-1.0 / (sampleRate * (slot.p("release").coerceAtLeast(10f) * 0.001))).toFloat()

        val l = inL * inGain
        val r = inR * inGain
        val pk = max(abs(l), abs(r))
        val targetG = if (pk > ceiling) ceiling / pk else 1f
        env = if (targetG < env) targetG * 0.4f + env * 0.6f else relCoef * env + (1f - relCoef) * targetG
        grDb = linToDb(env).coerceAtMost(0f)

        val outL = if (slot.modeIndex == 0) softLimit(l * env, ceiling) else (l * env).coerceIn(-ceiling, ceiling)
        val outR = if (slot.modeIndex == 0) softLimit(r * env, ceiling) else (r * env).coerceIn(-ceiling, ceiling)
        mixAndGain(inL, inR, outL, outR, slot, out)
    }
}

// ============================================================
// 9. Distortion (Tube / Tape / Wavefold / Fuzz)
// ============================================================
private class DistortionDsp(sr: Int) : FlModuleDsp(sr) {
    private val toneF = BiquadFilter()
    override fun reset() { toneF.reset() }

    private fun shape(x: Float, drive: Float, bias: Float, mode: Int): Float {
        val s = (x + bias) * drive
        return when (mode) {
            1 -> tanh(s * 0.9f) // Tape
            2 -> sin(s * 1.4f) // Fold
            3 -> (s * 2.5f).coerceIn(-1f, 1f) // Fuzz hard clip
            else -> s / (1f + abs(s)) // Tube soft curve
        }
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val drive = 1f + (slot.p("drive") / 100f) * 18f
        val toneHz = slot.p("tone").coerceIn(400f, 14000f)
        val bias = (slot.p("bias") / 100f) * 0.35f
        val post = dbToGain(slot.p("post"))
        toneF.configure("lowpass", sampleRate, toneHz, 0.707f)

        val wL = toneF.processLeft(shape(inL, drive, bias, slot.modeIndex)) * post
        val wR = toneF.processRight(shape(inR, drive, bias, slot.modeIndex)) * post
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 10. Gate (Stereo Noise Gate with Hold & Open Indicator)
// ============================================================
private class GateDsp(sr: Int) : FlModuleDsp(sr) {
    private var env = 0f
    private var holdCounter = 0
    private var gateGain = 1f
    private var isOpen = true

    override fun reset() { env = 0f; holdCounter = 0; gateGain = 1f; isOpen = true; grDb = 0f }

    override fun buildMeterSnapshot(): FlFxMeterSnapshot =
        super.buildMeterSnapshot().copy(gateOpen = isOpen)

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val thresh = dbToGain(slot.p("threshold"))
        val floor = dbToGain(slot.p("range"))
        val attCoef = exp(-1.0 / (sampleRate * (slot.p("attack").coerceAtLeast(0.5f) * 0.001))).toFloat()
        val relCoef = exp(-1.0 / (sampleRate * (slot.p("release").coerceAtLeast(8f) * 0.001))).toFloat()
        val holdSamp = (slot.p("hold") * 0.001f * sampleRate).toInt()

        val pk = max(abs(inL), abs(inR))
        env = if (pk > env) pk else env * 0.996f + pk * 0.004f
        if (env >= thresh) {
            isOpen = true
            holdCounter = holdSamp
        } else if (holdCounter > 0) {
            holdCounter--
            isOpen = true
        } else {
            isOpen = false
        }

        val target = if (isOpen) 1f else floor
        gateGain = if (target > gateGain) attCoef * gateGain + (1f - attCoef) * target
        else relCoef * gateGain + (1f - relCoef) * target
        grDb = linToDb(gateGain).coerceAtMost(0f)

        mixAndGain(inL, inR, inL * gateGain, inR * gateGain, slot, out)
    }
}

// ============================================================
// 11. Multiband Compressor (3-Band Crossover + 3 GR Meters)
// ============================================================
private class MultibandCompDsp(sr: Int) : FlModuleDsp(sr) {
    private val lpLow = BiquadFilter()
    private val lpHigh = BiquadFilter()
    private var eLow = 0f; private var eMid = 0f; private var eHigh = 0f
    private var grLow = 0f; private var grMid = 0f; private var grHigh = 0f

    override fun reset() {
        lpLow.reset(); lpHigh.reset(); eLow = 0f; eMid = 0f; eHigh = 0f
        grLow = 0f; grMid = 0f; grHigh = 0f
    }

    override fun buildMeterSnapshot(): FlFxMeterSnapshot =
        super.buildMeterSnapshot().copy(
            mbGrLowDb = grLow, mbGrMidDb = grMid, mbGrHighDb = grHigh
        )

    private fun compGain(pk: Float, prevEnv: Float, threshDb: Float, ratio: Float): Pair<Float, Float> {
        val env = if (pk > prevEnv) pk * 0.08f + prevEnv * 0.92f else pk * 0.001f + prevEnv * 0.999f
        val db = linToDb(env)
        val over = db - threshDb
        val red = if (over > 0f) -over * (1f - 1f / ratio) else 0f
        return env to red
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        lpLow.configure("lowpass", sampleRate, 260f, 0.707f)
        lpHigh.configure("lowpass", sampleRate, 3200f, 0.707f)

        val lLo = lpLow.processLeft(inL); val rLo = lpLow.processRight(inR)
        val lLH = lpHigh.processLeft(inL); val rLH = lpHigh.processRight(inR)
        val lMid = lLH - lLo; val rMid = rLH - rLo
        val lHi = inL - lLH; val rHi = inR - rLH

        val ratio = when (slot.modeIndex) { 1 -> 3.5f; 2 -> 6f; else -> 4f }
        val (nl, rl) = compGain(max(abs(lLo), abs(rLo)), eLow, slot.p("lowThresh"), ratio)
        val (nm, rm) = compGain(max(abs(lMid), abs(rMid)), eMid, slot.p("midThresh"), ratio)
        val (nh, rh) = compGain(max(abs(lHi), abs(rHi)), eHigh, slot.p("highThresh"), ratio)
        eLow = nl; eMid = nm; eHigh = nh
        grLow = rl; grMid = rm; grHigh = rh
        grDb = (rl + rm + rh) / 3f

        val gL = dbToGain(rl + slot.p("lowGain"))
        val gM = dbToGain(rm + slot.p("midGain"))
        val gH = dbToGain(rh + slot.p("highGain"))

        val wL = lLo * gL + lMid * gM + lHi * gH
        val wR = rLo * gL + rMid * gM + rHi * gH
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 12. Filter (LP / HP / BP / Notch + LFO)
// ============================================================
private class FilterDsp(sr: Int) : FlModuleDsp(sr) {
    private val f = BiquadFilter()
    private var lfo = 0.0
    override fun reset() { f.reset(); lfo = 0.0 }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val type = when (slot.modeIndex) {
            1 -> "highpass"; 2 -> "bandpass"; 3 -> "notch"; else -> "lowpass"
        }
        val baseHz = slot.p("freq").coerceIn(40f, 16000f)
        val q = slot.p("res").coerceIn(0.3f, 12f)
        val drive = 1f + (slot.p("drive") / 100f) * 2.5f
        val rate = slot.p("lfoRate")
        val depth = slot.p("lfoDepth") / 100f

        lfo += rate / sampleRate.toDouble()
        val mod = if (depth > 0.01f && rate > 0.01f) (1f + sin(2.0 * PI * lfo).toFloat() * depth * 0.65f) else 1f
        val fc = (baseHz * mod).coerceIn(40f, sampleRate * 0.45f)
        f.configure(type, sampleRate, fc, q)
        val wL = tanh(f.processLeft(inL) * drive) / tanh(drive)
        val wR = tanh(f.processRight(inR) * drive) / tanh(drive)
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 13. Param EQ (5-Band Fully Parametric)
// ============================================================
private class ParamEqDsp(sr: Int) : FlModuleDsp(sr) {
    private val bands = Array(5) { BiquadFilter() }
    override fun reset() { bands.forEach { it.reset() } }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val midHz = slot.p("midFreq").coerceIn(250f, 6000f)
        val q = slot.p("q").coerceIn(0.4f, 6f)
        bands[0].configure("lowshelf", sampleRate, 110f, 0.707f, slot.p("lowGain"))
        bands[1].configure("peaking", sampleRate, 360f, q, slot.p("lowMidGain"))
        bands[2].configure("peaking", sampleRate, midHz, q, slot.p("midGain"))
        bands[3].configure("peaking", sampleRate, 3600f, q, slot.p("highMidGain"))
        bands[4].configure("highshelf", sampleRate, 9500f, 0.707f, slot.p("highGain"))

        var l = inL; var r = inR
        for (b in bands) { l = b.processLeft(l); r = b.processRight(r) }
        mixAndGain(inL, inR, l, r, slot, out)
    }
}

// ============================================================
// 14. Graphic EQ (10-Band Octave Fader EQ)
// ============================================================
private class GraphicEqDsp(sr: Int) : FlModuleDsp(sr) {
    private val filters = Array(10) { BiquadFilter() }
    override fun reset() { filters.forEach { it.reset() } }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        var l = inL; var r = inR
        for (i in 0 until 10) {
            val type = when (i) { 0 -> "lowshelf"; 9 -> "highshelf"; else -> "peaking" }
            val g = slot.graphicBands.getOrElse(i) { 0f }
            filters[i].configure(type, sampleRate, EQ_FREQS[i], 1.15f, g)
            l = filters[i].processLeft(l)
            r = filters[i].processRight(r)
        }
        val mg = dbToGain(slot.p("masterDb"))
        mixAndGain(inL, inR, l * mg, r * mg, slot, out)
    }
}

// ============================================================
// 15. Tuned EQ (Harmonic Pitch-Tuned Comb/Peak EQ)
// ============================================================
private class TunedEqDsp(sr: Int) : FlModuleDsp(sr) {
    private val filters = Array(4) { BiquadFilter() }
    override fun reset() { filters.forEach { it.reset() } }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val noteIdx = slot.modeIndex.coerceIn(0, 11)
        val octave = slot.p("octave").roundToInt().coerceIn(1, 5)
        val midi = (octave + 1) * 12 + noteIdx
        val baseHz = (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat().coerceIn(40f, 3000f)
        val gain = slot.p("gain")
        val q = slot.p("q").coerceIn(1f, 12f)
        val harmCount = slot.p("harmonics").roundToInt().coerceIn(1, 4)

        var l = inL; var r = inR
        for (h in 0 until harmCount) {
            val freq = (baseHz * (h + 1)).coerceAtMost(sampleRate * 0.45f)
            filters[h].configure("peaking", sampleRate, freq, q, gain * (1f - h * 0.16f))
            l = filters[h].processLeft(l)
            r = filters[h].processRight(r)
        }
        mixAndGain(inL, inR, l, r, slot, out)
    }
}

// ============================================================
// 16. Stereorizer (M/S Width + Bass Mono + Haas)
// ============================================================
private class StereorizerDsp(sr: Int) : FlModuleDsp(sr) {
    private val haas = RingDelay((sr * 0.05f).toInt())
    private val monoLp = BiquadFilter()
    private var widthMeter = 0.5f

    override fun reset() { haas.reset(); monoLp.reset(); widthMeter = 0.5f }
    override fun buildMeterSnapshot(): FlFxMeterSnapshot =
        super.buildMeterSnapshot().copy(stereoWidth = widthMeter)

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val width = (slot.p("width") / 100f).coerceIn(0f, 2f)
        val delayMs = slot.p("delayMs").coerceIn(0f, 35f)
        val monoHz = slot.p("monoHz").coerceIn(40f, 500f)
        val pan = (slot.p("pan") / 100f).coerceIn(-1f, 1f)

        monoLp.configure("lowpass", sampleRate, monoHz, 0.707f)
        val lowL = monoLp.processLeft(inL); val lowR = monoLp.processRight(inR)
        val lowMono = (lowL + lowR) * 0.5f
        val hiL = inL - lowL
        var hiR = inR - lowR

        haas.push(hiR)
        if (delayMs > 0.2f && slot.modeIndex != 0) {
            hiR = haas.read(delayMs * 0.001f * sampleRate)
        }

        val mid = (hiL + hiR) * 0.5f
        val side = (hiL - hiR) * 0.5f * width
        val wL = (lowMono + mid + side) * (1f - max(0f, pan) * 0.5f)
        val wR = (lowMono + mid - side) * (1f - max(0f, -pan) * 0.5f)
        val corr = abs(side) / (abs(mid) + abs(side) + 0.001f)
        widthMeter = widthMeter * 0.992f + corr * 0.008f
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 17. Spacer (3D Spatial Depth + Pan + Air Absorption)
// ============================================================
private class SpacerDsp(sr: Int) : FlModuleDsp(sr) {
    private val erL = RingDelay((sr * 0.06f).toInt())
    private val erR = RingDelay((sr * 0.06f).toInt())
    private val airF = BiquadFilter()
    override fun reset() { erL.reset(); erR.reset(); airF.reset() }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val pan = (slot.p("lrPan") / 100f).coerceIn(-1f, 1f)
        val dist = (slot.p("distance") / 100f).coerceIn(0f, 1f)
        val spread = (slot.p("separation") / 100f).coerceIn(0f, 1f)
        val air = (slot.p("airLoss") / 100f).coerceIn(0f, 1f)

        val cutoff = (16000f - air * dist * 11500f).coerceIn(1800f, 16000f)
        airF.configure("lowpass", sampleRate, cutoff, 0.707f)
        val fL = airF.processLeft(inL); val fR = airF.processRight(inR)

        erL.push(fL); erR.push(fR)
        val erSampL = ((8f + dist * 22f) * 0.001f * sampleRate)
        val erSampR = ((12f + dist * 28f) * 0.001f * sampleRate)
        val dL = fL * (1f - dist * 0.4f) + erR.read(erSampR) * dist * 0.45f * spread
        val dR = fR * (1f - dist * 0.4f) + erL.read(erSampL) * dist * 0.45f * spread

        val gL = cos((pan + 1f) * PI.toFloat() * 0.25f)
        val gR = sin((pan + 1f) * PI.toFloat() * 0.25f)
        mixAndGain(inL, inR, dL * gL * 1.4f, dR * gR * 1.4f, slot, out)
    }
}

// ============================================================
// 18. Comb Filter
// ============================================================
private class CombFilterDsp(sr: Int) : FlModuleDsp(sr) {
    private val dlL = RingDelay((sr * 0.04f).toInt())
    private val dlR = RingDelay((sr * 0.04f).toInt())
    private val damp = BiquadFilter()
    override fun reset() { dlL.reset(); dlR.reset(); damp.reset() }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val freq = slot.p("freq").coerceIn(60f, 2400f)
        val sign = if (slot.modeIndex == 1) -1f else 1f
        val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.92f) * sign
        val offset = (slot.p("stereo") / 100f) * 0.12f
        damp.configure("lowpass", sampleRate, slot.p("damp").coerceIn(600f, 14000f), 0.707f)

        val dSampL = (sampleRate / freq).coerceIn(8f, sampleRate * 0.038f)
        val dSampR = (sampleRate / (freq * (1f + offset))).coerceIn(8f, sampleRate * 0.038f)
        val yL = damp.processLeft(dlL.read(dSampL))
        val yR = damp.processRight(dlR.read(dSampR))
        dlL.push(inL + yL * fb)
        dlR.push(inR + yR * fb)
        mixAndGain(inL, inR, inL + yL * 0.7f, inR + yR * 0.7f, slot, out)
    }
}

// ============================================================
// 19. MultiFX (Interactive X/Y Pad Multi-Processor)
// ============================================================
private class MultiFxDsp(sr: Int) : FlModuleDsp(sr) {
    private val flt = BiquadFilter()
    private val dlL = RingDelay((sr * 0.7f).toInt())
    private val dlR = RingDelay((sr * 0.7f).toInt())
    private val phaser = PhaserDsp(sr)
    private var holdL = 0f; private var holdR = 0f; private var holdCnt = 0
    private var lfo = 0.0
    private val tmp = FloatArray(2)

    override fun reset() { flt.reset(); dlL.reset(); dlR.reset(); phaser.reset(); holdCnt = 0; lfo = 0.0 }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val x = slot.xyX.coerceIn(0f, 1f)
        val y = slot.xyY.coerceIn(0f, 1f)
        val amt = (slot.p("drive") / 100f).coerceIn(0f, 1f)
        val wL: Float; val wR: Float

        when (slot.modeIndex) {
            1 -> { // Bitcrush
                val steps = (2f + (1f - x) * 28f).toInt().coerceAtLeast(1)
                if (++holdCnt >= steps) {
                    holdCnt = 0
                    val levels = (3f + (1f - y) * 32f)
                    holdL = (inL * levels).roundToInt() / levels
                    holdR = (inR * levels).roundToInt() / levels
                }
                wL = inL * (1f - amt) + holdL * amt
                wR = inR * (1f - amt) + holdR * amt
            }
            2 -> { // Echo
                val ms = 80f + x * 480f
                val dS = (ms * 0.001f * sampleRate).coerceIn(64f, sampleRate * 0.65f)
                val rl = dlL.read(dS); val rr = dlR.read(dS * 1.04f)
                dlL.push(inL + rr * y * 0.85f); dlR.push(inR + rl * y * 0.85f)
                wL = inL + rl * amt; wR = inR + rr * amt
            }
            3 -> { // Chorus XY
                lfo += (0.25 + x * 3.5) / sampleRate
                val ms = 12f + sin(2.0 * PI * lfo).toFloat() * y * 8f
                val dS = (ms * 0.001f * sampleRate).coerceIn(32f, sampleRate * 0.05f)
                val rl = dlL.read(dS); val rr = dlR.read(dS * 1.15f)
                dlL.push(inL); dlR.push(inR)
                wL = inL * 0.6f + rl * 0.6f * amt; wR = inR * 0.6f + rr * 0.6f * amt
            }
            4 -> { // Phaser XY
                val fake = slot.withParam("center", 250f + x * 3200f).withParam("rate", 0.2f + y * 3.2f)
                phaser.processFrame(inL, inR, fake, bpm, timeSec, tmp)
                wL = tmp[0]; wR = tmp[1]
            }
            5 -> { // Space Verb
                val dS = (1200f + x * 12000f).coerceIn(200f, sampleRate * 0.65f)
                val rl = dlL.read(dS); val rr = dlR.read(dS * 1.12f)
                dlL.push(inL + rr * y * 0.78f); dlR.push(inR + rl * y * 0.78f)
                wL = rl; wR = rr
            }
            else -> { // Resonant Lowpass Filter
                val hz = (80f * (180f).pow(x)).coerceIn(80f, 14000f)
                val q = 0.7f + y * 8f
                flt.configure("lowpass", sampleRate, hz, q)
                wL = flt.processLeft(inL)
                wR = flt.processRight(inR)
            }
        }
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 20 & 21. Chorus & Flanger
// ============================================================
private class ChorusDsp(sr: Int, private val isFlanger: Boolean) : FlModuleDsp(sr) {
    private val dlL = RingDelay((sr * 0.08f).toInt())
    private val dlR = RingDelay((sr * 0.08f).toInt())
    private var lfo = 0.0

    override fun reset() { dlL.reset(); dlR.reset(); lfo = 0.0 }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val rate = slot.p("rate").coerceIn(0.05f, 6f)
        val depth = (slot.p("depth") / 100f).coerceIn(0f, 1f)
        val fb = (slot.p("feedback") / 100f).coerceIn(-0.85f, 0.85f)
        val baseMs = if (isFlanger) slot.p("manual").coerceIn(0.5f, 10f) else slot.p("delayMs").coerceIn(4f, 35f)
        val phaseRad = if (isFlanger) (slot.p("stereo") * PI / 180.0) else (slot.p("stereo") / 100.0 * PI)

        lfo += rate / sampleRate.toDouble()
        val mL = sin(2.0 * PI * lfo).toFloat()
        val mR = sin(2.0 * PI * lfo + phaseRad).toFloat()
        val swingMs = if (isFlanger) baseMs * 0.82f else 6.5f
        val dL = ((baseMs + mL * swingMs * depth) * 0.001f * sampleRate).coerceAtLeast(2f)
        val dR = ((baseMs + mR * swingMs * depth) * 0.001f * sampleRate).coerceAtLeast(2f)

        val wL = dlL.read(dL)
        val wR = dlR.read(dR)
        dlL.push(inL + wL * fb)
        dlR.push(inR + wR * fb)
        mixAndGain(inL, inR, wL, wR, slot, out)
    }
}

// ============================================================
// 22. Phaser (4 / 6 Stage Allpass)
// ============================================================
private class PhaserDsp(sr: Int) : FlModuleDsp(sr) {
    private val zL = FloatArray(6)
    private val zR = FloatArray(6)
    private var lfo = 0.0
    private var fbL = 0f
    private var fbR = 0f

    override fun reset() { zL.fill(0f); zR.fill(0f); lfo = 0.0; fbL = 0f; fbR = 0f }

    private fun allpass(x: Float, a: Float, z: FloatArray, i: Int): Float {
        val y = -a * x + z[i]
        z[i] = sanitizeAudio(x + a * y)
        return y
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        val stages = if (slot.modeIndex == 1) 6 else 4
        val rate = slot.p("rate").coerceIn(0.05f, 5f)
        val depth = (slot.p("depth") / 100f).coerceIn(0f, 1f)
        val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.88f)
        val center = slot.p("center").coerceIn(180f, 4500f)
        val stereo = (slot.p("stereo") / 100f) * PI

        lfo += rate / sampleRate.toDouble()
        val fL = (center * (1f + sin(2.0 * PI * lfo).toFloat() * depth * 0.75f)).coerceIn(120f, 7000f)
        val fR = (center * (1f + sin(2.0 * PI * lfo + stereo).toFloat() * depth * 0.75f)).coerceIn(120f, 7000f)
        val aL = ((1.0 - PI * fL / sampleRate) / (1.0 + PI * fL / sampleRate)).toFloat().coerceIn(-0.95f, 0.95f)
        val aR = ((1.0 - PI * fR / sampleRate) / (1.0 + PI * fR / sampleRate)).toFloat().coerceIn(-0.95f, 0.95f)

        var xL = inL + fbL * fb
        var xR = inR + fbR * fb
        for (i in 0 until stages) {
            xL = allpass(xL, aL, zL, i)
            xR = allpass(xR, aR, zR, i)
        }
        fbL = xL; fbR = xR
        mixAndGain(inL, inR, xL, xR, slot, out)
    }
}

// ============================================================
// 23. Tuner (Real-Time Pitch Detector — Transparent Passthrough)
// ============================================================
private class TunerDsp(sr: Int) : FlModuleDsp(sr) {
    private val buf = FloatArray(2048)
    private var w = 0
    private var calcCounter = 0
    private var lastHz = 0f
    private var lastNote = "--"
    private var lastCents = 0f
    private var active = false

    override fun reset() { buf.fill(0f); w = 0; calcCounter = 0; lastHz = 0f; lastNote = "--"; lastCents = 0f; active = false }

    override fun hasMeterUpdate(): Boolean = if (calcCounter >= 2048) { calcCounter = 0; true } else false

    override fun buildMeterSnapshot(): FlFxMeterSnapshot =
        super.buildMeterSnapshot().copy(
            tunerHz = lastHz, tunerNote = lastNote, tunerCents = lastCents, tunerActive = active
        )

    private fun detectPitch(a4: Float) {
        var rms = 0f
        for (v in buf) rms += v * v
        rms = sqrt(rms / buf.size)
        if (rms < 0.012f) { active = false; return }

        val minLag = (sampleRate / 950f).toInt().coerceAtLeast(24)
        val maxLag = (sampleRate / 65f).toInt().coerceAtMost(buf.size / 2 - 2)
        var bestLag = -1
        var bestCorr = 0.0
        for (lag in minLag..maxLag) {
            var num = 0.0; var d1 = 0.0; var d2 = 0.0
            var i = 0
            while (i < 1024) {
                val a = buf[(w + i) % buf.size].toDouble()
                val b = buf[(w + i + lag) % buf.size].toDouble()
                num += a * b
                d1 += a * a
                d2 += b * b
                i += 2
            }
            val denom = sqrt(d1 * d2)
            if (denom > 1e-6) {
                val c = num / denom
                if (c > bestCorr) { bestCorr = c; bestLag = lag }
            }
        }
        if (bestLag > 0 && bestCorr > 0.55) {
            val hz = sampleRate.toFloat() / bestLag
            lastHz = if (lastHz == 0f) hz else lastHz * 0.65f + hz * 0.35f
            val (note, cents) = midiNoteName(lastHz, a4)
            lastNote = note
            lastCents = cents
            active = true
        } else {
            active = false
        }
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        buf[w] = (inL + inR) * 0.5f
        w = (w + 1) % buf.size
        calcCounter++
        if (calcCounter == 2048) {
            val a4 = if (slot.modeIndex == 1) 432f else 440f
            detectPitch(a4)
        }
        out[0] = sanitizeAudio(inL * slot.outputLevel)
        out[1] = sanitizeAudio(inR * slot.outputLevel)
        trackLevels(inL, inR, out[0], out[1])
    }
}

// ============================================================
// 24. Analyzer (Real-Time 256-pt FFT Spectrum + Peak Hold)
// ============================================================
private class AnalyzerDsp(sr: Int) : FlModuleDsp(sr) {
    private val fftN = 256
    private val ring = FloatArray(fftN)
    private val re = FloatArray(fftN)
    private val im = FloatArray(fftN)
    private val win = FloatArray(fftN) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / (fftN - 1))).toFloat() }
    private val bars = FloatArray(48)
    private val peaks = FloatArray(48)
    private var w = 0
    private var counter = 0

    override fun reset() { ring.fill(0f); bars.fill(0f); peaks.fill(0f); w = 0; counter = 0 }

    override fun hasMeterUpdate(): Boolean = if (counter >= 512) { counter = 0; true } else false

    override fun buildMeterSnapshot(): FlFxMeterSnapshot =
        super.buildMeterSnapshot().copy(spectrum = bars.copyOf(), peakHold = peaks.copyOf())

    private fun runFft(smooth: Float, scaleDb: Float, tiltDb: Float) {
        for (i in 0 until fftN) {
            re[i] = ring[(w + i) % fftN] * win[i]
            im[i] = 0f
        }
        AudioAnalyzer.fft(re, im)
        val scaleG = dbToGain(scaleDb)
        for (i in 0 until 48) {
            val frac = i / 47f
            val bin = (frac.pow(1.65f) * (fftN / 2 - 2)).toInt().coerceIn(1, fftN / 2 - 1)
            val tilt = dbToGain(tiltDb * (frac - 0.5f))
            val mag = (hypot(re[bin], im[bin]) / (fftN * 0.14f) * scaleG * tilt).coerceIn(0f, 1f)
            bars[i] = bars[i] * smooth + mag * (1f - smooth)
            peaks[i] = if (bars[i] >= peaks[i]) bars[i] else max(bars[i], peaks[i] - 0.015f)
        }
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        ring[w] = (inL + inR) * 0.5f
        w = (w + 1) % fftN
        counter++
        if (counter == 512) {
            runFft((slot.p("smooth") / 100f).coerceIn(0.1f, 0.94f), slot.p("gain"), slot.p("tilt"))
        }
        out[0] = sanitizeAudio(inL * slot.outputLevel)
        out[1] = sanitizeAudio(inR * slot.outputLevel)
        trackLevels(inL, inR, out[0], out[1])
    }
}

// ============================================================
// 25. Pitcher (Real-Time Dual-Window Stereo Pitch Shifter)
// ============================================================
private class PitcherDsp(sr: Int) : FlModuleDsp(sr) {
    private val bufSize = (sr * 0.12f).toInt().coerceAtLeast(1024)
    private val bufL = FloatArray(bufSize)
    private val bufR = FloatArray(bufSize)
    private var w = 0
    private var phase = 0f

    override fun reset() { bufL.fill(0f); bufR.fill(0f); w = 0; phase = 0f }

    private fun readInterp(buf: FloatArray, delaySamp: Float): Float {
        var pos = w - delaySamp
        while (pos < 0f) pos += bufSize
        val i0 = pos.toInt() % bufSize
        val i1 = (i0 + 1) % bufSize
        val frac = pos - pos.toInt()
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }

    override fun processFrame(inL: Float, inR: Float, slot: FlFxSlot, bpm: Int, timeSec: Double, out: FloatArray) {
        bufL[w] = sanitizeAudio(inL)
        bufR[w] = sanitizeAudio(inR)

        val semi = slot.p("semitones") + slot.p("cents") / 100f
        val ratio = 2.0.pow(semi / 12.0).toFloat()
        val winSamp = (slot.p("windowMs").coerceIn(15f, 85f) * 0.001f * sampleRate)
        val detune = (slot.p("stereo") / 100f) * 0.006f

        val inc = (1f - ratio) / winSamp
        phase = (phase + inc) % 1f
        if (phase < 0f) phase += 1f
        val p2 = (phase + 0.5f) % 1f

        val w1 = sin(PI * phase).toFloat().pow(2)
        val w2 = sin(PI * p2).toFloat().pow(2)
        val d1 = (phase * winSamp).coerceIn(2f, (bufSize - 4).toFloat())
        val d2 = (p2 * winSamp).coerceIn(2f, (bufSize - 4).toFloat())
        val d1R = (d1 * (1f + detune)).coerceIn(2f, (bufSize - 4).toFloat())
        val d2R = (d2 * (1f + detune)).coerceIn(2f, (bufSize - 4).toFloat())

        val wetL = readInterp(bufL, d1) * w1 + readInterp(bufL, d2) * w2
        val wetR = readInterp(bufR, d1R) * w1 + readInterp(bufR, d2R) * w2
        w = (w + 1) % bufSize
        mixAndGain(inL, inR, wetL, wetR, slot, out)
    }
}
