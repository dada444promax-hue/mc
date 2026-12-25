package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.min
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.StudioPage
import com.example.ui.AudioExportOverlay
import com.example.ui.BpmPopupCard
import com.example.ui.ChannelRackSidebar
import com.example.ui.EchoFxScreen
import com.example.ui.EditTimelineScreen
import com.example.ui.HomePlaylistScreen
import com.example.ui.MasterFaderPanel
import com.example.ui.ProEqScreen
import com.example.ui.ProMixerScreen
import com.example.ui.SpatialPanScreen
import com.example.ui.StudioNavRail
import com.example.ui.StudioToast
import com.example.ui.StudioVuMeter
import com.example.ui.VocalStudioScreen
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
    val context = LocalContext.current

    // Zero-permission SAF Audio Pickers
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

    // Runtime Microphone Permission Launcher
    var pendingRecTarget = rememberPendingRec()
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

    // Proper back navigation from overlays and secondary studio screens
    BackHandler(enabled = uiState.showMasterFaderPanel || (uiState.page != StudioPage.HOME && !uiState.exportState.visible)) {
        if (uiState.showMasterFaderPanel) {
            vm.closeMasterFaderPanel()
        } else {
            when (uiState.page) {
                StudioPage.ECHO -> {
                    if (uiState.echo.activeModule != null) vm.backToEchoMenu()
                    else vm.navigate(StudioPage.HOME)
                }
                StudioPage.VOCAL, StudioPage.MIXER, StudioPage.EQ, StudioPage.PAN, StudioPage.EDIT -> vm.navigate(StudioPage.HOME)
                StudioPage.HOME -> Unit
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Channel Rack Sidebar with FL Studio-style controls & Vocal Polish Icons
            ChannelRackSidebar(
                uiState = uiState,
                onImportClick = { homeAudioPicker.launch(arrayOf("audio/*")) },
                onNewProjectClick = { vm.onNewProjectTap() },
                onOpenFaderPanel = { vm.openMasterFaderPanel() },
                onOpenVocalStudio = { vm.navigate(StudioPage.VOCAL) },
                onToggleNoiseRemove = { vm.toggleNoiseRemove() },
                onToggleComp = { vm.toggleRackComp() },
                onToggleLimiter = { vm.toggleRackLimiter() },
                onToggleBassBoost = { vm.toggleRackBassBoost() },
                onToggleStereoEnhance = { vm.toggleRackStereoEnhance() },
                onToggleMute = { vm.toggleRackMute() },
                onQuickVocalWarm = { vm.toggleQuickVocalWarm() },
                onQuickVocalClarity = { vm.toggleQuickVocalClarity() },
                onQuickVocalDeEss = { vm.toggleQuickVocalDeEss() },
                onQuickVocalAir = { vm.toggleQuickVocalAir() },
                onNormalizeAudio = { vm.normalizeActiveAudio() },
                onFadeIn = { vm.fadeActiveAudio(true) },
                onFadeOut = { vm.fadeActiveAudio(false) },
                onApplyCleanNoise = { vm.applyCleanNoiseToActiveAudio() },
                onReverseAudio = { vm.reverseActiveAudio() }
            )

            // Main Stage: Expanded 2x5 Pro Rail + Left VU + Centered 16:9 Studio Box + Right VU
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
                    noiseRemoveOn = uiState.masterRack.noiseRemoveOn,
                    vocalOn = uiState.vocalState.on,
                    onNavigate = { vm.navigate(it) },
                    onToggleNoise = { vm.toggleNoiseRemove() },
                    onOpenFaders = { vm.openMasterFaderPanel() },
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

                // Centered 16:9 Pro Studio Frame (Every page opens cleanly inside this 16:9 box)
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
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 1.4.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        StudioTeal.copy(alpha = 0.55f),
                                        StudioOrange.copy(alpha = 0.65f),
                                        Color(0xFF5D4BFF).copy(alpha = 0.50f)
                                    )
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(Color(0xFF0B0C11))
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

                            StudioPage.VOCAL -> VocalStudioScreen(
                                uiState = uiState,
                                onToggleOn = { vm.toggleVocalOn() },
                                onSelectPreset = { vm.selectVocalPreset(it) },
                                onUpdateVocal = { vm.updateVocal(it) },
                                onReset = { vm.resetVocal() },
                                onApplyToAudio = { vm.applyVocalToActiveAudio() },
                                onDone = { vm.navigate(StudioPage.HOME) },
                                onRewind = { vm.seekHome(0.0) },
                                onPlayPause = { vm.toggleHomePlay() },
                                onStop = { vm.stopEditPlayback() }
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
                            onPickClips = { editClipsPicker.launch(arrayOf("audio/*")) },
                            onRecordToggle = { requestRecord(isEdit = true) },
                            onBpmClick = { vm.toggleBpmPopup() },
                            onPlayPause = { vm.toggleEditPlay() },
                            onMonitorToggle = { vm.toggleMonitor() },
                            onSplit = { vm.splitSelectedClip() },
                            onDeleteClip = { vm.deleteSelectedClip() },
                            onCopy = { vm.copySelectedClip() },
                            onPaste = { vm.pasteClip() },
                            onUndo = { vm.undoEdit() },
                            onOpenEq = { vm.navigate(StudioPage.EQ) },
                            onOpenMixer = { vm.navigate(StudioPage.MIXER) },
                            onClipVolChange = { cid, vol -> vm.setClipVolume(cid, vol) }
                        )

                        StudioPage.ECHO -> EchoFxScreen(
                            uiState = uiState,
                            meterState = meterState,
                            onOpenModule = { vm.openEchoModule(it) },
                            onBackToMenu = { vm.backToEchoMenu() },
                            onCloseToEdit = { vm.navigate(StudioPage.EDIT) },
                            onToggleOn = { vm.toggleActiveEchoOn() },
                            onReset = { vm.resetActiveEcho() },
                            onCancel = { vm.cancelActiveEcho() },
                            onUpdateParams = { vm.updateActiveEcho(it) },
                            onRewind = { vm.seekEdit(0.0) },
                            onPlayPause = { vm.toggleEditPlay() },
                            onStop = { vm.stopEditPlayback() }
                        )

                        StudioPage.MIXER -> ProMixerScreen(
                            uiState = uiState,
                            onToggleMixerOn = { vm.toggleMixerOn() },
                            onReset = { vm.resetMixer() },
                            onSave = { vm.saveMixer() },
                            onCancel = { vm.cancelMixer() },
                            onMasterChange = { vm.setMixerMaster(it) },
                            onTrackLevelChange = { tid, lv -> vm.setTrackLevel(tid, lv) },
                            onTrackSoloToggle = { vm.toggleTrackSolo(it) },
                            onRewind = { vm.seekEdit(0.0) },
                            onPlayPause = { vm.toggleEditPlay() },
                            onStop = { vm.stopEditPlayback() }
                        )

                        StudioPage.EQ -> ProEqScreen(
                            uiState = uiState,
                            onToggleEqOn = { vm.toggleEqOn() },
                            onFlat = { vm.flattenEq() },
                            onSave = { vm.saveEq() },
                            onCancel = { vm.cancelEq() },
                            onMasterChange = { vm.setEqMaster(it) },
                            onBandChange = { idx, db -> vm.setEqBand(idx, db) },
                            onRewind = { vm.seekEdit(0.0) },
                            onPlayPause = { vm.toggleEditPlay() },
                            onStop = { vm.stopEditPlayback() }
                        )

                        StudioPage.PAN -> SpatialPanScreen(
                            uiState = uiState,
                            onTogglePanOn = { vm.togglePanOn() },
                            onReset = { vm.resetPan() },
                            onSave = { vm.savePan() },
                            onCancel = { vm.cancelPan() },
                            onLeftChange = { vm.setPanLeft(it) },
                            onRightChange = { vm.setPanRight(it) },
                            onModeToggle = { vm.togglePanMode(it) },
                            onSecChange = { vm.setPanSec(it) },
                            onRewind = { vm.seekEdit(0.0) },
                            onPlayPause = { vm.toggleEditPlay() },
                            onStop = { vm.stopEditPlayback() }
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

        // FL Studio-style Volume & Master Fader Rack Drawer Overlay
        AnimatedVisibility(
            visible = uiState.showMasterFaderPanel,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            MasterFaderPanel(
                rack = uiState.masterRack,
                onUpdateRack = { vm.updateMasterRack(it) },
                onReset = { vm.resetMasterRack() },
                onDismiss = { vm.closeMasterFaderPanel() }
            )
        }

        // Edited Audio Export Overlay (Options + Progress)
        AnimatedVisibility(
            visible = uiState.exportState.visible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AudioExportOverlay(
                state = uiState.exportState,
                noiseRemoveOn = uiState.masterRack.noiseRemoveOn,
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

@Composable
private fun rememberPendingRec() =
    androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
