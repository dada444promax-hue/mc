package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.BiquadFilter
import com.example.audio.EQ_FREQS
import com.example.audio.EQ_LABELS
import com.example.audio.FlFxMeterSnapshot
import com.example.audio.FlFxSlot
import com.example.audio.FlFxType
import com.example.audio.STUDIO_SAMPLE_RATE
import com.example.ui.theme.EqBandColors
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioGreen
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

@Composable
fun FlModuleVisualizer(
    slot: FlFxSlot,
    meter: FlFxMeterSnapshot,
    onUpdateSlot: (FlFxSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0A0D12))
            .border(1.dp, slot.type.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(6.dp)
    ) {
        when (slot.type) {
            FlFxType.ANALYZER -> AnalyzerVisualizer(slot, meter)
            FlFxType.TUNER -> TunerVisualizer(meter)
            FlFxType.MULTI_FX -> MultiFxXyPad(slot, onUpdateSlot)
            FlFxType.GRAPHIC_EQ -> GraphicEqInteractivePanel(slot, onUpdateSlot)
            FlFxType.PARAM_EQ, FlFxType.FILTER, FlFxType.TUNED_EQ -> EqCurveVisualizer(slot)
            FlFxType.COMPRESSOR, FlFxType.LIMITER, FlFxType.LEVELLER -> DynamicsVisualizer(slot, meter)
            FlFxType.MULTIBAND_COMP -> MultibandGrVisualizer(meter)
            FlFxType.GATE -> GateVisualizer(slot, meter)
            FlFxType.AUTODUCK -> AutoduckCurveVisualizer(slot)
            FlFxType.DISTORTION -> DistortionCurveVisualizer(slot)
            FlFxType.STEREORIZER, FlFxType.SPACER -> StereoFieldVisualizer(slot, meter)
            FlFxType.COMB_FILTER -> CombCurveVisualizer(slot)
            FlFxType.REVERB, FlFxType.REVERB_2 -> ReverbTailVisualizer(slot, meter)
            FlFxType.TAPE_DELAY, FlFxType.TRANCE_DELAY -> DelayTapVisualizer(slot, meter)
            FlFxType.CHORUS, FlFxType.FLANGER, FlFxType.PHASER -> ModWaveVisualizer(slot, meter)
            FlFxType.PITCHER -> PitcherVisualizer(slot, meter)
        }
    }
}

@Composable
private fun AnalyzerVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("FFT SPECTRUM ANALYZER", color = StudioBlue, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                "IN ${meter.inDb.toInt()} dB  •  OUT ${meter.outDb.toInt()} dB",
                color = StudioMuted, fontSize = 7.5.sp, fontFamily = JetBrainsMonoFontFamily
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height
            // Horizontal dB grid
            for (g in 1..3) {
                val gy = h * g / 4f
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, gy), Offset(w, gy), 1f)
            }
            val n = meter.spectrum.size.coerceAtLeast(1)
            val gap = 2f
            val bw = ((w - gap * (n - 1)) / n).coerceAtLeast(2f)
            val fillPath = Path()
            if (slot.modeIndex == 1) fillPath.moveTo(0f, h)

            for (i in 0 until n) {
                val v = meter.spectrum[i].coerceIn(0f, 1f)
                val pk = meter.peakHold.getOrElse(i) { v }.coerceIn(0f, 1f)
                val x = i * (bw + gap)
                val bh = v * (h - 4f)
                val y = h - bh
                if (slot.modeIndex == 1) {
                    fillPath.lineTo(x + bw * 0.5f, y)
                } else {
                    val col = if (v > 0.85f) StudioRed else if (v > 0.65f) StudioOrange else StudioBlue
                    drawRoundRect(
                        color = col.copy(alpha = 0.9f),
                        topLeft = Offset(x, y),
                        size = Size(bw, bh.coerceAtLeast(2f)),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
                val py = (h - pk * (h - 4f)).coerceIn(2f, h - 2f)
                drawLine(Color.White.copy(alpha = 0.8f), Offset(x, py), Offset(x + bw, py), 2f)
            }
            if (slot.modeIndex == 1) {
                fillPath.lineTo(w, h); fillPath.close()
                drawPath(
                    fillPath,
                    Brush.verticalGradient(listOf(StudioBlue.copy(alpha = 0.55f), StudioBlue.copy(alpha = 0.08f)))
                )
            }
        }
    }
}

