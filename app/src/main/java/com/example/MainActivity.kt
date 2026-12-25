package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.StudioPage
import com.example.ui.AudioExportOverlay
import com.example.ui.BpmPopupCard
import com.example.ui.ChannelRackSidebar
import com.example.ui.EditTimelineScreen
import com.example.ui.FlFxRackScreen
import com.example.ui.HomePlaylistScreen
import com.example.ui.ProMixerScreen
import com.example.ui.StudioNavRail
import com.example.ui.StudioToast
import com.example.ui.StudioVuMeter
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioTeal

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MusicStudioProApp()
            }
        }
    }
}

@Composable
fun MusicStudioProApp(vm: StudioViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val meterState by vm.meterState.collectAsStateWithLifecycle()
    val activeFxMeter by vm.activeFxMeter.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Zero-permission SAF Audio + Video Pickers (also supports selecting videos directly)
    val homeAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importHomeAudio(uri)
    }

    val editClipsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.importEditAudio(uris)
    }

    // Zero-permission Android Photo Picker for dedicated Video -> Audio extraction
    val homeVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importHomeAudio(uri)
    }

    val editVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importEditAudio(listOf(uri))
    }

    // Runtime Microphone Permission Launcher
    val pendingRecTarget = remember { mutableStateOf(false) }
    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingRecTarget.value) vm.toggleEditRecord() else vm.toggleHomeRecord()
        } else {
            vm.showToast("MICROPHONE PERMISSION REQUIRED")
        }
    }

    fun requestRecord(isEdit: Boolean) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (isEdit) vm.toggleEditRecord() else vm.toggleHomeRecord()
        } else {
            pendingRecTarget.value = isEdit
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Back navigation from overlays and secondary studio pages
    BackHandler(enabled = uiState.showFxMenu || (uiState.page != StudioPage.HOME && !uiState.exportState.visible)) {
        when {
            uiState.showFxMenu -> vm.closeFxMenu()
            uiState.page != StudioPage.HOME -> vm.navigate(StudioPage.HOME)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left FL-style Channel Rack Sidebar (Import Audio, Video->Audio, Master Rotary Knobs + Vertical Fader, FX Chain)
            ChannelRackSidebar(
                uiState = uiState,
                onImportClick = { homeAudioPicker.launch(arrayOf("audio/*", "video/*")) },
                onPickVideoClick = {
                    homeVideoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onNewProjectClick = { vm.onNewProjectTap() },
                onMasterChange = { vm.updateMasterChannel(it) },
                onOpenFxMenu = { vm.openFxMenu() },
                onOpenFxSlot = { vm.openFxSlot(it) }
            )

            // Main Stage: 5-icon Pro Rail + Left VU + Centered 16:9 Studio Box + Right VU
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(end = 6.dp, top = 3.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StudioNavRail(
                    currentPage = uiState.page,
                    activeFxCount = uiState.fxSlots.count { it.enabled },
                    onNavigate = { vm.navigate(it) },
                    onOpenExport = { vm.openAudioExportOptions() }
                )

                // Left Stereo VU Meter
                StudioVuMeter(
                    level = meterState.leftLevel,
                    peak = meterState.leftPeak,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                )

                // Centered 16:9 Pro Studio Frame (every page opens cleanly inside this 16:9 box)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(Color(0xFF06060A)),
                    contentAlignment = Alignment.Center
                ) {
                    val targetW = min(maxWidth, maxHeight * (16f / 9f))
                    val targetH = targetW * (9f / 16f)

                    Box(
                        modifier = Modifier
                            .width(targetW)
                            .height(targetH)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.4.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color(0xFF3E4A5C),
                                        StudioOrange.copy(alpha = 0.7f),
                                        StudioTeal.copy(alpha = 0.55f)
                                    )
                                ),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .background(Color(0xFF0D0F14))
                    ) {
                        when (uiState.page) {
                            StudioPage.HOME -> HomePlaylistScreen(
                                uiState = uiState,
                                onZoomChange = { vm.setHomeZoom(it) },
                                onFitZoom = { vm.fitHomeZoom(it) },
                                onExportClick = { vm.openAudioExportOptions() },
                                onSeek = { vm.seekHome(it) },
                                onBandListenToggle = { vm.setHomeListenBand(it) },
                                onOpenMixer = { vm.navigate(StudioPage.MIXER) },
                                onBpmClick = { vm.toggleBpmPopup() },
                                onPlayPause = { vm.toggleHomePlay() },
                                onRecord = { requestRecord(isEdit = false) },
                                onMonitorToggle = { vm.toggleMonitor() }
                            )

                            StudioPage.EDIT -> EditTimelineScreen(
                                uiState = uiState,
                                onHomeClick = { vm.navigate(StudioPage.HOME) },
                                onAddTrack = { vm.addEmptyTrack() },
                                onDeleteTrack = { vm.deleteTrack(it) },
                                onToggleMute = { vm.toggleTrackMute(it) },
                                onSelectTrack = { vm.selectTrack(it) },
                                onSelectClip = { tid, cid -> vm.selectClip(tid, cid) },
                                onClearSelection = { vm.clearEditSelection() },
                                onSeek = { vm.seekEdit(it) },
                                onZoomChange = { vm.setEditZoom(it) },
                                onMoveClip = { cid, start, targetRow -> vm.moveClip(cid, start, targetRow) },
                                onTrimClip = { cid, isLeft, delta -> vm.trimClip(cid, isLeft, delta) },
                                onSnapshotDrag = { vm.snapshotForDrag() },
                                onSaveToHome = { vm.saveEditToHome() },
                                onOpenAddMenu = { vm.setShowAddMenu(true) },
                                onCloseAddMenu = { vm.setShowAddMenu(false) },
                                onPickClips = { editClipsPicker.launch(arrayOf("audio/*", "video/*")) },
                                onPickVideo = {
                                    editVideoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                },
                                onRecordToggle = { requestRecord(isEdit = true) },
                                onBpmClick = { vm.toggleBpmPopup() },
                                onPlayPause = { vm.toggleEditPlay() },
                                onMonitorToggle = { vm.toggleMonitor() },
                                onSplit = { vm.splitSelectedClip() },
                                onDeleteClip = { vm.deleteSelectedClip() },
                                onCopy = { vm.copySelectedClip() },
                                onPaste = { vm.pasteClip() },
                                onUndo = { vm.undoEdit() },
                                onOpenFx = { vm.navigate(StudioPage.FX) },
                                onOpenMixer = { vm.navigate(StudioPage.MIXER) },
                                onClipVolChange = { cid, vol -> vm.setClipVolume(cid, vol) }
                            )

                            StudioPage.FX -> FlFxRackScreen(
                                uiState = uiState,
                                activeMeter = activeFxMeter,
                                onOpenMenu = { vm.openFxMenu() },
                                onCloseMenu = { vm.closeFxMenu() },
                                onAddModule = { vm.addFxModule(it) },
                                onPasteModule = { vm.pasteFxSlot() },
                                onSelectSlot = { vm.selectFxSlot(it) },
                                onToggleSlot = { vm.toggleFxSlot(it) },
                                onDeleteSlot = { vm.deleteFxSlot(it) },
                                onMoveSlot = { id, delta -> vm.moveFxSlot(id, delta) },
                                onCopySlot = { vm.copyFxSlot(it) },
                                onUpdateSlot = { vm.updateFxSlot(it) },
                                onResetSlot = { vm.resetFxSlot(it) },
                                onCloseRack = { vm.navigate(StudioPage.HOME) },
                                onRewind = { vm.rewindActive() },
                                onPlayPause = { vm.toggleActivePlay() },
                                onStop = { vm.stopActivePlayback() }
                            )

                            StudioPage.MIXER -> ProMixerScreen(
                                uiState = uiState,
                                meterState = meterState,
                                onToggleMixerOn = { vm.toggleMixerOn() },
                                onReset = { vm.resetMixer() },
                                onDone = { vm.navigate(StudioPage.HOME) },
                                onOpenFxRack = { vm.navigate(StudioPage.FX) },
                                onMasterChange = { vm.updateMasterChannel(it) },
                                onTrackLevelChange = { tid, lv -> vm.setTrackLevel(tid, lv) },
                                onTrackPanChange = { tid, pan -> vm.setTrackPan(tid, pan) },
                                onTrackMuteToggle = { vm.toggleTrackMute(it) },
                                onTrackSoloToggle = { vm.toggleTrackSolo(it) },
                                onRewind = { vm.rewindActive() },
                                onPlayPause = { vm.toggleActivePlay() },
                                onStop = { vm.stopActivePlayback() }
                            )
                        }
                    }
                }

                // Right Stereo VU Meter
                StudioVuMeter(
                    level = meterState.rightLevel,
                    peak = meterState.rightPeak,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                )
            }
        }

        // BPM Metronome Popup
        if (uiState.showBpmPopup) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable { vm.toggleBpmPopup(false) },
                contentAlignment = Alignment.BottomCenter
            ) {
                BpmPopupCard(
                    bpm = uiState.bpm,
                    metronomeOn = uiState.metronomeOn,
                    onBpmChange = { vm.setBpm(it) },
                    onToggleMetronome = { vm.toggleMetronome() },
                    onDismiss = { vm.toggleBpmPopup(false) },
                    modifier = Modifier
                        .padding(bottom = 52.dp)
                        .clickable(enabled = false) {}
                )
            }
        }

        // Edited Audio Export Overlay (Options + Progress)
        AnimatedVisibility(
            visible = uiState.exportState.visible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AudioExportOverlay(
                state = uiState.exportState,
                activeFxCount = uiState.fxSlots.count { it.enabled },
                onSelectFormat = { vm.setExportFormat(it) },
                onToggleIncludeFx = { vm.toggleExportIncludeFx() },
                onToggleNormalize = { vm.toggleExportNormalize() },
                onStartExport = { vm.startAudioExport() },
                onCancelOrDone = { vm.onExportCancelOrDone() }
            )
        }

        // Floating Studio Toast
        AnimatedVisibility(
            visible = uiState.toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp)
        ) {
            uiState.toastMessage?.let { StudioToast(it) }
        }
    }
}
