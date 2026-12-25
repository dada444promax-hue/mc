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
    val masterChannel: MasterChannelState,
    val fxSlots: List<FlFxSlot>,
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
    val pan: Float,
    val sendGain: Float,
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
    private const val STATE_FILE = "project_v2.json"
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
        masterChannel: MasterChannelState,
        fxSlots: List<FlFxSlot>,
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
                if (!f.exists()) writeBuffer(f, buf)
            }
            bDir.listFiles()?.forEach { f ->
                val id = f.name.removeSuffix(".pcm")
                if (id !in usedIds) f.delete()
            }

            val root = JSONObject().apply {
                put("v", 2)
                put("bpm", bpm)
                put("editZoom", editZoom.toDouble())
                put("editPosSec", editPosSec)
                put("mixerMaster", mixerMaster.toDouble())
                put("mixerOn", mixerOn)
                put("master", JSONObject().apply {
                    put("vol", masterChannel.volumeLevel.toDouble())
                    put("gain", masterChannel.inputGainKnob.toDouble())
                    put("pan", masterChannel.panKnob.toDouble())
                    put("mute", masterChannel.muted)
                })
                put("fx", JSONArray().apply {
                    fxSlots.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("type", s.type.name)
                            put("en", s.enabled)
                            put("out", s.outputLevel.toDouble())
                            put("mix", s.mix.toDouble())
                            put("mode", s.modeIndex)
                            put("xyX", s.xyX.toDouble())
                            put("xyY", s.xyY.toDouble())
                            put("p", JSONObject().apply {
                                s.params.forEach { (k, v) -> put(k, v.toDouble()) }
                            })
                            put("gEq", JSONArray().apply {
                                s.graphicBands.forEach { put(it.toDouble()) }
                            })
                        })
                    }
                })
                put("homeId", homeBufferId ?: JSONObject.NULL)
                put("homeName", homeFileName)
                put("homeFmt", homeFormat)
                put("tracks", JSONArray().apply {
                    tracks.forEach { tr ->
                        put(JSONObject().apply {
                            put("id", tr.id)
                            put("ci", tr.colorIndex)
                            put("m", tr.mute)
                            put("s", tr.solo)
                            put("lv", tr.level.toDouble())
                            put("pan", tr.pan.toDouble())
                            put("snd", tr.sendGain.toDouble())
                            put("clips", JSONArray().apply {
                                tr.clips.forEach { c ->
                                    put(JSONObject().apply {
                                        put("id", c.id)
                                        put("nm", c.name)
                                        put("bid", c.bufferId)
                                        put("st", c.startSec)
                                        put("off", c.offsetSec)
                                        put("len", c.lengthSec)
                                        put("vol", c.volume.toDouble())
                                        put("ci", c.colorIndex)
                                        put("eqOn", c.eq.on)
                                        put("eqM", c.eq.masterDb.toDouble())
                                        put("eqB", JSONArray().apply {
                                            c.eq.gainsDb.forEach { put(it.toDouble()) }
                                        })
                                    })
                                }
                            })
                        })
                    }
                })
            }

            File(rootDir(context), STATE_FILE).writeText(root.toString())
        } catch (_: Throwable) {
        }
    }

    fun load(context: Context): SavedProjectData? {
        return try {
            val file = File(rootDir(context), STATE_FILE)
            if (!file.exists()) return null
            val root = JSONObject(file.readText())

            val mObj = root.optJSONObject("master")
            val master = if (mObj != null) MasterChannelState(
                volumeLevel = mObj.optDouble("vol", 10.0).toFloat().coerceIn(1f, 15f),
                inputGainKnob = mObj.optDouble("gain", 1.0).toFloat().coerceIn(0.2f, 2.0f),
                panKnob = mObj.optDouble("pan", 0.0).toFloat().coerceIn(-1f, 1f),
                muted = mObj.optBoolean("mute", false)
            ) else MasterChannelState()

            val slots = mutableListOf<FlFxSlot>()
            root.optJSONArray("fx")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val typeName = o.optString("type")
                    val type = runCatching { FlFxType.valueOf(typeName) }.getOrNull() ?: continue
                    val pMap = type.params.associate { it.key to it.default }.toMutableMap()
                    o.optJSONObject("p")?.let { po ->
                        val keys = po.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            pMap[k] = po.optDouble(k, pMap[k]?.toDouble() ?: 0.0).toFloat()
                        }
                    }
                    val gArr = o.optJSONArray("gEq")
                    val gBands = List(10) { idx ->
                        gArr?.optDouble(idx, 0.0)?.toFloat()?.coerceIn(-12f, 12f) ?: 0f
                    }
                    slots.add(
                        FlFxSlot(
                            id = o.optString("id", "fx_$i"),
                            type = type,
                            enabled = o.optBoolean("en", true),
                            outputLevel = o.optDouble("out", 1.0).toFloat().coerceIn(0f, 1.5f),
                            mix = o.optDouble("mix", 0.5).toFloat().coerceIn(0f, 1f),
                            modeIndex = o.optInt("mode", 0),
                            params = pMap,
                            graphicBands = gBands,
                            xyX = o.optDouble("xyX", 0.5).toFloat().coerceIn(0f, 1f),
                            xyY = o.optDouble("xyY", 0.5).toFloat().coerceIn(0f, 1f)
                        )
                    )
                }
            }

            val bDir = bufDir(context)
            val buffers = mutableMapOf<String, AudioBuffer>()
            bDir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".pcm")) {
                    val id = f.name.removeSuffix(".pcm")
                    readBuffer(id, f)?.let { buffers[id] = it }
                }
            }

            val tracks = mutableListOf<SavedTrackData>()
            root.optJSONArray("tracks")?.let { tArr ->
                for (i in 0 until tArr.length()) {
                    val to = tArr.optJSONObject(i) ?: continue
                    val clips = mutableListOf<SavedClipData>()
                    to.optJSONArray("clips")?.let { cArr ->
                        for (j in 0 until cArr.length()) {
                            val co = cArr.optJSONObject(j) ?: continue
                            val bArr = co.optJSONArray("eqB")
                            val eqBands = List(10) { bi -> bArr?.optDouble(bi, 0.0)?.toFloat() ?: 0f }
                            clips.add(
                                SavedClipData(
                                    id = co.optString("id"),
                                    name = co.optString("nm", "Audio"),
                                    bufferId = co.optString("bid"),
                                    startSec = co.optDouble("st", 0.0),
                                    offsetSec = co.optDouble("off", 0.0),
                                    lengthSec = co.optDouble("len", 0.0),
                                    volume = co.optDouble("vol", 1.0).toFloat(),
                                    colorIndex = co.optInt("ci", i),
                                    eq = EqSettings(
                                        on = co.optBoolean("eqOn", true),
                                        masterDb = co.optDouble("eqM", 0.0).toFloat(),
                                        gainsDb = eqBands
                                    )
                                )
                            )
                        }
                    }
                    tracks.add(
                        SavedTrackData(
                            id = to.optString("id"),
                            colorIndex = to.optInt("ci", i),
                            mute = to.optBoolean("m", false),
                            solo = to.optBoolean("s", false),
                            level = to.optDouble("lv", 10.0).toFloat(),
                            pan = to.optDouble("pan", 0.0).toFloat(),
                            sendGain = to.optDouble("snd", 1.0).toFloat(),
                            clips = clips
                        )
                    )
                }
            }

            val homeId = if (root.isNull("homeId")) null else root.optString("homeId").ifBlank { null }
            SavedProjectData(
                bpm = root.optInt("bpm", 120).coerceIn(40, 240),
                editZoom = root.optDouble("editZoom", 40.0).toFloat(),
                editPosSec = root.optDouble("editPosSec", 0.0),
                mixerMaster = root.optDouble("mixerMaster", 10.0).toFloat(),
                mixerOn = root.optBoolean("mixerOn", true),
                masterChannel = master,
                fxSlots = slots,
                homeBufferId = homeId,
                homeFileName = root.optString("homeName", "No audio selected"),
                homeFormat = root.optString("homeFmt", "---"),
                tracks = tracks,
                buffers = buffers
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun clearAll(context: Context) {
        try { rootDir(context).deleteRecursively() } catch (_: Exception) {}
    }

    private fun writeBuffer(file: File, buf: AudioBuffer) {
        DataOutputStream(BufferedOutputStream(FileOutputStream(file), 65536)).use { out ->
            out.writeInt(buf.sampleRate)
            val n = buf.frameCount
            out.writeInt(n)
            for (i in 0 until n) out.writeFloat(buf.left[i])
            for (i in 0 until n) out.writeFloat(buf.right[i])
        }
    }

    private fun readBuffer(id: String, file: File): AudioBuffer? {
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file), 65536)).use { inp ->
                val sr = inp.readInt()
                val n = inp.readInt()
                if (sr < 8000 || n <= 0 || n > STUDIO_SAMPLE_RATE * 60 * 10) return null
                val l = FloatArray(n) { inp.readFloat() }
                val r = FloatArray(n) { inp.readFloat() }
                AudioBuffer(id, sr, l, r)
            }
        } catch (_: Throwable) {
            null
        }
    }
}