@Composable
private fun TunerVisualizer(meter: FlFxMeterSnapshot) {
    val inTune = meter.tunerActive && abs(meter.tunerCents) < 6f
    val accent = when {
        !meter.tunerActive -> StudioMuted
        inTune -> StudioGreen
        else -> StudioOrange
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = meter.tunerNote,
                color = accent,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFontFamily
            )
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = if (meter.tunerActive) "%.1f Hz".format(meter.tunerHz) else "--- Hz",
                    color = Color.White, fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily
                )
                Text(
                    text = if (meter.tunerActive) "${if (meter.tunerCents >= 0) "+" else ""}${meter.tunerCents.toInt()} cents" else "PLAY AUDIO",
                    color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 12.dp)) {
            val w = size.width; val mid = w * 0.5f; val cy = size.height * 0.5f
            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, cy), Offset(w, cy), 3f)
            for (i in -5..5) {
                val tx = mid + (i / 5f) * (w * 0.48f)
                val th = if (i == 0) 20f else 10f
                drawLine(if (i == 0) StudioGreen else Color.White.copy(alpha = 0.4f), Offset(tx, cy - th * 0.5f), Offset(tx, cy + th * 0.5f), if (i == 0) 3f else 1.5f)
            }
            if (meter.tunerActive) {
                val nx = (mid + (meter.tunerCents / 50f) * (w * 0.48f)).coerceIn(6f, w - 6f)
                drawCircle(accent, radius = 8f, center = Offset(nx, cy))
                drawCircle(Color.White, radius = 3.5f, center = Offset(nx, cy))
            }
        }
    }
}

@Composable
private fun MultiFxXyPad(slot: FlFxSlot, onUpdateSlot: (FlFxSlot) -> Unit) {
    val x = slot.xyX.coerceIn(0f, 1f)
    val y = slot.xyY.coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MULTIFX X/Y PAD  •  ${slot.type.modes.getOrElse(slot.modeIndex) { "FX" }}", color = StudioPink, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            Text("X ${(x * 100).toInt()}%  Y ${(y * 100).toInt()}%", color = StudioMuted, fontSize = 7.5.sp, fontFamily = JetBrainsMonoFontFamily)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF14101B))
                .border(1.dp, StudioPink.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .pointerInput(slot.id) {
                    detectTapGestures { pos ->
                        onUpdateSlot(slot.copy(xyX = (pos.x / size.width).coerceIn(0f, 1f), xyY = (1f - pos.y / size.height).coerceIn(0f, 1f)))
                    }
                }
                .pointerInput(slot.id) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        onUpdateSlot(slot.copy(xyX = (change.position.x / size.width).coerceIn(0f, 1f), xyY = (1f - change.position.y / size.height).coerceIn(0f, 1f)))
                    }
                }
        ) {
            val w = size.width; val h = size.height
            for (g in 1..3) {
                drawLine(Color.White.copy(alpha = 0.08f), Offset(w * g / 4f, 0f), Offset(w * g / 4f, h), 1f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h * g / 4f), Offset(w, h * g / 4f), 1f)
            }
            val px = x * w; val py = (1f - y) * h
            drawLine(StudioPink.copy(alpha = 0.45f), Offset(px, 0f), Offset(px, h), 1.5f)
            drawLine(StudioPink.copy(alpha = 0.45f), Offset(0f, py), Offset(w, py), 1.5f)
            drawCircle(StudioPink.copy(alpha = 0.28f), radius = 22f, center = Offset(px, py))
            drawCircle(StudioPink, radius = 9f, center = Offset(px, py))
            drawCircle(Color.White, radius = 4f, center = Offset(px, py))
        }
    }
}

