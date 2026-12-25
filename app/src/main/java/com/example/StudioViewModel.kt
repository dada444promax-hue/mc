package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AnalysisResult
import com.example.audio.AudioAnalyzer
import com.example.audio.AudioBuffer
import com.example.audio.AudioDecoder
import com.example.audio.AudioExportFormat
import com.example.audio.AudioExporter
import com.example.audio.BandPeaks
import com.example.audio.EditClip
import com.example.audio.EditTrack
import com.example.audio.ExportUiState
import com.example.audio.FlFxMeterSnapshot
import com.example.audio.FlFxSlot
import com.example.audio.FlFxType
import com.example.audio.MasterChannelState
import com.example.audio.ProjectStore
import com.example.audio.STUDIO_BANDS
import com.example.audio.StudioAudioEngine
import com.example.audio.StudioPage
import com.example.audio.computeClipPeaks
import com.example.audio.formatMmSs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.round

data class MeterUiState(
    val leftLevel: Float = 0f,
    val rightLevel: Float = 0f,
    val leftPeak: Float = 0f,
    val rightPeak: Float = 0f
)

data class StudioUiState(
    val page: StudioPage = StudioPage.HOME,
    // Home state
    val fileName: String = "No audio selected",
    val formatLabel: String = "---",
    val statusText: String = "READY",
    val noiseStatus: String = "WAITING",
    val homeDurationSec: Double = 0.0,
    val homePositionSec: Double = 0.0,
    val homeZoom: Float = 50f,
    val homeListenBand: Int = 0,
    val analysis: AnalysisResult? = null,
    val liveHomeBands: List<BandPeaks>? = null,
    val hasHomeBuffer: Boolean = false,
    // Transport & Recording
    val isPlaying: Boolean = false,
    val isRecordingHome: Boolean = false,
    val isRecordingEdit: Boolean = false,
    val monitorOn: Boolean = false,
    val bpm: Int = 120,
    val metronomeOn: Boolean = false,
    val showBpmPopup: Boolean = false,
    // Edit timeline state
    val tracks: List<EditTrack> = emptyList(),
    val selectedTrackId: String? = null,
    val selectedClipId: String? = null,
    val editZoom: Float = 40f,
    val editPositionSec: Double = 0.0,
    val showAddMenu: Boolean = false,
    val liveEditTrackIndex: Int = -1,
    val liveEditStartSec: Double = 0.0,
    val liveEditPeaks: FloatArray = FloatArray(0),
    // Mixer & Master Controls
    val mixerOn: Boolean = true,
    val mixerMaster: Float = 10f,
    val masterChannel: MasterChannelState = MasterChannelState(),
    // FL Studio Mobile 25-Module FX Rack
    val fxSlots: List<FlFxSlot> = emptyList(),
    val selectedFxSlotId: String? = null,
    val showFxMenu: Boolean = false,
    val copiedFxSlot: FlFxSlot? = null,
    // Export & Toast
    val exportState: ExportUiState = ExportUiState(),
    val toastMessage: String? = null
) {
    val editDurationSec: Double
        get() = tracks.maxOfOrNull { tr -> tr.clips.maxOfOrNull { it.startSec + it.lengthSec } ?: 0.0 } ?: 0.0

    val selectedClip: EditClip?
        get() {
            val cid = selectedClipId ?: return null
            return tracks.firstNotNullOfOrNull { tr -> tr.clips.firstOrNull { it.id == cid } }
        }
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    val engine = StudioAudioEngine()

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val _meterState = MutableStateFlow(MeterUiState())
    val meterState: StateFlow<MeterUiState> = _meterState.asStateFlow()

    private val _activeFxMeter = MutableStateFlow(FlFxMeterSnapshot())
    val activeFxMeter: StateFlow<FlFxMeterSnapshot> = _activeFxMeter.asStateFlow()

    private val crashGuard = CoroutineExceptionHandler { _, _ ->
        showToast("OPERATION CANCELLED")
    }

    private var undoStack = mutableListOf<List<EditTrack>>()
    private var clipboardClip: EditClip? = null
    private var analysisJob: Job? = null
    private var exportJob: Job? = null
    private var toastJob: Job? = null
    private val exportCancelled = AtomicBoolean(false)

    private var peakL = 0f
    private var peakR = 0f
    private var holdL = 0
    private var holdR = 0
    private var newProjArmedAt = 0L
    private var projectLoaded = false

    init {
        startMeterLoop()
        loadProject()
    }

    private fun startMeterLoop() {
        viewModelScope.launch(crashGuard) {
            while (isActive) {
                val snap = engine.getMeterSnapshot()
                val lNorm = toMeterNorm(snap.left, -54f)
                val rNorm = toMeterNorm(snap.right, -54f)
                if (lNorm >= peakL) { peakL = lNorm; holdL = 16 } else if (--holdL < 0) peakL = max(lNorm, peakL - 0.02f)
                if (rNorm >= peakR) { peakR = rNorm; holdR = 16 } else if (--holdR < 0) peakR = max(rNorm, peakR - 0.02f)

                _meterState.value = MeterUiState(
                    leftLevel = lNorm,
                    rightLevel = rNorm,
                    leftPeak = peakL,
                    rightPeak = peakR
                )

                val s = _uiState.value
                if (s.page == StudioPage.FX) {
                    val slotId = s.selectedFxSlotId ?: s.fxSlots.firstOrNull()?.id
                    if (slotId != null) {
                        _activeFxMeter.value = engine.getFxMeter(slotId)
                    }
                }

                if (engine.isPlaying) {
                    val pos = engine.positionSec
                    if (engine.isEditMode) {
                        _uiState.update { it.copy(editPositionSec = pos, isPlaying = true) }
                    } else {
                        _uiState.update { it.copy(homePositionSec = pos, isPlaying = true) }
                    }
                } else if (s.isPlaying) {
                    _uiState.update { it.copy(isPlaying = false) }
                }

                delay(33L)
            }
        }
    }

    private fun toMeterNorm(peak: Float, floorDb: Float): Float {
        if (!peak.isFinite() || peak <= 1e-4f) return 0f
        val db = (20.0 * log10(peak.toDouble())).toFloat()
        return ((db - floorDb) / -floorDb).coerceIn(0f, 1f)
    }

    private fun syncEngine() {
        val s = _uiState.value
        engine.homeListenBand = s.homeListenBand
        engine.editTracks = s.tracks
        engine.mixerOn = s.mixerOn
        engine.mixerMaster = s.mixerMaster
        engine.masterChannel = s.masterChannel
        engine.fxSlots = s.fxSlots
        engine.bpm = s.bpm
        engine.metronomeOn = s.metronomeOn
        engine.monitorOn = s.monitorOn
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2000L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    private fun pushUndo() {
        undoStack.add(_uiState.value.tracks.map { tr ->
            tr.copy(clips = tr.clips.map { it.copy(eq = it.eq.copy(gainsDb = it.eq.gainsDb.toList())) })
        })
        if (undoStack.size > 30) undoStack.removeAt(0)
    }

    private fun autoSave() {
        if (!projectLoaded) return
        val s = _uiState.value
        if (s.isRecordingHome || s.isRecordingEdit) return
        val ctx = getApplication<Application>()
        val homeId = engine.homeBuffer?.id
        val buffers = engine.getAllBuffers()
        viewModelScope.launch(Dispatchers.IO + crashGuard) {
            ProjectStore.save(
                context = ctx,
                bpm = s.bpm,
                editZoom = s.editZoom,
                editPosSec = s.editPositionSec,
                mixerMaster = s.mixerMaster,
                mixerOn = s.mixerOn,
                masterChannel = s.masterChannel,
                fxSlots = s.fxSlots,
                homeBufferId = homeId,
                homeFileName = s.fileName,
                homeFormat = s.formatLabel,
                tracks = s.tracks,
                allBuffers = buffers
            )
        }
    }

    private fun loadProject() {
        viewModelScope.launch(Dispatchers.IO + crashGuard) {
            val saved = ProjectStore.load(getApplication())
            if (saved != null) {
                saved.buffers.values.forEach { engine.putBuffer(it) }
                val restoredTracks = saved.tracks.map { st ->
                    EditTrack(
                        id = st.id,
                        colorIndex = st.colorIndex,
                        mute = st.mute,
                        solo = st.solo,
                        level = st.level,
                        pan = st.pan,
                        sendGain = st.sendGain,
                        clips = st.clips.mapNotNull { sc ->
                            val buf = saved.buffers[sc.bufferId] ?: return@mapNotNull null
                            EditClip(
                                id = sc.id,
                                name = sc.name,
                                bufferId = sc.bufferId,
                                bufferDuration = buf.duration,
                                peaks = computeClipPeaks(buf),
                                startSec = sc.startSec,
                                offsetSec = sc.offsetSec,
                                lengthSec = sc.lengthSec,
                                volume = sc.volume,
                                colorIndex = sc.colorIndex,
                                eq = sc.eq
                            )
                        }
                    )
                }
                val homeBuf = saved.homeBufferId?.let { saved.buffers[it] }
                engine.homeBuffer = homeBuf
                _uiState.update {
                    it.copy(
                        bpm = saved.bpm,
                        editZoom = saved.editZoom,
                        editPositionSec = saved.editPosSec,
                        mixerMaster = saved.mixerMaster,
                        mixerOn = saved.mixerOn,
                        masterChannel = saved.masterChannel,
                        fxSlots = saved.fxSlots,
                        selectedFxSlotId = saved.fxSlots.firstOrNull()?.id,
                        tracks = restoredTracks,
                        fileName = saved.homeFileName,
                        formatLabel = saved.homeFormat,
                        homeDurationSec = homeBuf?.duration ?: 0.0,
                        hasHomeBuffer = homeBuf != null
                    )
                }
                syncEngine()
                if (homeBuf != null) {
                    runAnalysis(homeBuf)
                    showToast("PROJECT RESTORED")
                } else if (restoredTracks.any { it.clips.isNotEmpty() }) {
                    showToast("PROJECT RESTORED")
                }
            }
            projectLoaded = true
        }
    }

    // ---- Navigation ----
    fun navigate(target: StudioPage) {
        val current = _uiState.value
        if (current.isRecordingHome || current.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        when (target) {
            StudioPage.HOME -> _uiState.update { it.copy(page = StudioPage.HOME, showAddMenu = false, showFxMenu = false) }
            StudioPage.EDIT -> _uiState.update { it.copy(page = StudioPage.EDIT, showAddMenu = false, showFxMenu = false) }
            StudioPage.FX -> _uiState.update {
                it.copy(
                    page = StudioPage.FX,
                    selectedFxSlotId = it.selectedFxSlotId ?: it.fxSlots.firstOrNull()?.id,
                    showAddMenu = false
                )
            }
            StudioPage.MIXER -> _uiState.update { it.copy(page = StudioPage.MIXER, showAddMenu = false, showFxMenu = false) }
        }
    }

    // ---- Audio & Video-to-Audio Import ----
    fun importHomeAudio(uri: Uri) {
        if (_uiState.value.isRecordingHome || _uiState.value.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        engine.stopPlayback()
        val ctx = getApplication<Application>()
        val name = AudioDecoder.queryDisplayName(ctx, uri)
        val isVideo = AudioDecoder.isLikelyVideo(ctx, uri, name)
        val ext = if (isVideo) "VID→AUD" else name.substringAfterLast('.', "AUD").uppercase(Locale.US).take(6)

        if (isVideo) showToast("EXTRACTING AUDIO FROM VIDEO...")
        _uiState.update {
            it.copy(
                fileName = name,
                formatLabel = ext,
                statusText = if (isVideo) "EXTRACTING" else "LOADING",
                noiseStatus = "ANALYZING",
                analysis = null,
                liveHomeBands = null,
                isPlaying = false,
                homePositionSec = 0.0
            )
        }
        viewModelScope.launch(Dispatchers.IO + crashGuard) {
            val res = AudioDecoder.decodeUriDetailed(ctx, uri)
            val buf = res.buffer
            if (buf == null) {
                _uiState.update { it.copy(statusText = "ERROR", noiseStatus = "ERROR") }
                showToast(res.error ?: "AUDIO FILE COULD NOT BE OPENED")
                return@launch
            }
            engine.putBuffer(buf)
            engine.homeBuffer = buf
            _uiState.update {
                it.copy(
                    homeDurationSec = buf.duration,
                    hasHomeBuffer = true,
                    homeZoom = (600f / buf.duration.coerceAtLeast(1.0)).toFloat().coerceIn(5f, 160f)
                )
            }
            runAnalysis(buf)
            autoSave()
            showToast(if (res.isVideo) "VIDEO AUDIO EXTRACTED" else "AUDIO LOADED")
        }
    }

    private fun runAnalysis(buffer: AudioBuffer) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch(Dispatchers.Default + crashGuard) {
            val result = AudioAnalyzer.analyze(buffer) { msg ->
                _uiState.update { it.copy(statusText = msg) }
            }
            _uiState.update {
                it.copy(
                    analysis = result,
                    noiseStatus = result.noiseStatus,
                    statusText = "READY"
                )
            }
        }
    }

    fun importEditAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val ctx = getApplication<Application>()
        showToast("LOADING AUDIO...")
        viewModelScope.launch(Dispatchers.IO + crashGuard) {
            var added = 0
            var lastErr: String? = null
            var extractedVideo = false
            for (uri in uris) {
                val name = AudioDecoder.queryDisplayName(ctx, uri)
                if (AudioDecoder.isLikelyVideo(ctx, uri, name)) {
                    showToast("EXTRACTING AUDIO FROM VIDEO...")
                }
                val res = AudioDecoder.decodeUriDetailed(ctx, uri)
                val buf = res.buffer
                if (buf == null) {
                    lastErr = res.error
                    continue
                }
                if (res.isVideo) extractedVideo = true
                engine.putBuffer(buf)
                withContext(Dispatchers.Main) {
                    addClipToEdit(name, buf)
                }
                added++
            }
            if (added == 0) {
                showToast(lastErr ?: "AUDIO FILE COULD NOT BE OPENED")
            } else {
                fitEditZoom()
                autoSave()
                showToast(
                    when {
                        extractedVideo && added == 1 -> "VIDEO AUDIO ADDED"
                        added == 1 -> "AUDIO CLIP ADDED"
                        else -> "$added CLIPS ADDED"
                    }
                )
            }
        }
    }

    private fun addClipToEdit(name: String, buffer: AudioBuffer, startAtSec: Double? = null) {
        pushUndo()
        val s = _uiState.value
        val tracks = s.tracks.toMutableList()
        var targetIdx = tracks.indexOfFirst { it.id == s.selectedTrackId }
        if (targetIdx < 0) targetIdx = tracks.indexOfFirst { it.clips.isEmpty() }
        val tr = if (targetIdx >= 0) {
            tracks[targetIdx]
        } else {
            val nt = EditTrack("tr_" + UUID.randomUUID().toString().take(6), tracks.size)
            tracks.add(nt)
            targetIdx = tracks.lastIndex
            nt
        }
        val start = startAtSec ?: (tr.clips.maxOfOrNull { it.startSec + it.lengthSec } ?: 0.0)
        val clip = EditClip(
            id = "cl_" + UUID.randomUUID().toString().take(6),
            name = name,
            bufferId = buffer.id,
            bufferDuration = buffer.duration,
            peaks = computeClipPeaks(buffer),
            startSec = start,
            offsetSec = 0.0,
            lengthSec = buffer.duration,
            volume = 1f,
            colorIndex = tr.colorIndex
        )
        tracks[targetIdx] = tr.copy(clips = tr.clips + clip)
        _uiState.update {
            it.copy(
                tracks = tracks,
                selectedTrackId = tr.id,
                selectedClipId = clip.id
            )
        }
        syncEngine()
    }

    // ---- FL Studio Mobile 25-Module FX Rack ----
    fun openFxMenu() {
        _uiState.update { it.copy(page = StudioPage.FX, showFxMenu = true, showAddMenu = false) }
    }

    fun closeFxMenu() {
        _uiState.update { it.copy(showFxMenu = false) }
    }

    fun addFxModule(type: FlFxType) {
        val id = "fx_" + UUID.randomUUID().toString().take(6)
        val slot = FlFxSlot.create(id, type)
        _uiState.update {
            it.copy(
                page = StudioPage.FX,
                fxSlots = it.fxSlots + slot,
                selectedFxSlotId = id,
                showFxMenu = false
            )
        }
        syncEngine()
        autoSave()
        showToast("ADDED ${type.displayName.uppercase(Locale.US)}")
    }

    fun openFxSlot(slotId: String) {
        _uiState.update { it.copy(page = StudioPage.FX, selectedFxSlotId = slotId, showFxMenu = false) }
    }

    fun selectFxSlot(slotId: String) {
        _uiState.update { it.copy(selectedFxSlotId = slotId) }
    }

    fun toggleFxSlot(slotId: String) {
        var name = ""
        var en = false
        _uiState.update { s ->
            val next = s.fxSlots.map { sl ->
                if (sl.id == slotId) {
                    name = sl.type.displayName
                    en = !sl.enabled
                    sl.copy(enabled = en)
                } else sl
            }
            s.copy(fxSlots = next)
        }
        syncEngine()
        autoSave()
        if (name.isNotEmpty()) showToast("$name ${if (en) "ON" else "BYPASSED"}")
    }

    fun deleteFxSlot(slotId: String) {
        _uiState.update { s ->
            val next = s.fxSlots.filterNot { it.id == slotId }
            val nextSel = if (s.selectedFxSlotId == slotId) next.firstOrNull()?.id else s.selectedFxSlotId
            s.copy(fxSlots = next, selectedFxSlotId = nextSel)
        }
        engine.retainFxSlots(_uiState.value.fxSlots.map { it.id }.toSet())
        syncEngine()
        autoSave()
        showToast("MODULE REMOVED")
    }

    fun moveFxSlot(slotId: String, delta: Int) {
        _uiState.update { s ->
            val list = s.fxSlots.toMutableList()
            val idx = list.indexOfFirst { it.id == slotId }
            if (idx < 0) return@update s
            val dst = (idx + delta).coerceIn(0, list.lastIndex)
            if (dst == idx) return@update s
            val item = list.removeAt(idx)
            list.add(dst, item)
            s.copy(fxSlots = list)
        }
        syncEngine()
        autoSave()
    }

    fun copyFxSlot(slot: FlFxSlot) {
        _uiState.update {
            it.copy(copiedFxSlot = slot.copy(params = slot.params.toMap(), graphicBands = slot.graphicBands.toList()))
        }
        showToast("COPIED ${slot.type.displayName.uppercase(Locale.US)}")
    }

    fun pasteFxSlot() {
        val cb = _uiState.value.copiedFxSlot ?: return
        val newId = "fx_" + UUID.randomUUID().toString().take(6)
        val pasted = cb.copy(
            id = newId,
            params = cb.params.toMap(),
            graphicBands = cb.graphicBands.toList()
        )
        _uiState.update {
            it.copy(
                fxSlots = it.fxSlots + pasted,
                selectedFxSlotId = newId,
                showFxMenu = false
            )
        }
        syncEngine()
        autoSave()
        showToast("PASTED ${cb.type.displayName.uppercase(Locale.US)}")
    }

    fun updateFxSlot(updated: FlFxSlot) {
        _uiState.update { s ->
            s.copy(fxSlots = s.fxSlots.map { if (it.id == updated.id) updated else it })
        }
        syncEngine()
    }

    fun resetFxSlot(slotId: String) {
        _uiState.update { s ->
            s.copy(fxSlots = s.fxSlots.map { if (it.id == slotId) it.resetDefaults() else it })
        }
        syncEngine()
        autoSave()
        showToast("MODULE RESET")
    }

    // ---- Master Channel & Mixer Controls ----
    fun updateMasterChannel(next: MasterChannelState) {
        _uiState.update { it.copy(masterChannel = next, mixerMaster = next.volumeLevel) }
        syncEngine()
    }

    fun toggleMixerOn() {
        val next = !_uiState.value.mixerOn
        _uiState.update { it.copy(mixerOn = next) }
        syncEngine()
        autoSave()
        showToast(if (next) "MIXER ON" else "MIXER OFF")
    }

    fun setTrackLevel(trackId: String, level: Float) {
        val v = (round(level * 2f) / 2f).coerceIn(1f, 15f)
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { if (it.id == trackId) it.copy(level = v) else it })
        }
        syncEngine()
    }

    fun setTrackPan(trackId: String, pan: Float) {
        val v = pan.coerceIn(-1f, 1f)
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { if (it.id == trackId) it.copy(pan = v) else it })
        }
        syncEngine()
    }

    fun toggleTrackSolo(trackId: String) {
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { if (it.id == trackId) it.copy(solo = !it.solo) else it })
        }
        syncEngine()
        autoSave()
    }

    fun resetMixer() {
        _uiState.update { s ->
            s.copy(
                mixerMaster = 10f,
                mixerOn = true,
                masterChannel = MasterChannelState(),
                tracks = s.tracks.map { it.copy(level = 10f, pan = 0f, mute = false, solo = false) }
            )
        }
        syncEngine()
        autoSave()
        showToast("MIXER RESET")
    }

    // ---- Transport ----
    fun toggleHomePlay() {
        val s = _uiState.value
        if (s.isRecordingHome || s.isRecordingEdit) return showToast("STOP RECORDING FIRST")
        if (engine.homeBuffer == null) return showToast("IMPORT AUDIO FIRST")
        if (engine.isPlaying && !engine.isEditMode) {
            engine.stopPlayback()
            _uiState.update { it.copy(isPlaying = false, statusText = "PAUSED") }
        } else {
            syncEngine()
            engine.startPlayback(editMode = false, fromSec = s.homePositionSec) {
                _uiState.update { it.copy(isPlaying = false, homePositionSec = 0.0, statusText = "FINISHED") }
            }
            _uiState.update { it.copy(isPlaying = true, statusText = "PLAYING") }
        }
    }

    fun toggleEditPlay() {
        val s = _uiState.value
        if (s.isRecordingEdit || s.isRecordingHome) return showToast("STOP RECORDING FIRST")
        if (s.tracks.none { it.clips.isNotEmpty() }) return showToast("ADD AUDIO FIRST")
        if (engine.isPlaying && engine.isEditMode) {
            engine.stopPlayback()
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            syncEngine()
            engine.startPlayback(editMode = true, fromSec = s.editPositionSec) {
                _uiState.update { it.copy(isPlaying = false, editPositionSec = 0.0) }
            }
            _uiState.update { it.copy(isPlaying = true) }
        }
    }

    fun toggleActivePlay() {
        if (_uiState.value.tracks.any { it.clips.isNotEmpty() }) toggleEditPlay() else toggleHomePlay()
    }

    fun rewindActive() {
        if (_uiState.value.tracks.any { it.clips.isNotEmpty() }) seekEdit(0.0) else seekHome(0.0)
    }

    fun stopActivePlayback() {
        engine.stopPlayback()
        _uiState.update { it.copy(isPlaying = false, editPositionSec = 0.0, homePositionSec = 0.0) }
    }

    fun seekHome(sec: Double) {
        val dur = _uiState.value.homeDurationSec
        val clamped = sec.coerceIn(0.0, max(0.0, dur))
        _uiState.update { it.copy(homePositionSec = clamped) }
        if (engine.isPlaying && !engine.isEditMode) {
            engine.startPlayback(editMode = false, fromSec = clamped) {
                _uiState.update { it.copy(isPlaying = false, homePositionSec = 0.0, statusText = "FINISHED") }
            }
        }
    }

    fun seekEdit(sec: Double) {
        val clamped = sec.coerceAtLeast(0.0)
        _uiState.update { it.copy(editPositionSec = clamped) }
        if (engine.isPlaying && engine.isEditMode) {
            syncEngine()
            engine.startPlayback(editMode = true, fromSec = clamped) {
                _uiState.update { it.copy(isPlaying = false, editPositionSec = 0.0) }
            }
        }
    }

    fun setHomeListenBand(idx: Int) {
        val next = if (_uiState.value.homeListenBand == idx && idx != 0) 0 else idx
        _uiState.update { it.copy(homeListenBand = next) }
        engine.homeListenBand = next
        val label = if (next == 0) "FULL MIX" else STUDIO_BANDS.getOrNull(next)?.name ?: "FULL MIX"
        showToast("LISTENING: $label")
    }

    fun setHomeZoom(zoom: Float) {
        _uiState.update { it.copy(homeZoom = zoom.coerceIn(5f, 200f)) }
    }

    fun fitHomeZoom(viewportWidthPx: Float) {
        val dur = _uiState.value.homeDurationSec
        if (dur <= 0.1) return
        _uiState.update { it.copy(homeZoom = ((viewportWidthPx - 24f) / dur.toFloat()).coerceIn(5f, 200f)) }
    }

    fun toggleMonitor() {
        val next = !_uiState.value.monitorOn
        _uiState.update { it.copy(monitorOn = next) }
        engine.monitorOn = next
        showToast(if (next) "MONITOR ON" else "MONITOR OFF")
    }

    // ---- BPM / Metronome ----
    fun toggleBpmPopup(show: Boolean? = null) {
        _uiState.update { it.copy(showBpmPopup = show ?: !it.showBpmPopup) }
    }

    fun setBpm(value: Int) {
        val v = value.coerceIn(40, 240)
        _uiState.update { it.copy(bpm = v) }
        engine.bpm = v
        autoSave()
    }

    fun toggleMetronome() {
        val next = !_uiState.value.metronomeOn
        _uiState.update { it.copy(metronomeOn = next) }
        engine.metronomeOn = next
        showToast(if (next) "TICK ON" else "TICK OFF")
    }

    // ---- Recording ----
    fun toggleHomeRecord() {
        if (_uiState.value.isRecordingHome) {
            val buf = engine.stopRecording()
            _uiState.update { it.copy(isRecordingHome = false, liveHomeBands = null) }
            if (buf == null) {
                showToast("RECORDING TOO SHORT")
                _uiState.update { it.copy(statusText = "READY") }
                return
            }
            engine.homeBuffer = buf
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            _uiState.update {
                it.copy(
                    fileName = "Recording-$stamp",
                    formatLabel = "PCM 44K",
                    homeDurationSec = buf.duration,
                    homePositionSec = 0.0,
                    hasHomeBuffer = true
                )
            }
            runAnalysis(buf)
            autoSave()
            showToast("RECORDING SAVED")
        } else {
            analysisJob?.cancel()
            val ok = engine.startRecording(
                onLiveUpdate = { bands, _, dur ->
                    _uiState.update {
                        it.copy(liveHomeBands = bands, homeDurationSec = dur, homePositionSec = dur)
                    }
                },
                onError = { showToast(it) }
            )
            if (ok) {
                _uiState.update {
                    it.copy(
                        isRecordingHome = true,
                        isPlaying = false,
                        statusText = "RECORDING",
                        noiseStatus = "LIVE",
                        fileName = "Recording...",
                        formatLabel = "PCM 44K",
                        analysis = null,
                        homePositionSec = 0.0
                    )
                }
            }
        }
    }

    fun toggleEditRecord() {
        if (_uiState.value.isRecordingEdit) {
            val buf = engine.stopRecording()
            val rowIdx = _uiState.value.liveEditTrackIndex
            val startAt = _uiState.value.liveEditStartSec
            _uiState.update {
                it.copy(isRecordingEdit = false, liveEditTrackIndex = -1, liveEditPeaks = FloatArray(0))
            }
            if (buf == null) return showToast("RECORDING TOO SHORT")
            _uiState.value.tracks.getOrNull(rowIdx)?.let { tr ->
                _uiState.update { it.copy(selectedTrackId = tr.id) }
            }
            addClipToEdit("Recording ${formatMmSs(startAt)}", buf, startAt)
            fitEditZoom()
            autoSave()
            showToast("RECORDING SAVED")
        } else {
            val s = _uiState.value
            val tracks = s.tracks.toMutableList()
            var rowIdx = tracks.indexOfFirst { it.id == s.selectedTrackId }
            if (rowIdx < 0) rowIdx = tracks.indexOfFirst { it.clips.isEmpty() }
            if (rowIdx < 0) {
                pushUndo()
                val nt = EditTrack("tr_" + UUID.randomUUID().toString().take(6), tracks.size)
                tracks.add(nt)
                rowIdx = tracks.lastIndex
                _uiState.update { it.copy(tracks = tracks, selectedTrackId = nt.id) }
            }
            val startAt = s.editPositionSec
            val ok = engine.startRecording(
                onLiveUpdate = { _, editPk, dur ->
                    _uiState.update { it.copy(liveEditPeaks = editPk, editPositionSec = startAt + dur) }
                },
                onError = { showToast(it) }
            )
            if (ok) {
                _uiState.update {
                    it.copy(
                        isRecordingEdit = true,
                        isPlaying = false,
                        liveEditTrackIndex = rowIdx,
                        liveEditStartSec = startAt,
                        liveEditPeaks = FloatArray(0)
                    )
                }
                showToast("RECORDING")
            }
        }
    }

    // ---- Edit Timeline Actions ----
    fun setShowAddMenu(show: Boolean) {
        _uiState.update { it.copy(showAddMenu = show) }
    }

    fun addEmptyTrack() {
        pushUndo()
        val tracks = _uiState.value.tracks
        val nt = EditTrack("tr_" + UUID.randomUUID().toString().take(6), tracks.size)
        _uiState.update { it.copy(tracks = tracks + nt, selectedTrackId = nt.id) }
        syncEngine()
        autoSave()
        showToast("EMPTY TRACK ADDED")
    }

    fun deleteTrack(trackId: String) {
        pushUndo()
        val next = _uiState.value.tracks.filterNot { it.id == trackId }
        _uiState.update {
            it.copy(
                tracks = next,
                selectedTrackId = if (it.selectedTrackId == trackId) null else it.selectedTrackId,
                selectedClipId = if (it.selectedClip?.let { c -> next.any { t -> t.clips.any { x -> x.id == c.id } } } == true) it.selectedClipId else null
            )
        }
        syncEngine()
        autoSave()
        showToast("TRACK DELETED")
    }

    fun toggleTrackMute(trackId: String) {
        val next = _uiState.value.tracks.map { if (it.id == trackId) it.copy(mute = !it.mute) else it }
        val muted = next.firstOrNull { it.id == trackId }?.mute ?: false
        _uiState.update { it.copy(tracks = next) }
        syncEngine()
        autoSave()
        showToast(if (muted) "MUTED" else "UNMUTED")
    }

    fun selectTrack(trackId: String?) {
        _uiState.update { it.copy(selectedTrackId = if (it.selectedTrackId == trackId) null else trackId) }
    }

    fun selectClip(trackId: String, clipId: String) {
        _uiState.update { it.copy(selectedTrackId = trackId, selectedClipId = clipId) }
    }

    fun clearEditSelection() {
        _uiState.update { it.copy(selectedTrackId = null, selectedClipId = null) }
    }

    fun moveClip(clipId: String, newStartSec: Double, targetTrackIndex: Int? = null) {
        val s = _uiState.value
        val srcIdx = s.tracks.indexOfFirst { tr -> tr.clips.any { it.id == clipId } }
        if (srcIdx < 0) return
        val clip = s.tracks[srcIdx].clips.first { it.id == clipId }
        val spb = 60.0 / s.bpm.coerceIn(40, 240)
        val snapped = max(0.0, round(newStartSec / (spb * 0.5)) * (spb * 0.5))

        val tracks = s.tracks.toMutableList()
        val dstIdx = targetTrackIndex?.coerceIn(0, tracks.lastIndex) ?: srcIdx
        if (dstIdx == srcIdx) {
            tracks[srcIdx] = tracks[srcIdx].copy(
                clips = tracks[srcIdx].clips.map { if (it.id == clipId) it.copy(startSec = snapped) else it }
            )
        } else {
            tracks[srcIdx] = tracks[srcIdx].copy(clips = tracks[srcIdx].clips.filterNot { it.id == clipId })
            tracks[dstIdx] = tracks[dstIdx].copy(clips = tracks[dstIdx].clips + clip.copy(startSec = snapped, colorIndex = tracks[dstIdx].colorIndex))
        }
        _uiState.update { it.copy(tracks = tracks, selectedTrackId = tracks[dstIdx].id, selectedClipId = clipId) }
        syncEngine()
        autoSave()
    }

    fun trimClip(clipId: String, isLeft: Boolean, deltaSec: Double) {
        val next = _uiState.value.tracks.map { tr ->
            tr.copy(
                clips = tr.clips.map { c ->
                    if (c.id != clipId) c else if (isLeft) {
                        val clamped = deltaSec.coerceIn(-c.offsetSec, c.lengthSec - 0.1).coerceAtLeast(-c.startSec)
                        c.copy(startSec = c.startSec + clamped, offsetSec = c.offsetSec + clamped, lengthSec = c.lengthSec - clamped)
                    } else {
                        c.copy(lengthSec = (c.lengthSec + deltaSec).coerceIn(0.1, c.bufferDuration - c.offsetSec))
                    }
                }
            )
        }
        _uiState.update { it.copy(tracks = next) }
        syncEngine()
        autoSave()
    }

    fun snapshotForDrag() {
        pushUndo()
    }

    fun setClipVolume(clipId: String, volume: Float) {
        val v = volume.coerceIn(0f, 2f)
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { tr -> tr.copy(clips = tr.clips.map { if (it.id == clipId) it.copy(volume = v) else it }) })
        }
        syncEngine()
        autoSave()
    }

    fun splitSelectedClip() {
        val s = _uiState.value
        val clip = s.selectedClip ?: return showToast("TAP A CLIP FIRST")
        val p = s.editPositionSec
        if (p <= clip.startSec + 0.05 || p >= clip.startSec + clip.lengthSec - 0.05) {
            return showToast("MOVE PLAYHEAD ONTO THE CLIP")
        }
        pushUndo()
        val cutOffset = p - clip.startSec
        val leftHalf = clip.copy(lengthSec = cutOffset)
        val rightHalf = clip.copy(
            id = "cl_" + UUID.randomUUID().toString().take(6),
            startSec = p,
            offsetSec = clip.offsetSec + cutOffset,
            lengthSec = clip.lengthSec - cutOffset
        )
        _uiState.update { st ->
            st.copy(
                tracks = st.tracks.map { tr ->
                    if (tr.clips.none { it.id == clip.id }) tr else tr.copy(
                        clips = tr.clips.flatMap { c -> if (c.id == clip.id) listOf(leftHalf, rightHalf) else listOf(c) }
                    )
                },
                selectedClipId = rightHalf.id
            )
        }
        syncEngine()
        autoSave()
        showToast("SPLIT")
    }

    fun deleteSelectedClip() {
        val cid = _uiState.value.selectedClipId ?: return showToast("TAP A CLIP FIRST")
        pushUndo()
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { tr -> tr.copy(clips = tr.clips.filterNot { it.id == cid }) }, selectedClipId = null)
        }
        syncEngine()
        autoSave()
        showToast("CLIP DELETED")
    }

    fun copySelectedClip() {
        val clip = _uiState.value.selectedClip ?: return showToast("TAP A CLIP FIRST")
        clipboardClip = clip.copy(eq = clip.eq.copy(gainsDb = clip.eq.gainsDb.toList()))
        showToast("COPIED")
    }

    fun pasteClip() {
        val cb = clipboardClip ?: return showToast("COPY A CLIP FIRST")
        pushUndo()
        val s = _uiState.value
        val tracks = s.tracks.toMutableList()
        val targetIdx = tracks.indexOfFirst { it.id == s.selectedTrackId }
            .takeIf { it >= 0 } ?: tracks.indexOfFirst { it.clips.isNotEmpty() }.takeIf { it >= 0 } ?: 0
        if (tracks.isEmpty()) tracks.add(EditTrack("tr_" + UUID.randomUUID().toString().take(6), 0))
        val tr = tracks[targetIdx]
        val pasted = cb.copy(
            id = "cl_" + UUID.randomUUID().toString().take(6),
            startSec = max(0.0, s.editPositionSec),
            colorIndex = tr.colorIndex
        )
        tracks[targetIdx] = tr.copy(clips = tr.clips + pasted)
        _uiState.update { it.copy(tracks = tracks, selectedTrackId = tr.id, selectedClipId = pasted.id) }
        syncEngine()
        autoSave()
        showToast("PASTED")
    }

    fun undoEdit() {
        if (undoStack.isEmpty()) return showToast("NOTHING TO UNDO")
        val prev = undoStack.removeAt(undoStack.lastIndex)
        _uiState.update { it.copy(tracks = prev, selectedClipId = null, selectedTrackId = null) }
        syncEngine()
        autoSave()
        showToast("UNDO")
    }

    fun setEditZoom(z: Float) {
        _uiState.update { it.copy(editZoom = z.coerceIn(6f, 220f)) }
    }

    fun fitEditZoom() {
        val dur = _uiState.value.editDurationSec.coerceAtLeast(1.0)
        _uiState.update { it.copy(editZoom = (460f / dur.toFloat()).coerceIn(6f, 80f)) }
    }

    fun saveEditToHome() {
        val s = _uiState.value
        if (s.tracks.none { it.clips.isNotEmpty() }) return showToast("NO AUDIO TO SAVE")
        engine.stopPlayback()
        showToast("SAVING...")
        _uiState.update { it.copy(isPlaying = false, statusText = "RENDERING MIX") }
        viewModelScope.launch(Dispatchers.Default + crashGuard) {
            val mix = engine.renderMixdown(
                tracks = s.tracks,
                mixOn = s.mixerOn,
                mixMaster = s.mixerMaster,
                slots = s.fxSlots,
                master = s.masterChannel,
                curBpm = s.bpm
            )
            if (mix == null) {
                showToast("SAVE FAILED")
                _uiState.update { it.copy(statusText = "READY") }
                return@launch
            }
            engine.homeBuffer = mix
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            _uiState.update {
                it.copy(
                    page = StudioPage.HOME,
                    fileName = "Edit-$stamp",
                    formatLabel = "MIX",
                    homeDurationSec = mix.duration,
                    homePositionSec = 0.0,
                    hasHomeBuffer = true
                )
            }
            runAnalysis(mix)
            autoSave()
            showToast("SAVED TO HOME")
        }
    }

    // ---- Audio Export ----
    fun openAudioExportOptions() {
        val s = _uiState.value
        if (s.isRecordingHome || s.isRecordingEdit) return showToast("STOP RECORDING FIRST")
        val hasHome = engine.homeBuffer != null
        val hasEdit = s.tracks.any { it.clips.isNotEmpty() }
        if (!hasHome && !hasEdit) return showToast("IMPORT AUDIO FIRST")
        val dur = if (hasEdit && s.page != StudioPage.HOME) s.editDurationSec else (engine.homeBuffer?.duration ?: s.editDurationSec)
        val name = if (hasHome) s.fileName else "EditMix"
        _uiState.update {
            it.copy(
                exportState = it.exportState.copy(
                    visible = true,
                    selectingOptions = true,
                    busy = false,
                    done = false,
                    progress = 0,
                    stage = "READY TO EXPORT",
                    title = "EXPORT AUDIO",
                    fileName = name,
                    durationSec = dur,
                    fileSizeLabel = "",
                    savedPath = null
                )
            )
        }
    }

    fun setExportFormat(fmt: AudioExportFormat) {
        _uiState.update { it.copy(exportState = it.exportState.copy(format = fmt)) }
    }

    fun toggleExportIncludeFx() {
        _uiState.update { it.copy(exportState = it.exportState.copy(includeFx = !it.exportState.includeFx)) }
    }

    fun toggleExportNormalize() {
        _uiState.update { it.copy(exportState = it.exportState.copy(normalize = !it.exportState.normalize)) }
    }

    fun startAudioExport() {
        val s = _uiState.value
        val exp = s.exportState
        engine.stopPlayback()
        exportCancelled.set(false)
        _uiState.update {
            it.copy(
                isPlaying = false,
                exportState = exp.copy(
                    visible = true,
                    selectingOptions = false,
                    busy = true,
                    done = false,
                    progress = 0,
                    stage = "PREPARING"
                )
            )
        }

        val ctx = getApplication<Application>()
        exportJob?.cancel()
        exportJob = viewModelScope.launch(Dispatchers.Default + crashGuard) {
            val useEdit = s.tracks.any { it.clips.isNotEmpty() } && (s.page != StudioPage.HOME || engine.homeBuffer == null)
            val srcBuffer = if (useEdit) {
                engine.renderMixdown(
                    tracks = s.tracks,
                    mixOn = s.mixerOn,
                    mixMaster = s.mixerMaster,
                    slots = emptyList(),
                    master = MasterChannelState(),
                    curBpm = s.bpm
                )
            } else {
                engine.homeBuffer
            }

            if (srcBuffer == null) {
                _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false)) }
                showToast("NO AUDIO TO EXPORT")
                return@launch
            }

            val result = AudioExporter.exportEditedAudio(
                context = ctx,
                buffer = srcBuffer,
                title = exp.fileName.ifBlank { "MusicStudioMix" },
                format = exp.format,
                includeFx = exp.includeFx,
                normalize = exp.normalize,
                fxSlots = s.fxSlots,
                masterChannel = s.masterChannel,
                bpm = s.bpm,
                isCancelled = { exportCancelled.get() },
                onProgress = { p ->
                    _uiState.update {
                        it.copy(
                            exportState = it.exportState.copy(
                                progress = p.percent,
                                stage = p.stage,
                                elapsedSec = p.elapsedSec,
                                durationSec = p.durationSec,
                                spectrum = p.spectrum,
                                fileSizeLabel = p.fileSizeLabel.ifEmpty { it.exportState.fileSizeLabel }
                            )
                        )
                    }
                }
            )

            if (exportCancelled.get()) {
                _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false)) }
                showToast("EXPORT CANCELLED")
            } else if (result == null) {
                _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false)) }
                showToast("EXPORT FAILED")
            } else {
                val (path, size) = result
                _uiState.update {
                    it.copy(
                        exportState = it.exportState.copy(
                            busy = false,
                            done = true,
                            progress = 100,
                            title = "EXPORT COMPLETE",
                            stage = "Saved: $path",
                            savedPath = path,
                            fileSizeLabel = size
                        )
                    )
                }
                showToast("SAVED TO MUSIC/MUSICSTUDIOPRO")
            }
        }
    }

    fun onExportCancelOrDone() {
        val exp = _uiState.value.exportState
        if (exp.busy) {
            exportCancelled.set(true)
            exportJob?.cancel()
            _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false)) }
            showToast("EXPORT CANCELLED")
        } else {
            _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, selectingOptions = false)) }
        }
    }

    // ---- New Project (Double-tap safety) ----
    fun onNewProjectTap() {
        val now = System.currentTimeMillis()
        if (now - newProjArmedAt < 2500L) {
            newProjArmedAt = 0L
            analysisJob?.cancel()
            engine.stopPlayback()
            engine.clearBuffers()
            undoStack.clear()
            clipboardClip = null
            ProjectStore.clearAll(getApplication())
            _uiState.value = StudioUiState()
            syncEngine()
            showToast("NEW PROJECT READY")
        } else {
            newProjArmedAt = now
            showToast("TAP AGAIN TO RESET PROJECT")
        }
    }

    override fun onCleared() {
        super.onCleared()
        analysisJob?.cancel()
        exportJob?.cancel()
        toastJob?.cancel()
        engine.release()
    }
}
