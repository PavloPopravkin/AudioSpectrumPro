package com.croscor.audiospectrumpro.spectrum

import kotlin.math.exp
import kotlin.math.max

/**
 * The upper end of an automatic range. It makes room at once when the sound gets louder, and comes down only after the
 * sound has been much quieter for a while, so the picture does not pump with the music.
 *
 * [steps] are the possible ends in dB, rising; [margin] is the free space kept above the loudest value.
 */
internal class SteadyTop(private val steps: DoubleArray, private val margin: Double) {
    private var goal = Double.NaN
    private var loudest = Double.NEGATIVE_INFINITY
    private var quietFor = 0.0

    /** Moves smoothly to the chosen step. */
    var value = steps.last()
        private set

    fun update(peak: Double, elapsed: Double) {
        if (goal.isNaN()) {
            goal = stepOver(peak)
            value = goal
            return
        }
        val wanted = stepOver(peak)
        val below = steps.indexOfLast { it < goal }
        if (wanted > goal) {
            goal = wanted
            restartWaiting()
        } else if (below >= 0 && peak + margin < steps[below] - margin) {
            // Comes down only when the sound would fit under the next step with room to spare.
            loudest = max(loudest, peak)
            quietFor += elapsed
            if (quietFor >= WAIT) {
                goal = stepOver(loudest)
                restartWaiting()
            }
        } else {
            restartWaiting()
        }
        value += (1 - exp(-elapsed / GLIDE)) * (goal - value)
    }

    private fun restartWaiting() {
        loudest = Double.NEGATIVE_INFINITY
        quietFor = 0.0
    }

    private fun stepOver(peak: Double): Double {
        for (step in steps) if (step >= peak + margin) return step
        return steps.last()
    }

    private companion object {
        const val WAIT = 4.0
        const val GLIDE = 0.12
    }
}