@Composable
private fun GraphicEqInteractivePanel(slot: FlFxSlot, onUpdateSlot: (FlFxSlot) -> Unit) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 10) {
            val g = slot.graphicBands.getOrElse(i) { 0f }
            val col = EqBandColors.getOrElse(i) { StudioGreen }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (g > 0f) "+${g.toInt()}" else "${g.toInt()}",
                    color = col, fontSize = 6.5.sp, fontFamily = JetBrainsMonoFontFamily
                )
                MetallicVerticalFader(
                    value = g,
                    min = -12f,
                    max = 12f,
                    accentColor = col,
                    bipolarCenter = true,
                    onValueChange = { nv ->
                        val next = slot.graphicBands.toMutableList()
                        while (next.size < 10) next.add(0f)
                        next[i] = nv.coerceIn(-12f, 12f)
                        onUpdateSlot(slot.copy(graphicBands = next))
                    },
                    onDoubleTapReset = {
                        val next = slot.graphicBands.toMutableList()
                        while (next.size < 10) next.add(0f)
                        next[i] = 0f
                        onUpdateSlot(slot.copy(graphicBands = next))
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                Text(EQ_LABELS[i], color = StudioMuted, fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EqCurveVisualizer(slot: FlFxSlot) {
    Column(modifier = Modifier.fillMaxSize()) {
        val label = when (slot.type) {
            FlFxType.FILTER -> "${slot.type.modes.getOrElse(slot.modeIndex) { "LP" }}  •  ${slot.p("freq").toInt()} Hz  •  Q ${"%.1f".format(slot.p("res"))}"
            FlFxType.TUNED_EQ -> "TUNED ${slot.type.modes.getOrElse(slot.modeIndex) { "C" }}${slot.p("octave").roundToInt()}  •  ${slot.p("gain").toInt()} dB"
            else -> "PARAM EQ 5-BAND RESPONSE"
        }
        Text(label, color = slot.type.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(3.dp))
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val midY = h * 0.5f
            for (g in 1..3) drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h * g / 4f), Offset(w, h * g / 4f), 1f)
            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, midY), Offset(w, midY), 1f)

            val filters = mutableListOf<BiquadFilter>()
            when (slot.type) {
                FlFxType.FILTER -> {
                    val t = when (slot.modeIndex) { 1 -> "highpass"; 2 -> "bandpass"; 3 -> "notch"; else -> "lowpass" }
                    filters.add(BiquadFilter().apply { configure(t, STUDIO_SAMPLE_RATE, slot.p("freq"), slot.p("res")) })
                }
                FlFxType.TUNED_EQ -> {
                    val midi = (slot.p("octave").roundToInt().coerceIn(1, 5) + 1) * 12 + slot.modeIndex.coerceIn(0, 11)
                    val base = (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()
                    val hc = slot.p("harmonics").roundToInt().coerceIn(1, 4)
                    for (k in 0 until hc) {
                        val f = (base * (k + 1)).coerceAtMost(STUDIO_SAMPLE_RATE * 0.45f)
                        filters.add(BiquadFilter().apply { configure("peaking", STUDIO_SAMPLE_RATE, f, slot.p("q"), slot.p("gain") * (1f - k * 0.16f)) })
                    }
                }
                else -> {
                    val q = slot.p("q")
                    filters.add(BiquadFilter().apply { configure("lowshelf", STUDIO_SAMPLE_RATE, 110f, 0.707f, slot.p("lowGain")) })
                    filters.add(BiquadFilter().apply { configure("peaking", STUDIO_SAMPLE_RATE, 360f, q, slot.p("lowMidGain")) })
                    filters.add(BiquadFilter().apply { configure("peaking", STUDIO_SAMPLE_RATE, slot.p("midFreq"), q, slot.p("midGain")) })
                    filters.add(BiquadFilter().apply { configure("peaking", STUDIO_SAMPLE_RATE, 3600f, q, slot.p("highMidGain")) })
                    filters.add(BiquadFilter().apply { configure("highshelf", STUDIO_SAMPLE_RATE, 9500f, 0.707f, slot.p("highGain")) })
                }
            }

            val path = Path()
            val fill = Path()
            val steps = 80
            val lnMin = ln(30f); val lnMax = ln(18000f)
            for (i in 0..steps) {
                val frac = i / steps.toFloat()
                val hz = exp(lnMin + frac * (lnMax - lnMin))
                var db = 0f
                for (f in filters) {
                    val mag = f.magnitudeAt(hz, STUDIO_SAMPLE_RATE).coerceAtLeast(1e-4f)
                    db += (20.0 * log10(mag.toDouble())).toFloat()
                }
                val x = frac * w
                val y = (midY - (db / 20f) * (h * 0.46f)).coerceIn(3f, h - 3f)
                if (i == 0) {
                    path.moveTo(x, y); fill.moveTo(x, midY); fill.lineTo(x, y)
                } else {
                    path.lineTo(x, y); fill.lineTo(x, y)
                }
            }
            fill.lineTo(w, midY); fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(slot.type.accent.copy(alpha = 0.35f), Color.Transparent)))
            drawPath(path, slot.type.accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun DynamicsVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Transfer curve
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val w = size.width; val h = size.height
            for (g in 1..3) {
                drawLine(Color.White.copy(alpha = 0.08f), Offset(w * g / 4f, 0f), Offset(w * g / 4f, h), 1f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h * g / 4f), Offset(w, h * g / 4f), 1f)
            }
            drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, h), Offset(w, 0f), 1f)
            val path = Path()
            val thr = if (slot.type == FlFxType.LIMITER) slot.p("ceiling") else if (slot.type == FlFxType.LEVELLER) slot.p("targetDb") else slot.p("threshold")
            val ratio = if (slot.type == FlFxType.LIMITER) 24f else if (slot.type == FlFxType.LEVELLER) 6f else slot.p("ratio").coerceAtLeast(1f)
            for (i in 0..50) {
                val frac = i / 50f
                val inDb = -50f + frac * 50f
                val outDb = if (inDb <= thr) inDb else thr + (inDb - thr) / ratio
                val x = frac * w
                val y = (h - ((outDb + 50f) / 50f) * h).coerceIn(2f, h - 2f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, slot.type.accent, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
        }
        // Live IN / OUT / GR Leveller bars
        Row(modifier = Modifier.width(86.dp).fillMaxHeight(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LevellerBar("IN", ((meter.inDb + 54f) / 54f).coerceIn(0f, 1f), StudioBlue)
            LevellerBar("GR", (abs(meter.gainReductionDb) / 20f).coerceIn(0f, 1f), StudioRed, inverted = true)
            LevellerBar("OUT", ((meter.outDb + 54f) / 54f).coerceIn(0f, 1f), StudioGreen)
        }
    }
}

