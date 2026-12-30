package com.croscor.audiospectrumpro.levels

import android.os.Build
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AudioRoute
import com.croscor.audiospectrumpro.ui.Fmt
import java.util.Date
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What has to be added to dBFS to get decibels of sound pressure, found by comparing with another meter. */
internal data class Calibration(
    val offset: Double,
    val date: Date,
    /** Settings can move to a new phone, its microphone does not. */
    val model: String,
    /** `AudioRoute.inputID` */
    val input: String,
) {
    companion object {
        /**
         * The offset of a microphone that nobody has compared yet. The compatibility document of Android (5.4.2 and 5.11)
         * asks for −36 dBFS at 94 dB from the unprocessed source and for −22.35 dBFS at 90 dB from the one for speech.
         * Phones differ from it by several decibels, the second figure is only a recommendation: the number stays an estimate.
         * For a microphone on USB nothing is known; it gets the number of the iPhone app, and so does the made-up room.
         */
        fun defaultOffset(route: AudioRoute) = when {
            !route.isBuiltInMicrophone || route.inputID == "demo" -> 105.0
            route.isUnprocessed -> 130.0
            else -> 112.35
        }

        /** A comparison further away than this from the usual offset has gone wrong. */
        const val TOLERANCE = 25.0
    }
}

/** Keeps one calibration per microphone in [stored] and gives the one that fits the microphone in use. Main thread. */
internal class CalibrationStore(private val stored: MutableState<String>, private val model: String = "${Build.MANUFACTURER} ${Build.MODEL}") {
    private var all = read(stored.value)
    private var route = AudioRoute()

    /** Null = this microphone was never compared. */
    var current by mutableStateOf<Calibration?>(null)
        private set
    private var defaultOffset by mutableStateOf(Calibration.defaultOffset(route))

    val offset get() = current?.offset ?: defaultOffset
    val input get() = route.inputID
    val allowed get() = defaultOffset - Calibration.TOLERANCE..defaultOffset + Calibration.TOLERANCE

    fun select(route: AudioRoute) {
        this.route = route
        defaultOffset = Calibration.defaultOffset(route)
        current = all.firstOrNull(::isInUse)
    }

    fun save(offset: Double, date: Date = Date()) = store(all.filterNot(::isInUse) + Calibration(offset, date, model, input))

    fun remove() = store(all.filterNot(::isInUse))

    private fun isInUse(calibration: Calibration) = calibration.model == model && calibration.input == input

    private fun store(new: List<Calibration>) {
        all = new
        stored.value = JSONArray(new.map {
            JSONObject().put("offset", it.offset).put("date", it.date.time).put("model", it.model).put("input", it.input)
        }).toString()
        select(route)
    }

    private fun read(text: String): List<Calibration> = try {
        val items = JSONArray(text)
        List(items.length()) { index ->
            items.getJSONObject(index).run { Calibration(getDouble("offset"), Date(getLong("date")), getString("model"), getString("input")) }
        }
    } catch (_: JSONException) {
        emptyList()
    }
}

/** Reads the number a person types from another meter: any decimal separator, any digits. */
internal object MeterInput {
    val range = 0.0..200.0
    fun parse(text: String): Double? = Fmt.parse(text)?.takeIf { it in range }
}

/** A comparison with another meter that is under way: what was typed, and what it means for this microphone. */
internal class Comparison(private val calibration: CalibrationStore, private val recentAverage: () -> Double?) {
    var typed by mutableStateOf("")
        private set
    /** Null until something sensible is typed. */
    var offset by mutableStateOf<Double?>(null)
        private set

    val isTooFar get() = offset?.let { it !in calibration.allowed } ?: false
    /** The phone follows at once, unless the number cannot be right. */
    val shownOffset get() = offset?.takeUnless { isTooFar } ?: calibration.offset

    fun type(text: String) {
        typed = text
        val value = MeterInput.parse(text)
        val average = recentAverage()
        offset = if (value != null && average != null) value - average else null
    }

    /** From an empty field the steps begin at what the phone shows. */
    fun step(change: Double, fmt: Fmt) {
        val start = MeterInput.parse(typed) ?: recentAverage()?.plus(calibration.offset) ?: return
        type(fmt.number((start + change).coerceIn(MeterInput.range), 1))
    }

    fun clear() {
        typed = ""
        offset = null
    }
}
