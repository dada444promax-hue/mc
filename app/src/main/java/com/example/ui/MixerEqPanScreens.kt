package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StudioUiState
import com.example.audio.EQ_FREQS
import com.example.audio.EQ_LABELS
import com.example.audio.SpatialPanner
import com.example.audio.formatMmSs
import com.example.audio.levelToDb
import com.example.ui.theme.EqBandColors
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioConsoleBg
import com.example.ui.theme.StudioConsoleBorder
import com.example.ui.theme.StudioConsoleHeader
import com.example.ui.theme.StudioConsoleMuted
import com.example.ui.theme.StudioConsoleStripBot
import com.example.ui.theme.StudioConsoleStripTop
import com.example.ui.theme.StudioMasterRed
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText

private val MIX_SCALE = listOf(15f to "15", 13f to "13", 10f to "10", 7f to "7", 4f to "4", 1f to "1")
private val EQ_SCALE = listOf(12f to "+12", 6f to "+6", 0f to "0", -6f to "-6", -12f to "-12")

@Composable
fun ProMixerScreen(
    uiState: StudioUiState,
    onToggleMixerOn: () -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onMasterChange: (Float) -> Unit,
    onTrackLevelChange: (String, Float) -> Unit,
    onTrackSoloToggle: (String) -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioConsoleBg)
            .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
            .clip(RoundedCornerShape(bottomStart = 6.dp))
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioConsoleHeader)
                .border(0.5.dp, StudioConsoleBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "PRO MIXER CONSOLE",
                color = Color(0xFFDFE7EF),
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 2.sp
            )
            Text(
                "TRACKS: ${uiState.tracks.size}",
                color = StudioConsoleMuted,
                fontSize = 8.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                if (uiState.mixerOn) "MIXER ON" else "MIXER OFF",
                color = Color(0xFFC9D3DD),
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp
            )
            StudioToggleSwitch(checked = uiState.mixerOn, onToggle = onToggleMixerOn, testTag = "mix_toggle")
            ConsoleActionButton("RESET", Color(0xFF6B7684), Color(0xFFAAB4C0), onClick = onReset, testTag = "mix_reset")
            ConsoleActionButton("SAVE", StudioTeal, onClick = onSave, testTag = "mix_save")
            ConsoleActionButton("CANCEL", Color(0xFFFF6B8A), onClick = onCancel, testTag = "mix_cancel")
        }

        // Channel Strips
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .alpha(if (uiState.mixerOn) 1f else 0.45f)
                .horizontalScroll(rememberScrollState())
        ) {
            // Master Strip
            MixerStrip(
                title = "MASTER",
                subtitle = "MAIN OUT",
                accent = StudioMasterRed,
                level = uiState.mixerMaster,
                isMaster = true,
                soloOn = false,
                onLevelChange = onMasterChange,
                onSoloToggle = {},
                modifier = Modifier.width(108.dp)
            )
            // Track Strips
            uiState.tracks.forEachIndexed { idx, track ->
                val clipName = track.clips.firstOrNull()?.name ?: "EMPTY"
                MixerStrip(
                    title = "TRACK ${idx + 1}",
                    subtitle = clipName,
                    accent = track.color,
                    level = track.level,
                    isMaster = false,
                    soloOn = track.solo,
                    onLevelChange = { onTrackLevelChange(track.id, it) },
                    onSoloToggle = { onTrackSoloToggle(track.id) },
                    modifier = Modifier.width(108.dp)
                )
            }
            // Hint Card when <= 3 tracks
            if (uiState.tracks.size <= 3) {
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "${uiState.tracks.size} TRACK${if (uiState.tracks.size == 1) "" else "S"}",
                        color = StudioTeal,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 2.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "ONE CHANNEL FOR EACH TRACK IN EDIT.\nRAISE ABOVE 10 TO BOOST (+12 dB).\nSOLO PLAYS ONLY THAT TRACK.\nDOUBLE TAP FADER = RESET TO 10.",
                        color = Color(0xFF7F8A97),
                        fontSize = 7.5.sp,
                        lineHeight = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        ConsoleTransportFooter(
            label = "AUDIO CONTROL",
            timeText = formatMmSs(uiState.editPositionSec),
            isPlaying = uiState.isPlaying,
            accentColor = StudioTeal,
            onRewind = onRewind,
            onPlayPause = onPlayPause,
            onStop = onStop
        )
    }
}