@Composable
private fun MultibandGrVisualizer(meter: FlFxMeterSnapshot) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text("3-BAND CROSSOVER GAIN REDUCTION", color = StudioOrange, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
            LevellerBar("LOW GR", (abs(meter.mbGrLowDb) / 18f).coerceIn(0f, 1f), StudioOrange, inverted = true)
            LevellerBar("MID GR", (abs(meter.mbGrMidDb) / 18f).coerceIn(0f, 1f), StudioTeal, inverted = true)
            LevellerBar("HIGH GR", (abs(meter.mbGrHighDb) / 18f).coerceIn(0f, 1f), StudioPink, inverted = true)
            LevellerBar("OUT", ((meter.outDb + 54f) / 54f).coerceIn(0f, 1f), StudioGreen)
        }
    }
}

@Composable
private fun GateVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val thr = slot.p("threshold")
    val inNorm = ((meter.inDb + 60f) / 60f).coerceIn(0f, 1f)
    val thrNorm = ((thr + 60f) / 60f).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("NOISE GATE STATUS", color = StudioTeal, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (meter.gateOpen) StudioGreen else StudioRed))
                Text(if (meter.gateOpen) "OPEN" else "CLOSED", color = if (meter.gateOpen) StudioGreen else StudioRed, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
            val w = size.width; val h = size.height
            drawRoundRect(Color(0xFF1A2029), Offset.Zero, Size(w, h), CornerRadius(6f, 6f))
            drawRoundRect(if (meter.gateOpen) StudioGreen else StudioOrange, Offset.Zero, Size(w * inNorm, h), CornerRadius(6f, 6f))
            val tx = w * thrNorm
            drawLine(StudioRed, Offset(tx, 0f), Offset(tx, h), 3.dp.toPx())
        }
        Text("INPUT ${meter.inDb.toInt()} dB  •  THRESHOLD ${thr.toInt()} dB", color = StudioMuted, fontSize = 8.sp, fontFamily = JetBrainsMonoFontFamily, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AutoduckCurveVisualizer(slot: FlFxSlot) {
    val depth = (slot.p("depth") / 100f).coerceIn(0f, 1f)
    val curve = slot.p("shape").coerceIn(0.3f, 3f)
    val att = (slot.p("attack") / 250f).coerceIn(0.01f, 0.3f)
    val rel = (slot.p("release") / 100f).coerceIn(0.15f, 0.99f)
    Column(modifier = Modifier.fillMaxSize()) {
        Text("AUTODUCK PUMP  •  ${slot.type.modes.getOrElse(slot.modeIndex) { "1/4" }}", color = StudioOrange, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height
            val path = Path(); val fill = Path()
            for (i in 0..80) {
                val ph = i / 80f
                val env = when {
                    ph < att -> 1f - (ph / att)
                    ph < rel -> ((ph - att) / (rel - att).coerceAtLeast(0.01f)).pow(curve)
                    else -> 1f
                }
                val gain = (1f - depth) + depth * env.coerceIn(0f, 1f)
                val x = ph * w
                val y = h - gain * (h - 8f) - 4f
                if (i == 0) { path.moveTo(x, y); fill.moveTo(0f, h); fill.lineTo(x, y) }
                else { path.lineTo(x, y); fill.lineTo(x, y) }
            }
            fill.lineTo(w, h); fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(StudioOrange.copy(alpha = 0.38f), Color.Transparent)))
            drawPath(path, StudioOrange, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun DistortionCurveVisualizer(slot: FlFxSlot) {
    val drive = 1f + (slot.p("drive") / 100f) * 18f
    val bias = (slot.p("bias") / 100f) * 0.35f
    Column(modifier = Modifier.fillMaxSize()) {
        Text("WAVESHAPER  •  ${slot.type.modes.getOrElse(slot.modeIndex) { "TUBE" }}", color = StudioPink, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val midY = h * 0.5f
            drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, midY), Offset(w, midY), 1f)
            drawLine(Color.White.copy(alpha = 0.14f), Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), 1f)
            val path = Path()
            for (i in 0..80) {
                val xNorm = -1f + 2f * (i / 80f)
                val s = (xNorm + bias) * drive
                val yNorm = when (slot.modeIndex) {
                    1 -> tanh(s * 0.9f)
                    2 -> sin(s * 1.4f)
                    3 -> (s * 2.5f).coerceIn(-1f, 1f)
                    else -> s / (1f + abs(s))
                }
                val x = (i / 80f) * w
                val y = midY - yNorm * (h * 0.44f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, StudioPink, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun StereoFieldVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val width = if (slot.type == FlFxType.STEREORIZER) slot.p("width") / 200f else slot.p("separation") / 100f
    val pan = if (slot.type == FlFxType.STEREORIZER) slot.p("pan") / 100f else slot.p("lrPan") / 100f
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("STEREO IMAGER  •  ${(width * 100).toInt()}% WIDE", color = slot.type.accent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val cx = w * 0.5f; val cy = h * 0.5f
            val rx = (w * 0.14f + w * 0.34f * width.coerceIn(0f, 1f))
            val panShift = pan * w * 0.25f
            drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, cy), Offset(w, cy), 1f)
            drawLine(Color.White.copy(alpha = 0.12f), Offset(cx, 0f), Offset(cx, h), 1f)
            drawOval(
                color = slot.type.accent.copy(alpha = 0.22f),
                topLeft = Offset(cx + panShift - rx, cy - h * 0.36f),
                size = Size(rx * 2f, h * 0.72f)
            )
            drawOval(
                color = slot.type.accent,
                topLeft = Offset(cx + panShift - rx, cy - h * 0.36f),
                size = Size(rx * 2f, h * 0.72f),
                style = Stroke(2.2.dp.toPx())
            )
            drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(cx + panShift, cy))
        }
    }
}

