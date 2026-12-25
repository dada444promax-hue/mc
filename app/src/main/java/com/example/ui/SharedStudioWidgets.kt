package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioConsoleBorder
import com.example.ui.theme.StudioConsoleHeader
import com.example.ui.theme.StudioConsoleMuted
import com.example.ui.theme.StudioGreen
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanel2
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText
import com.example.ui.theme.StudioTextBright
import com.example.ui.theme.StudioToggleOff
import com.example.ui.theme.StudioToggleOn
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StudioToggleSwitch(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "studio_toggle"
) {
    val trackColor by animateColorAsState(if (checked) StudioToggleOn else StudioToggleOff, label = "track")
    val thumbOffset by animateDpAsState(if (checked) 24.dp else 3.dp, animationSpec = spring(), label = "thumb")
    val thumbColor by animateColorAsState(if (checked) Color(0xFF1B1F26) else Color(0xFF9AA4B0), label = "thumbCol")

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clickable { onToggle() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset, y = 3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

@Composable
fun ConsoleActionButton(
    text: String,
    borderColor: Color,
    textColor: Color = borderColor,
    filled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "console_btn"
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(if (filled) borderColor else Color.Transparent)
                .border(1.dp, borderColor, RoundedCornerShape(5.dp))
                .padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (filled) Color(0xFF1B1000) else textColor,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                letterSpacing = 1.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Tactile brushed-metal vertical studio fader with glowing colored center slot and scale ticks.
 */
@Composable
fun MetallicVerticalFader(
    value: Float,
    min: Float,
    max: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onDoubleTapReset: (() -> Unit)? = null,
    bipolarCenter: Boolean = false,
    scaleLabels: List<Pair<Float, String>> = emptyList(),
    modifier: Modifier = Modifier
) {
    val norm = ((value - min) / (max - min).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
    var dragHeight by remember { mutableFloatStateOf(1f) }
    var currentVal by remember { mutableFloatStateOf(value) }
    currentVal = value

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(min, max, onDoubleTapReset) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTapReset?.invoke() },
                    onTap = { pos ->
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val pct = (1f - ((pos.y - 12f) / (h - 24f))).coerceIn(0f, 1f)
                        onValueChange(min + pct * (max - min))
                    }
                )
            }
            .pointerInput(min, max) {
                detectVerticalDragGestures(
                    onDragStart = { pos ->
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        dragHeight = h
                        val pct = (1f - ((pos.y - 12f) / (h - 24f))).coerceIn(0f, 1f)
                        onValueChange(min + pct * (max - min))
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val h = dragHeight.coerceAtLeast(1f)
                        val pct = (1f - ((change.position.y - 12f) / (h - 24f))).coerceIn(0f, 1f)
                        onValueChange(min + pct * (max - min))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topPad = 14.dp.toPx()
            val botPad = 14.dp.toPx()
            val travel = (size.height - topPad - botPad).coerceAtLeast(20f)
            val trackX = if (scaleLabels.isEmpty()) size.width * 0.5f else size.width * 0.36f

            // Subtle tick marks on left side
            val tickCount = 14
            for (i in 0..tickCount) {
                val ty = topPad + (i.toFloat() / tickCount) * travel
                drawLine(
                    color = Color.White.copy(alpha = 0.2f),
                    start = Offset(trackX - 16.dp.toPx(), ty),
                    end = Offset(trackX - 7.dp.toPx(), ty),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Track groove
            drawRoundRect(
                color = Color(0xFF0A0D12),
                topLeft = Offset(trackX - 3.dp.toPx(), topPad - 4.dp.toPx()),
                size = Size(6.dp.toPx(), travel + 8.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )

            // Active fill glow
            val thumbY = topPad + (1f - norm) * travel
            if (bipolarCenter) {
                val midY = topPad + travel * 0.5f
                val fy = kotlin.math.min(midY, thumbY)
                val fh = kotlin.math.abs(midY - thumbY).coerceAtLeast(1f)
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(trackX - 2.dp.toPx(), fy),
                    size = Size(4.dp.toPx(), fh),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.16f),
                    start = Offset(trackX - 16.dp.toPx(), midY),
                    end = Offset(trackX + 16.dp.toPx(), midY),
                    strokeWidth = 1.dp.toPx()
                )
            } else {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(trackX - 2.dp.toPx(), thumbY),
                    size = Size(4.dp.toPx(), (topPad + travel - thumbY).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }

            // Metallic fader cap
            val capW = 28.dp.toPx().coerceAtMost(size.width * 0.72f)
            val capH = 16.dp.toPx()
            val capLeft = trackX - capW * 0.5f
            val capTop = thumbY - capH * 0.5f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.65f),
                topLeft = Offset(capLeft, capTop + 2.dp.toPx()),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF4F6F9),
                        Color(0xFFB5BBC4),
                        Color(0xFF707680),
                        Color(0xFFCBD1DA)
                    ),
                    startY = capTop,
                    endY = capTop + capH
                ),
                topLeft = Offset(capLeft, capTop),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
            )
            // Glowing center line on cap
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(capLeft + 3.dp.toPx(), thumbY - 1.5.dp.toPx()),
                size = Size((capW - 6.dp.toPx()).coerceAtLeast(4f), 3.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
        }

        // Right-side scale labels
        if (scaleLabels.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.32f)
                    .align(Alignment.CenterEnd)
                    .padding(top = 8.dp, bottom = 8.dp, end = 2.dp)
            ) {
                scaleLabels.forEach { (v, txt) ->
                    val frac = ((max - v) / (max - min).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
                    val col = when {
                        txt == "0" || txt == "10" -> StudioTeal
                        v > (if (bipolarCenter) 0f else 10f) -> Color(0xFFFF5A64)
                        else -> Color(0xFF7A8594)
                    }
                    Text(
                        text = txt,
                        color = col,
                        fontSize = 6.5.sp,
                        fontWeight = if (txt == "0" || txt == "10") FontWeight.Bold else FontWeight.Medium,
                        fontFamily = JetBrainsMonoFontFamily,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(y = (frac * 78f).dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StudioRotaryKnob(
    value: Float,
    min: Float,
    max: Float,
    accentColor: Color,
    size: Dp = 24.dp,
    onValueChange: (Float) -> Unit,
    onDoubleTapReset: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val norm = ((value - min) / (max - min).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
    val angleDeg = -135f + norm * 270f
    var lastVal by remember { mutableFloatStateOf(value) }

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(min, max, onDoubleTapReset) {
                detectTapGestures(onDoubleTap = { onDoubleTapReset?.invoke() })
            }
            .pointerInput(min, max) {
                detectVerticalDragGestures(
                    onDragStart = { lastVal = value },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / 120f * (max - min)
                        lastVal = (lastVal + delta).coerceIn(min, max)
                        onValueChange(lastVal)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension * 0.5f
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            // Accent outer ring
            drawCircle(color = accentColor.copy(alpha = 0.65f), radius = r, center = center)
            // Metallic dial body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFF5F7FA), Color(0xFF9EA4AE), Color(0xFF424852)),
                    center = Offset(center.x - r * 0.25f, center.y - r * 0.25f),
                    radius = r * 1.4f
                ),
                radius = r * 0.86f,
                center = center
            )
            // Indicator dot
            val rad = (angleDeg - 90f) * (PI.toFloat() / 180f)
            val ix = center.x + cos(rad) * (r * 0.58f)
            val iy = center.y + sin(rad) * (r * 0.58f)
            drawCircle(color = accentColor, radius = r * 0.17f, center = Offset(ix, iy))
        }
    }
}

/**
 * Stereo L/R vertical VU Meter column with peak hold line.
 */
@Composable
fun StudioVuMeter(
    level: Float,
    peak: Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(10.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF0A0C10))
            .border(1.dp, Color(0xFF22222A), RoundedCornerShape(3.dp))
    ) {
        val h = size.height
        val w = size.width
        // Gradient bar
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0xFFFF3B3B),
                0.15f to Color(0xFFFFB02E),
                0.3f to Color(0xFFD6E83A),
                0.55f to Color(0xFF3FE06A),
                1f to Color(0xFF1FE0B0)
            ),
            size = size
        )
        // Dark mask over inactive upper portion
        val inactiveH = h * (1f - level.coerceIn(0f, 1f))
        drawRect(
            color = Color(0xEE0A0C10),
            topLeft = Offset.Zero,
            size = Size(w, inactiveH)
        )
        // LED segment dividers
        val step = 4.dp.toPx()
        var y = 0f
        while (y < h) {
            drawRect(
                color = Color(0xFF0A0C10),
                topLeft = Offset(0f, y),
                size = Size(w, 1.dp.toPx())
            )
            y += step
        }
        // Peak hold white bar
        val peakY = (h * (1f - peak.coerceIn(0f, 1f))).coerceIn(2f, h - 2f)
        drawRect(
            color = Color.White,
            topLeft = Offset(0f, peakY),
            size = Size(w, 2.dp.toPx())
        )
    }
}

