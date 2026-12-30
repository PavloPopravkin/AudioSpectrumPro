package com.croscor.audiospectrumpro.dsp

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/** The nearest note of equal temperament and how far the sound is from it: [cents] is -50..50. */
data class Pitch(val frequency: Double, val midi: Int, val cents: Double) {
    val name get() = NAMES[midi.mod(12)]

    /** Scientific: A4 = 440 Hz, middle C = C4. */
    val octave get() = midi.floorDiv(12) - 1
    val label get() = "$name$octave"

    companion object {
        val NAMES = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

        /** Null when there is no such pitch: a frequency of 0, or one that is not a number. */
        fun of(frequency: Double, a4: Double = 440.0): Pitch? {
            if (!(frequency > 0 && a4 > 0 && frequency.isFinite())) return null
            val exact = 69 + 12 * log2(frequency / a4)
            // Halves go away from zero, as in Swift; kotlin.math.round would take them to the even side.
            val nearest = if (exact < 0) -floor(-exact + 0.5) else floor(exact + 0.5)
            return Pitch(frequency, nearest.toInt(), (exact - nearest) * 100)
        }

        fun frequency(midi: Int, a4: Double = 440.0): Double = a4 * 2.0.pow((midi - 69) / 12.0)
    }
}

/** The audible band on a logarithmic axis: 20 Hz at 0, 20 kHz at 1. Every chart and dial uses this one. */
object FrequencyScale {
    const val LOW = 20.0
    const val HIGH = 20_000.0
    private val span = ln(HIGH / LOW)

    fun position(hz: Double): Double = ln(maxOf(hz, 1e-3) / LOW) / span
    fun hz(position: Double): Double = LOW * exp(position * span)

    /** Where a chart writes a number, and where it draws a line. */
    val labels = listOf(50.0, 100.0, 200.0, 500.0, 1_000.0, 2_000.0, 5_000.0, 10_000.0)
    val lines = listOf(10.0, 100.0, 1_000.0).flatMap { decade -> (1..9).map { it * decade } }.drop(1) + listOf(10_000.0, 20_000.0)
}
