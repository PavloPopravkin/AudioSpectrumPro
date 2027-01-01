package com.croscor.audiospectrumpro.room

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Date
import java.util.UUID

internal data class SavedRoom(val name: String, val measurement: RoomMeasurement, val id: String = UUID.randomUUID().toString())

/** Measured rooms, newest first, in one JSON file. */
internal class RoomStore(private val file: File) {
    var rooms by mutableStateOf(emptyList<SavedRoom>())
        private set
    /** False while the file holds something that could be neither read nor put aside: saving would destroy it. */
    private var canWrite = true

    init {
        if (file.exists()) try {
            rooms = RoomJson.read(file.readText())
        } catch (_: JSONException) {
            // Keep what cannot be read instead of writing over it.
            canWrite = file.renameTo(placeAside())
        } catch (_: IOException) {
            canWrite = false
        }
    }

    /** The first free name: an older file that was put aside stays too. */
    private fun placeAside() = generateSequence(1) { it + 1 }.map { File(file.path + ".unreadable" + if (it == 1) "" else "$it") }.first { !it.exists() }

    /** The first numbered name that no room has. After a deletion the count alone would repeat one. */
    fun freeName(name: (Int) -> String): String {
        val taken = rooms.mapTo(HashSet()) { it.name }
        return generateSequence(rooms.size + 1) { it + 1 }.map(name).first { it !in taken }
    }

    fun add(room: SavedRoom) = keep(listOf(room) + rooms)
    fun delete(room: SavedRoom) = keep(rooms.filter { it.id != room.id })

    /** The list shows only what is really on the disk. False when the phone is full. */
    private fun keep(new: List<SavedRoom>): Boolean {
        if (!canWrite) return false
        val draft = File(file.path + ".new")
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(draft).use {
                it.write(RoomJson.write(new).toByteArray())
                it.fd.sync()
            }
        } catch (_: IOException) {
            draft.delete()
            return false
        }
        if (!draft.renameTo(file)) return false
        rooms = new
        return true
    }
}

private object RoomJson {
    fun write(rooms: List<SavedRoom>): String = JSONArray(rooms.map { room ->
        JSONObject().put("id", room.id).put("name", room.name)
            .put("method", room.measurement.method.name).put("date", room.measurement.date.time)
            .put("isOverloaded", room.measurement.isOverloaded).put("bands", JSONArray(room.measurement.bands.map(::write)))
    }).toString()

    // JSONObject leaves out what is null.
    private fun write(band: BandDecay) = JSONObject()
        .put("hz", band.hz).putOpt("seconds", band.seconds).putOpt("basis", band.basis?.name).putOpt("flaw", band.flaw?.name)
        .put("range", band.range).put("bend", band.bend).put("step", band.step)
        // The shortest decimals that are still the same float.
        .put("curve", JSONArray(band.curve.map { it.toString().toDouble() }))

    fun read(text: String): List<SavedRoom> = whole(text).objects { room ->
        SavedRoom(
            name = room.getString("name"), id = room.getString("id"),
            measurement = RoomMeasurement(
                method = room.choice<RoomMeasurement.Method>("method") ?: throw JSONException("method"),
                date = Date(room.getLong("date")), bands = room.getJSONArray("bands").objects(::band),
                isOverloaded = room.getBoolean("isOverloaded"),
            ),
        )
    }

    /** JSONArray alone stops at the end of the list and keeps quiet about what follows. */
    private fun whole(text: String): JSONArray {
        val reader = JSONTokener(text)
        return JSONArray(reader).also { if (reader.nextClean() != '\u0000') throw reader.syntaxError("more than one list") }
    }

    private fun band(json: JSONObject): BandDecay {
        val curve = json.getJSONArray("curve")
        return BandDecay(
            hz = json.getDouble("hz"), seconds = if (json.has("seconds")) json.getDouble("seconds") else null,
            basis = json.choice<BandDecay.Basis>("basis"), flaw = json.choice<BandDecay.Flaw>("flaw"),
            range = json.getDouble("range"), bend = json.getDouble("bend"),
            curve = List(curve.length()) { curve.getDouble(it).toFloat() }, step = json.getDouble("step"),
        )
    }

    private inline fun <reified E : Enum<E>> JSONObject.choice(key: String): E? {
        if (!has(key)) return null
        val name = getString(key)
        return enumValues<E>().firstOrNull { it.name == name } ?: throw JSONException("$key $name")
    }

    private inline fun <T> JSONArray.objects(read: (JSONObject) -> T) = List(length()) { read(getJSONObject(it)) }
}
