package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StudioUiState
import com.example.audio.VocalPreset
import com.example.audio.VocalStudioState
import com.example.audio.formatMmSs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText
import com.example.ui.theme.StudioViolet
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private data class PresetVisual(
    val preset: VocalPreset,
    val icon: ImageVector,
    val color: Color
)

private val VOCAL_PRESET_VISUALS = listOf(
    PresetVisual(VocalPreset.NATURAL, Icons.Filled.Spa, StudioMint),
    PresetVisual(VocalPreset.WARM_RADIO, Icons.Filled.Radio, StudioOrange),
    PresetVisual(VocalPreset.STUDIO_CRISP, Icons.Filled.AutoAwesome, StudioBlue),
    PresetVisual(VocalPreset.PODCAST_PRO, Icons.Filled.Mic, StudioTeal),
    PresetVisual(VocalPreset.SINGING_AIR, Icons.Filled.MusicNote, StudioPink),
    PresetVisual(VocalPreset.SOFT_CLEAN, Icons.Filled.AutoFixHigh, StudioViolet)
)

@Composable
fun VocalStudioScreen(
    uiState: StudioUiState,
    onToggleOn: () -> Unit,
    onSelectPreset: (VocalPreset) -> Unit,
    onUpdateVocal: ((VocalStudioState) -> VocalStudioState) -> Unit,
    onReset: () -> Unit,
    onApplyToAudio: () -> Unit,
    onDone: () -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val vocal = uiState.vocalState

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF141720), Color(0xFF0C0E14))
                )
            )
    ) {
        // Modern Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(Brush.horizontalGradient(listOf(Color(0xFF1C1F2B), Color(0xFF161322))))
                .border(0.5.dp, StudioBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(StudioOrange, StudioPink))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.RecordVoiceOver,
                    contentDescription = "Vocal Studio",
                    tint = Color(0xFF120C10),
                    modifier = Modifier.size(14.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "VOCAL BEAUTIFY STUDIO",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 1.2.sp,
                    maxLines = 1
                )
                Text(
                    if (vocal.on) "ACTIVE • ${vocal.preset.label}" else "BYPASSED • TAP PRESET OR SWITCH ON",
                    color = if (vocal.on) StudioTeal else StudioMuted,
                    fontSize = 7.sp,
                    maxLines = 1
                )
            }
            StudioToggleSwitch(
                checked = vocal.on,
                onToggle = onToggleOn,
                testTag = "vocal_power_toggle"
            )
            ConsoleActionButton(
                text = "RESET",
                borderColor = StudioBorderLight,
                textColor = StudioMuted,
                onClick = onReset,
                testTag = "vocal_reset_btn"
            )
            ConsoleActionButton(
                text = "APPLY",
                borderColor = StudioTeal,
                filled = true,
                onClick = onApplyToAudio,
                testTag = "vocal_apply_btn"
            )
            ConsoleActionButton(
                text = "DONE",
                borderColor = StudioOrange,
                onClick = onDone,
                testTag = "vocal_done_btn"
            )
        }

        // Main Workspace (Left: 6 Glowing Preset Cards | Right: Tone Curve + 6 Vocal Sliders)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left: Vocal Tone Presets (2x3)
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "VOICE PRESETS",
                    color = StudioOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.sp,
                    letterSpacing = 1.1.sp
                )
                VOCAL_PRESET_VISUALS.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pair.forEach { pv ->
                            val selected = vocal.on && vocal.preset == pv.preset
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        if (selected) Brush.verticalGradient(listOf(pv.color.copy(alpha = 0.25f), Color(0xFF14161F)))
                                        else Brush.verticalGradient(listOf(Color(0xFF1B1F2A), Color(0xFF12141B)))
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) pv.color else StudioBorderLight.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(9.dp)
                                    )
                                    .clickable { onSelectPreset(pv.preset) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("vocal_preset_${pv.preset.name.lowercase()}"),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(pv.color.copy(alpha = if (selected) 0.30f else 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            pv.icon,
                                            contentDescription = pv.preset.label,
                                            tint = if (selected) pv.color else pv.color.copy(alpha = 0.85f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "Active",
                                            tint = pv.color,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        pv.preset.label,
                                        color = if (selected) Color.White else StudioText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.sp,
                                        maxLines = 1
                                    )
                                    Text(
                                        pv.preset.desc,
                                        color = if (selected) pv.color.copy(alpha = 0.9f) else StudioMuted,
                                        fontSize = 6.4.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right: Live Tone Response Visualizer + 6 Vocal Control Sliders
            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                // Real-time Vocal Frequency Curve Display
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.40f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF0A0C12))
                        .border(1.dp, if (vocal.on) StudioTeal.copy(alpha = 0.45f) else StudioBorder, RoundedCornerShape(9.dp))
                        .padding(6.dp)
                ) {
                    VocalResponseCurveCanvas(
                        vocal = vocal,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 6 Vocal Polish Sliders (3 rows x 2 columns)
                Column(
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        VocalControlCard(
                            label = "WARMTH",
                            icon = Icons.Filled.WbSunny,
                            value = vocal.warmth,
                            accent = StudioOrange,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, warmth = v) } },
                            modifier = Modifier.weight(1f)
                        )
                        VocalControlCard(
                            label = "CLARITY",
                            icon = Icons.Filled.GraphicEq,
                            value = vocal.clarity,
                            accent = StudioBlue,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, clarity = v) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        VocalControlCard(
                            label = "AIR / SHINE",
                            icon = Icons.Filled.Flare,
                            value = vocal.air,
                            accent = StudioPink,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, air = v) } },
                            modifier = Modifier.weight(1f)
                        )
                        VocalControlCard(
                            label = "DE-ESS",
                            icon = Icons.Filled.AutoAwesome,
                            value = vocal.deEss,
                            accent = StudioViolet,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, deEss = v) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        VocalControlCard(
                            label = "SMOOTH COMP",
                            icon = Icons.Filled.Compress,
                            value = vocal.smoothComp,
                            accent = StudioMint,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, smoothComp = v) } },
                            modifier = Modifier.weight(1f)
                        )
                        VocalControlCard(
                            label = "NOISE CLEAN",
                            icon = Icons.Filled.AutoFixHigh,
                            value = vocal.noiseClean,
                            accent = StudioTeal,
                            onChange = { v -> onUpdateVocal { it.copy(on = true, noiseClean = v) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Bottom Transport Bar
        ConsoleTransportFooter(
            label = if (vocal.on) "VOCAL ${vocal.preset.label} • ${uiState.statusText}" else "VOCAL OFF • ${uiState.statusText}",
            timeText = "${formatMmSs(uiState.homePositionSec)} / ${formatMmSs(uiState.homeDurationSec)}",
            isPlaying = uiState.isPlaying,
            accentColor = StudioTeal,
            onRewind = onRewind,
            onPlayPause = onPlayPause,
            onStop = onStop
        )
    }
}

@Composable
private fun VocalControlCard(
    label: String,
    icon: ImageVector,
    value: Float,
    accent: Color,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF151822))
            .border(1.dp, accent.copy(alpha = if (value > 5f) 0.42f else 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(12.dp))
                Text(
                    label,
                    color = StudioText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 7.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )
            }
            Text(
                "${value.roundToInt()}%",
                color = accent,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 7.5.sp
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0xFF232836)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        )
    }
}

