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
import com.example.audio.EchoFxState
import com.example.audio.EchoModuleId
import com.example.audio.EchoModuleParams
import com.example.audio.EditClip
import com.example.audio.EditTrack
import com.example.audio.EqSettings
import com.example.audio.ExportUiState
import com.example.audio.MasterRackState
import com.example.audio.PAN_MODE_DEFAULTS
import com.example.audio.PanSettings
import com.example.audio.ProjectStore
import com.example.audio.StudioAudioEngine
import com.example.audio.StudioPage
import com.example.audio.VocalPreset
import com.example.audio.VocalStudioState
import com.example.audio.applyFadeBuffer
import com.example.audio.applyNoiseReductionBuffer
import com.example.audio.applyVocalStudioBuffer
import com.example.audio.computeClipPeaks
import com.example.audio.formatMmSs
import com.example.audio.normalizeBuffer
import com.example.audio.reverseBuffer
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
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.round

data class MeterUiState(
    val leftLevel: Float = 0f,
    val rightLevel: Float = 0f,
    val leftPeak: Float = 0f,
    val rightPeak: Float = 0f,
    val echoInLevel: Float = 0f,
    val echoOutLevel: Float = 0f,
    val echoInDbText: String = "-inf",
    val echoOutDbText: String = "-inf",
    val scope: FloatArray = FloatArray(128)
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
    // Recording / Transport
    val isPlaying: Boolean = false,
    val isRecordingHome: Boolean = false,
    val isRecordingEdit: Boolean = false,
    val monitorOn: Boolean = false,
    val bpm: Int = 120,
    val metronomeOn: Boolean = false,
    val showBpmPopup: Boolean = false,
    // Edit state
    val tracks: List<EditTrack> = emptyList(),
    val selectedTrackId: String? = null,
    val selectedClipId: String? = null,
    val editZoom: Float = 40f,
    val editPositionSec: Double = 0.0,
    val showAddMenu: Boolean = false,
    val liveEditTrackIndex: Int = -1,
    val liveEditStartSec: Double = 0.0,
    val liveEditPeaks: FloatArray = FloatArray(0),
    // Mixer state
    val mixerOn: Boolean = true,
    val mixerMaster: Float = 10f,
    // Echo FX state
    val echo: EchoFxState = EchoFxState(),
    // Spatial L/R Pan state
    val pan: PanSettings = PanSettings(),
    // FL-style Master Rack & Fader Drawer
    val masterRack: MasterRackState = MasterRackState(),
    val showMasterFaderPanel: Boolean = false,
    // Vocal Beautify Studio state
    val vocalState: VocalStudioState = VocalStudioState(),
    // Export state
    val exportState: ExportUiState = ExportUiState(),
    // Toast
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

    private var undoStack = mutableListOf<List<EditTrack>>()
    private var clipboardClip: EditClip? = null
    private var analysisJob: Job? = null
    private var exportJob: Job? = null
    private var toastJob: Job? = null
    private val exportCancelled = AtomicBoolean(false)

    // Snapshots for Cancel support
    private var eqSnapshot: EqSettings? = null
    private var eqSnapshotClipId: String? = null
    private var mixSnapshot: Triple<Boolean, Float, List<EditTrack>>? = null
    private var panSnapshot: PanSettings? = null
    private var echoSnapshot: Pair<EchoModuleId, EchoModuleParams>? = null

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
        viewModelScope.launch {
            while (isActive) {
                val snap = engine.getMeterSnapshot()
                val lNorm = toMeterNorm(snap.left, -54f)
                val rNorm = toMeterNorm(snap.right, -54f)
                if (lNorm >= peakL) { peakL = lNorm; holdL = 16 } else if (--holdL < 0) peakL = max(lNorm, peakL - 0.02f)
                if (rNorm >= peakR) { peakR = rNorm; holdR = 16 } else if (--holdR < 0) peakR = max(rNorm, peakR - 0.02f)

                val inDbVal = if (snap.echoIn > 1e-4f) (20.0 * log10(snap.echoIn.toDouble())).toFloat() else -99f
                val outDbVal = if (snap.echoOut > 1e-4f) (20.0 * log10(snap.echoOut.toDouble())).toFloat() else -99f

                _meterState.value = MeterUiState(
                    leftLevel = lNorm,
                    rightLevel = rNorm,
                    leftPeak = peakL,
                    rightPeak = peakR,
                    echoInLevel = toMeterNorm(snap.echoIn, -48f),
                    echoOutLevel = toMeterNorm(snap.echoOut, -48f),
                    echoInDbText = if (snap.echoIn > 1e-4f) "${inDbVal.toInt()}dB" else "-inf",
                    echoOutDbText = if (snap.echoOut > 1e-4f) "${outDbVal.toInt()}dB" else "-inf",
                    scope = snap.scope
                )

                if (engine.isPlaying) {
                    val pos = engine.positionSec
                    if (engine.isEditMode) {
                        _uiState.update { it.copy(editPositionSec = pos, isPlaying = true) }
                    } else {
                        _uiState.update { it.copy(homePositionSec = pos, isPlaying = true) }
                    }
                } else if (_uiState.value.isPlaying) {
                    _uiState.update { it.copy(isPlaying = false) }
                }

                delay(33L)
            }
        }
    }

    private fun toMeterNorm(peak: Float, floorDb: Float): Float {
        if (peak <= 1e-4f) return 0f
        val db = (20.0 * log10(peak.toDouble())).toFloat()
        return ((db - floorDb) / -floorDb).coerceIn(0f, 1f)
    }

    private fun syncEngine() {
        val s = _uiState.value
        engine.homeListenBand = s.homeListenBand
        engine.editTracks = s.tracks
        engine.mixerOn = s.mixerOn
        engine.mixerMaster = s.mixerMaster
        engine.echoState = s.echo
        engine.panSettings = s.pan
        engine.masterRack = s.masterRack
        engine.vocalState = s.vocalState
        engine.bpm = s.bpm
        engine.metronomeOn = s.metronomeOn
        engine.monitorOn = s.monitorOn
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(1800L)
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
        val tracks = s.tracks
        val buffers = engine.getAllBuffers()
        viewModelScope.launch(Dispatchers.IO) {
            ProjectStore.save(
                context = ctx,
                bpm = s.bpm,
                editZoom = s.editZoom,
                editPosSec = s.editPositionSec,
                mixerMaster = s.mixerMaster,
                mixerOn = s.mixerOn,
                pan = s.pan,
                echo = s.echo,
                homeBufferId = homeId,
                homeFileName = s.fileName,
                homeFormat = s.formatLabel,
                tracks = tracks,
                allBuffers = buffers
            )
        }
    }

    private fun loadProject() {
        viewModelScope.launch(Dispatchers.IO) {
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
                        pan = saved.pan,
                        echo = saved.echo,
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
            StudioPage.HOME -> {
                if (current.page != StudioPage.HOME) engine.stopPlayback()
                _uiState.update { it.copy(page = StudioPage.HOME, isPlaying = false, showAddMenu = false) }
            }
            StudioPage.EDIT -> {
                if (current.page == StudioPage.HOME) engine.stopPlayback()
                _uiState.update {
                    it.copy(
                        page = StudioPage.EDIT,
                        isPlaying = engine.isPlaying && engine.isEditMode,
                        showAddMenu = false
                    )
                }
            }
            StudioPage.ECHO -> {
                if (current.page == StudioPage.HOME) engine.stopPlayback()
                if (current.page == StudioPage.ECHO) {
                    _uiState.update { it.copy(page = StudioPage.EDIT) }
                } else {
                    echoSnapshot = null
                    _uiState.update {
                        it.copy(
                            page = StudioPage.ECHO,
                            echo = it.echo.copy(activeModule = null),
                            showAddMenu = false
                        )
                    }
                }
            }
            StudioPage.MIXER -> {
                if (!ensureEditClipExists()) {
                    showToast("ADD AUDIO IN EDIT FIRST")
                    return
                }
                val s = _uiState.value
                mixSnapshot = Triple(s.mixerOn, s.mixerMaster, s.tracks.map { it.copy() })
                if (current.page == StudioPage.HOME) engine.stopPlayback()
                _uiState.update { it.copy(page = StudioPage.MIXER, showAddMenu = false) }
            }
            StudioPage.EQ -> {
                if (!ensureEditClipExists(selectClip = true)) {
                    showToast("IMPORT AUDIO FIRST")
                    return
                }
                val clip = _uiState.value.selectedClip ?: return
                eqSnapshotClipId = clip.id
                eqSnapshot = clip.eq.copy(gainsDb = clip.eq.gainsDb.toList())
                if (current.page == StudioPage.HOME) engine.stopPlayback()
                _uiState.update { it.copy(page = StudioPage.EQ, showAddMenu = false) }
            }
            StudioPage.PAN -> {
                if (!ensureEditClipExists()) {
                    showToast("ADD AUDIO IN EDIT FIRST")
                    return
                }
                panSnapshot = _uiState.value.pan
                if (current.page == StudioPage.HOME) engine.stopPlayback()
                _uiState.update { it.copy(page = StudioPage.PAN, showAddMenu = false) }
            }
            StudioPage.VOCAL -> {
                _uiState.update { it.copy(page = StudioPage.VOCAL, showAddMenu = false) }
            }
        }
    }

    private fun ensureEditClipExists(selectClip: Boolean = false): Boolean {
        val s = _uiState.value
        val existingClips = s.tracks.flatMap { it.clips }
        if (existingClips.isEmpty()) {
            val hb = engine.homeBuffer ?: return false
            val peaks = computeClipPeaks(hb)
            val newTrackId = "tr_" + UUID.randomUUID().toString().take(6)
            val newClip = EditClip(
                id = "cl_" + UUID.randomUUID().toString().take(6),
                name = s.fileName.ifBlank { "Audio" },
                bufferId = hb.id,
                bufferDuration = hb.duration,
                peaks = peaks,
                startSec = 0.0,
                offsetSec = 0.0,
                lengthSec = hb.duration,
                volume = 1f,
                colorIndex = 0
            )
            val tr = EditTrack(newTrackId, 0, clips = listOf(newClip))
            _uiState.update {
                it.copy(
                    tracks = listOf(tr),
                    selectedTrackId = newTrackId,
                    selectedClipId = newClip.id
                )
            }
            syncEngine()
            autoSave()
            return true
        }
        if (selectClip && s.selectedClip == null) {
            val pos = s.editPositionSec
            val target = existingClips.firstOrNull { pos >= it.startSec && pos < it.startSec + it.lengthSec }
                ?: existingClips.first()
            val tr = s.tracks.firstOrNull { t -> t.clips.any { it.id == target.id } }
            _uiState.update { it.copy(selectedClipId = target.id, selectedTrackId = tr?.id) }
        }
        return true
    }

    // ---- Import Audio ----
    fun importHomeAudio(uri: Uri) {
        if (_uiState.value.isRecordingHome || _uiState.value.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        engine.stopPlayback()
        val ctx = getApplication<Application>()
        val name = AudioDecoder.queryDisplayName(ctx, uri)
        val ext = name.substringAfterLast('.', "AUD").uppercase(Locale.US).take(4)
        _uiState.update {
            it.copy(
                fileName = name,
                formatLabel = ext,
                statusText = "LOADING",
                noiseStatus = "ANALYZING",
                analysis = null,
                liveHomeBands = null,
                isPlaying = false,
                homePositionSec = 0.0
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val buf = AudioDecoder.decodeUri(ctx, uri)
            if (buf == null) {
                _uiState.update { it.copy(statusText = "ERROR", noiseStatus = "ERROR") }
                showToast("AUDIO FILE COULD NOT BE OPENED")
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
        }
    }

    private fun runAnalysis(buffer: AudioBuffer) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch(Dispatchers.Default) {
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
        viewModelScope.launch(Dispatchers.IO) {
            var added = 0
            for (uri in uris) {
                val name = AudioDecoder.queryDisplayName(ctx, uri)
                val buf = AudioDecoder.decodeUri(ctx, uri) ?: continue
                engine.putBuffer(buf)
                withContext(Dispatchers.Main) {
                    addClipToEdit(name, buf)
                }
                added++
            }
            if (added == 0) showToast("AUDIO FILE COULD NOT BE OPENED")
            else {
                fitEditZoom()
                autoSave()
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

    // ---- Transport ----
    fun toggleHomePlay() {
        val s = _uiState.value
        if (s.isRecordingHome || s.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        if (engine.homeBuffer == null) {
            showToast("IMPORT AUDIO FIRST")
            return
        }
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

    fun setHomeListenBand(idx: Int) {
        val next = if (_uiState.value.homeListenBand == idx && idx != 0) 0 else idx
        _uiState.update { it.copy(homeListenBand = next) }
        engine.homeListenBand = next
        val label = if (next == 0) "FULL MIX" else com.example.audio.STUDIO_BANDS[next].name
        showToast("LISTENING: $label")
    }

    fun setHomeZoom(zoom: Float) {
        _uiState.update { it.copy(homeZoom = zoom.coerceIn(5f, 200f)) }
    }

    fun fitHomeZoom(viewportWidthPx: Float) {
        val dur = _uiState.value.homeDurationSec
        if (dur <= 0.1) return
        val z = ((viewportWidthPx - 24f) / dur.toFloat()).coerceIn(5f, 200f)
        _uiState.update { it.copy(homeZoom = z) }
    }

    fun toggleEditPlay() {
        val s = _uiState.value
        if (s.isRecordingEdit || s.isRecordingHome) {
            showToast("STOP RECORDING FIRST")
            return
        }
        if (s.tracks.none { it.clips.isNotEmpty() }) {
            showToast("ADD AUDIO FIRST")
            return
        }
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

    fun stopEditPlayback() {
        engine.stopPlayback()
        _uiState.update { it.copy(isPlaying = false, editPositionSec = 0.0) }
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
                _uiState.update { it.copy(statusText = if (it.hasHomeBuffer) "READY" else "READY") }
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
                        it.copy(
                            liveHomeBands = bands,
                            homeDurationSec = dur,
                            homePositionSec = dur
                        )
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
            if (buf == null) {
                showToast("RECORDING TOO SHORT")
                return
            }
            val tr = _uiState.value.tracks.getOrNull(rowIdx)
            if (tr != null) {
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
                    _uiState.update {
                        it.copy(liveEditPeaks = editPk, editPositionSec = startAt + dur)
                    }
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
        val next = _uiState.value.tracks.map { tr ->
            if (tr.id == trackId) tr.copy(mute = !tr.mute) else tr
        }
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
            val moved = clip.copy(startSec = snapped, colorIndex = tracks[dstIdx].colorIndex)
            tracks[dstIdx] = tracks[dstIdx].copy(clips = tracks[dstIdx].clips + moved)
        }
        _uiState.update {
            it.copy(tracks = tracks, selectedTrackId = tracks[dstIdx].id, selectedClipId = clipId)
        }
        syncEngine()
        autoSave()
    }

    fun trimClip(clipId: String, isLeft: Boolean, deltaSec: Double) {
        val s = _uiState.value
        val next = s.tracks.map { tr ->
            tr.copy(
                clips = tr.clips.map { c ->
                    if (c.id != clipId) c else {
                        if (isLeft) {
                            val clamped = deltaSec.coerceIn(-c.offsetSec, c.lengthSec - 0.1)
                                .coerceAtLeast(-c.startSec)
                            c.copy(
                                startSec = c.startSec + clamped,
                                offsetSec = c.offsetSec + clamped,
                                lengthSec = c.lengthSec - clamped
                            )
                        } else {
                            val newLen = (c.lengthSec + deltaSec).coerceIn(0.1, c.bufferDuration - c.offsetSec)
                            c.copy(lengthSec = newLen)
                        }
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
            s.copy(
                tracks = s.tracks.map { tr ->
                    tr.copy(clips = tr.clips.map { c -> if (c.id == clipId) c.copy(volume = v) else c })
                }
            )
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
                    if (tr.clips.none { it.id == clip.id }) tr else {
                        tr.copy(clips = tr.clips.flatMap { c ->
                            if (c.id == clip.id) listOf(leftHalf, rightHalf) else listOf(c)
                        })
                    }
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
            s.copy(
                tracks = s.tracks.map { tr -> tr.copy(clips = tr.clips.filterNot { it.id == cid }) },
                selectedClipId = null
            )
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
            .takeIf { it >= 0 } ?: tracks.indexOfFirst { it.clips.isNotEmpty() }.takeIf { it >= 0 }
            ?: 0
        if (tracks.isEmpty()) {
            tracks.add(EditTrack("tr_" + UUID.randomUUID().toString().take(6), 0))
        }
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
        if (s.tracks.none { it.clips.isNotEmpty() }) {
            showToast("NO AUDIO TO SAVE")
            return
        }
        engine.stopPlayback()
        showToast("SAVING...")
        _uiState.update { it.copy(isPlaying = false, statusText = "RENDERING MIX") }
        viewModelScope.launch(Dispatchers.Default) {
            val mix = engine.renderMixdown(
                tracks = s.tracks,
                mixOn = s.mixerOn,
                mixMaster = s.mixerMaster,
                echo = s.echo,
                pan = s.pan,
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

    // ---- Mixer Console ----
    fun toggleMixerOn() {
        val next = !_uiState.value.mixerOn
        _uiState.update { it.copy(mixerOn = next) }
        syncEngine()
        showToast(if (next) "MIXER ON" else "MIXER OFF")
    }

    fun setMixerMaster(level: Float) {
        val v = (round(level * 2f) / 2f).coerceIn(1f, 15f)
        _uiState.update { it.copy(mixerMaster = v) }
        syncEngine()
    }

    fun setTrackLevel(trackId: String, level: Float) {
        val v = (round(level * 2f) / 2f).coerceIn(1f, 15f)
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { if (it.id == trackId) it.copy(level = v) else it })
        }
        syncEngine()
    }

    fun toggleTrackSolo(trackId: String) {
        _uiState.update { s ->
            s.copy(tracks = s.tracks.map { if (it.id == trackId) it.copy(solo = !it.solo) else it })
        }
        syncEngine()
    }

    fun resetMixer() {
        _uiState.update { s ->
            s.copy(
                mixerMaster = 10f,
                mixerOn = true,
                tracks = s.tracks.map { it.copy(level = 10f, solo = false) }
            )
        }
        syncEngine()
        showToast("RESET")
    }

    fun saveMixer() {
        mixSnapshot = null
        _uiState.update { it.copy(page = StudioPage.EDIT) }
        autoSave()
        showToast("MIXER SAVED")
    }

    fun cancelMixer() {
        mixSnapshot?.let { (on, master, tracks) ->
            _uiState.update { it.copy(mixerOn = on, mixerMaster = master, tracks = tracks, page = StudioPage.EDIT) }
            syncEngine()
        } ?: _uiState.update { it.copy(page = StudioPage.EDIT) }
        mixSnapshot = null
        showToast("MIXER CANCELLED")
    }

    // ---- Pro EQ Console ----
    fun toggleEqOn() {
        updateSelectedClipEq { it.copy(on = !it.on) }
        val on = _uiState.value.selectedClip?.eq?.on ?: true
        showToast(if (on) "EQ ON" else "EQ OFF")
    }

    fun setEqMaster(db: Float) {
        val v = (round(db * 2f) / 2f).coerceIn(-12f, 12f)
        updateSelectedClipEq { it.copy(masterDb = v) }
    }

    fun setEqBand(bandIdx: Int, db: Float) {
        val v = (round(db * 2f) / 2f).coerceIn(-12f, 12f)
        updateSelectedClipEq { eq ->
            val next = eq.gainsDb.toMutableList()
            if (bandIdx in next.indices) next[bandIdx] = v
            eq.copy(gainsDb = next)
        }
    }

    fun flattenEq() {
        updateSelectedClipEq { EqSettings(on = it.on) }
        showToast("FLAT")
    }

    private fun updateSelectedClipEq(transform: (EqSettings) -> EqSettings) {
        val cid = _uiState.value.selectedClipId ?: return
        _uiState.update { s ->
            s.copy(
                tracks = s.tracks.map { tr ->
                    tr.copy(clips = tr.clips.map { c -> if (c.id == cid) c.copy(eq = transform(c.eq)) else c })
                }
            )
        }
        syncEngine()
    }

    fun saveEq() {
        eqSnapshot = null
        eqSnapshotClipId = null
        _uiState.update { it.copy(page = StudioPage.EDIT) }
        autoSave()
        showToast("EQ SAVED")
    }

    fun cancelEq() {
        val snap = eqSnapshot
        val cid = eqSnapshotClipId
        if (snap != null && cid != null) {
            _uiState.update { s ->
                s.copy(
                    tracks = s.tracks.map { tr ->
                        tr.copy(clips = tr.clips.map { c -> if (c.id == cid) c.copy(eq = snap) else c })
                    },
                    page = StudioPage.EDIT
                )
            }
            syncEngine()
        } else {
            _uiState.update { it.copy(page = StudioPage.EDIT) }
        }
        eqSnapshot = null
        eqSnapshotClipId = null
        showToast("EQ CANCELLED")
    }

    // ---- MC SoundLab Echo FX ----
    fun openEchoModule(id: EchoModuleId) {
        val params = _uiState.value.echo.modules[id] ?: EchoModuleParams.defaultsFor(id)
        echoSnapshot = id to params
        _uiState.update { it.copy(echo = it.echo.copy(activeModule = id)) }
        syncEngine()
    }

    fun backToEchoMenu() {
        echoSnapshot = null
        _uiState.update { it.copy(echo = it.echo.copy(activeModule = null)) }
        syncEngine()
        autoSave()
    }

    fun updateActiveEcho(transform: (EchoModuleParams) -> EchoModuleParams) {
        val id = _uiState.value.echo.activeModule ?: return
        _uiState.update { s ->
            val cur = s.echo.modules[id] ?: EchoModuleParams.defaultsFor(id)
            val nextMap = s.echo.modules.toMutableMap()
            nextMap[id] = transform(cur)
            s.copy(echo = s.echo.copy(modules = nextMap))
        }
        syncEngine()
    }

    fun toggleActiveEchoOn() {
        val id = _uiState.value.echo.activeModule ?: return
        updateActiveEcho { it.copy(on = !it.on) }
        val on = _uiState.value.echo.modules[id]?.on ?: true
        showToast("${id.name} ${if (on) "ON" else "OFF"}")
        autoSave()
    }

    fun resetActiveEcho() {
        val id = _uiState.value.echo.activeModule ?: return
        _uiState.update { s ->
            val nextMap = s.echo.modules.toMutableMap()
            nextMap[id] = EchoModuleParams.defaultsFor(id)
            s.copy(echo = s.echo.copy(modules = nextMap))
        }
        syncEngine()
        autoSave()
        showToast("RESET ${id.title.uppercase(Locale.US)}")
    }

    fun cancelActiveEcho() {
        val snap = echoSnapshot
        if (snap != null) {
            _uiState.update { s ->
                val nextMap = s.echo.modules.toMutableMap()
                nextMap[snap.first] = snap.second
                s.copy(echo = s.echo.copy(activeModule = null, modules = nextMap))
            }
            syncEngine()
        } else {
            _uiState.update { it.copy(echo = it.echo.copy(activeModule = null)) }
        }
        echoSnapshot = null
        showToast("CANCELLED")
    }

    // ---- Spatial L/R Panner ----
    fun togglePanOn() {
        val next = !_uiState.value.pan.on
        _uiState.update { it.copy(pan = it.pan.copy(on = next)) }
        syncEngine()
        showToast(if (next) "L/R ON" else "L/R OFF")
    }

    fun setPanLeft(level: Float) {
        val v = (round(level * 2f) / 2f).coerceIn(1f, 15f)
        _uiState.update { it.copy(pan = it.pan.copy(left = v)) }
        syncEngine()
    }

    fun setPanRight(level: Float) {
        val v = (round(level * 2f) / 2f).coerceIn(1f, 15f)
        _uiState.update { it.copy(pan = it.pan.copy(right = v)) }
        syncEngine()
    }

    fun togglePanMode(mode: Int) {
        val cur = _uiState.value.pan
        if (cur.on && cur.mode == mode) {
            _uiState.update { it.copy(pan = cur.copy(mode = 0)) }
            showToast("AUDIO EFFECT OFF")
        } else {
            val sec = PAN_MODE_DEFAULTS[mode] ?: 8f
            _uiState.update { it.copy(pan = cur.copy(on = true, mode = mode, secPerRound = sec)) }
            showToast("${mode}D AUDIO ON")
        }
        syncEngine()
    }

    fun setPanSec(sec: Float) {
        val v = (round(sec * 2f) / 2f).coerceIn(1f, 30f)
        _uiState.update { it.copy(pan = it.pan.copy(secPerRound = v)) }
        syncEngine()
    }

    fun resetPan() {
        _uiState.update { it.copy(pan = PanSettings()) }
        syncEngine()
        showToast("RESET")
    }

    fun savePan() {
        panSnapshot = null
        _uiState.update { it.copy(page = StudioPage.EDIT) }
        autoSave()
        showToast("L/R SAVED")
    }

    fun cancelPan() {
        panSnapshot?.let { snap ->
            _uiState.update { it.copy(pan = snap, page = StudioPage.EDIT) }
            syncEngine()
        } ?: _uiState.update { it.copy(page = StudioPage.EDIT) }
        panSnapshot = null
        showToast("L/R CANCELLED")
    }

    // ---- New Project ----
    fun onNewProjectTap() {
        val now = System.currentTimeMillis()
        if (now - newProjArmedAt > 3000L) {
            newProjArmedAt = now
            showToast("TAP AGAIN TO START A NEW PROJECT")
            return
        }
        newProjArmedAt = 0L
        if (_uiState.value.isRecordingHome || _uiState.value.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        analysisJob?.cancel()
        engine.stopPlayback()
        engine.clearBuffers()
        undoStack.clear()
        clipboardClip = null
        ProjectStore.clear(getApplication())
        _uiState.update {
            StudioUiState(
                statusText = "READY",
                noiseStatus = "WAITING",
                toastMessage = "NEW PROJECT"
            )
        }
        syncEngine()
        showToast("NEW PROJECT")
    }

    // ---- FL Studio-style Master Rack & Volume Fader Panel ----
    fun openMasterFaderPanel() {
        _uiState.update { it.copy(showMasterFaderPanel = true) }
    }

    fun closeMasterFaderPanel() {
        _uiState.update { it.copy(showMasterFaderPanel = false) }
    }

    fun updateMasterRack(transform: (MasterRackState) -> MasterRackState) {
        _uiState.update { it.copy(masterRack = transform(it.masterRack)) }
        syncEngine()
    }

    fun resetMasterRack() {
        _uiState.update { it.copy(masterRack = MasterRackState()) }
        syncEngine()
        showToast("MASTER FADERS RESET")
    }

    fun toggleNoiseRemove() {
        val next = !_uiState.value.masterRack.noiseRemoveOn
        _uiState.update {
            it.copy(
                masterRack = it.masterRack.copy(noiseRemoveOn = next),
                noiseStatus = if (next) "CLEANING" else (it.analysis?.noiseStatus ?: "WAITING")
            )
        }
        syncEngine()
        showToast(if (next) "NOISE REMOVE ON" else "NOISE REMOVE OFF")
    }

    fun toggleRackComp() {
        val next = !_uiState.value.masterRack.compressorOn
        _uiState.update { it.copy(masterRack = it.masterRack.copy(compressorOn = next)) }
        syncEngine()
        showToast(if (next) "COMPRESSOR ON" else "COMPRESSOR OFF")
    }

    fun toggleRackLimiter() {
        val next = !_uiState.value.masterRack.limiterOn
        _uiState.update { it.copy(masterRack = it.masterRack.copy(limiterOn = next)) }
        syncEngine()
        showToast(if (next) "LIMITER ON" else "LIMITER OFF")
    }

    fun toggleRackBassBoost() {
        val next = !_uiState.value.masterRack.bassBoostOn
        _uiState.update { it.copy(masterRack = it.masterRack.copy(bassBoostOn = next)) }
        syncEngine()
        showToast(if (next) "BASS BOOST ON" else "BASS BOOST OFF")
    }

    fun toggleRackStereoEnhance() {
        val next = !_uiState.value.masterRack.stereoEnhanceOn
        _uiState.update { it.copy(masterRack = it.masterRack.copy(stereoEnhanceOn = next)) }
        syncEngine()
        showToast(if (next) "STEREO WIDE ON" else "STEREO WIDE OFF")
    }

    fun toggleRackMute() {
        val next = !_uiState.value.masterRack.muted
        _uiState.update { it.copy(masterRack = it.masterRack.copy(muted = next)) }
        syncEngine()
        showToast(if (next) "AUDIO MUTED" else "AUDIO UNMUTED")
    }

    private fun transformHomeBuffer(label: String, transform: (AudioBuffer) -> AudioBuffer) {
        val s = _uiState.value
        if (s.isRecordingHome || s.isRecordingEdit) {
            showToast("STOP RECORDING FIRST")
            return
        }
        val buf = engine.homeBuffer ?: run {
            showToast("IMPORT AUDIO FIRST")
            return
        }
        engine.stopPlayback()
        _uiState.update { it.copy(isPlaying = false, statusText = label) }
        viewModelScope.launch(Dispatchers.Default) {
            val processed = transform(buf)
            engine.putBuffer(processed)
            engine.homeBuffer = processed
            runAnalysis(processed)
            autoSave()
            showToast("$label DONE")
        }
    }

    fun normalizeActiveAudio() = transformHomeBuffer("NORMALIZING") { normalizeBuffer(it, 0.912f) }

    fun fadeActiveAudio(fadeIn: Boolean) =
        transformHomeBuffer(if (fadeIn) "FADE IN" else "FADE OUT") { applyFadeBuffer(it, fadeIn, 1.5) }

    fun reverseActiveAudio() = transformHomeBuffer("REVERSING") { reverseBuffer(it) }

    fun applyCleanNoiseToActiveAudio() {
        val strength = _uiState.value.masterRack.noiseRemoveStrength
        transformHomeBuffer("NOISE CLEAN") { applyNoiseReductionBuffer(it, strength) }
    }

    // ---- Vocal Beautify Studio ----
    fun toggleVocalOn() {
        val next = !_uiState.value.vocalState.on
        _uiState.update { it.copy(vocalState = it.vocalState.copy(on = next)) }
        syncEngine()
        showToast(if (next) "VOCAL STUDIO ON" else "VOCAL STUDIO OFF")
    }

    fun selectVocalPreset(preset: VocalPreset) {
        _uiState.update { it.copy(vocalState = VocalStudioState.forPreset(preset)) }
        syncEngine()
        showToast("PRESET: ${preset.label}")
    }

    fun updateVocal(transform: (VocalStudioState) -> VocalStudioState) {
        _uiState.update { it.copy(vocalState = transform(it.vocalState)) }
        syncEngine()
    }

    fun resetVocal() {
        _uiState.update { it.copy(vocalState = VocalStudioState()) }
        syncEngine()
        showToast("VOCAL RESET")
    }

    fun applyVocalToActiveAudio() {
        val curVocal = _uiState.value.vocalState
        transformHomeBuffer("VOCAL POLISH") { applyVocalStudioBuffer(it, curVocal) }
    }

    fun toggleQuickVocalWarm() {
        val cur = _uiState.value.vocalState
        val active = cur.on && cur.warmth >= 55f
        _uiState.update { it.copy(vocalState = cur.copy(on = true, warmth = if (active) 15f else 68f)) }
        syncEngine()
        showToast(if (active) "WARMTH NORMAL" else "VOCAL WARM ON")
    }

    fun toggleQuickVocalClarity() {
        val cur = _uiState.value.vocalState
        val active = cur.on && cur.clarity >= 55f
        _uiState.update { it.copy(vocalState = cur.copy(on = true, clarity = if (active) 15f else 72f)) }
        syncEngine()
        showToast(if (active) "CLARITY NORMAL" else "VOCAL CLARITY ON")
    }

    fun toggleQuickVocalDeEss() {
        val cur = _uiState.value.vocalState
        val active = cur.on && cur.deEss >= 55f
        _uiState.update { it.copy(vocalState = cur.copy(on = true, deEss = if (active) 15f else 68f)) }
        syncEngine()
        showToast(if (active) "DE-ESS NORMAL" else "DE-ESSER ON")
    }

    fun toggleQuickVocalAir() {
        val cur = _uiState.value.vocalState
        val active = cur.on && cur.air >= 55f
        _uiState.update { it.copy(vocalState = cur.copy(on = true, air = if (active) 15f else 76f)) }
        syncEngine()
        showToast(if (active) "AIR NORMAL" else "VOCAL AIR ON")
    }

    // ---- Export Edited Audio (No MP4 Video) ----
    fun openAudioExportOptions() {
        val s = _uiState.value
        if (s.exportState.busy) return
        if (s.isRecordingHome || s.isRecordingEdit) return showToast("STOP RECORDING FIRST")
        val buf = engine.homeBuffer ?: return showToast("IMPORT AUDIO FIRST")

        engine.stopPlayback()
        _uiState.update {
            it.copy(
                isPlaying = false,
                exportState = ExportUiState(
                    visible = true,
                    selectingOptions = true,
                    busy = false,
                    done = false,
                    format = s.exportState.format,
                    includeFx = s.exportState.includeFx,
                    normalize = s.exportState.normalize,
                    title = "EXPORT AUDIO",
                    fileName = s.fileName,
                    durationSec = buf.duration
                )
            )
        }
    }

    fun setExportFormat(format: AudioExportFormat) {
        _uiState.update { it.copy(exportState = it.exportState.copy(format = format)) }
    }

    fun toggleExportIncludeFx() {
        _uiState.update { it.copy(exportState = it.exportState.copy(includeFx = !it.exportState.includeFx)) }
    }

    fun toggleExportNormalize() {
        _uiState.update { it.copy(exportState = it.exportState.copy(normalize = !it.exportState.normalize)) }
    }

    fun startAudioExport() {
        val s = _uiState.value
        if (s.exportState.busy) return
        if (s.isRecordingHome || s.isRecordingEdit) return showToast("STOP RECORDING FIRST")
        val buf = engine.homeBuffer ?: return showToast("IMPORT AUDIO FIRST")

        val chosenFormat = s.exportState.format
        val includeFx = s.exportState.includeFx
        val normalize = s.exportState.normalize

        engine.stopPlayback()
        exportCancelled.set(false)
        _uiState.update {
            it.copy(
                isPlaying = false,
                exportState = it.exportState.copy(
                    visible = true,
                    selectingOptions = false,
                    busy = true,
                    done = false,
                    progress = 0,
                    stage = "PREPARING ${chosenFormat.label}",
                    title = "EXPORTING AUDIO",
                    fileName = s.fileName,
                    fileSizeLabel = "",
                    savedPath = null,
                    durationSec = buf.duration
                )
            )
        }

        exportJob = viewModelScope.launch(Dispatchers.Default) {
            val result = AudioExporter.exportEditedAudio(
                context = getApplication(),
                buffer = buf,
                title = s.fileName,
                format = chosenFormat,
                includeFx = includeFx,
                normalize = normalize,
                echoState = s.echo,
                panSettings = s.pan,
                masterRack = s.masterRack,
                vocalState = s.vocalState,
                bpm = s.bpm,
                isCancelled = { exportCancelled.get() },
                onProgress = { p ->
                    _uiState.update { st ->
                        st.copy(
                            exportState = st.exportState.copy(
                                progress = p.percent,
                                stage = p.stage,
                                elapsedSec = p.elapsedSec,
                                durationSec = p.durationSec,
                                spectrum = p.spectrum,
                                fileSizeLabel = p.fileSizeLabel.ifEmpty { st.exportState.fileSizeLabel }
                            )
                        )
                    }
                }
            )
            if (exportCancelled.get()) {
                _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false, selectingOptions = false)) }
                showToast("EXPORT CANCELLED")
            } else if (result != null) {
                val (savedPath, sizeLabel) = result
                _uiState.update { st ->
                    st.copy(
                        exportState = st.exportState.copy(
                            busy = false,
                            done = true,
                            progress = 100,
                            title = "AUDIO EXPORTED",
                            savedPath = savedPath,
                            fileSizeLabel = sizeLabel,
                            stage = "SAVED: $savedPath"
                        )
                    )
                }
                showToast("AUDIO EXPORTED • ${chosenFormat.label}")
            } else {
                _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, busy = false, selectingOptions = false)) }
                showToast("AUDIO EXPORT FAILED")
            }
        }
    }

    fun onExportCancelOrDone() {
        val es = _uiState.value.exportState
        if (es.busy) {
            exportCancelled.set(true)
        } else {
            _uiState.update { it.copy(exportState = it.exportState.copy(visible = false, selectingOptions = false)) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        exportCancelled.set(true)
        analysisJob?.cancel()
        exportJob?.cancel()
        engine.release()
    }
}
