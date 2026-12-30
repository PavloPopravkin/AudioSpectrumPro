package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Second-order filters one after another, transposed direct form II. State and coefficients are `Double`: the poles of
 * the low sections sit so close to 1 that `Float` would shift the curve below 100 Hz.
 */
class BiquadCascade(val sections: List<Section>) {
    constructor(vararg sections: Section) : this(sections.toList())

    /** `y = b0·x + b1·x₁ + b2·x₂ − a1·y₁ − a2·y₂` */
    data class Section(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        /** The same filter, [gain] times as loud. */
        fun scaled(gain: Double) = copy(b0 = b0 * gain, b1 = b1 * gain, b2 = b2 * gain)
    }

    /** z1 and z2 of every section. */
    private val state = DoubleArray(2 * sections.size)

    /** Filters the first [count] samples in place and remembers where it stopped. */
    fun process(samples: DoubleArray, count: Int = samples.size) {
        for ((index, section) in sections.withIndex()) {
            val (b0, b1, b2, a1, a2) = section
            var z1 = state[2 * index]
            var z2 = state[2 * index + 1]
            for (i in 0 until count) {
                val x = samples[i]
                val y = b0 * x + z1
                z1 = b1 * x - a1 * y + z2
                z2 = b2 * x - a2 * y
                samples[i] = y
            }
            state[2 * index] = z1
            state[2 * index + 1] = z2
        }
    }

    /** Forgets the sound so far. */
    fun clear() = state.fill(0.0)

    /** Gain at a frequency, 1 = unchanged. */
    fun gain(hz: Double, sampleRate: Double): Double {
        val w = 2 * PI * hz / sampleRate
        fun magnitude(c0: Double, c1: Double, c2: Double) =
            hypot(c0 + c1 * cos(w) + c2 * cos(2 * w), c1 * sin(w) + c2 * sin(2 * w))
        return sections.fold(1.0) { gain, s -> gain * magnitude(s.b0, s.b1, s.b2) / magnitude(1.0, s.a1, s.a2) }
    }
}