@Composable
private fun CombCurveVisualizer(slot: FlFxSlot) {
    val freq = slot.p("freq").coerceIn(60f, 2400f)
    val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.92f)
    Column(modifier = Modifier.fillMaxSize()) {
        Text("COMB PEAKS  •  ${freq.toInt()} Hz  (${if (slot.modeIndex == 1) "NEG" else "POS"})", color = StudioOrange, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val mid = h * 0.55f
            val path = Path()
            for (i in 0..100) {
                val frac = i / 100f
                val hz = 60f + frac * 3500f
                val phase = 2.0 * PI * hz / freq
                val c = if (slot.modeIndex == 1) -cos(phase) else cos(phase)
                val y = mid - (c.toFloat() * fb * h * 0.38f)
                if (i == 0) path.moveTo(frac * w, y) else path.lineTo(frac * w, y)
            }
            drawPath(path, StudioOrange, style = Stroke(2.2.dp.toPx()))
        }
    }
}

@Composable
private fun ReverbTailVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val decay = slot.p("decay").coerceIn(0.3f, 10f)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${slot.type.displayName.uppercase()} TAIL  •  ${"%.1f".format(decay)}s", color = slot.type.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            Text("OUT ${meter.outDb.toInt()} dB", color = StudioMuted, fontSize = 7.5.sp, fontFamily = JetBrainsMonoFontFamily)
        }
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height
            val fill = Path().apply { moveTo(0f, h) }
            val line = Path()
            val preFrac = (slot.p("preDelay") / 200f) * 0.14f
            for (i in 0..80) {
                val f = i / 80f
                val e = if (f < preFrac) 0f else exp(-((f - preFrac) / (decay / 10f).coerceAtLeast(0.08f)) * 2.2f)
                val y = h - e * (h - 6f) - 2f
                fill.lineTo(f * w, y)
                if (i == 0) line.moveTo(f * w, y) else line.lineTo(f * w, y)
            }
            fill.lineTo(w, h); fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(slot.type.accent.copy(alpha = 0.42f), Color.Transparent)))
            drawPath(line, slot.type.accent, style = Stroke(2.4.dp.toPx()))
        }
    }
}

