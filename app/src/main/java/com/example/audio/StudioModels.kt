package com.example.audio

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BandBgs
import com.example.ui.theme.BandColors
import com.example.ui.theme.EditTrackColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioViolet
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

const val STUDIO_SAMPLE_RATE = 44100
const val HOME_PPS = 200
const val EDIT_PPS = 100

enum class StudioPage { HOME, EDIT, VOCAL, ECHO, MIXER, EQ, PAN }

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
    val frameCount: Int get() = left.size
    val duration: Double get() = left.size.toDouble() / sampleRate.coerceAtLeast(1)
}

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

enum class EchoModuleId(
    val title: String,
    val shortName: String,
    val tag: String,
    val color: Color
) {
    REVERB("Reverb", "HALL REV", "ROOM / HALL", StudioTeal),
    REVERB2("Reverb 2", "PLATE REV", "TANK / PLATE", StudioViolet),
    TAPE("Tape Delay", "TAPE ECHO", "ANALOG TAPE", StudioOrange),
    TRANCE("Trance Delay", "SYNC ECHO", "BPM SYNC", StudioPink)
}

data class EchoModuleParams(
    val on: Boolean = true,
    val mute: Boolean = false,
    val vol: Float = 100f,
    val mix: Float = 28f,
    val level: Float = 70f,
    val input: Float = 90f,
    val output: Float = 90f,
    // Reverb / Reverb 2
    val width: Float = 100f,
    val decay: Float = 2.6f,
    val preDelay: Float = 28f,
    val damp: Float = 5000f,
    val shimmer: Float = 25f,
    // Tape Delay
    val spread: Float = 55f,
    val timeMs: Float = 340f,
    val feedback: Float = 45f,
    val wow: Float = 22f,
    val drive: Float = 15f,
    // Trance Delay
    val pingPong: Float = 75f,
    val div: String = "1/8",
    val filterHz: Float = 3600f,
    val gate: Float = 20f
) {
    companion object {
        fun defaultsFor(id: EchoModuleId): EchoModuleParams = when (id) {
            EchoModuleId.REVERB -> EchoModuleParams(
                on = true, vol = 100f, mix = 28f, level = 70f, input = 90f, output = 90f,
                width = 100f, decay = 2.6f, preDelay = 28f, damp = 5000f
            )
            EchoModuleId.REVERB2 -> EchoModuleParams(
                on = true, vol = 100f, mix = 30f, level = 70f, input = 90f, output = 90f,
                width = 120f, decay = 3.8f, preDelay = 50f, shimmer = 25f
            )
            EchoModuleId.TAPE -> EchoModuleParams(
                on = true, vol = 100f, mix = 32f, level = 72f, input = 90f, output = 90f,
                spread = 55f, timeMs = 340f, feedback = 45f, wow = 22f, drive = 15f
            )
            EchoModuleId.TRANCE -> EchoModuleParams(
                on = true, vol = 100f, mix = 35f, level = 75f, input = 90f, output = 90f,
                pingPong = 75f, div = "1/8", feedback = 50f, filterHz = 3600f, gate = 20f
            )
        }
    }
}

val FX_DIV_BEATS = linkedMapOf(
    "1/16" to 0.25f,
    "1/8" to 0.5f,
    "1/4" to 1.0f,
    "3/8" to 0.75f,
    "1/2" to 2.0f
)

data class EchoFxState(
    val activeModule: EchoModuleId? = null,
    val modules: Map<EchoModuleId, EchoModuleParams> = EchoModuleId.entries.associateWith {
        EchoModuleParams.defaultsFor(it)
    }
)

data class PanSettings(
    val left: Float = 10f,
    val right: Float = 10f,
    val mode: Int = 0, // 0 = off, 3, 8, 16, 32, 64
    val secPerRound: Float = 8f,
    val on: Boolean = true
)

val PAN_MODE_DEFAULTS = mapOf(
    3 to 8f,
    8 to 8f,
    16 to 5f,
    32 to 2.5f,
    64 to 6f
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
    val colorIndex: Int = 0,
    val eq: EqSettings = EqSettings()
)

