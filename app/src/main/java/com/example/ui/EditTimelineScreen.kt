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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StudioUiState
import com.example.audio.EDIT_PPS
import com.example.audio.EditClip
import com.example.audio.EditTrack
import com.example.audio.formatMmSs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioEditBg
import com.example.ui.theme.StudioEditLabel
import com.example.ui.theme.StudioEditLane
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanel2
import com.example.ui.theme.StudioPlayhead
import com.example.ui.theme.StudioText
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun EditTimelineScreen(
    uiState: StudioUiState,
    onHomeClick: () -> Unit,
    onAddTrack: () -> Unit,
    onDeleteTrack: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onSelectTrack: (String?) -> Unit,
    onSelectClip: (String, String) -> Unit,
    onClearSelection: () -> Unit,
    onSeek: (Double) -> Unit,
    onZoomChange: (Float) -> Unit,
    onMoveClip: (String, Double, Int?) -> Unit,
    onTrimClip: (String, Boolean, Double) -> Unit,
    onSnapshotDrag: () -> Unit,
    onSaveToHome: () -> Unit,
    onOpenAddMenu: () -> Unit,
    onCloseAddMenu: () -> Unit,
    onPickClips: () -> Unit,
    onPickVideo: () -> Unit,
    onRecordToggle: () -> Unit,
    onBpmClick: () -> Unit,
    onPlayPause: () -> Unit,
    onMonitorToggle: () -> Unit,
    onSplit: () -> Unit,
    onDeleteClip: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onUndo: () -> Unit,
    onOpenFx: () -> Unit,
    onOpenMixer: () -> Unit,
    onClipVolChange: (String, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val density = LocalDensity.current
    val labelWidthDp = 56.dp
    val labelWidthPx = with(density) { labelWidthDp.toPx() }
    val rowHeightDp = 46.dp
    val masterHeightDp = 56.dp
    val rowHeightPx = with(density) { rowHeightDp.toPx() }
    val spb = 60.0 / uiState.bpm.coerceIn(40, 240)
    val barSec = 4.0 * spb
    var menuForTrackId by remember { mutableStateOf<String?>(null) }

    val pulse by rememberInfiniteTransition(label = "eRecPulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "pulse"
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Main Edit Screen Card
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(StudioEditBg)
                .border(1.dp, StudioBorder, RoundedCornerShape(bottomStart = 6.dp))
                .clip(RoundedCornerShape(bottomStart = 6.dp))
        ) {
            // Edit Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(Brush.verticalGradient(listOf(StudioPanel2, Color(0xFF16161A))))
                    .border(width = 1.dp, color = StudioBorder)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onHomeClick, modifier = Modifier.testTag("edit_home_btn")) {
                    Icon(Icons.Filled.Home, contentDescription = "Home", tint = StudioText, modifier = Modifier.size(18.dp))
                }
                Text(
                    "EDIT",
                    color = StudioOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp
                )
                ConsoleActionButton(
                    text = "+ TRACK",
                    borderColor = StudioOrange,
                    onClick = onAddTrack,
                    testTag = "edit_add_track_btn"
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    formatMmSs(uiState.editPositionSec),
                    color = StudioMuted,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.5.sp
                )
                ConsoleActionButton(
                    text = "−",
                    borderColor = StudioBorderLight,
                    textColor = StudioText,
                    onClick = { onZoomChange(uiState.editZoom / 1.35f) },
                    testTag = "edit_zoom_out"
                )
                ConsoleActionButton(
                    text = "+",
                    borderColor = StudioBorderLight,
                    textColor = StudioText,
                    onClick = { onZoomChange(uiState.editZoom * 1.35f) },
                    testTag = "edit_zoom_in"
                )
                ConsoleActionButton(
                    text = "SAVE",
                    borderColor = StudioOrange,
                    filled = true,
                    onClick = onSaveToHome,
                    testTag = "edit_save_btn"
                )
            }

            // Timeline Area
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val viewportW = with(density) { maxWidth.toPx() }
                val totalSec = uiState.editDurationSec + barSec * 4.0
                val laneW = max(viewportW - labelWidthPx, (totalSec * uiState.editZoom).toFloat())
                val laneWDp = with(density) { laneW.toDp() }
                val gridPx = (barSec * uiState.editZoom).toFloat().coerceAtLeast(16f)

                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                    ) {
                        // Bar Ruler Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .background(StudioEditLabel)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(labelWidthDp)
                                    .fillMaxHeight()
                                    .border(0.5.dp, Color(0xFF1B1F23))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .horizontalScroll(hScroll)
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .width(laneWDp)
                                        .fillMaxHeight()
                                        .pointerInput(uiState.editZoom) {
                                            detectTapGestures { offset ->
                                                onSeek((offset.x / uiState.editZoom).toDouble())
                                            }
                                        }
                                        .pointerInput(uiState.editZoom) {
                                            detectHorizontalDragGestures { change, _ ->
                                                change.consume()
                                                onSeek((change.position.x / uiState.editZoom).toDouble())
                                            }
                                        }
                                ) {
                                    val barPx = (barSec * uiState.editZoom).toFloat().coerceAtLeast(8f)
                                    val every = max(1, kotlin.math.ceil(50f / barPx).toInt())
                                    val textPaint = android.graphics.Paint().apply {
                                        color = android.graphics.Color.rgb(170, 178, 187)
                                        textSize = 9.dp.toPx()
                                        isAntiAlias = true
                                    }
                                    var bar = 0
                                    while (bar * barPx < size.width) {
                                        val x = bar * barPx
                                        drawLine(
                                            Color(0xFF4A525B),
                                            Offset(x, 0f),
                                            Offset(x, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "${bar + 1}",
                                            x + 4.dp.toPx(),
                                            size.height - 6.dp.toPx(),
                                            textPaint
                                        )
                                        bar += every
                                    }
                                }
                            }
                        }

                        // MASTER Waveform Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(masterHeightDp)
                                .border(0.5.dp, Color(0xFF20252A))
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(labelWidthDp)
                                    .fillMaxHeight()
                                    .background(Color(0xFF3A1315))
                                    .border(1.dp, Color(0xFFFF3B3B).copy(alpha = 0.4f)),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Filled.GraphicEq,
                                    contentDescription = "Master",
                                    tint = StudioPlayhead,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    "MASTER",
                                    color = StudioPlayhead,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 6.5.sp,
                                    letterSpacing = 0.4.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .horizontalScroll(hScroll)
                            ) {
                                MasterWaveformLane(
                                    tracks = uiState.tracks,
                                    zoom = uiState.editZoom,
                                    laneWidthPx = laneW,
                                    gridPx = gridPx,
                                    modifier = Modifier
                                        .width(laneWDp)
                                        .fillMaxHeight()
                                        .background(Color.Black)
                                        .pointerInput(uiState.editZoom) {
                                            detectTapGestures { offset ->
                                                onClearSelection()
                                                onSeek((offset.x / uiState.editZoom).toDouble())
                                            }
                                        }
                                )
                            }
                        }

                        // Track Rows
                        uiState.tracks.forEachIndexed { rowIndex, track ->
                            val isSelected = uiState.selectedTrackId == track.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeightDp)
                                    .border(0.5.dp, Color(0xFF20252A))
                            ) {
                                // Track Header Label
                                Box(
                                    modifier = Modifier
                                        .width(labelWidthDp)
                                        .fillMaxHeight()
                                        .alpha(if (track.mute) 0.35f else 1f)
                                        .background(if (isSelected) track.color else StudioEditLabel)
                                        .border(0.5.dp, Color(0xFF1B1F23))
                                        .combinedClickable(
                                            onClick = { onSelectTrack(track.id) },
                                            onLongClick = { menuForTrackId = track.id }
                                        )
                                ) {
                                    Text(
                                        "${rowIndex + 1}",
                                        color = if (isSelected) Color(0xFF1B2A10) else track.color,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.5.sp,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = 4.dp, top = 2.dp)
                                    )
                                    Icon(
                                        Icons.Filled.GraphicEq,
                                        contentDescription = "Track ${rowIndex + 1}",
                                        tint = if (isSelected) Color(0xFF1B2A10) else track.color,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .align(Alignment.Center)
                                    )
                                    // Mute strip on right edge
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .width(14.dp)
                                            .fillMaxHeight()
                                            .clickable { onToggleMute(track.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (isSelected) Color(0xFF1B2A10) else track.color)
                                        )
                                    }
                                }

                                // Track Lane with Clips
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(StudioEditLane)
                                        .horizontalScroll(hScroll)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(laneWDp)
                                            .fillMaxHeight()
                                            .pointerInput(uiState.editZoom) {
                                                detectTapGestures { offset ->
                                                    onClearSelection()
                                                    onSeek((offset.x / uiState.editZoom).toDouble())
                                                }
                                            }
                                    ) {
                                        // Grid lines
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            var gx = 0f
                                            while (gx < size.width) {
                                                drawLine(
                                                    Color.Black.copy(alpha = 0.22f),
                                                    Offset(gx, 0f),
                                                    Offset(gx, size.height),
                                                    strokeWidth = 1f
                                                )
                                                gx += gridPx
                                            }
                                        }

                                        // Audio Clips
                                        track.clips.forEach { clip ->
                                            val clipSelected = uiState.selectedClipId == clip.id
                                            EditClipBlock(
                                                clip = clip,
                                                track = track,
                                                rowIndex = rowIndex,
                                                rowHeightPx = rowHeightPx,
                                                zoom = uiState.editZoom,
                                                selected = clipSelected,
                                                onSelect = { onSelectClip(track.id, clip.id) },
                                                onDragStart = onSnapshotDrag,
                                                onMove = { newStart, targetRow ->
                                                    onMoveClip(clip.id, newStart, targetRow)
                                                },
                                                onTrim = { isLeft, delta ->
                                                    onTrimClip(clip.id, isLeft, delta)
                                                }
                                            )
                                        }

                                        // Live Recording preview clip
                                        if (uiState.isRecordingEdit && uiState.liveEditTrackIndex == rowIndex && uiState.liveEditPeaks.isNotEmpty()) {
                                            val recDur = uiState.liveEditPeaks.size.toDouble() / EDIT_PPS
                                            val rx = with(density) { (uiState.liveEditStartSec * uiState.editZoom).toFloat().toDp() }
                                            val rw = with(density) { max(8f, (recDur * uiState.editZoom).toFloat()).toDp() }
                                            Canvas(
                                                modifier = Modifier
                                                    .offset(x = rx, y = 2.dp)
                                                    .width(rw)
                                                    .height(rowHeightDp - 4.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(Color(0x33FF4D4D))
                                                    .border(1.dp, Color(0xFFFF4D4D), RoundedCornerShape(3.dp))
                                            ) {
                                                val pks = uiState.liveEditPeaks
                                                val n = pks.size
                                                val mid = size.height * 0.5f
                                                var x = 0f
                                                while (x < size.width) {
                                                    val idx = min(n - 1, ((x / size.width) * n).toInt())
                                                    val a = min(size.height * 0.44f, pks[idx] * size.height * 0.8f + 2f)
                                                    drawLine(Color(0xFFFF6B6B), Offset(x, mid - a), Offset(x, mid + a), strokeWidth = 1.5f)
                                                    x += 2f
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // "+" Add Button Row
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onOpenAddMenu() }
                                    .testTag("edit_plus_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFC3C8D6)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = "Add to Timeline",
                                        tint = Color(0xFF2B3036),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Empty message
                    if (uiState.tracks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = labelWidthDp, top = 80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "+ ADD AUDIO TO BEGIN",
                                color = Color(0xFF6A737C),
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 1.5.sp
                            )
                        }
                    }

                    // Edit Playhead
                    val headX = (uiState.editPositionSec * uiState.editZoom).toFloat() - hScroll.value + labelWidthPx
                    if (headX >= labelWidthPx - 10f && headX <= viewportW + 20f) {
                        val headXDp = with(density) { headX.toDp() }
                        Box(
                            modifier = Modifier
                                .offset(x = headXDp)
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(StudioPlayhead)
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = headXDp - 6.dp, y = 2.dp)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .pointerInput(uiState.editZoom) {
                                    detectHorizontalDragGestures { change, drag ->
                                        change.consume()
                                        onSeek((uiState.editPositionSec + drag / uiState.editZoom).coerceAtLeast(0.0))
                                    }
                                }
                        )
                    }

                    // Track Delete Context Popup
                    menuForTrackId?.let { tid ->
                        val tIdx = uiState.tracks.indexOfFirst { it.id == tid }
                        if (tIdx >= 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.4f))
                                    .clickable { menuForTrackId = null },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF3A1212))
                                        .border(1.dp, Color(0xFFFF4D4D), RoundedCornerShape(8.dp))
                                        .clickable {
                                            onDeleteTrack(tid)
                                            menuForTrackId = null
                                        }
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        "DELETE TRACK ${tIdx + 1}",
                                        color = Color(0xFFFF7777),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 0.8.sp
                                    )
                                }
                            }
                        }
                    }

                    // Add Menu Overlay
                    if (uiState.showAddMenu) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.72f))
                                .clickable { onCloseAddMenu() },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                modifier = Modifier
                                    .width(300.dp)
                                    .border(1.dp, StudioOrange, RoundedCornerShape(10.dp))
                                    .clickable(enabled = false) {},
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF22262D)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "ADD TO TIMELINE",
                                            color = StudioOrange,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            letterSpacing = 1.4.sp
                                        )
                                        IconButton(onClick = onCloseAddMenu) {
                                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    AddMenuOption(
                                        icon = Icons.Filled.MusicNote,
                                        title = "1. AUDIO CLIP",
                                        subtitle = "MP3, WAV, M4A, AAC, FLAC, OGG",
                                        onClick = { onCloseAddMenu(); onPickClips() }
                                    )
                                    AddMenuOption(
                                        icon = Icons.Filled.VideoLibrary,
                                        title = "2. VIDEO TO AUDIO",
                                        subtitle = "Extract clean audio from any video",
                                        onClick = { onCloseAddMenu(); onPickVideo() }
                                    )
                                    AddMenuOption(
                                        icon = Icons.Filled.Mic,
                                        title = "3. RECORDING",
                                        subtitle = "Record from the microphone",
                                        onClick = { onCloseAddMenu(); onRecordToggle() }
                                    )
                                    AddMenuOption(
                                        icon = Icons.Filled.ViewAgenda,
                                        title = "4. EMPTY TRACK",
                                        subtitle = "A new track with no audio",
                                        onClick = { onCloseAddMenu(); onAddTrack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Edit Transport Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(Brush.verticalGradient(listOf(StudioPanel, Color(0xFF131316))))
                    .border(width = 1.dp, color = StudioBorder),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onBpmClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${uiState.bpm} BPM",
                        color = StudioOrange,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp
                    )
                }
                IconButton(onClick = { onSeek(0.0) }) {
                    Icon(Icons.Filled.FastRewind, contentDescription = "Rewind", tint = Color(0xFFAAAAAA), modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onPlayPause() }
                        .testTag("edit_play_btn"),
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
                    onClick = onRecordToggle,
                    modifier = Modifier.alpha(if (uiState.isRecordingEdit) pulse else 1f)
                ) {
                    Icon(Icons.Filled.FiberManualRecord, contentDescription = "Record", tint = Color(0xFFFF4D4D), modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onMonitorToggle) {
                    Icon(
                        Icons.Filled.Headphones,
                        contentDescription = "Monitor",
                        tint = if (uiState.monitorOn) StudioMint else Color(0xFFAAAAAA),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Bottom Editing Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolButton("SPLIT", Icons.Filled.ContentCut, onClick = onSplit, testTag = "tool_split")
            ToolButton("DELETE", Icons.Filled.Delete, tint = Color(0xFFFF7777), onClick = onDeleteClip, testTag = "tool_delete")
            ToolButton("COPY", Icons.Filled.ContentCopy, onClick = onCopy, testTag = "tool_copy")
            ToolButton("PASTE", Icons.Filled.ContentPaste, onClick = onPaste, testTag = "tool_paste")
            ToolButton("UNDO", Icons.AutoMirrored.Filled.Undo, onClick = onUndo, testTag = "tool_undo")
            ToolButton("FX RACK", Icons.Filled.Equalizer, onClick = onOpenFx, testTag = "tool_fx")
            ToolButton("MIXER", Icons.Filled.Tune, onClick = onOpenMixer, testTag = "tool_mixer")

            // Clip Volume Slider
            val selClip = uiState.selectedClip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp)
            ) {
                Text("VOL", color = StudioMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = selClip?.volume ?: 1f,
                    onValueChange = { v -> selClip?.let { onClipVolChange(it.id, v) } },
                    valueRange = 0f..2f,
                    enabled = selClip != null,
                    colors = SliderDefaults.colors(
                        thumbColor = StudioOrange,
                        activeTrackColor = StudioOrange,
                        inactiveTrackColor = StudioBorder
                    ),
                    modifier = Modifier.width(86.dp)
                )
            }
        }
    }
}

