package com.example.audio

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BandBgs
import com.example.ui.theme.BandColors
import com.example.ui.theme.EditTrackColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioGreen
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioViolet
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

const val STUDIO_SAMPLE_RATE = 44100
const val HOME_PPS = 200
const val EDIT_PPS = 100

enum class StudioPage { HOME, EDIT, FX, MIXER }

data class BandDef(
    val index: Int,
    val name: String,
    val color: Color,
    val bg: Color,
    val filterType: String? = null,
    val freqHz: Float = 0f,
    val q: Float = 0.707f
)

val STUDIO_BANDS = listOf(
    BandDef(0, "MASTER", BandColors[0], BandBgs[0], null, 0f),
    BandDef(1, "BASS", BandColors[1], BandBgs[1], "lowpass", 250f),
    BandDef(2, "TREBLE", BandColors[2], BandBgs[2], "highpass", 2500f),
    BandDef(3, "HIGH", BandColors[3], BandBgs[3], "highpass", 5000f),
    BandDef(4, "MID", BandColors[4], BandBgs[4], "bandpass", 1000f, 0.7f),
    BandDef(5, "NOISE", BandColors[5], BandBgs[5], "highpass", 3500f)
)

val EQ_FREQS = floatArrayOf(31f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
val EQ_LABELS = listOf("31", "63", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

class AudioBuffer(
    val id: String,
    val sampleRate: Int,
    val left: FloatArray,
    val right: FloatArray
) {
    val frameCount: Int get() = minOf(left.size, right.size)
    val duration: Double get() = frameCount.toDouble() / sampleRate.coerceAtLeast(1)
}

data class DecodeResult(
    val buffer: AudioBuffer? = null,
    val error: String? = null,
    val isVideo: Boolean = false
)

data class BandPeaks(
    val min: FloatArray,
    val max: FloatArray,
    val rms: FloatArray,
    val globalMax: Float
)

data class OnsetMarker(val timeSec: Double, val strength: Float)
data class SongSegment(val startSec: Double, val endSec: Double)

data class AnalysisResult(
    val bands: List<BandPeaks>,
    val onsets: List<OnsetMarker>,
    val segments: List<SongSegment>,
    val spectrogram: Bitmap?,
    val noiseStatus: String
)

data class EqSettings(
    val on: Boolean = true,
    val masterDb: Float = 0f,
    val gainsDb: List<Float> = List(10) { 0f }
)

// ============================================================
// FL Studio Mobile Exact 25-Module FX Rack Specification
// ============================================================

enum class FlFxCategory(val title: String, val accent: Color) {
    ECHO("ECHO", StudioTeal),
    LEVEL("LEVEL", StudioOrange),
    FILTERS("FILTERS", StudioBlue),
    MISC("MISC", StudioViolet)
}

data class FxParamDef(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val unit: String = "",
    val isFader: Boolean = false
)

enum class FlFxType(
    val displayName: String,
    val category: FlFxCategory,
    val accent: Color,
    val modes: List<String> = emptyList(),
    val params: List<FxParamDef>
) {
    // ---- ECHO ----
    REVERB(
        displayName = "Reverb",
        category = FlFxCategory.ECHO,
        accent = StudioTeal,
        modes = listOf("HALL", "ROOM", "PLATE"),
        params = listOf(
            FxParamDef("decay", "DECAY", 0.3f, 8.0f, 2.4f, "s", isFader = true),
            FxParamDef("preDelay", "PRE-DLY", 0f, 150f, 24f, "ms"),
            FxParamDef("damp", "DAMP", 800f, 14000f, 5500f, "Hz"),
            FxParamDef("lowCut", "LOW CUT", 20f, 600f, 120f, "Hz"),
            FxParamDef("width", "WIDTH", 0f, 150f, 100f, "%")
        )
    ),
    REVERB_2(
        displayName = "Reverb 2",
        category = FlFxCategory.ECHO,
        accent = StudioMint,
        modes = listOf("CATHEDRAL", "ARENA", "SHIMMER"),
        params = listOf(
            FxParamDef("decay", "DECAY", 0.5f, 10.0f, 4.0f, "s", isFader = true),
            FxParamDef("size", "SIZE", 20f, 100f, 72f, "%"),
            FxParamDef("preDelay", "PRE-DLY", 0f, 200f, 42f, "ms"),
            FxParamDef("mod", "MOD", 0f, 100f, 30f, "%"),
            FxParamDef("shimmer", "SHIMMER", 0f, 100f, 22f, "%"),
            FxParamDef("damp", "DAMP", 1000f, 14000f, 6500f, "Hz")
        )
    ),
    TAPE_DELAY(
        displayName = "Tape Delay",
        category = FlFxCategory.ECHO,
        accent = StudioOrange,
        modes = listOf("STEREO", "MONO", "PING"),
        params = listOf(
            FxParamDef("timeMs", "TIME", 40f, 1200f, 320f, "ms", isFader = true),
            FxParamDef("feedback", "FEEDBACK", 0f, 92f, 46f, "%", isFader = true),
            FxParamDef("wow", "WOW", 0f, 100f, 24f, "%"),
            FxParamDef("drive", "DRIVE", 0f, 100f, 18f, "%"),
            FxParamDef("tone", "TONE", 600f, 12000f, 4200f, "Hz"),
            FxParamDef("spread", "SPREAD", 0f, 100f, 55f, "%")
        )
    ),
    TRANCE_DELAY(
        displayName = "Trance Delay",
        category = FlFxCategory.ECHO,
        accent = StudioPink,
        modes = listOf("1/16", "1/8", "1/4", "3/8", "1/2"),
        params = listOf(
            FxParamDef("feedback", "FEEDBACK", 0f, 92f, 52f, "%", isFader = true),
            FxParamDef("pingPong", "PING-PONG", 0f, 100f, 80f, "%", isFader = true),
            FxParamDef("filterHz", "FILTER", 400f, 12000f, 3800f, "Hz"),
            FxParamDef("gate", "GATE", 0f, 100f, 25f, "%"),
            FxParamDef("stereo", "STEREO", 0f, 100f, 85f, "%")
        )
    ),

    // ---- LEVEL ----
    AUTODUCK(
        displayName = "Autoduck",
        category = FlFxCategory.LEVEL,
        accent = StudioOrange,
        modes = listOf("1/4", "1/8", "1/2", "1 BAR"),
        params = listOf(
            FxParamDef("depth", "DEPTH", 0f, 100f, 65f, "%", isFader = true),
            FxParamDef("shape", "CURVE", 0.3f, 3.0f, 1.4f, ""),
            FxParamDef("attack", "ATTACK", 2f, 80f, 10f, "ms"),
            FxParamDef("release", "RELEASE", 20f, 100f, 62f, "%"),
            FxParamDef("phase", "SHIFT", 0f, 100f, 0f, "%")
        )
    ),
    LEVELLER(
        displayName = "Leveller",
        category = FlFxCategory.LEVEL,
        accent = StudioGreen,
        modes = listOf("SMOOTH", "VOCAL", "MASTER"),
        params = listOf(
            FxParamDef("targetDb", "TARGET", -30f, -3f, -14f, "dB", isFader = true),
            FxParamDef("speed", "SPEED", 5f, 100f, 45f, "%", isFader = true),
            FxParamDef("maxBoost", "MAX GAIN", 0f, 18f, 9f, "dB"),
            FxParamDef("sens", "SENS", 10f, 100f, 60f, "%"),
            FxParamDef("gain", "OUTPUT", -12f, 12f, 0f, "dB")
        )
    ),
    COMPRESSOR(
        displayName = "Compressor",
        category = FlFxCategory.LEVEL,
        accent = StudioAmber,
        modes = listOf("SOFT", "HARD"),
        params = listOf(
            FxParamDef("threshold", "THRESH", -40f, 0f, -18f, "dB", isFader = true),
            FxParamDef("ratio", "RATIO", 1f, 20f, 4f, ":1", isFader = true),
            FxParamDef("attack", "ATTACK", 0.5f, 100f, 12f, "ms"),
            FxParamDef("release", "RELEASE", 15f, 600f, 140f, "ms"),
            FxParamDef("makeup", "GAIN", -6f, 24f, 3f, "dB")
        )
    ),
    LIMITER(
        displayName = "Limiter",
        category = FlFxCategory.LEVEL,
        accent = StudioRed,
        modes = listOf("TRANSPARENT", "LOUD"),
        params = listOf(
            FxParamDef("input", "GAIN", 0f, 24f, 3f, "dB", isFader = true),
            FxParamDef("ceiling", "CEILING", -12f, -0.1f, -0.8f, "dB", isFader = true),
            FxParamDef("release", "RELEASE", 10f, 400f, 90f, "ms"),
            FxParamDef("lookahead", "KNEE", 0f, 100f, 35f, "%")
        )
    ),
    DISTORTION(
        displayName = "Distortion",
        category = FlFxCategory.LEVEL,
        accent = StudioPink,
        modes = listOf("TUBE", "TAPE", "FOLD", "FUZZ"),
        params = listOf(
            FxParamDef("drive", "DRIVE", 0f, 100f, 45f, "%", isFader = true),
            FxParamDef("tone", "TONE", 400f, 14000f, 5200f, "Hz", isFader = true),
            FxParamDef("bias", "BIAS", -50f, 50f, 0f, "%"),
            FxParamDef("post", "LEVEL", -18f, 12f, -2f, "dB")
        )
    ),
    GATE(
        displayName = "Gate",
        category = FlFxCategory.LEVEL,
        accent = StudioTeal,
        modes = listOf("NOISE", "CHOP"),
        params = listOf(
            FxParamDef("threshold", "THRESH", -60f, -6f, -38f, "dB", isFader = true),
            FxParamDef("range", "FLOOR", -60f, 0f, -42f, "dB", isFader = true),
            FxParamDef("attack", "ATTACK", 0.5f, 80f, 4f, "ms"),
            FxParamDef("hold", "HOLD", 0f, 250f, 35f, "ms"),
            FxParamDef("release", "RELEASE", 10f, 500f, 110f, "ms")
        )
    ),
    MULTIBAND_COMP(
        displayName = "Multiband Compressor",
        category = FlFxCategory.LEVEL,
        accent = StudioOrange,
        modes = listOf("MASTER", "VOCAL", "PUNCH"),
        params = listOf(
            FxParamDef("lowThresh", "LOW THR", -40f, 0f, -18f, "dB", isFader = true),
            FxParamDef("midThresh", "MID THR", -40f, 0f, -16f, "dB", isFader = true),
            FxParamDef("highThresh", "HI THR", -40f, 0f, -20f, "dB", isFader = true),
            FxParamDef("lowGain", "LOW GN", -12f, 12f, 1f, "dB"),
            FxParamDef("midGain", "MID GN", -12f, 12f, 0f, "dB"),
            FxParamDef("highGain", "HI GN", -12f, 12f, 1.5f, "dB")
        )
    ),

    // ---- FILTERS ----
    FILTER(
        displayName = "Filter",
        category = FlFxCategory.FILTERS,
        accent = StudioBlue,
        modes = listOf("LOW PASS", "HIGH PASS", "BAND PASS", "NOTCH"),
        params = listOf(
            FxParamDef("freq", "CUTOFF", 40f, 16000f, 1800f, "Hz", isFader = true),
            FxParamDef("res", "RESO", 0.3f, 12f, 1.4f, "Q", isFader = true),
            FxParamDef("drive", "DRIVE", 0f, 100f, 10f, "%"),
            FxParamDef("lfoRate", "LFO", 0f, 8f, 0f, "Hz"),
            FxParamDef("lfoDepth", "MOD", 0f, 100f, 0f, "%")
        )
    ),
    PARAM_EQ(
        displayName = "Param EQ",
        category = FlFxCategory.FILTERS,
        accent = StudioTeal,
        modes = listOf("CLEAN", "WARM", "AIR"),
        params = listOf(
            FxParamDef("lowGain", "LOW", -15f, 15f, 0f, "dB", isFader = true),
            FxParamDef("lowMidGain", "LO-MID", -15f, 15f, 0f, "dB", isFader = true),
            FxParamDef("midGain", "MID", -15f, 15f, 0f, "dB", isFader = true),
            FxParamDef("highMidGain", "HI-MID", -15f, 15f, 0f, "dB", isFader = true),
            FxParamDef("highGain", "HIGH", -15f, 15f, 0f, "dB", isFader = true),
            FxParamDef("midFreq", "MID HZ", 250f, 6000f, 1200f, "Hz"),
            FxParamDef("q", "BAND Q", 0.4f, 6f, 1.1f, "Q")
        )
    ),
    GRAPHIC_EQ(
        displayName = "Graphic EQ",
        category = FlFxCategory.FILTERS,
        accent = StudioGreen,
        modes = listOf("FLAT", "VOCAL", "BASS", "BRIGHT"),
        params = listOf(
            FxParamDef("masterDb", "MASTER", -12f, 12f, 0f, "dB", isFader = true)
        )
    ),
    TUNED_EQ(
        displayName = "Tuned EQ",
        category = FlFxCategory.FILTERS,
        accent = StudioViolet,
        modes = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"),
        params = listOf(
            FxParamDef("octave", "OCTAVE", 1f, 5f, 3f, ""),
            FxParamDef("gain", "GAIN", -15f, 15f, 4f, "dB", isFader = true),
            FxParamDef("harmonics", "HARM", 1f, 4f, 3f, ""),
            FxParamDef("q", "FOCUS", 1f, 12f, 4.5f, "Q")
        )
    ),
    STEREORIZER(
        displayName = "Stereorizer",
        category = FlFxCategory.FILTERS,
        accent = StudioBlue,
        modes = listOf("MID/SIDE", "HAAS", "DUAL"),
        params = listOf(
            FxParamDef("width", "WIDTH", 0f, 200f, 130f, "%", isFader = true),
            FxParamDef("delayMs", "DELAY", 0f, 35f, 12f, "ms"),
            FxParamDef("monoHz", "BASS MONO", 40f, 500f, 140f, "Hz"),
            FxParamDef("pan", "BALANCE", -100f, 100f, 0f, "%")
        )
    ),
    SPACER(
        displayName = "Spacer",
        category = FlFxCategory.FILTERS,
        accent = StudioMint,
        modes = listOf("CLOSE", "STAGE", "WIDE"),
        params = listOf(
            FxParamDef("lrPan", "PAN", -100f, 100f, 0f, "%", isFader = true),
            FxParamDef("distance", "DEPTH", 0f, 100f, 35f, "%", isFader = true),
            FxParamDef("separation", "SPREAD", 0f, 100f, 55f, "%"),
            FxParamDef("airLoss", "AIR", 0f, 100f, 30f, "%")
        )
    ),
    COMB_FILTER(
        displayName = "Comb Filter",
        category = FlFxCategory.FILTERS,
        accent = StudioAmber,
        modes = listOf("POS (+)", "NEG (-)"),
        params = listOf(
            FxParamDef("freq", "FREQ", 60f, 2400f, 360f, "Hz", isFader = true),
            FxParamDef("feedback", "RESO", 0f, 92f, 62f, "%", isFader = true),
            FxParamDef("damp", "DAMP", 600f, 14000f, 5000f, "Hz"),
            FxParamDef("stereo", "OFFSET", 0f, 100f, 25f, "%")
        )
    ),

    // ---- MISC ----
    MULTI_FX(
        displayName = "MultiFX",
        category = FlFxCategory.MISC,
        accent = StudioPink,
        modes = listOf("LOWPASS", "BITCRUSH", "ECHO", "CHORUS", "PHASER", "REVERB"),
        params = listOf(
            FxParamDef("drive", "AMOUNT", 0f, 100f, 50f, "%", isFader = true),
            FxParamDef("smooth", "SMOOTH", 0f, 100f, 40f, "%")
        )
    ),
    CHORUS(
        displayName = "Chorus",
        category = FlFxCategory.MISC,
        accent = StudioBlue,
        modes = listOf("2 VOICE", "3 VOICE", "LUSH"),
        params = listOf(
            FxParamDef("depth", "DEPTH", 0f, 100f, 52f, "%", isFader = true),
            FxParamDef("rate", "RATE", 0.1f, 6.0f, 0.85f, "Hz"),
            FxParamDef("delayMs", "DELAY", 4f, 35f, 14f, "ms"),
            FxParamDef("feedback", "FEEDBACK", 0f, 70f, 18f, "%"),
            FxParamDef("stereo", "STEREO", 0f, 100f, 80f, "%")
        )
    ),
    FLANGER(
        displayName = "Flanger",
        category = FlFxCategory.MISC,
        accent = StudioViolet,
        modes = listOf("CLASSIC", "JET", "THRU"),
        params = listOf(
            FxParamDef("depth", "DEPTH", 0f, 100f, 65f, "%", isFader = true),
            FxParamDef("rate", "RATE", 0.05f, 5.0f, 0.35f, "Hz"),
            FxParamDef("feedback", "FEEDBACK", -85f, 85f, 50f, "%"),
            FxParamDef("manual", "DELAY", 0.5f, 10f, 2.5f, "ms"),
            FxParamDef("stereo", "PHASE", 0f, 180f, 90f, "°")
        )
    ),
    PHASER(
        displayName = "Phaser",
        category = FlFxCategory.MISC,
        accent = StudioTeal,
        modes = listOf("4 STAGE", "6 STAGE"),
        params = listOf(
            FxParamDef("depth", "DEPTH", 0f, 100f, 68f, "%", isFader = true),
            FxParamDef("rate", "RATE", 0.05f, 5.0f, 0.45f, "Hz"),
            FxParamDef("feedback", "FEEDBACK", 0f, 88f, 45f, "%"),
            FxParamDef("center", "FREQ", 180f, 4500f, 950f, "Hz"),
            FxParamDef("stereo", "STEREO", 0f, 100f, 70f, "%")
        )
    ),
    TUNER(
        displayName = "Tuner",
        category = FlFxCategory.MISC,
        accent = StudioGreen,
        modes = listOf("A4=440", "A4=432"),
        params = listOf(
            FxParamDef("smooth", "SMOOTH", 0f, 100f, 45f, "%")
        )
    ),
    ANALYZER(
        displayName = "Analyzer",
        category = FlFxCategory.MISC,
        accent = StudioBlue,
        modes = listOf("SPECTRUM", "FILL", "PEAK"),
        params = listOf(
            FxParamDef("tilt", "TILT", -6f, 6f, 0f, "dB"),
            FxParamDef("smooth", "SMOOTH", 0f, 95f, 60f, "%"),
            FxParamDef("gain", "SCALE", -12f, 24f, 6f, "dB", isFader = true)
        )
    ),
    PITCHER(
        displayName = "Pitcher",
        category = FlFxCategory.MISC,
        accent = StudioPink,
        modes = listOf("NATURAL", "TIGHT", "WIDE"),
        params = listOf(
            FxParamDef("semitones", "SEMI", -12f, 12f, 0f, "st", isFader = true),
            FxParamDef("cents", "FINE", -50f, 50f, 0f, "c"),
            FxParamDef("windowMs", "SMOOTH", 15f, 85f, 42f, "ms"),
            FxParamDef("stereo", "DETUNE", 0f, 100f, 10f, "%")
        )
    );

    companion object {
        fun byCategory(category: FlFxCategory): List<FlFxType> =
            entries.filter { it.category == category }
    }
}

data class FlFxSlot(
    val id: String,
    val type: FlFxType,
    val enabled: Boolean = true,
    val outputLevel: Float = 1.0f, // 0..1.5 linear fader
    val mix: Float = 0.55f,        // 0..1 rotary wet/dry knob
    val modeIndex: Int = 0,
    val params: Map<String, Float> = type.params.associate { it.key to it.default },
    val graphicBands: List<Float> = List(10) { 0f },
    val xyX: Float = 0.5f,
    val xyY: Float = 0.5f
) {
    fun p(key: String): Float = params[key] ?: type.params.firstOrNull { it.key == key }?.default ?: 0f

    fun withParam(key: String, value: Float): FlFxSlot {
        val def = type.params.firstOrNull { it.key == key }
        val clamped = if (def != null) value.coerceIn(def.min, def.max) else value
        return copy(params = params.toMutableMap().apply { put(key, clamped) })
    }

    fun resetDefaults(): FlFxSlot = copy(
        outputLevel = 1.0f,
        mix = defaultMixFor(type),
        modeIndex = 0,
        params = type.params.associate { it.key to it.default },
        graphicBands = List(10) { 0f },
        xyX = 0.5f,
        xyY = 0.5f
    )

    companion object {
        fun defaultMixFor(type: FlFxType): Float = when (type) {
            FlFxType.REVERB -> 0.30f
            FlFxType.REVERB_2 -> 0.34f
            FlFxType.TAPE_DELAY -> 0.35f
            FlFxType.TRANCE_DELAY -> 0.38f
            FlFxType.DISTORTION -> 0.55f
            FlFxType.COMB_FILTER -> 0.45f
            FlFxType.CHORUS, FlFxType.FLANGER, FlFxType.PHASER -> 0.48f
            FlFxType.MULTI_FX -> 0.65f
            FlFxType.PITCHER -> 1.0f
            FlFxType.TUNER, FlFxType.ANALYZER -> 1.0f
            else -> 1.0f
        }

        fun create(id: String, type: FlFxType): FlFxSlot = FlFxSlot(
            id = id,
            type = type,
            enabled = true,
            outputLevel = 1.0f,
            mix = defaultMixFor(type),
            modeIndex = 0,
            params = type.params.associate { it.key to it.default }
        )
    }
}

data class FlFxMeterSnapshot(
    val inDb: Float = -60f,
    val outDb: Float = -60f,
    val gainReductionDb: Float = 0f,
    val mbGrLowDb: Float = 0f,
    val mbGrMidDb: Float = 0f,
    val mbGrHighDb: Float = 0f,
    val gateOpen: Boolean = true,
    val stereoWidth: Float = 0.5f,
    val spectrum: FloatArray = FloatArray(48),
    val peakHold: FloatArray = FloatArray(48),
    val tunerHz: Float = 0f,
    val tunerNote: String = "--",
    val tunerCents: Float = 0f,
    val tunerActive: Boolean = false
)

data class MasterChannelState(
    val volumeLevel: Float = 10f, // 1..15 vertical fader (10 = 0 dB)
    val inputGainKnob: Float = 1.0f, // 0.2..2.0 rotary knob
    val panKnob: Float = 0f,      // -1..+1 rotary knob
    val muted: Boolean = false
)

data class ClipPeaks(
    val envelope: FloatArray,
    val signed: FloatArray
)

data class EditClip(
    val id: String,
    val name: String,
    val bufferId: String,
    val bufferDuration: Double,
    val peaks: ClipPeaks,
    val startSec: Double,
    val offsetSec: Double,
    val lengthSec: Double,
    val volume: Float = 1f,
    val pan: Float = 0f,
    val colorIndex: Int = 0,
    val eq: EqSettings = EqSettings()
)

data class EditTrack(
    val id: String,
    val colorIndex: Int,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val level: Float = 10f, // 1..15 vertical fader
    val pan: Float = 0f,    // -1..1 rotary knob
    val sendGain: Float = 1.0f, // 0..1.5 rotary FX send knob
    val clips: List<EditClip> = emptyList()
) {
    val color: Color get() = EditTrackColors[colorIndex % EditTrackColors.size]
}

enum class AudioExportFormat(
    val label: String,
    val subtitle: String,
    val ext: String,
    val mimeType: String
) {
    WAV_16("WAV 16-BIT", "Lossless PCM • 44.1 kHz", "wav", "audio/wav"),
    WAV_24("WAV 24-BIT", "Studio Master • 44.1 kHz", "wav", "audio/wav"),
    M4A_AAC("M4A AAC", "High Quality • 256 kbps", "m4a", "audio/mp4")
}

data class ExportUiState(
    val visible: Boolean = false,
    val selectingOptions: Boolean = false,
    val busy: Boolean = false,
    val done: Boolean = false,
    val format: AudioExportFormat = AudioExportFormat.WAV_16,
    val includeFx: Boolean = true,
    val normalize: Boolean = true,
    val progress: Int = 0,
    val stage: String = "PREPARING",
    val title: String = "EXPORT AUDIO",
    val fileName: String = "",
    val savedPath: String? = null,
    val fileSizeLabel: String = "",
    val spectrum: List<Float> = List(48) { 0f },
    val elapsedSec: Double = 0.0,
    val durationSec: Double = 0.0
)

fun dbToGain(db: Float): Float = 10.0.pow((db.coerceIn(-80f, 36f) / 20.0)).toFloat()

fun levelToDb(level: Float): Float =
    if (level >= 10f) (level - 10f) * 2.4f else -(10f - level) * (24f / 9f)

fun levelToGain(level: Float): Float = dbToGain(levelToDb(level))

fun sanitizeAudio(v: Float): Float = if (v.isFinite()) v.coerceIn(-4f, 4f) else 0f

fun formatMmSs(seconds: Double): String {
    if (!seconds.isFinite()) return "00:00"
    val s = seconds.coerceAtLeast(0.0).toInt()
    return "%02d:%02d".format(s / 60, s % 60)
}

fun formatRulerTime(seconds: Double): String {
    if (!seconds.isFinite()) return "0:00"
    val s = seconds.coerceAtLeast(0.0).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

fun formatFxValue(value: Float, unit: String): String {
    if (!value.isFinite()) return "0"
    return when {
        unit == "Hz" && value >= 1000f -> "%.1fk".format(value / 1000f)
        unit == "Hz" -> "${value.toInt()}Hz"
        unit == "dB" -> if (value > 0f) "+%.1f".format(value) else "%.1f".format(value)
        unit == "s" -> "%.2fs".format(value)
        unit == ":1" -> "%.1f:1".format(value)
        unit == "ms" -> if (value < 10f) "%.1fms".format(value) else "${value.toInt()}ms"
        unit == "%" || unit == "°" || unit == "st" || unit == "c" -> "${value.toInt()}$unit"
        abs(value) < 10f -> "%.2f".format(value)
        else -> "%.1f".format(value)
    }
}

fun computeClipPeaks(buffer: AudioBuffer): ClipPeaks {
    val d = buffer.left
    val frameCount = buffer.frameCount
    if (frameCount <= 0) return ClipPeaks(FloatArray(1), FloatArray(1))
    val n = (buffer.duration * EDIT_PPS).toInt().coerceIn(1, 120_000)
    val sz = (frameCount / n).coerceAtLeast(1)
    val p = FloatArray(n)
    var maxVal = 1e-6f
    for (i in 0 until n) {
        val start = i * sz
        val end = (start + sz).coerceAtMost(frameCount)
        var peak = 0f
        for (j in start until end) {
            val s = d[j]
            val v = if (s.isFinite()) abs(s) else 0f
            if (v > peak) peak = v
        }
        p[i] = peak
        if (peak > maxVal) maxVal = peak
    }
    for (i in 0 until n) p[i] = (p[i] / maxVal).coerceIn(0f, 1f)

    val sg = FloatArray(n)
    val alpha = (1.0 - exp(-2.0 * Math.PI * 40.0 / buffer.sampleRate.coerceAtLeast(1))).toFloat()
    var y = 0f
    var maxSg = 1e-6f
    for (i in 0 until n) {
        val start = i * sz
        val end = (start + sz).coerceAtMost(frameCount)
        for (j in start until end) {
            val s = if (d[j].isFinite()) d[j] else 0f
            y += alpha * (s - y)
        }
        sg[i] = y
        val ay = abs(y)
        if (ay > maxSg) maxSg = ay
    }
    for (i in 0 until n) {
        sg[i] = ((sg[i] / maxSg) * (0.35f + 0.65f * p[i])).coerceIn(-1f, 1f)
    }
    return ClipPeaks(p, sg)
}

fun computeAutoTrackGain(tracks: List<EditTrack>): Float {
    val active = tracks.count { it.clips.isNotEmpty() && !it.mute }
    return if (active > 1) 1f / sqrt(active.toFloat()) else 1f
}

fun getTrackGain(track: EditTrack, tracks: List<EditTrack>, mixerOn: Boolean): Float {
    if (track.mute) return 0f
    val anySolo = mixerOn && tracks.any { it.solo }
    if (anySolo && !track.solo) return 0f
    val lv = if (mixerOn) levelToGain(track.level) else 1f
    return lv * computeAutoTrackGain(tracks)
}