@Composable
private fun DelayTapVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val fb = (slot.p("feedback") / 100f).coerceIn(0f, 0.92f)
    val pp = slot.type == FlFxType.TRANCE_DELAY || slot.modeIndex == 2
    Column(modifier = Modifier.fillMaxSize()) {
        Text("DELAY ECHO TAPS  •  FB ${(fb * 100).toInt()}%", color = slot.type.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val mid = h * 0.5f
            drawLine(Color.White.copy(alpha = 0.15f), Offset(0f, mid), Offset(w, mid), 1f)
            var amp = 0.85f
            for (t in 0..8) {
                val x = (t + 0.5f) / 9f * w
                val bh = amp * h * 0.4f
                val isLeft = !pp || t % 2 == 0
                val top = if (isLeft) mid - bh else mid
                drawRoundRect(
                    color = if (isLeft) slot.type.accent else StudioTeal,
                    topLeft = Offset(x - 6f, top),
                    size = Size(12f, bh.coerceAtLeast(3f)),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                amp *= fb.coerceAtLeast(0.15f)
            }
        }
    }
}

@Composable
private fun ModWaveVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val rate = slot.p("rate").coerceIn(0.05f, 6f)
    val depth = (slot.p("depth") / 100f).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxSize()) {
        Text("${slot.type.displayName.uppercase()} LFO  •  ${"%.2f".format(rate)} Hz", color = slot.type.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width; val h = size.height; val mid = h * 0.5f
            val pathL = Path(); val pathR = Path()
            val cycles = 1f + rate * 0.8f
            for (i in 0..80) {
                val f = i / 80f
                val yl = mid - sin(f * cycles * 2.0 * PI).toFloat() * depth * h * 0.38f
                val yr = mid - sin(f * cycles * 2.0 * PI + PI * 0.55).toFloat() * depth * h * 0.38f
                if (i == 0) { pathL.moveTo(f * w, yl); pathR.moveTo(f * w, yr) }
                else { pathL.lineTo(f * w, yl); pathR.lineTo(f * w, yr) }
            }
            drawPath(pathL, slot.type.accent, style = Stroke(2.2.dp.toPx()))
            drawPath(pathR, Color.White.copy(alpha = 0.45f), style = Stroke(1.6.dp.toPx()))
        }
    }
}

@Composable
private fun PitcherVisualizer(slot: FlFxSlot, meter: FlFxMeterSnapshot) {
    val semi = slot.p("semitones")
    val cents = slot.p("cents")
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(
            "${if (semi >= 0) "+" else ""}${"%.1f".format(semi)} ST  /  ${if (cents >= 0) "+" else ""}${cents.toInt()} c",
            color = StudioPink, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFontFamily
        )
        Spacer(Modifier.height(4.dp))
        Text("OUT ${meter.outDb.toInt()} dB  •  WINDOW ${slot.p("windowMs").toInt()} ms", color = StudioMuted, fontSize = 8.5.sp)
    }
}

@Composable
private fun LevellerBar(label: String, value: Float, color: Color, inverted: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight()) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .weight(1f)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF171C24))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val h = size.height
                val barH = (h * value.coerceIn(0f, 1f))
                val top = if (inverted) 0f else h - barH
                drawRect(color, Offset(0f, top), Size(size.width, barH))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(label, color = StudioMuted, fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
    }
}
