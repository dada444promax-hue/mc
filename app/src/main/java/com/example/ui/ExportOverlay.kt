package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioExportFormat
import com.example.audio.ExportUiState
import com.example.audio.formatMmSs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanel2
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText

@Composable
fun AudioExportOverlay(
    state: ExportUiState,
    noiseRemoveOn: Boolean,
    onSelectFormat: (AudioExportFormat) -> Unit,
    onToggleIncludeFx: () -> Unit,
    onToggleNormalize: () -> Unit,
    onStartExport: () -> Unit,
    onCancelOrDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xE807070A))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        if (state.selectingOptions) {
            ExportOptionsCard(
                state = state,
                noiseRemoveOn = noiseRemoveOn,
                onSelectFormat = onSelectFormat,
                onToggleIncludeFx = onToggleIncludeFx,
                onToggleNormalize = onToggleNormalize,
                onStartExport = onStartExport,
                onClose = onCancelOrDone
            )
        } else {
            ExportProgressCard(
                state = state,
                onCancelOrDone = onCancelOrDone
            )
        }
    }
}

@Composable
private fun ExportOptionsCard(
    state: ExportUiState,
    noiseRemoveOn: Boolean,
    onSelectFormat: (AudioExportFormat) -> Unit,
    onToggleIncludeFx: () -> Unit,
    onToggleNormalize: () -> Unit,
    onStartExport: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.86f)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(StudioPanel2, StudioPanel)))
            .border(1.5.dp, StudioOrange.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.AudioFile,
                contentDescription = "Export Audio",
                tint = StudioOrange,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EXPORT EDITED AUDIO",
                    color = StudioOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "${state.fileName} • ${formatMmSs(state.durationSec)} • Saved to Music/MusicStudioPro",
                    color = StudioMuted,
                    fontSize = 8.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (noiseRemoveOn) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(StudioTeal.copy(alpha = 0.16f))
                        .border(1.dp, StudioTeal, RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = "Noise Remove Active", tint = StudioTeal, modifier = Modifier.size(12.dp))
                    Text("NOISE CLEAN", color = StudioTeal, fontWeight = FontWeight.Bold, fontSize = 7.5.sp)
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("export_close_btn")) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioMuted, modifier = Modifier.size(18.dp))
            }
        }

        // Format Picker Row (3 Studio Audio Formats)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AudioExportFormat.entries.forEach { fmt ->
                val selected = state.format == fmt
                val accent = when (fmt) {
                    AudioExportFormat.WAV_16 -> StudioTeal
                    AudioExportFormat.WAV_24 -> StudioOrange
                    AudioExportFormat.M4A_AAC -> StudioPink
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (selected) accent.copy(alpha = 0.16f)
                            else Color(0xFF111116)
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accent else StudioBorderLight,
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable { onSelectFormat(fmt) }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("export_fmt_${fmt.name.lowercase()}"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (fmt == AudioExportFormat.WAV_24) Icons.Filled.HighQuality else Icons.Filled.GraphicEq,
                            contentDescription = fmt.label,
                            tint = if (selected) accent else StudioMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        if (selected) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = fmt.label,
                        color = if (selected) Color.White else StudioText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = fmt.subtitle,
                        color = if (selected) accent else StudioMuted,
                        fontSize = 7.5.sp,
                        maxLines = 1
                    )
                }
            }
        }

        // Options Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExportOptionToggle(
                label = "INCLUDE FX & RACK",
                sub = "Echo • Noise Remove • EQ • Tone",
                checked = state.includeFx,
                accent = StudioTeal,
                onClick = onToggleIncludeFx,
                testTag = "export_toggle_fx",
                modifier = Modifier.weight(1f)
            )
            ExportOptionToggle(
                label = "NORMALIZE (-0.8 dB)",
                sub = "Clean balanced loudness",
                checked = state.normalize,
                accent = StudioOrange,
                onClick = onToggleNormalize,
                testTag = "export_toggle_norm",
                modifier = Modifier.weight(1f)
            )
        }

        // Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ConsoleActionButton(
                text = "CANCEL",
                borderColor = StudioBorderLight,
                textColor = StudioMuted,
                onClick = onClose,
                testTag = "export_cancel_opt_btn"
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Brush.horizontalGradient(listOf(StudioOrange, StudioPink)))
                    .clickable { onStartExport() }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
                    .testTag("export_start_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = "Export Audio",
                        tint = Color(0xFF1B1000),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "EXPORT ${state.format.label}",
                        color = Color(0xFF1B1000),
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportOptionToggle(
    label: String,
    sub: String,
    checked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) accent.copy(alpha = 0.12f) else Color(0xFF111116))
            .border(1.dp, if (checked) accent.copy(alpha = 0.8f) else StudioBorder, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = if (checked) Color.White else StudioText, fontWeight = FontWeight.Bold, fontSize = 8.5.sp)
            Text(sub, color = StudioMuted, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(if (checked) accent else Color(0xFF23232B))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                if (checked) "ON" else "OFF",
                color = if (checked) Color(0xFF0A1412) else StudioMuted,
                fontWeight = FontWeight.Bold,
                fontSize = 7.5.sp
            )
        }
    }
}

