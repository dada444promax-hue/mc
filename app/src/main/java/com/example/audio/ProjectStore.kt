package com.example.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class SavedProjectData(
    val bpm: Int,
    val editZoom: Float,
    val editPosSec: Double,
    val mixerMaster: Float,
    val mixerOn: Boolean,
    val pan: PanSettings,
    val echo: EchoFxState,
    val homeBufferId: String?,
    val homeFileName: String,
    val homeFormat: String,
    val tracks: List<SavedTrackData>,
    val buffers: Map<String, AudioBuffer>
)

data class SavedTrackData(
    val id: String,
    val colorIndex: Int,
    val mute: Boolean,
    val solo: Boolean,
    val level: Float,
    val clips: List<SavedClipData>
)

data class SavedClipData(
    val id: String,
    val name: String,
    val bufferId: String,
    val startSec: Double,
    val offsetSec: Double,
    val lengthSec: Double,
    val volume: Float,
    val colorIndex: Int,
    val eq: EqSettings
)

object ProjectStore {
    private const val DIR_NAME = "studio_project"
    private const val STATE_FILE = "project.json"
    private const val BUF_DIR = "buffers"

    private fun rootDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun bufDir(context: Context): File =
        File(rootDir(context), BUF_DIR).apply { mkdirs() }

    fun save(
        context: Context,
        bpm: Int,
        editZoom: Float,
        editPosSec: Double,
        mixerMaster: Float,
        mixerOn: Boolean,
        pan: PanSettings,
        echo: EchoFxState,
        homeBufferId: String?,
        homeFileName: String,
        homeFormat: String,
        tracks: List<EditTrack>,
        allBuffers: Map<String, AudioBuffer>
    ) {
        try {
            val usedIds = mutableSetOf<String>()
            homeBufferId?.let { usedIds.add(it) }
            tracks.forEach { tr -> tr.clips.forEach { usedIds.add(it.bufferId) } }

            val bDir = bufDir(context)
            for (id in usedIds) {
                val buf = allBuffers[id] ?: continue
                val f = File(bDir, "$id.pcm")
                if (!f.exists()) {
                    writeBuffer(f, buf)
                }
            }
            // Remove orphan buffer files
            bDir.listFiles()?.forEach { f ->
                val id = f.name.removeSuffix(".pcm")
                if (id !in usedIds) f.delete()
            }

            val root = JSONObject().apply {
                put("v", 1)
                put("bpm", bpm)
                put("editZoom", editZoom.toDouble())
                put("editPosSec", editPosSec)
                put("mixerMaster", mixerMaster.toDouble())
                put("mixerOn", mixerOn)
                put("pan", JSONObject().apply {
                    put("L", pan.left.toDouble())
                    put("R", pan.right.toDouble())
                    put("mode", pan.mode)
                    put("sec", pan.secPerRound.toDouble())
                    put("on", pan.on)
                })
                put("echo", JSONObject().apply {
                    EchoModuleId.entries.forEach { id ->
                        val m = echo.modules[id] ?: EchoModuleParams.defaultsFor(id)
                        put(id.name, JSONObject().apply {
                            put("on", m.on)
                            put("mute", m.mute)
                            put("vol", m.vol.toDouble())
                            put("mix", m.mix.toDouble())
                            put("level", m.level.toDouble())
                            put("input", m.input.toDouble())
                            put("output", m.output.toDouble())
                            put("width", m.width.toDouble())
                            put("decay", m.decay.toDouble())
                            put("preDelay", m.preDelay.toDouble())
                            put("damp", m.damp.toDouble())
                            put("shimmer", m.shimmer.toDouble())
                            put("spread", m.spread.toDouble())
                            put("timeMs", m.timeMs.toDouble())
                            put("feedback", m.feedback.toDouble())
                            put("wow", m.wow.toDouble())
                            put("drive", m.drive.toDouble())
                            put("pingPong", m.pingPong.toDouble())
                            put("div", m.div)
                            put("filterHz", m.filterHz.toDouble())
                            put("gate", m.gate.toDouble())
                        })
                    }
                })
                put("home", JSONObject().apply {
                    put("id", homeBufferId ?: "")
                    put("name", homeFileName)
                    put("fmt", homeFormat)
                })
                put("tracks", JSONArray().apply {
                    tracks.forEach { tr ->
                        put(JSONObject().apply {
                            put("id", tr.id)
                            put("colorIndex", tr.colorIndex)
                            put("mute", tr.mute)
                            put("solo", tr.solo)
                            put("level", tr.level.toDouble())
                            put("clips", JSONArray().apply {
                                tr.clips.forEach { cl ->
                                    put(JSONObject().apply {
                                        put("id", cl.id)
                                        put("name", cl.name)
                                        put("bufId", cl.bufferId)
                                        put("start", cl.startSec)
                                        put("off", cl.offsetSec)
                                        put("len", cl.lengthSec)
                                        put("vol", cl.volume.toDouble())
                                        put("cIdx", cl.colorIndex)
                                        put("eq", JSONObject().apply {
                                            put("on", cl.eq.on)
                                            put("m", cl.eq.masterDb.toDouble())
                                            put("g", JSONArray().apply {
                                                cl.eq.gainsDb.forEach { put(it.toDouble()) }
                                            })
                                        })
                                    })
                                }
                            })
                        })
                    }
                })
            }

            File(rootDir(context), STATE_FILE).writeText(root.toString())
        } catch (_: Exception) {
        }
    }