@Composable
private fun MasterWaveformLane(
    tracks: List<EditTrack>,
    zoom: Float,
    laneWidthPx: Float,
    gridPx: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val mid = h * 0.5f
        val amp = h * 0.4f

        var gx = 0f
        while (gx < w) {
            drawLine(Color.White.copy(alpha = 0.06f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += gridPx
        }

        val step = 4f
        val k = (laneWidthPx / zoom) / max(1f, w)
        val path = Path()
        var started = false
        var x = 0f
        while (x <= w) {
            val a = floor(x * k * EDIT_PPS).toInt()
            val b = max(a, floor((x + step) * k * EDIT_PPS).toInt())
            var v = 0f
            for (tr in tracks) {
                if (tr.mute) continue
                for (c in tr.clips) {
                    val sg = c.peaks.signed
                    val o = floor((c.startSec - c.offsetSec) * EDIT_PPS).toInt()
                    val i0 = floor(c.offsetSec * EDIT_PPS).toInt().coerceIn(0, sg.size)
                    val i1 = min(sg.size, floor((c.offsetSec + c.lengthSec) * EDIT_PPS).toInt())
                    var best = 0f
                    val from = max(i0, a - o)
                    val to = min(i1 - 1, b - o)
                    for (i in from..to) {
                        if (abs(sg[i]) > abs(best)) best = sg[i]
                    }
                    v += best * c.volume
                }
            }
            val py = mid - v.coerceIn(-1f, 1f) * amp
            if (!started) {
                path.moveTo(x, py); started = true
            } else {
                path.lineTo(x, py)
            }
            x += step
        }
        drawPath(
            path = path,
            color = Color.White,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun EditClipBlock(
    clip: EditClip,
    track: EditTrack,
    rowIndex: Int,
    rowHeightPx: Float,
    zoom: Float,
    selected: Boolean,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onMove: (Double, Int?) -> Unit,
    onTrim: (Boolean, Double) -> Unit
) {
    val density = LocalDensity.current
    val leftDp = with(density) { (clip.startSec * zoom).toFloat().toDp() }
    val widthDp = with(density) { max(12f, (clip.lengthSec * zoom).toFloat()).toDp() }

    Box(
        modifier = Modifier
            .offset(x = leftDp, y = 2.dp)
            .width(widthDp)
            .height(42.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(track.color)
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) Color.White else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
            .pointerInput(clip.id) {
                detectTapGestures { onSelect() }
            }
            .pointerInput(clip.id, zoom, rowIndex) {
                detectDragGestures(
                    onDragStart = {
                        onSelect()
                        onDragStart()
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        val dSec = (drag.x / zoom).toDouble()
                        val rowDelta = if (abs(drag.y) > rowHeightPx * 0.4f) {
                            if (drag.y > 0) 1 else -1
                        } else 0
                        onMove((clip.startSec + dSec).coerceAtLeast(0.0), rowIndex + rowDelta)
                    }
                )
            }
    ) {
        // Clip waveform
        Canvas(modifier = Modifier.fillMaxSize()) {
            val env = clip.peaks.envelope
            val n = env.size
            if (n == 0) return@Canvas
            val a0 = floor(clip.offsetSec * EDIT_PPS).toInt()
            val nn = max(1, floor(clip.lengthSec * EDIT_PPS).toInt())
            val mid = size.height * 0.62f
            var x = 0f
            while (x < size.width) {
                val i = min(n - 1, (a0 + (x / size.width) * nn).toInt().coerceAtLeast(0))
                val a = max(1f, min(size.height * 0.36f, env[i] * size.height * 0.32f * clip.volume))
                drawLine(Color(0x66000000), Offset(x, mid - a), Offset(x, mid + a), strokeWidth = 1.5f)
                x += 2f
            }
        }
        // Clip title
        Text(
            text = clip.name,
            color = Color(0xFF1B2A10),
            fontWeight = FontWeight.Bold,
            fontSize = 8.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = if (selected) 16.dp else 5.dp, end = if (selected) 16.dp else 4.dp, top = 2.dp)
        )
        // Left & Right Trim Handles
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(12.dp)
                    .fillMaxHeight()
                    .background(Color.White)
                    .pointerInput(clip.id, zoom) {
                        detectHorizontalDragGestures(
                            onDragStart = { onDragStart() },
                            onHorizontalDrag = { change, drag ->
                                change.consume()
                                onTrim(true, (drag / zoom).toDouble())
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.width(2.dp).height(16.dp).background(Color(0xFF6B7280)))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(12.dp)
                    .fillMaxHeight()
                    .background(Color.White)
                    .pointerInput(clip.id, zoom) {
                        detectHorizontalDragGestures(
                            onDragStart = { onDragStart() },
                            onHorizontalDrag = { change, drag ->
                                change.consume()
                                onTrim(false, (drag / zoom).toDouble())
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.width(2.dp).height(16.dp).background(Color(0xFF6B7280)))
            }
        }
    }
}

@Composable
private fun AddMenuOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2A2F37))
            .border(1.dp, StudioBorderLight, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = title, tint = StudioOrange, modifier = Modifier.size(20.dp))
        Column {
            Text(title, color = Color(0xFFE6E6EC), fontWeight = FontWeight.Bold, fontSize = 9.5.sp, letterSpacing = 0.6.sp)
            Text(subtitle, color = StudioMuted, fontSize = 7.5.sp)
        }
    }
}

@Composable
private fun ToolButton(
    label: String,
    icon: ImageVector,
    tint: Color = Color(0xFFCFCFD8),
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(46.dp)
            .height(42.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(StudioPanel2)
            .border(1.dp, StudioBorder, RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = tint, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.4.sp, maxLines = 1)
    }
}