@Composable
private fun ExportProgressCard(
    state: ExportUiState,
    onCancelOrDone: () -> Unit
) {
    val spin by rememberInfiniteTransition(label = "expSpin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing)),
        label = "spin"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth(0.90f)
            .fillMaxHeight(0.68f)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1A1525), Color(0xFF0D0D12))))
            .border(1.dp, StudioBorderLight, RoundedCornerShape(12.dp))
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Animated Audio Spectrum Meter Preview
        Canvas(
            modifier = Modifier
                .weight(1.3f)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF08080C))
                .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
        ) {
            val w = size.width
            val h = size.height
            val spec = state.spectrum
            val n = spec.size.coerceAtLeast(1)
            val bw = (w * 0.86f) / n
            val hueBase = ((state.progress * 1.4f) % 360f)
            val midY = h * 0.56f
            for (i in 0 until n) {
                val v = spec[i]
                val bh = 5f + v * h * 0.34f
                val x = w * 0.07f + i * bw + bw * 0.5f
                val col = Color.hsv((hueBase + i * 3.5f) % 360f, 0.9f, (0.55f + v * 0.4f).coerceAtMost(1f))
                drawLine(col, Offset(x, midY), Offset(x, midY - bh), strokeWidth = bw * 0.56f, cap = StrokeCap.Round)
                drawLine(col.copy(alpha = 0.25f), Offset(x, midY + 4f), Offset(x, midY + 4f + bh * 0.42f), strokeWidth = bw * 0.56f, cap = StrokeCap.Round)
            }
            drawRect(Color.White.copy(alpha = 0.14f), Offset(w * 0.07f, h * 0.88f), Size(w * 0.86f, 4f))
            drawRect(StudioOrange, Offset(w * 0.07f, h * 0.88f), Size(w * 0.86f * (state.progress / 100f), 4f))
        }

        // Progress Ring
        Box(
            modifier = Modifier.size(112.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .rotate(spin)
            ) {
                drawCircle(
                    color = StudioOrange.copy(alpha = 0.4f),
                    radius = size.minDimension * 0.5f,
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                )
            }
            Canvas(modifier = Modifier.size(96.dp)) {
                drawCircle(color = Color(0xFF23232B), style = Stroke(width = 7.dp.toPx()))
                drawArc(
                    brush = Brush.linearGradient(listOf(StudioTeal, StudioOrange, StudioPink)),
                    startAngle = -90f,
                    sweepAngle = 360f * (state.progress / 100f),
                    useCenter = false,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Text(
                text = "${state.progress}%",
                color = if (state.done) StudioMint else Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
        }

        // Status Column
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = state.title,
                color = if (state.done) StudioMint else StudioOrange,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 1.4.sp
            )
            Text(
                text = "${state.format.label} • ${state.format.subtitle}",
                color = StudioTeal,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = state.stage,
                color = StudioMuted,
                fontSize = 8.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (state.fileSizeLabel.isNotEmpty()) {
                Text(
                    text = "SIZE: ${state.fileSizeLabel}",
                    color = StudioText,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 8.sp
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF23232B))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((state.progress / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(StudioTeal, StudioOrange, StudioPink)))
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (state.done) StudioMint.copy(alpha = 0.2f) else Color(0xFF222228))
                    .border(1.dp, if (state.done) StudioMint else StudioBorderLight, RoundedCornerShape(5.dp))
                    .clickable { onCancelOrDone() }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
                    .testTag("export_action_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.busy) "CANCEL" else "DONE",
                    color = if (state.done) StudioMint else StudioOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp
                )
            }
        }
    }
}