@Composable
private fun MixerStrip(
    title: String,
    subtitle: String,
    accent: Color,
    level: Float,
    isMaster: Boolean,
    soloOn: Boolean,
    onLevelChange: (Float) -> Unit,
    onSoloToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val db = levelToDb(level)
    val dbText = if (isMaster && level == 10f) "0" else (if (db > 0f) "+" else "") + "%.1f dB".format(db)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(
                Brush.verticalGradient(
                    if (isMaster) listOf(Color(0xFF2D2B35), Color(0xFF25222A))
                    else listOf(StudioConsoleStripTop, StudioConsoleStripBot)
                )
            )
            .border(0.5.dp, Color(0xFF2D343E))
            .padding(vertical = 4.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = accent, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, maxLines = 1)
        Text(subtitle, color = StudioConsoleMuted, fontSize = 6.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(modifier = Modifier.height(2.dp))
        MetallicVerticalFader(
            value = level,
            min = 1f,
            max = 15f,
            accentColor = accent,
            onValueChange = onLevelChange,
            onDoubleTapReset = { onLevelChange(10f) },
            scaleLabels = MIX_SCALE,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.height(3.dp))
        StudioRotaryKnob(
            value = level,
            min = 1f,
            max = 15f,
            accentColor = accent,
            size = 24.dp,
            onValueChange = onLevelChange,
            onDoubleTapReset = { onLevelChange(10f) }
        )
        Text(
            dbText,
            color = Color(0xFFD3DBE4),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 7.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
        if (!isMaster) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clickable { onSoloToggle() }
                    .padding(vertical = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (soloOn) accent.copy(alpha = 0.4f) else Color(0xFF161A20))
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = 1.5.dp, y = if (soloOn) 7.5.dp else 1.5.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (soloOn) accent else Color(0xFFAAB4C0))
                    )
                }
                Text("Solo", color = Color(0xFF9AA4B0), fontSize = 7.sp)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val presets = listOf(10f to Icons.Filled.BarChart, 12.5f to Icons.Filled.GraphicEq, 15f to Icons.Filled.GridView)
                presets.forEach { (valP, ic) ->
                    val on = level == valP
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF1E242C))
                            .border(1.5.dp, if (on) accent else Color(0xFF2C333D), RoundedCornerShape(5.dp))
                            .clickable { onLevelChange(valP) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(ic, contentDescription = "Preset $valP", tint = accent, modifier = Modifier.size(12.dp))
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(accent)
                    .clickable { onLevelChange(10f) },
                contentAlignment = Alignment.Center
            ) {
                Text("RESET 0", color = Color(0xFF4A0A0A), fontWeight = FontWeight.Bold, fontSize = 7.sp)
            }
        }
    }
}

@Composable
fun ProEqScreen(
    uiState: StudioUiState,
    onToggleEqOn: () -> Unit,
    onFlat: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onMasterChange: (Float) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clip = uiState.selectedClip
    val eq = clip?.eq

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF242A33))
            .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
            .clip(RoundedCornerShape(bottomStart = 6.dp))
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioConsoleHeader)
                .border(0.5.dp, StudioConsoleBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "PRO EQ CONSOLE",
                color = Color(0xFFDFE7EF),
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.8.sp
            )
            Text(
                text = clip?.let { "CLIP: ${it.name}" } ?: "",
                color = StudioConsoleMuted,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (eq?.on != false) "EQ ON" else "EQ OFF",
                color = Color(0xFFC9D3DD),
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp
            )
            StudioToggleSwitch(checked = eq?.on != false, onToggle = onToggleEqOn, testTag = "eq_toggle")
            ConsoleActionButton("FLAT", Color(0xFF6B7684), Color(0xFFAAB4C0), onClick = onFlat, testTag = "eq_flat")
            ConsoleActionButton("SAVE", StudioTeal, onClick = onSave, testTag = "eq_save")
            ConsoleActionButton("CANCEL", Color(0xFFFF6B8A), onClick = onCancel, testTag = "eq_cancel")
        }

        // 11 EQ Fader Strips (Master + 10 Bands)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            EqStrip(
                label = "MASTER",
                sub = "MAIN OUT",
                accent = StudioMasterRed,
                dbValue = eq?.masterDb ?: 0f,
                dimmed = false,
                isMaster = true,
                onChange = onMasterChange,
                modifier = Modifier.weight(1.1f)
            )
            for (i in 0 until 10) {
                EqStrip(
                    label = EQ_LABELS[i],
                    sub = "${EQ_FREQS[i].toInt()} Hz",
                    accent = EqBandColors[i],
                    dbValue = eq?.gainsDb?.getOrElse(i) { 0f } ?: 0f,
                    dimmed = eq?.on == false,
                    isMaster = false,
                    onChange = { onBandChange(i, it) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Status strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(StudioConsoleHeader)
                .border(0.5.dp, StudioConsoleBorder)
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("READY", color = StudioTeal, fontSize = 7.sp, letterSpacing = 1.1.sp)
            Text("FADERS −12 TO +12 dB · DOUBLE TAP = RESET · SAVE / CANCEL", color = Color(0xFF7F8A97), fontSize = 6.5.sp)
        }

        ConsoleTransportFooter(
            label = "AUDIO CONTROL",
            timeText = formatMmSs(uiState.editPositionSec),
            isPlaying = uiState.isPlaying,
            accentColor = StudioTeal,
            onRewind = onRewind,
            onPlayPause = onPlayPause,
            onStop = onStop
        )
    }
}