@Composable
fun ConsoleTransportFooter(
    label: String,
    timeText: String,
    isPlaying: Boolean,
    accentColor: Color = StudioTeal,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(Color(0xFF222730))
            .border(width = 1.dp, color = StudioConsoleBorder)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = StudioConsoleMuted,
            fontSize = 8.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onRewind, modifier = Modifier.testTag("transport_rew")) {
                Icon(Icons.Filled.FastRewind, contentDescription = "Rewind", tint = StudioText, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("transport_play")
                    .clickable { onPlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.2f))
                        .border(1.5.dp, accentColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = onStop, modifier = Modifier.testTag("transport_stop")) {
                Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = StudioText, modifier = Modifier.size(18.dp))
            }
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = timeText,
                color = StudioConsoleMuted,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun BpmPopupCard(
    bpm: Int,
    metronomeOn: Boolean,
    onBpmChange: (Int) -> Unit,
    onToggleMetronome: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(230.dp)
            .border(1.dp, StudioOrange, RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        color = StudioPanel,
        shadowElevation = 12.dp
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "BPM",
                    color = StudioOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp
                )
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("bpm_close")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close BPM", tint = StudioMuted, modifier = Modifier.size(16.dp))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("bpm_minus")
                        .clickable { onBpmChange(bpm - 1) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF222228))
                            .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("−", color = StudioText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = bpm.toString(),
                    color = StudioOrange,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp)
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("bpm_plus")
                        .clickable { onBpmChange(bpm + 1) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF222228))
                            .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", color = StudioText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = bpm.toFloat(),
                onValueChange = { onBpmChange(it.toInt()) },
                valueRange = 40f..240f,
                colors = SliderDefaults.colors(
                    thumbColor = StudioOrange,
                    activeTrackColor = StudioOrange,
                    inactiveTrackColor = StudioBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (metronomeOn) Color(0xFF0F2B22) else Color(0xFF222228))
                    .border(
                        1.dp,
                        if (metronomeOn) StudioMint else StudioBorderLight,
                        RoundedCornerShape(6.dp)
                    )
                    .clickable { onToggleMetronome() }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("bpm_tick_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TICK SOUND",
                    color = if (metronomeOn) StudioMint else StudioMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    if (metronomeOn) "ON" else "OFF",
                    color = if (metronomeOn) StudioMint else StudioMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun StudioToast(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(StudioPanel)
            .border(1.dp, StudioOrange, RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = message,
            color = StudioTextBright,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
