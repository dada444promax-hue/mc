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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Waves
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MeterUiState
import com.example.StudioUiState
import com.example.audio.EchoModuleId
import com.example.audio.EchoModuleParams
import com.example.audio.FX_DIV_BEATS
import com.example.audio.formatMmSs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioConsoleBorder
import com.example.ui.theme.StudioConsoleMuted
import com.example.ui.theme.StudioFxBg
import com.example.ui.theme.StudioFxBorder
import com.example.ui.theme.StudioFxCardBot
import com.example.ui.theme.StudioFxCardTop
import com.example.ui.theme.StudioFxPanel
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTextBright
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun EchoFxScreen(
    uiState: StudioUiState,
    meterState: MeterUiState,
    onOpenModule: (EchoModuleId) -> Unit,
    onBackToMenu: () -> Unit,
    onCloseToEdit: () -> Unit,
    onToggleOn: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onUpdateParams: ((EchoModuleParams) -> EchoModuleParams) -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeId = uiState.echo.activeModule
    val activeParams = activeId?.let { uiState.echo.modules[it] ?: EchoModuleParams.defaultsFor(it) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF191D24))
            .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
            .clip(RoundedCornerShape(bottomStart = 6.dp))
    ) {
        // Echo FX Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF232933), Color(0xFF181C23))))
                .border(0.5.dp, Color(0xFF303744))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (activeId != null) {
                FxHeaderButton(
                    text = "MENU",
                    showBackArrow = true,
                    onClick = onBackToMenu,
                    testTag = "fx_menu_back_btn"
                )
            }
            Text(
                text = if (activeId == null) "MC SOUNDLAB ECHO FX" else "MC SOUNDLAB · ${activeId.title.uppercase()}",
                color = StudioOrange,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                letterSpacing = 1.3.sp,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF12151B))
                    .border(1.dp, Color(0xFF303744), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = activeId?.tag ?: "4 MODULES",
                    color = Color(0xFF8C98A8),
                    fontSize = 7.sp,
                    letterSpacing = 0.8.sp
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (activeId != null && activeParams != null) {
                Text(
                    text = if (activeParams.on) "FX ON" else "FX OFF",
                    color = Color(0xFFC9D3DD),
                    fontWeight = FontWeight.Bold,
                    fontSize = 7.5.sp
                )
                StudioToggleSwitch(
                    checked = activeParams.on,
                    onToggle = onToggleOn,
                    testTag = "fx_on_toggle"
                )
                ConsoleActionButton(
                    text = "RESET",
                    borderColor = Color(0xFF6B7684),
                    textColor = Color(0xFFAAB4C0),
                    onClick = onReset,
                    testTag = "fx_reset_btn"
                )
                ConsoleActionButton(
                    text = "CANCEL",
                    borderColor = Color(0xFFFF6B8A),
                    onClick = onCancel,
                    testTag = "fx_cancel_btn"
                )
            }
            FxHeaderButton(
                text = "EDIT",
                showBackArrow = false,
                onClick = onCloseToEdit,
                testTag = "fx_close_btn"
            )
        }

        // Body: either 4-card Icon Menu or Active Module Control Panel
        if (activeId == null || activeParams == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF222A36), Color(0xFF13161C)),
                            radius = 700f
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EchoModuleId.entries.forEach { id ->
                        val st = uiState.echo.modules[id] ?: EchoModuleParams.defaultsFor(id)
                        EchoModuleCard(
                            id = id,
                            isLive = st.on && !st.mute,
                            onClick = { onOpenModule(id) }
                        )
                    }
                }
            }
        } else {
            EchoModuleControlPanel(
                id = activeId,
                params = activeParams,
                meterState = meterState,
                onUpdateParams = onUpdateParams,
                modifier = Modifier.weight(1f)
            )
        }

        // Echo Bus Transport Footer
        ConsoleTransportFooter(
            label = "ECHO BUS",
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
private fun FxHeaderButton(
    text: String,
    showBackArrow: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable { onClick() }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF232933))
                .border(1.dp, Color(0xFF444D5C), RoundedCornerShape(4.dp))
                .padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (showBackArrow) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Back",
                    tint = Color(0xFFD6E0EA),
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                color = Color(0xFFD6E0EA),
                fontWeight = FontWeight.Bold,
                fontSize = 7.5.sp,
                letterSpacing = 0.8.sp
            )
        }
    }
}