data class EditTrack(
    val id: String,
    val colorIndex: Int,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val level: Float = 10f,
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

data class MasterRackState(
    val volumeLevel: Float = 10f, // 1..15 (10 = 0 dB)
    val lowDb: Float = 0f,        // -12..+12 dB
    val midDb: Float = 0f,        // -12..+12 dB
    val highDb: Float = 0f,       // -12..+12 dB
    val fxSend: Float = 100f,     // 0..150 %
    val stereoWidth: Float = 100f,// 0..200 %
    val noiseRemoveOn: Boolean = false,
    val noiseRemoveStrength: Float = 60f, // 0..100 %
    val limiterOn: Boolean = true,
    val compressorOn: Boolean = false,
    val bassBoostOn: Boolean = false,
    val stereoEnhanceOn: Boolean = false,
    val muted: Boolean = false
)

enum class VocalPreset(val label: String, val desc: String) {
    NATURAL("NATURAL", "Clean balanced voice"),
    WARM_RADIO("WARM RADIO", "Rich broadcast warmth"),
    STUDIO_CRISP("STUDIO CRISP", "Bright silky presence"),
    PODCAST_PRO("PODCAST PRO", "Tight punchy & clean"),
    SINGING_AIR("SINGING AIR", "Open lush vocal shine"),
    SOFT_CLEAN("SOFT CLEAN", "Smooth noise-free tone")
}

data class VocalStudioState(
    val on: Boolean = false,
    val preset: VocalPreset = VocalPreset.NATURAL,
    val warmth: Float = 20f,       // 0..100 (low-mid 210 Hz body shelf)
    val clarity: Float = 25f,      // 0..100 (presence 3.2 kHz articulation)
    val air: Float = 20f,          // 0..100 (10 kHz condenser air sparkle)
    val deEss: Float = 25f,        // 0..100 (6.5 kHz dynamic sibilance tamer)
    val smoothComp: Float = 30f,   // 0..100 (gentle opto vocal leveler)
    val noiseClean: Float = 25f    // 0..100 (built-in vocal noise cleanup)
) {
    companion object {
        fun forPreset(preset: VocalPreset): VocalStudioState = when (preset) {
            VocalPreset.NATURAL -> VocalStudioState(on = true, preset = preset, warmth = 18f, clarity = 22f, air = 18f, deEss = 20f, smoothComp = 22f, noiseClean = 15f)
            VocalPreset.WARM_RADIO -> VocalStudioState(on = true, preset = preset, warmth = 72f, clarity = 40f, air = 25f, deEss = 42f, smoothComp = 64f, noiseClean = 45f)
            VocalPreset.STUDIO_CRISP -> VocalStudioState(on = true, preset = preset, warmth = 32f, clarity = 74f, air = 68f, deEss = 55f, smoothComp = 52f, noiseClean = 38f)
            VocalPreset.PODCAST_PRO -> VocalStudioState(on = true, preset = preset, warmth = 55f, clarity = 62f, air = 35f, deEss = 60f, smoothComp = 70f, noiseClean = 70f)
            VocalPreset.SINGING_AIR -> VocalStudioState(on = true, preset = preset, warmth = 45f, clarity = 58f, air = 82f, deEss = 48f, smoothComp = 56f, noiseClean = 32f)
            VocalPreset.SOFT_CLEAN -> VocalStudioState(on = true, preset = preset, warmth = 38f, clarity = 30f, air = 24f, deEss = 65f, smoothComp = 40f, noiseClean = 82f)
        }
    }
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

fun dbToGain(db: Float): Float = 10.0.pow((db / 20.0)).toFloat()

fun levelToDb(level: Float): Float =
    if (level >= 10f) (level - 10f) * 2.4f else -(10f - level) * (24f / 9f)

fun levelToGain(level: Float): Float = dbToGain(levelToDb(level))

fun formatMmSs(seconds: Double): String {
    val s = seconds.coerceAtLeast(0.0).toInt()
    return "%02d:%02d".format(s / 60, s % 60)
}

fun formatRulerTime(seconds: Double): String {
    val s = seconds.coerceAtLeast(0.0).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

fun computeClipPeaks(buffer: AudioBuffer): ClipPeaks {
    val d = buffer.left
    val n = (buffer.duration * EDIT_PPS).toInt().coerceAtLeast(1)
    val sz = (d.size / n).coerceAtLeast(1)
    val p = FloatArray(n)
    var maxVal = 1e-6f
    for (i in 0 until n) {
        val start = i * sz
        val end = (start + sz).coerceAtMost(d.size)
        var peak = 0f
        for (j in start until end) {
            val v = abs(d[j])
            if (v > peak) peak = v
        }
        p[i] = peak
        if (peak > maxVal) maxVal = peak
    }
    for (i in 0 until n) p[i] /= maxVal

    val sg = FloatArray(n)
    val alpha = (1.0 - kotlin.math.exp(-2.0 * Math.PI * 40.0 / buffer.sampleRate)).toFloat()
    var y = 0f
    var maxSg = 1e-6f
    for (i in 0 until n) {
        val start = i * sz
        val end = (start + sz).coerceAtMost(d.size)
        for (j in start until end) {
            y += alpha * (d[j] - y)
        }
        sg[i] = y
        val ay = abs(y)
        if (ay > maxSg) maxSg = ay
    }
    for (i in 0 until n) {
        sg[i] = (sg[i] / maxSg) * (0.35f + 0.65f * p[i])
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

val STUDIO_PAN_COLORS = Pair(Color(0xFF2AA0FF), StudioAmber)
