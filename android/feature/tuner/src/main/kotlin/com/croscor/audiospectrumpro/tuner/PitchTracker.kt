package com.croscor.audiospectrumpro.tuner

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

/**
 * Turns the raw answers of the detector into a calm reading: a median against single mistakes, three equal answers
 * before a new note is believed, and the last note held while the string fades.
 */
internal class PitchTracker(
    /** Sounds below this level in dB are ignored. */
    var gate: Double = -60.0,
) {
    /** With [isHeld] the string is no longer heard; this is what it was. */
    data class Reading(val frequency: Double, val isHeld: Boolean = false)

    /** Level of the room while nobody plays, learned from windows without a pitch. */
    var floor = -100.0
        private set

    /** Semitones, exact. */
    private var recent = emptyList<Double>()
    private var newcomers = emptyList<Double>()
    private var smooth = 0.0
    private var heardAt = Double.NEGATIVE_INFINITY

    /** A string must be louder than the gate and stand out from the room. Loud rooms do not close it completely. */
    private val threshold: Double get() {
        val open = maxOf(gate, minOf(floor + 6, -25.0))
        return if (recent.isEmpty()) open else open - 5
    }

    fun add(frame: PitchFrame, time: Double): Reading? {
        if (frame.frequency == null || frame.level <= threshold) {
            if (frame.frequency == null) floor += (if (frame.level > floor) 0.02 else 0.25) * (frame.level - floor)
            newcomers = emptyList()
            return held(time)
        }
        val note = 12 * log2(frame.frequency)
        if (recent.isNotEmpty() && abs(note - median(recent)) < SAME_NOTE) {
            newcomers = emptyList()
            recent = (recent + note).takeLast(LENGTH)
            smooth += 0.4 * (median(recent) - smooth)
        } else {
            newcomers = newcomers.filter { abs(it - note) < SAME_NOTE } + note
            if (newcomers.size < NEEDED) return held(time)
            recent = newcomers
            newcomers = emptyList()
            smooth = median(recent)
        }
        heardAt = time
        return Reading(2.0.pow(smooth / 12))
    }

    private fun held(time: Double): Reading? {
        if (recent.isEmpty()) return null
        if (time - heardAt >= HOLD) { recent = emptyList(); return null }
        // A few missing answers in the middle of a note are not the end of it.
        return Reading(2.0.pow(smooth / 12), isHeld = time - heardAt > 0.2)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    private companion object {
        /** How long the last note stays, in seconds. */
        const val HOLD = 3.0
        /** In semitones. */
        const val SAME_NOTE = 0.6
        const val NEEDED = 3
        const val LENGTH = 5
    }
}