@Composable
private fun VocalResponseCurveCanvas(
    vocal: VocalStudioState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h * 0.54f

        // Subtle horizontal dB grid lines
        for (k in -1..1) {
            val gy = midY + k * (h * 0.25f)
            drawLine(
                color = Color.White.copy(alpha = if (k == 0) 0.14f else 0.06f),
                start = Offset(0f, gy),
                end = Offset(w, gy),
                strokeWidth = 1f
            )
        }

        // Frequency markers
        val freqs = listOf(80f to "80", 210f to "210", 800f to "800", 3200f to "3.2K", 6500f to "6.5K", 12000f to "12K")
        val tp = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(145, 160, 175, 195)
            textSize = 7.dp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        val minLog = ln(50f)
        val maxLog = ln(18000f)
        freqs.forEach { (f, lbl) ->
            val x = ((ln(f) - minLog) / (maxLog - minLog)) * w
            drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, h - 10.dp.toPx()), 1f)
            drawContext.canvas.nativeCanvas.drawText(lbl, x, h - 1.dp.toPx(), tp)
        }

        // Compute stylized smooth vocal response curve (Warmth, Mud Cut, Clarity, De-Ess, Air)
        val curvePath = Path()
        val fillPath = Path()
        val steps = 72
        val activeScale = if (vocal.on) 1f else 0.18f

        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val x = u * w
            val f = 50f * (18000f / 50f).pow(u)
            val lf = ln(f)

            val warmthDb = (vocal.warmth / 100f) * 5.2f * exp(-((lf - ln(190f)).pow(2)) / 0.9f)
            val mudDb = -1.6f * ((vocal.warmth + vocal.clarity) / 200f) * exp(-((lf - ln(360f)).pow(2)) / 0.25f)
            val clarityDb = (vocal.clarity / 100f) * 4.8f * exp(-((lf - ln(3200f)).pow(2)) / 0.5f)
            val deEssDb = -(vocal.deEss / 100f) * 3.4f * exp(-((lf - ln(6500f)).pow(2)) / 0.14f)
            val airDb = (vocal.air / 100f) * 5.0f * (1f / (1f + exp(-(lf - ln(8500f)) * 2.5f)))

            val totalDb = (warmthDb + mudDb + clarityDb + deEssDb + airDb) * activeScale
            val y = (midY - (totalDb / 8f) * (h * 0.42f)).coerceIn(4f, h - 14.dp.toPx())

            if (i == 0) {
                curvePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
            } else {
                curvePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, midY)
        fillPath.close()

        val lineBrush = Brush.horizontalGradient(
            listOf(StudioOrange, StudioTeal, StudioBlue, StudioViolet, StudioPink)
        )
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(
                    (if (vocal.on) StudioTeal else StudioMuted).copy(alpha = 0.24f),
                    Color.Transparent
                )
            )
        )
        drawPath(
            path = curvePath,
            brush = lineBrush,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
