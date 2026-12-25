package com.example.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StudioUiState
import com.example.audio.AnalysisResult
import com.example.audio.BandDef
import com.example.audio.BandPeaks
import com.example.audio.HOME_PPS
import com.example.audio.MasterChannelState
import com.example.audio.STUDIO_BANDS
import com.example.audio.StudioPage
import com.example.audio.formatMmSs
import com.example.audio.formatRulerTime
import com.example.audio.levelToDb
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SegmentBlockColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioCanvasBg
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDark
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanel2
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioPlayhead
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioRulerBg
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText
import com.example.ui.theme.StudioViolet
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun ChannelRackSidebar(
    uiState: StudioUiState,
    onImportClick: () -> Unit,
    onPickVideoClick: () -> Unit,
    onNewProjectClick: () -> Unit,
    onMasterChange: (MasterChannelState) -> Unit,
    onOpenFxMenu: () -> Unit,
    onOpenFxSlot: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val master = uiState.masterChannel
    val volDb = levelToDb(master.volumeLevel)

    Column(
        modifier = modifier
            .width(148.dp)
            .fillMaxHeight()
            .background(StudioPanel)
            .border(width = 1.dp, color = StudioBorder)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column {
            Text(
                text = "MUSIC STUDIO PRO",
                color = StudioOrange,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.0.sp,
                maxLines = 1
            )
            Text(
                text = "FL-STYLE FX STUDIO",
                color = StudioMuted,
                fontSize = 6.8.sp,
                letterSpacing = 0.6.sp,
                maxLines = 1
            )
        }
        HorizontalDivider(color = StudioBorder)

        // Import Audio Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioPanel2)
                .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp))
                .clickable { onImportClick() }
                .padding(vertical = 7.dp, horizontal = 4.dp)
                .testTag("import_audio_button"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Filled.CloudUpload,
                contentDescription = "Import Audio",
                tint = StudioOrange,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text("IMPORT AUDIO", color = StudioText, fontWeight = FontWeight.Bold, fontSize = 8.2.sp, letterSpacing = 0.5.sp)
            Text("MP3 • WAV • M4A • AAC", color = StudioMuted, fontSize = 6.sp, maxLines = 1)
        }

        // Dedicated Video -> Audio Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioTeal.copy(alpha = 0.14f))
                .border(1.dp, StudioTeal.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                .clickable { onPickVideoClick() }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("video_to_audio_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(Icons.Filled.VideoLibrary, contentDescription = "Video to Audio", tint = StudioTeal, modifier = Modifier.size(14.dp))
            Text("VIDEO → AUDIO", color = StudioTeal, fontWeight = FontWeight.Bold, fontSize = 7.5.sp)
        }

        Text(
            text = uiState.fileName,
            color = StudioOrange,
            fontSize = 7.8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        SidebarInfoRow("STATUS", uiState.statusText)
        SidebarInfoRow("LEN / POS", "${formatMmSs(uiState.homeDurationSec)} / ${formatMmSs(uiState.homePositionSec)}")
        SidebarInfoRow("BPM / FX", "${uiState.bpm} • ${uiState.fxSlots.count { it.enabled }} ON")

        HorizontalDivider(color = StudioBorder)

        // Master Volume Control (Rotary GAIN & PAN Knobs + Vertical Volume Fader)
        Text("MASTER CONTROL", color = StudioOrange, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.9.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StudioRotaryKnob(
                    value = master.inputGainKnob * 100f,
                    min = 20f,
                    max = 200f,
                    accentColor = StudioOrange,
                    size = 28.dp,
                    onValueChange = { onMasterChange(master.copy(inputGainKnob = (it / 100f).coerceIn(0.2f, 2f))) },
                    onDoubleTapReset = { onMasterChange(master.copy(inputGainKnob = 1f)) }
                )
                Text("GAIN", color = StudioMuted, fontSize = 6.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StudioRotaryKnob(
                    value = master.panKnob * 100f,
                    min = -100f,
                    max = 100f,
                    accentColor = StudioTeal,
                    size = 28.dp,
                    onValueChange = { onMasterChange(master.copy(panKnob = (it / 100f).coerceIn(-1f, 1f))) },
                    onDoubleTapReset = { onMasterChange(master.copy(panKnob = 0f)) }
                )
                Text("PAN", color = StudioMuted, fontSize = 6.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(92.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetallicVerticalFader(
                value = master.volumeLevel,
                min = 1f,
                max = 15f,
                accentColor = if (master.muted) StudioRed else StudioOrange,
                onValueChange = { onMasterChange(master.copy(volumeLevel = it.coerceIn(1f, 15f))) },
                onDoubleTapReset = { onMasterChange(master.copy(volumeLevel = 10f)) },
                modifier = Modifier.width(46.dp).fillMaxHeight()
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (master.muted) "MUTED" else "%+.1f dB".format(volDb),
                    color = if (master.muted) StudioRed else StudioTeal,
                    fontSize = 9.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (master.muted) StudioRed.copy(alpha = 0.25f) else StudioPanel2)
                        .border(1.dp, if (master.muted) StudioRed else StudioBorderLight, RoundedCornerShape(5.dp))
                        .clickable { onMasterChange(master.copy(muted = !master.muted)) }
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (master.muted) "UNMUTE" else "MUTE",
                        color = if (master.muted) StudioRed else StudioText,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        HorizontalDivider(color = StudioBorder)

        // FL FX Rack Quick Chain
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("FL FX RACK", color = StudioOrange, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = 0.9.sp)
            Text(
                "+ ADD",
                color = StudioTeal,
                fontWeight = FontWeight.Bold,
                fontSize = 7.5.sp,
                modifier = Modifier
                    .clickable { onOpenFxMenu() }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        if (uiState.fxSlots.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(StudioPanel2)
                    .border(1.dp, StudioBorder, RoundedCornerShape(5.dp))
                    .clickable { onOpenFxMenu() }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("TAP TO ADD FX (25)", color = StudioMuted, fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            uiState.fxSlots.take(5).forEach { slot ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (slot.enabled) slot.type.accent.copy(alpha = 0.14f) else StudioPanel2)
                        .border(1.dp, if (slot.enabled) slot.type.accent.copy(alpha = 0.55f) else StudioBorder, RoundedCornerShape(5.dp))
                        .clickable { onOpenFxSlot(slot.id) }
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (slot.enabled) slot.type.accent else StudioMuted))
                    Text(
                        slot.type.displayName,
                        color = if (slot.enabled) StudioText else StudioMuted,
                        fontSize = 7.2.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        HorizontalDivider(color = StudioBorder)

        // New Project Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioPanel2)
                .border(1.dp, StudioBorderLight, RoundedCornerShape(6.dp))
                .clickable { onNewProjectClick() }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("new_project_btn"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(Icons.Filled.Replay, contentDescription = "New Project", tint = StudioMuted, modifier = Modifier.size(13.dp))
            Text("NEW PROJECT", color = StudioMuted, fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SidebarInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = StudioMuted, fontSize = 7.5.sp, letterSpacing = 0.4.sp)
        Text(
            value,
            color = StudioOrange,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StudioNavRail(
    currentPage: StudioPage,
    activeFxCount: Int,
    onNavigate: (StudioPage) -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NavRailItem(Icons.Filled.Home, "HOME", StudioOrange, currentPage == StudioPage.HOME, false) { onNavigate(StudioPage.HOME) }
        NavRailItem(Icons.Filled.Edit, "EDIT", StudioOrange, currentPage == StudioPage.EDIT, false) { onNavigate(StudioPage.EDIT) }
        NavRailItem(Icons.Filled.Equalizer, "FX RACK", StudioTeal, currentPage == StudioPage.FX, activeFxCount > 0) { onNavigate(StudioPage.FX) }
        NavRailItem(Icons.Filled.Tune, "MIXER", StudioBlue, currentPage == StudioPage.MIXER, false) { onNavigate(StudioPage.MIXER) }
        NavRailItem(Icons.Filled.Download, "EXPORT", StudioMint, false, false) { onOpenExport() }
    }
}

@Composable
private fun NavRailItem(
    icon: ImageVector,
    label: String,
    accent: Color,
    active: Boolean,
    showDot: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(50.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else Color(0xFF14171E))
            .border(1.dp, if (active) accent else Color(0xFF282E3A), RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .testTag("nav_${label.lowercase().replace(" ", "_")}"),
        contentAlignment = Alignment.Center
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) accent else accent.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                label,
                color = if (active) Color.White else StudioText.copy(alpha = 0.85f),
                fontWeight = FontWeight.Bold,
                fontSize = 6.sp,
                letterSpacing = 0.3.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun HomePlaylistScreen(
    uiState: StudioUiState,
    onZoomChange: (Float) -> Unit,
    onFitZoom: (Float) -> Unit,
    onExportClick: () -> Unit,
    onSeek: (Double) -> Unit,
    onBandListenToggle: (Int) -> Unit,
    onOpenMixer: () -> Unit,
    onBpmClick: () -> Unit,
    onPlayPause: () -> Unit,
    onRecord: () -> Unit,
    onMonitorToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val labelWidthDp = 104.dp
    val labelWidthPx = with(density) { labelWidthDp.toPx() }
    val pulse by rememberInfiniteTransition(label = "recPulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "pulse"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioCanvasBg)
            .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
            .clip(RoundedCornerShape(bottomStart = 6.dp))
    ) {
        // Playlist Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(Brush.verticalGradient(listOf(StudioPanel2, Color(0xFF16161A))))
                .border(width = 1.dp, color = StudioBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "PLAYLIST",
                color = StudioText,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                "PINCH TO ZOOM",
                color = StudioMuted,
                fontSize = 7.5.sp
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onFitZoom(600f) }
                    .testTag("home_fit_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF222228))
                        .border(1.dp, StudioBorderLight, RoundedCornerShape(3.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("FIT", color = StudioOrange, fontWeight = FontWeight.Bold, fontSize = 8.sp)
                }
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onExportClick() }
                    .testTag("home_export_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(Brush.horizontalGradient(listOf(StudioOrange, StudioPink)))
                        .padding(horizontal = 9.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        "EXPORT AUDIO",
                        color = Color(0xFF1B1000),
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.sp,
                        letterSpacing = 0.6.sp
                    )
                }
            }
            Text("44.1kHz", color = StudioMuted, fontSize = 7.5.sp)
        }

        // 6-Band Waveform Timeline Area
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(uiState.homeZoom) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            onZoomChange(uiState.homeZoom * zoom)
                        }
                    }
                }
        ) {
            val viewportW = with(density) { maxWidth.toPx() }
            val laneAreaW = max(viewportW - labelWidthPx, (uiState.homeDurationSec * uiState.homeZoom).toFloat() + 40f)
            val laneAreaWDp = with(density) { laneAreaW.toDp() }
            val bandsData = uiState.liveHomeBands ?: uiState.analysis?.bands
            val isLive = uiState.isRecordingHome

            Box(modifier = Modifier.fillMaxSize()) {
                // Scrollable waveform lanes behind pinned labels
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(scrollState)
                ) {
                    // Time Ruler
                    Box(
                        modifier = Modifier
                            .padding(start = labelWidthDp)
                            .width(laneAreaWDp)
                            .height(18.dp)
                            .background(StudioRulerBg)
                            .border(width = 0.5.dp, color = StudioBorder)
                            .pointerInput(uiState.homeZoom, uiState.hasHomeBuffer) {
                                detectTapGestures { offset ->
                                    if (uiState.hasHomeBuffer) onSeek((offset.x / uiState.homeZoom).toDouble())
                                }
                            }
                            .pointerInput(uiState.homeZoom, uiState.hasHomeBuffer) {
                                detectHorizontalDragGestures { change, _ ->
                                    if (uiState.hasHomeBuffer) {
                                        change.consume()
                                        onSeek((change.position.x / uiState.homeZoom).toDouble())
                                    }
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stepPx = 100f
                            val textPaint = android.graphics.Paint().apply {
                                color = android.graphics.Color.rgb(138, 138, 150)
                                textSize = 8.dp.toPx()
                                isAntiAlias = true
                            }
                            var x = 0f
                            while (x < size.width) {
                                drawLine(
                                    color = StudioBorderLight,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                                for (k in 1..4) {
                                    val sx = x + k * 20f
                                    if (sx < size.width) {
                                        drawLine(
                                            color = Color.White.copy(alpha = 0.18f),
                                            start = Offset(sx, size.height - 4.dp.toPx()),
                                            end = Offset(sx, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    }
                                }
                                val tSec = (x / uiState.homeZoom).toDouble()
                                drawContext.canvas.nativeCanvas.drawText(
                                    formatRulerTime(tSec),
                                    x + 4.dp.toPx(),
                                    size.height - 5.dp.toPx(),
                                    textPaint
                                )
                                x += stepPx
                            }
                        }
                    }

                    // 6 Track Lanes
                    STUDIO_BANDS.forEachIndexed { idx, band ->
                        val peak = bandsData?.getOrNull(idx)
                        Box(
                            modifier = Modifier
                                .padding(start = labelWidthDp, top = 2.dp, bottom = 2.dp)
                                .width(laneAreaWDp)
                                .weight(1f)
                                .clip(RoundedCornerShape(7.dp))
                                .background(band.bg)
                                .border(1.dp, Color(0xFF23232B), RoundedCornerShape(7.dp))
                                .pointerInput(uiState.homeZoom, uiState.hasHomeBuffer) {
                                    detectTapGestures { offset ->
                                        if (uiState.hasHomeBuffer) {
                                            onSeek((offset.x / uiState.homeZoom).toDouble())
                                        }
                                    }
                                }
                        ) {
                            BandWaveformCanvas(
                                band = band,
                                peaks = peak,
                                analysis = uiState.analysis,
                                zoom = uiState.homeZoom,
                                isLive = isLive,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Glowing Studio Playhead
                val headX = (uiState.homePositionSec * uiState.homeZoom).toFloat() - scrollState.value + labelWidthPx
                if (headX >= labelWidthPx - 10f && headX <= viewportW + 20f) {
                    val headXDp = with(density) { headX.toDp() }
                    // Soft ambient vertical laser glow
                    Box(
                        modifier = Modifier
                            .offset(x = headXDp - 3.dp)
                            .width(8.dp)
                            .fillMaxHeight()
                            .background(StudioPlayhead.copy(alpha = 0.16f))
                    )
                    // Sharp center beam
                    Box(
                        modifier = Modifier
                            .offset(x = headXDp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(
                                Brush.verticalGradient(listOf(Color(0xFFFF6B6B), StudioPlayhead, Color(0xFFFF1F5A)))
                            )
                    )
                    // Sleek diamond head cap
                    Canvas(
                        modifier = Modifier
                            .offset(x = headXDp - 5.dp)
                            .size(width = 12.dp, height = 10.dp)
                    ) {
                        val p = Path().apply {
                            moveTo(size.width * 0.5f, 0f)
                            lineTo(size.width, size.height * 0.45f)
                            lineTo(size.width * 0.5f, size.height)
                            lineTo(0f, size.height * 0.45f)
                            close()
                        }
                        drawPath(p, Color(0xFFFF5252))
                    }
                    // Pill time badge
                    Box(
                        modifier = Modifier
                            .offset(x = headXDp + 5.dp, y = 20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(listOf(StudioPlayhead, Color(0xFFFF6B4A))))
                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    ) {
                        Text(
                            formatMmSs(uiState.homePositionSec),
                            color = Color.White,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 7.sp
                        )
                    }
                }

                // Pinned Left Labels Column
                Column(
                    modifier = Modifier
                        .width(labelWidthDp)
                        .fillMaxHeight()
                        .background(Color(0xFF09090C))
                ) {
                    Spacer(modifier = Modifier.height(18.dp))
                    STUDIO_BANDS.forEachIndexed { idx, band ->
                        val isSolo = uiState.homeListenBand == idx
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(band.color.copy(alpha = 0.14f))
                                    .border(1.5.dp, band.color, RoundedCornerShape(7.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}. ${band.name}",
                                    color = band.color,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 8.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .width(22.dp)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF15151A))
                                        .border(1.dp, if (isSolo) StudioOrange else StudioBorder, RoundedCornerShape(4.dp))
                                        .clickable { onBandListenToggle(idx) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.VolumeUp,
                                        contentDescription = "Listen ${band.name}",
                                        tint = if (isSolo) StudioOrange else Color(0xFFCFCFD8),
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF15151A))
                                        .border(1.dp, StudioBorder, RoundedCornerShape(4.dp))
                                        .clickable { onOpenMixer() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Tune,
                                        contentDescription = "Open Mixer",
                                        tint = Color(0xFFCFCFD8),
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Empty overlay
                if (!uiState.hasHomeBuffer && !uiState.isRecordingHome) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = labelWidthDp, top = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "IMPORT AUDIO TO BEGIN",
                            color = Color(0xFF55555F),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 1.5.sp
                        )
                    }
                }
            }
        }

        // Home Transport Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(Brush.verticalGradient(listOf(StudioPanel, Color(0xFF131316))))
                .border(width = 1.dp, color = StudioBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = uiState.statusText,
                color = StudioOrange,
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onBpmClick() }
                        .testTag("home_bpm_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${uiState.bpm} BPM",
                        color = StudioOrange,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.4.sp
                    )
                }
                IconButton(onClick = { onSeek(0.0) }, modifier = Modifier.testTag("home_rew_btn")) {
                    Icon(Icons.Filled.FastRewind, contentDescription = "Rewind", tint = Color(0xFFAAAAAA), modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onPlayPause() }
                        .testTag("home_play_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1F1F24))
                            .border(1.dp, StudioOrange, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (uiState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Play or Pause",
                            tint = StudioOrange,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onRecord,
                    modifier = Modifier
                        .alpha(if (uiState.isRecordingHome) pulse else 1f)
                        .testTag("home_rec_btn")
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (uiState.isRecordingHome) Color(0xFF4A1515) else Color.Transparent)
                            .border(
                                1.dp,
                                if (uiState.isRecordingHome) Color(0xFFFF4D4D) else Color.Transparent,
                                RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.FiberManualRecord,
                            contentDescription = "Record",
                            tint = Color(0xFFFF4D4D),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                IconButton(onClick = onMonitorToggle, modifier = Modifier.testTag("home_mon_btn")) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (uiState.monitorOn) Color(0xFF0F2B22) else Color.Transparent)
                            .border(
                                1.dp,
                                if (uiState.monitorOn) StudioMint else Color.Transparent,
                                RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Headphones,
                            contentDescription = "Headphone Monitor",
                            tint = if (uiState.monitorOn) StudioMint else Color(0xFFAAAAAA),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = "${formatMmSs(uiState.homePositionSec)} / ${formatMmSs(uiState.homeDurationSec)}",
                    color = StudioMuted,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun BandWaveformCanvas(
    band: BandDef,
    peaks: BandPeaks?,
    analysis: AnalysisResult?,
    zoom: Float,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val specBitmap = remember(analysis?.spectrogram) {
        analysis?.spectrogram?.asImageBitmap()
    }
    Canvas(modifier = modifier) {
        if (peaks == null || peaks.max.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val mid = h * 0.5f
        val amp = h * 0.43f
        val norm = 1f / max(peaks.globalMax, if (isLive) 0.02f else 1e-5f)
        val n = peaks.min.size
        val colStep = 2f
        val cols = (w / colStep).toInt().coerceAtLeast(1)

        if (isLive) {
            for (x in 0 until cols) {
                val px = x * colStep
                val c0 = floor((px / zoom) * HOME_PPS).toInt()
                if (c0 >= n) break
                val c1 = min(n, max(c0 + 1, floor(((px + colStep) / zoom) * HOME_PPS).toInt()))
                var lo = 0f; var hi = 0f
                for (c in c0 until c1) {
                    if (peaks.min[c] < lo) lo = peaks.min[c]
                    if (peaks.max[c] > hi) hi = peaks.max[c]
                }
                val topY = mid - min(1f, hi * norm) * amp
                val botY = mid - max(-1f, lo * norm) * amp
                drawLine(band.color, Offset(px, topY), Offset(px, max(topY + 1f, botY)), strokeWidth = 1.6f)
            }
            drawLine(band.color.copy(alpha = 0.45f), Offset(0f, mid), Offset(w, mid), strokeWidth = 1f)
            return@Canvas
        }

        // Subtle vertical studio timeline gridlines & center axis across every lane
        var gx = 0f
        while (gx < w) {
            val isMajor = ((gx / 100f).roundToInt() % 2 == 0)
            drawLine(
                color = Color.White.copy(alpha = if (isMajor) 0.06f else 0.025f),
                start = Offset(gx, 0f),
                end = Offset(gx, h),
                strokeWidth = 1f
            )
            gx += 50f
        }
        drawLine(
            color = band.color.copy(alpha = 0.14f),
            start = Offset(0f, mid),
            end = Offset(w, mid),
            strokeWidth = 1f
        )

        when (band.index) {
            0 -> { // MASTER: glossy cyan-indigo peak envelope + luminous white-blue RMS core
                val outerBrush = Brush.verticalGradient(
                    listOf(Color(0xFF38BDF8), Color(0xFF2563EB), Color(0xFF38BDF8))
                )
                val coreBrush = Brush.verticalGradient(
                    listOf(Color(0xFFBAE6FD), Color.White, Color(0xFFBAE6FD))
                )
                for (x in 0 until cols) {
                    val px = x * colStep
                    val c0 = floor((px / zoom) * HOME_PPS).toInt()
                    if (c0 >= n) break
                    val c1 = min(n, max(c0 + 1, floor(((px + colStep) / zoom) * HOME_PPS).toInt()))
                    var lo = 0f; var hi = 0f; var sq = 0f
                    for (c in c0 until c1) {
                        if (peaks.min[c] < lo) lo = peaks.min[c]
                        if (peaks.max[c] > hi) hi = peaks.max[c]
                        sq += peaks.rms[c] * peaks.rms[c]
                    }
                    val topY = mid - min(1f, hi * norm) * amp
                    val botY = mid - max(-1f, lo * norm) * amp
                    val core = min(1f, sqrt(sq / (c1 - c0)) * norm * 1.55f) * amp
                    drawLine(outerBrush, Offset(px, topY), Offset(px, max(topY + 1f, botY)), strokeWidth = colStep * 0.92f)
                    drawLine(coreBrush, Offset(px, mid - max(0.8f, core)), Offset(px, mid + max(0.8f, core)), strokeWidth = colStep * 0.85f)
                }
            }
            1 -> { // BASS: neon onset spikes with vertical glow halo
                analysis?.onsets?.forEach { onset ->
                    val ox = (onset.timeSec * zoom).toFloat()
                    if (ox > w + 4f) return@forEach
                    val hh = h * (0.34f + 0.56f * onset.strength)
                    val col = when {
                        onset.strength > 0.5f -> Color(0xFF2DE2C8)
                        onset.strength > 0.3f -> Color(0xFF38BDF8)
                        else -> Color(0xFFA855F7)
                    }
                    // Soft glow halo behind spike
                    drawRect(col.copy(alpha = 0.22f), Offset(ox - 4f, mid - hh * 0.52f), Size(8f, hh * 1.04f))
                    drawRect(col, Offset(ox - 1.4f, mid - hh * 0.5f), Size(2.8f, hh))
                }
            }
            2 -> { // TREBLE: frosted rounded PART blocks with pill labels & inner waveform
                val segs = analysis?.segments.orEmpty()
                val textPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    textSize = 8.dp.toPx()
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                segs.forEachIndexed { k, seg ->
                    val x0 = (seg.startSec * zoom).toFloat() + 2f
                    val x1 = (seg.endSec * zoom).toFloat() - 2f
                    if (x1 < 0f || x0 > w || x1 - x0 < 5f) return@forEachIndexed
                    val (c1, c2) = SegmentBlockColors[k % SegmentBlockColors.size]
                    val path = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                x0, 2f, x1, h - 2f, CornerRadius(8f, 8f)
                            )
                        )
                    }
                    clipPath(path) {
                        drawRect(
                            brush = Brush.verticalGradient(listOf(c1.copy(alpha = 0.90f), c1.copy(alpha = 0.48f))),
                            topLeft = Offset(x0, 2f),
                            size = Size(x1 - x0, h - 4f)
                        )
                        // Subtle top highlight stripe
                        drawRect(
                            color = Color.White.copy(alpha = 0.25f),
                            topLeft = Offset(x0, 2f),
                            size = Size(x1 - x0, 2.5f)
                        )
                        val base = h * 0.65f
                        val bAmp = h * 0.28f
                        var wx = x0
                        while (wx < x1) {
                            val c = floor((wx / zoom) * HOME_PPS).toInt()
                            if (c in 0 until n) {
                                val a = max(1f, min(1f, max(peaks.max[c], -peaks.min[c]) * norm * 0.95f) * bAmp)
                                drawLine(c2.copy(alpha = 0.90f), Offset(wx, base - a), Offset(wx, base + a), strokeWidth = 1.4f)
                            }
                            wx += 2f
                        }
                        if (x1 - x0 > 46f) {
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.35f),
                                topLeft = Offset(x0 + 4f, 4f),
                                size = Size(40.dp.toPx(), 11.dp.toPx()),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            drawContext.canvas.nativeCanvas.drawText("PART ${k + 1}", x0 + 7f, 12.dp.toPx(), textPaint)
                        }
                    }
                }
            }
            3 -> { // HIGH: FFT spectrogram heatmap
                if (specBitmap != null) {
                    val dstW = ((specBitmap.width / 40f) * zoom).toInt().coerceAtLeast(1)
                    drawImage(
                        image = specBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(specBitmap.width, specBitmap.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(dstW, h.toInt().coerceAtLeast(1))
                    )
                }
            }
            4 -> { // MID: sleek violet-rose symmetrical bars
                val midBrush = Brush.verticalGradient(
                    listOf(Color(0xFFC084FC), Color(0xFFFB7185), Color(0xFFC084FC))
                )
                for (x in 0 until cols) {
                    val px = x * colStep
                    val c0 = floor((px / zoom) * HOME_PPS).toInt()
                    if (c0 >= n) break
                    val c1 = min(n, max(c0 + 1, floor(((px + colStep) / zoom) * HOME_PPS).toInt()))
                    var lo = 0f; var hi = 0f
                    for (c in c0 until c1) {
                        if (peaks.min[c] < lo) lo = peaks.min[c]
                        if (peaks.max[c] > hi) hi = peaks.max[c]
                    }
                    val a = max(1.5f, max(hi, -lo) * norm * amp * 0.72f)
                    drawLine(midBrush, Offset(px, mid - a), Offset(px, mid + a), strokeWidth = 1.6f)
                }
            }
            5 -> { // NOISE: scattered amber dots + dashed centerline
                for (x in 0 until cols step 2) {
                    val px = x * colStep
                    val c0 = floor((px / zoom) * HOME_PPS).toInt()
                    if (c0 >= n) break
                    val c1 = min(n, max(c0 + 1, floor(((px + colStep) / zoom) * HOME_PPS).toInt()))
                    var lo = 0f; var hi = 0f; var sq = 0f
                    for (c in c0 until c1) {
                        if (peaks.min[c] < lo) lo = peaks.min[c]
                        if (peaks.max[c] > hi) hi = peaks.max[c]
                        sq += peaks.rms[c] * peaks.rms[c]
                    }
                    val a = max(3f, max(hi, -lo) * norm * amp)
                    val rmsN = min(1f, sqrt(sq / (c1 - c0)) * norm * 1.6f)
                    val dots = 1 + (rmsN * 5f).toInt()
                    for (k in 0 until dots) {
                        val q = sin(px * 12.9898f + k * 78.233f) * 43758.545f
                        val hFrac = q - floor(q)
                        val dy = (hFrac * 2f - 1f) * a
                        drawRect(band.color.copy(alpha = 0.72f), Offset(px, mid + dy), Size(2f, 2f))
                    }
                }
                drawLine(
                    color = band.color.copy(alpha = 0.35f),
                    start = Offset(0f, mid),
                    end = Offset(w, mid),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 8f))
                )
            }
        }
    }
}