    fun load(context: Context): SavedProjectData? {
        val stateFile = File(rootDir(context), STATE_FILE)
        if (!stateFile.exists()) return null
        return try {
            val root = JSONObject(stateFile.readText())
            if (root.optInt("v", 0) != 1) return null

            val homeObj = root.optJSONObject("home")
            val homeId = homeObj?.optString("id")?.takeIf { it.isNotBlank() }
            val homeName = homeObj?.optString("name").orEmpty().ifBlank { "No audio selected" }
            val homeFmt = homeObj?.optString("fmt").orEmpty().ifBlank { "---" }

            val panObj = root.optJSONObject("pan")
            val pan = if (panObj != null) PanSettings(
                left = panObj.optDouble("L", 10.0).toFloat(),
                right = panObj.optDouble("R", 10.0).toFloat(),
                mode = panObj.optInt("mode", 0),
                secPerRound = panObj.optDouble("sec", 8.0).toFloat(),
                on = panObj.optBoolean("on", true)
            ) else PanSettings()

            val echoObj = root.optJSONObject("echo")
            val modules = EchoModuleId.entries.associateWith { id ->
                val o = echoObj?.optJSONObject(id.name)
                if (o == null) EchoModuleParams.defaultsFor(id) else {
                    val d = EchoModuleParams.defaultsFor(id)
                    EchoModuleParams(
                        on = o.optBoolean("on", d.on),
                        mute = o.optBoolean("mute", d.mute),
                        vol = o.optDouble("vol", d.vol.toDouble()).toFloat(),
                        mix = o.optDouble("mix", d.mix.toDouble()).toFloat(),
                        level = o.optDouble("level", d.level.toDouble()).toFloat(),
                        input = o.optDouble("input", d.input.toDouble()).toFloat(),
                        output = o.optDouble("output", d.output.toDouble()).toFloat(),
                        width = o.optDouble("width", d.width.toDouble()).toFloat(),
                        decay = o.optDouble("decay", d.decay.toDouble()).toFloat(),
                        preDelay = o.optDouble("preDelay", d.preDelay.toDouble()).toFloat(),
                        damp = o.optDouble("damp", d.damp.toDouble()).toFloat(),
                        shimmer = o.optDouble("shimmer", d.shimmer.toDouble()).toFloat(),
                        spread = o.optDouble("spread", d.spread.toDouble()).toFloat(),
                        timeMs = o.optDouble("timeMs", d.timeMs.toDouble()).toFloat(),
                        feedback = o.optDouble("feedback", d.feedback.toDouble()).toFloat(),
                        wow = o.optDouble("wow", d.wow.toDouble()).toFloat(),
                        drive = o.optDouble("drive", d.drive.toDouble()).toFloat(),
                        pingPong = o.optDouble("pingPong", d.pingPong.toDouble()).toFloat(),
                        div = o.optString("div", d.div),
                        filterHz = o.optDouble("filterHz", d.filterHz.toDouble()).toFloat(),
                        gate = o.optDouble("gate", d.gate.toDouble()).toFloat()
                    )
                }
            }

            val needBufs = mutableSetOf<String>()
            homeId?.let { needBufs.add(it) }

            val tracks = mutableListOf<SavedTrackData>()
            val tracksArr = root.optJSONArray("tracks") ?: JSONArray()
            for (i in 0 until tracksArr.length()) {
                val to = tracksArr.getJSONObject(i)
                val clips = mutableListOf<SavedClipData>()
                val clipsArr = to.optJSONArray("clips") ?: JSONArray()
                for (j in 0 until clipsArr.length()) {
                    val co = clipsArr.getJSONObject(j)
                    val bid = co.getString("bufId")
                    needBufs.add(bid)
                    val eqObj = co.optJSONObject("eq")
                    val eq = if (eqObj != null) {
                        val gArr = eqObj.optJSONArray("g")
                        val gains = (0 until 10).map { k ->
                            gArr?.optDouble(k, 0.0)?.toFloat() ?: 0f
                        }
                        EqSettings(
                            on = eqObj.optBoolean("on", true),
                            masterDb = eqObj.optDouble("m", 0.0).toFloat(),
                            gainsDb = gains
                        )
                    } else EqSettings()
                    clips.add(
                        SavedClipData(
                            id = co.getString("id"),
                            name = co.getString("name"),
                            bufferId = bid,
                            startSec = co.optDouble("start", 0.0),
                            offsetSec = co.optDouble("off", 0.0),
                            lengthSec = co.optDouble("len", 0.0),
                            volume = co.optDouble("vol", 1.0).toFloat(),
                            colorIndex = co.optInt("cIdx", i),
                            eq = eq
                        )
                    )
                }
                tracks.add(
                    SavedTrackData(
                        id = to.getString("id"),
                        colorIndex = to.optInt("colorIndex", i),
                        mute = to.optBoolean("mute", false),
                        solo = to.optBoolean("solo", false),
                        level = to.optDouble("level", 10.0).toFloat(),
                        clips = clips
                    )
                )
            }

            val bDir = bufDir(context)
            val buffers = mutableMapOf<String, AudioBuffer>()
            for (id in needBufs) {
                val f = File(bDir, "$id.pcm")
                if (f.exists()) {
                    readBuffer(f, id)?.let { buffers[id] = it }
                }
            }

            SavedProjectData(
                bpm = root.optInt("bpm", 120),
                editZoom = root.optDouble("editZoom", 40.0).toFloat(),
                editPosSec = root.optDouble("editPosSec", 0.0),
                mixerMaster = root.optDouble("mixerMaster", 10.0).toFloat(),
                mixerOn = root.optBoolean("mixerOn", true),
                pan = pan,
                echo = EchoFxState(activeModule = null, modules = modules),
                homeBufferId = homeId,
                homeFileName = homeName,
                homeFormat = homeFmt,
                tracks = tracks,
                buffers = buffers
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            rootDir(context).deleteRecursively()
        } catch (_: Exception) {
        }
    }

    private fun writeBuffer(file: File, buffer: AudioBuffer) {
        DataOutputStream(BufferedOutputStream(FileOutputStream(file), 65536)).use { dos ->
            dos.writeInt(buffer.sampleRate)
            dos.writeInt(buffer.frameCount)
            for (i in 0 until buffer.frameCount) {
                dos.writeShort((buffer.left[i].coerceIn(-1f, 1f) * 32767f).toInt())
                dos.writeShort((buffer.right[i].coerceIn(-1f, 1f) * 32767f).toInt())
            }
        }
    }

    private fun readBuffer(file: File, id: String): AudioBuffer? {
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file), 65536)).use { dis ->
                val sr = dis.readInt()
                val frames = dis.readInt()
                if (sr <= 0 || frames <= 0 || frames > sr * 60 * 15) return null
                val left = FloatArray(frames)
                val right = FloatArray(frames)
                for (i in 0 until frames) {
                    left[i] = dis.readShort() / 32768f
                    right[i] = dis.readShort() / 32768f
                }
                AudioBuffer(id, sr, left, right)
            }
        } catch (_: Exception) {
            null
        }
    }
}
