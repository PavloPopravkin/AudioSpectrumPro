package com.croscor.audiospectrumpro.tuner

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/** What the tuner shows: the note to reach and how far the sound is from it. */
internal data class TunerFrame(
    /** MIDI number of the note the sound is compared with. */
    val target: Int,
    /** Position in the tuning, null in the chromatic mode. */
    val string: Int?,
    val cents: Double,
    val frequency: Double,
    val isHeld: Boolean = false,
    /** The string has stayed on the note long enough to be done. */
    val isInTune: Boolean = false,
) {
    /** What the eye is told: a string that is just passing the note is neither low nor high. */
    val isClose get() = isInTune || abs(cents) <= TuningJudge.IN_TUNE
}

/** Chooses the string that is being tuned, decides when it is in tune and remembers which ones are done. */
internal class TuningJudge {
    /** Notes of the strings as they sound, capo included. Empty = every note of the scale. */
    var strings = emptyList<Int>()
        set(new) { if (new != field) { field = new; reset() } }
    var a4 = 440.0
        set(new) { if (new != field) { field = new; reset() } }
    /** The note the person chose by a tap; null = the nearest one. */
    var locked: Int? = null
        set(new) { if (new != field) { field = new; target = null } }
    /** Positions of the strings that are done. A new set after every change. */
    var tuned = emptySet<Int>()
        private set

    private var target: Int? = null
    private var closeSince: Double? = null
    private var farSince: Double? = null
    private var isInTune = false

    fun reset() {
        tuned = emptySet()
        startOver()
    }

    /** Forgets the current sound but not the strings that are done. */
    fun startOver() {
        target = null
        closeSince = null
        farSince = null
        isInTune = false
    }

    fun judge(reading: PitchTracker.Reading, time: Double): TunerFrame {
        val note = 69 + 12 * log2(reading.frequency / a4)
        val chosen = locked ?: nearest(note)
        if (chosen != target) {
            startOver()
            target = chosen
        }
        val cents = (note - chosen) * 100
        val string = strings.indexOf(chosen).takeIf { it >= 0 }
        if (reading.isHeld) {
            // Silence is not time on the note.
            closeSince = null
            farSince = null
        } else {
            settle(cents, string, time)
        }
        return TunerFrame(chosen, string, cents, reading.frequency, reading.isHeld, isInTune)
    }

    /** The current note keeps a small advantage, so that a sound halfway between two does not flicker. */
    private fun nearest(note: Double): Int {
        val best = strings.minByOrNull { abs(it - note) } ?: note.roundToInt()
        val current = target ?: return best
        return if (abs(current - note) < abs(best - note) + 0.2) current else best
    }

    private fun settle(cents: Double, string: Int?, time: Double) {
        if (abs(cents) <= IN_TUNE) {
            farSince = null
            val since = closeSince ?: time.also { closeSince = it }
            if (time - since >= SETTLE_TIME) {
                isInTune = true
                if (string != null) tuned = tuned + string
            }
            return
        }
        closeSince = null
        if (abs(cents) > IN_TUNE + 2) isInTune = false
        if (abs(cents) <= 8 || string == null || string !in tuned) { farSince = null; return }
        val since = farSince ?: time.also { farSince = it }
        if (time - since >= FORGET_TIME) tuned = tuned - string
    }

    companion object {
        /** Cents. */
        const val IN_TUNE = 3.0
        private const val SETTLE_TIME = 0.35
        private const val FORGET_TIME = 0.6
    }
}