@Composable
private fun EqStrip(
    label: String,
    sub: String,
    accent: Color,
    dbValue: Float,
    dimmed: Boolean,
    isMaster: Boolean,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .alpha(if (dimmed) 0.45f else 1f)
            .background(
                Brush.verticalGradient(
                    if (isMaster) listOf(Color(0xFF2B2A33), Color(0xFF242229))
                    else listOf(Color(0xFF262C36), Color(0xFF222831))
                )
            )
            .border(0.5.dp, Color(0xFF2D343E))
            .padding(vertical = 3.dp, horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = accent, fontWeight = FontWeight.Bold, fontSize = 9.sp, maxLines = 1)
        Text(sub, color = StudioConsoleMuted, fontSize = 5.5.sp, maxLines = 1)
        MetallicVerticalFader(
            value = dbValue,
            min = -12f,
            max = 12f,
            accentColor = accent,
            onValueChange = onChange,
            onDoubleTapReset = { onChange(0f) },
            bipolarCenter = true,
            scaleLabels = if (isMaster) EQ_SCALE else emptyList(),
            modifier = Modifier.weight(1f)
        )
        StudioRotaryKnob(
            value = dbValue,
            min = -12f,
            max = 12f,
            accentColor = accent,
            size = 20.dp,
            onValueChange = onChange,
            onDoubleTapReset = { onChange(0f) }
        )
        val txt = (if (dbValue > 0f) "+" else "") + "%.1f".format(dbValue)
        Text(
            txt,
            color = Color(0xFFD3DBE4),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 6.5.sp,
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}

@Composable
fun SpatialPanScreen(
    uiState: StudioUiState,
    onTogglePanOn: () -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onLeftChange: (Float) -> Unit,
    onRightChange: (Float) -> Unit,
    onModeToggle: (Int) -> Unit,
    onSecChange: (Float) -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pan = uiState.pan
    val calc = SpatialPanner.calc(pan, uiState.editPositionSec)
    val panActive = pan.on && pan.mode > 0

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioConsoleBg)
            .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
            .clip(RoundedCornerShape(bottomStart = 6.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioConsoleHeader)
                .border(0.5.dp, StudioConsoleBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "AUDIO LEFT / RIGHT",
                color = Color(0xFFDFE7EF),
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.8.sp
            )
            Text("3D · 8D · 16D · 32D · 64D", color = StudioConsoleMuted, fontSize = 8.sp)
            Spacer(modifier = Modifier.weight(1f))
            Text(if (pan.on) "L/R ON" else "L/R OFF", color = Color(0xFFC9D3DD), fontWeight = FontWeight.Bold, fontSize = 8.sp)
            StudioToggleSwitch(checked = pan.on, onToggle = onTogglePanOn, testTag = "pan_toggle")
            ConsoleActionButton("RESET", Color(0xFF6B7684), Color(0xFFAAB4C0), onClick = onReset, testTag = "pan_reset")
            ConsoleActionButton("SAVE", StudioTeal, onClick = onSave, testTag = "pan_save")
            ConsoleActionButton("CANCEL", Color(0xFFFF6B8A), onClick = onCancel, testTag = "pan_cancel")
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .alpha(if (pan.on) 1f else 0.45f)
        ) {
            // Left Fader Strip
            PanFaderStrip("LEFT", "LEFT EAR", StudioBlue, pan.left, onLeftChange, Modifier.width(126.dp))

            // Center Spatial Radar & Modes
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Brush.verticalGradient(listOf(StudioConsoleStripTop, StudioConsoleStripBot)))
                    .border(0.5.dp, Color(0xFF2D343E))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                // Orbit Radar
                Box(
                    modifier = Modifier.size(86.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension * 0.5f
                        val c = Offset(size.width * 0.5f, size.height * 0.5f)
                        drawCircle(
                            brush = Brush.radialGradient(listOf(Color(0xFF1B222B), Color(0xFF0D1015))),
                            radius = r,
                            center = c
                        )
                        drawCircle(color = Color(0xFF3A4250), radius = r, center = c, style = Stroke(width = 1.5.dp.toPx()))
                        drawCircle(
                            color = Color(0xFF3A4250),
                            radius = r * 0.62f,
                            center = c,
                            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))
                        )
                        // Center head dot
                        drawCircle(Color(0xFF2A313B), radius = 8.dp.toPx(), center = c)
                        drawCircle(Color(0xFF566070), radius = 8.dp.toPx(), center = c, style = Stroke(width = 1.5.dp.toPx()))
                        // Orbiting sound source orb
                        val ox = c.x + (if (panActive) calc.x else 0f) * r * 0.72f
                        val oy = c.y - (if (panActive) calc.y else 0f) * r * 0.72f
                        drawCircle(
                            color = StudioTeal.copy(alpha = if (panActive) 0.45f else 0.15f),
                            radius = 9.dp.toPx(),
                            center = Offset(ox, oy)
                        )
                        drawCircle(
                            color = StudioTeal.copy(alpha = if (panActive) 1f else 0.35f),
                            radius = 5.dp.toPx(),
                            center = Offset(ox, oy)
                        )
                    }
                    Text(
                        "L",
                        color = StudioBlue.copy(alpha = if (panActive) 0.35f + 0.65f * (1f - calc.x) * 0.5f else 1f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 7.dp)
                    )
                    Text(
                        "R",
                        color = StudioAmber.copy(alpha = if (panActive) 0.35f + 0.65f * (1f + calc.x) * 0.5f else 1f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 7.dp)
                    )
                }

                // Mode Buttons: 3D, 8D, 16D, 32D, 64D
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                ) {
                    listOf(3, 8, 16, 32, 64).forEach { m ->
                        val active = pan.on && pan.mode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (active) Brush.verticalGradient(listOf(Color(0xFF14423E), Color(0xFF0F2B28)))
                                    else Brush.verticalGradient(listOf(Color(0xFF2A313B), Color(0xFF1C2128)))
                                )
                                .border(1.dp, if (active) StudioTeal else Color(0xFF4A525E), RoundedCornerShape(6.dp))
                                .clickable { onModeToggle(m) }
                                .testTag("pan_mode_${m}d"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${m}D",
                                color = if (active) StudioTeal else Color(0xFFAAB4C0),
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                // Speed: SEC / ROUND
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onSecChange(pan.secPerRound - 0.5f) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF222228))
                                .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) { Text("−", color = StudioText, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "%.1f".format(pan.secPerRound),
                            color = StudioOrange,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text("SEC / ROUND", color = StudioConsoleMuted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onSecChange(pan.secPerRound + 0.5f) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF222228))
                                .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = StudioText, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    }
                }

                Slider(
                    value = pan.secPerRound,
                    onValueChange = onSecChange,
                    valueRange = 1f..30f,
                    colors = SliderDefaults.colors(
                        thumbColor = StudioOrange,
                        activeTrackColor = StudioOrange,
                        inactiveTrackColor = StudioBorder
                    ),
                    modifier = Modifier.width(200.dp)
                )
            }

            // Right Fader Strip
            PanFaderStrip("RIGHT", "RIGHT EAR", StudioAmber, pan.right, onRightChange, Modifier.width(126.dp))
        }

        ConsoleTransportFooter(
            label = "AUDIO CONTROL",
            timeText = formatMmSs(uiState.editPositionSec),
            isPlaying = uiState.isPlaying,
            accentColor = StudioTeal,
            onRewind = onRewind,
            onPlayPause = onPlayPause,
            onStop = onStop
        )
    }
}

@Composable
private fun PanFaderStrip(
    title: String,
    sub: String,
    accent: Color,
    level: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val db = levelToDb(level)
    val dbTxt = if (level == 10f) "0" else (if (db > 0f) "+" else "") + "%.1f dB".format(db)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(StudioConsoleStripTop, StudioConsoleStripBot)))
            .border(0.5.dp, Color(0xFF2D343E))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = accent, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.3.sp)
        Text(sub, color = StudioConsoleMuted, fontSize = 6.5.sp)
        MetallicVerticalFader(
            value = level,
            min = 1f,
            max = 15f,
            accentColor = accent,
            onValueChange = onChange,
            onDoubleTapReset = { onChange(10f) },
            scaleLabels = MIX_SCALE,
            modifier = Modifier.weight(1f)
        )
        StudioRotaryKnob(
            value = level,
            min = 1f,
            max = 15f,
            accentColor = accent,
            size = 24.dp,
            onValueChange = onChange,
            onDoubleTapReset = { onChange(10f) }
        )
        Text(dbTxt, color = Color(0xFFD3DBE4), fontFamily = JetBrainsMonoFontFamily, fontSize = 7.5.sp, modifier = Modifier.padding(top = 3.dp))
    }
}