@Composable
private fun EchoModuleCard(
    id: EchoModuleId,
    isLive: Boolean,
    onClick: () -> Unit
) {
    val icon = when (id) {
        EchoModuleId.REVERB -> Icons.Filled.SurroundSound
        EchoModuleId.REVERB2 -> Icons.Filled.Layers
        EchoModuleId.TAPE -> Icons.Filled.Waves
        EchoModuleId.TRANCE -> Icons.Filled.GraphicEq
    }

    Box(
        modifier = Modifier
            .size(100.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(StudioFxCardTop, StudioFxCardBot)))
            .border(1.5.dp, if (isLive) id.color.copy(alpha = 0.85f) else Color(0xFF2E3644), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("fx_card_${id.name.lowercase()}")
    ) {
        // Top accent stripe
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(id.color)
                .align(Alignment.TopCenter)
        )
        // LED indicator
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 8.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isLive) id.color else Color(0xFF3C4554))
        )
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(id.color.copy(alpha = 0.15f))
                    .border(1.dp, id.color.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = id.title, tint = id.color, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = id.title,
                color = StudioTextBright,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                letterSpacing = 0.6.sp,
                maxLines = 1
            )
            Text(
                text = id.shortName,
                color = StudioConsoleMuted,
                fontSize = 6.5.sp,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
private fun EchoModuleControlPanel(
    id: EchoModuleId,
    params: EchoModuleParams,
    meterState: MeterUiState,
    onUpdateParams: ((EchoModuleParams) -> EchoModuleParams) -> Unit,
    modifier: Modifier = Modifier
) {
    val lrBal = when (id) {
        EchoModuleId.REVERB -> (params.width / 150f)
        EchoModuleId.REVERB2 -> (params.width / 180f)
        EchoModuleId.TAPE -> (params.spread / 100f)
        EchoModuleId.TRANCE -> (params.pingPong / 100f)
    }.coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioFxBg)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Top Visualizer + Meters Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Live Wave & Reflection Taps Visualizer
            Column(
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0B0E13))
                    .border(1.dp, Color(0xFF2B3240), RoundedCornerShape(6.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(Color(0xFF141922))
                        .padding(horizontal = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LIVE WAVE & REFLECTIONS", color = Color(0xFF9AA7B6), fontSize = 7.sp, letterSpacing = 0.8.sp)
                    Text(id.shortName, color = id.color, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val mid = h * 0.5f
                    drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, mid), Offset(w, mid), strokeWidth = 1f)

                    val taps = when (id) {
                        EchoModuleId.REVERB -> 9
                        EchoModuleId.REVERB2 -> 12
                        EchoModuleId.TAPE -> 6
                        EchoModuleId.TRANCE -> 8
                    }
                    val fb = min(0.85f, max(0.35f, params.feedback / 100f))
                    val liveMul = if (params.on && !params.mute) 1f else 0.2f
                    for (k in 1..taps) {
                        val tx = (k.toFloat() / (taps + 1)) * w
                        val amp = fb.pow(k * 0.55f) * (params.mix / 100f) * liveMul
                        val th = max(4f, amp * h * 0.78f)
                        drawRect(id.color.copy(alpha = 0.35f), Offset(tx - 2f, mid - th * 0.5f), Size(4f, th))
                    }

                    val scope = meterState.scope
                    if (scope.isNotEmpty()) {
                        val path = Path()
                        for (i in scope.indices) {
                            val x = (i.toFloat() / (scope.size - 1)) * w
                            val y = mid + scope[i] * h * 0.42f
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = if (params.on && !params.mute) id.color else Color(0xFF647080),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }

            // Live Meters Box
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0D1016))
                    .border(1.dp, Color(0xFF2B3240), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                FxMeterBar("IN", meterState.echoInLevel, meterState.echoInDbText)
                FxMeterBar("OUT", meterState.echoOutLevel, meterState.echoOutDbText)
                val balTxt = (if (lrBal - 0.5f >= 0f) "+" else "") + "%.1f".format((lrBal - 0.5f) * 2f)
                FxMeterBar("L/R", lrBal.coerceIn(0.1f, 1f), balTxt)
            }
        }

        // Main Area: 5 Vertical Faders + Module Parameter Sliders
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 5 Vertical Metallic Faders
            Row(
                modifier = Modifier
                    .weight(1.42f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioFxPanel)
                    .border(1.dp, StudioFxBorder, RoundedCornerShape(6.dp))
                    .padding(4.dp)
            ) {
                FxFaderStrip("VOL", "VOLUME", params.vol, 0f, 150f, id.color, { v -> onUpdateParams { it.copy(vol = v.roundToInt().toFloat()) } }, Modifier.weight(1f))
                FxFaderStrip("W/D", "WET/DRY", params.mix, 0f, 100f, id.color, { v -> onUpdateParams { it.copy(mix = v.roundToInt().toFloat()) } }, Modifier.weight(1f))
                FxFaderStrip("LVL", "EFFECT", params.level, 0f, 120f, id.color, { v -> onUpdateParams { it.copy(level = v.roundToInt().toFloat()) } }, Modifier.weight(1f))
                FxFaderStrip("IN", "INPUT", params.input, 0f, 150f, id.color, { v -> onUpdateParams { it.copy(input = v.roundToInt().toFloat()) } }, Modifier.weight(1f))
                FxFaderStrip("OUT", "OUTPUT", params.output, 0f, 150f, id.color, { v -> onUpdateParams { it.copy(output = v.roundToInt().toFloat()) } }, Modifier.weight(1f))
            }

            // Module Specific Parameter Sliders
            Column(
                modifier = Modifier
                    .weight(1.0f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioFxPanel)
                    .border(1.dp, StudioFxBorder, RoundedCornerShape(6.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                when (id) {
                    EchoModuleId.REVERB -> {
                        FxParamSlider("STEREO WIDTH", "${params.width.roundToInt()}%", params.width, 0f..150f, id.color) { v -> onUpdateParams { it.copy(width = v) } }
                        FxParamSlider("DECAY TIME", "%.1fs".format(params.decay), params.decay, 0.5f..7.5f, id.color) { v -> onUpdateParams { it.copy(decay = v) } }
                        FxParamSlider("PRE-DELAY", "${params.preDelay.roundToInt()}ms", params.preDelay, 0f..180f, id.color) { v -> onUpdateParams { it.copy(preDelay = v) } }
                        FxParamSlider("DAMPING", "${params.damp.roundToInt()}Hz", params.damp, 1200f..12000f, id.color) { v -> onUpdateParams { it.copy(damp = v) } }
                    }
                    EchoModuleId.REVERB2 -> {
                        FxParamSlider("STEREO WIDTH", "${params.width.roundToInt()}%", params.width, 0f..180f, id.color) { v -> onUpdateParams { it.copy(width = v) } }
                        FxParamSlider("TANK DECAY", "%.1fs".format(params.decay), params.decay, 1.0f..9.0f, id.color) { v -> onUpdateParams { it.copy(decay = v) } }
                        FxParamSlider("PRE-DELAY", "${params.preDelay.roundToInt()}ms", params.preDelay, 10f..220f, id.color) { v -> onUpdateParams { it.copy(preDelay = v) } }
                        FxParamSlider("SHIMMER", "${params.shimmer.roundToInt()}%", params.shimmer, 0f..100f, id.color) { v -> onUpdateParams { it.copy(shimmer = v) } }
                    }
                    EchoModuleId.TAPE -> {
                        FxParamSlider("STEREO SPREAD", "${params.spread.roundToInt()}%", params.spread, 0f..100f, id.color) { v -> onUpdateParams { it.copy(spread = v) } }
                        FxParamSlider("TAPE DELAY", "${params.timeMs.roundToInt()}ms", params.timeMs, 60f..1200f, id.color) { v -> onUpdateParams { it.copy(timeMs = v) } }
                        FxParamSlider("FEEDBACK", "${params.feedback.roundToInt()}%", params.feedback, 0f..82f, id.color) { v -> onUpdateParams { it.copy(feedback = v) } }
                        FxParamSlider("WOW / FLUTTER", "${params.wow.roundToInt()}%", params.wow, 0f..100f, id.color) { v -> onUpdateParams { it.copy(wow = v) } }
                        FxParamSlider("SATURATION", "${params.drive.roundToInt()}%", params.drive, 0f..100f, id.color) { v -> onUpdateParams { it.copy(drive = v) } }
                    }
                    EchoModuleId.TRANCE -> {
                        FxParamSlider("PING-PONG", "${params.pingPong.roundToInt()}%", params.pingPong, 0f..100f, id.color) { v -> onUpdateParams { it.copy(pingPong = v) } }
                        FxParamSlider("FEEDBACK", "${params.feedback.roundToInt()}%", params.feedback, 0f..78f, id.color) { v -> onUpdateParams { it.copy(feedback = v) } }
                        FxParamSlider("FILTER CUTOFF", "${params.filterHz.roundToInt()}Hz", params.filterHz, 600f..12000f, id.color) { v -> onUpdateParams { it.copy(filterHz = v) } }
                        FxParamSlider("RHYTHM GATE", "${params.gate.roundToInt()}%", params.gate, 0f..100f, id.color) { v -> onUpdateParams { it.copy(gate = v) } }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("SYNC DIV", color = Color(0xFFA5B1BF), fontSize = 7.sp, letterSpacing = 0.6.sp)
                            Text(params.div, color = id.color, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            FX_DIV_BEATS.keys.forEach { dv ->
                                val active = params.div == dv
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(24.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (active) id.color.copy(alpha = 0.22f) else Color(0xFF191F29))
                                        .border(1.dp, if (active) id.color else Color(0xFF303846), RoundedCornerShape(4.dp))
                                        .clickable { onUpdateParams { it.copy(div = dv) } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        dv,
                                        color = if (active) id.color else Color(0xFFAAB6C4),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 6.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FxMeterBar(label: String, level: Float, dbText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            label,
            color = Color(0xFF9AA7B6),
            fontWeight = FontWeight.Bold,
            fontSize = 7.5.sp,
            modifier = Modifier.width(24.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF1A202A))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(level.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF1FE0B0), Color(0xFFFFD23A), Color(0xFFFF4A4A))
                        )
                    )
            )
        }
        Text(
            dbText,
            color = Color(0xFFDCE5EF),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun FxFaderStrip(
    name: String,
    sub: String,
    value: Float,
    min: Float,
    max: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .border(width = 0.5.dp, color = Color(0xFF1F2530))
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, color = accent, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.6.sp)
        Text(sub, color = Color(0xFF7E8A98), fontSize = 5.5.sp, maxLines = 1)
        MetallicVerticalFader(
            value = value,
            min = min,
            max = max,
            accentColor = accent,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f)
        )
        Text(
            "${value.roundToInt()}%",
            color = Color(0xFFDCE5EF),
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 7.sp
        )
    }
}

@Composable
private fun FxParamSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFA5B1BF), fontSize = 7.sp, letterSpacing = 0.5.sp)
            Text(valueText, color = accent, fontFamily = JetBrainsMonoFontFamily, fontSize = 7.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0xFF232933)
            ),
            modifier = Modifier.height(22.dp)
        )
    }
}
