package com.croscor.audiospectrumpro.room

import com.croscor.audiospectrumpro.dsp.BiquadCascade
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One octave around a centre frequency, 48 dB per octave on both sides: a softer filter lets a long decay next door leak
 * into a short one.
 */
internal class OctaveBand(val hz: Double) {
    val low = hz / sqrt(2.0)
    val high = hz * sqrt(2.0)

    /**
     * Filters `samples[from until to]` backwards in time, so that the ringing of the filter falls before a decay and not
     * into it.
     */
    fun filterReversed(samples: FloatArray, from: Int, to: Int, rate: Double): DoubleArray {
        val filter = BiquadCascade(Q.flatMap { listOf(highPass(low, it, rate), lowPass(high, it, rate)) })
        val turned = DoubleArray(to - from) { samples[to - 1 - it].toDouble() }
        filter.process(turned)
        turned.reverse()
        return turned
    }

    // Bilinear transform with the corner frequency kept in place.

    private fun highPass(corner: Double, q: Double, rate: Double) = section(corner, q, rate) { (1 + it) / 2 to -(1 + it) }
    private fun lowPass(corner: Double, q: Double, rate: Double) = section(corner, q, rate) { (1 - it) / 2 to 1 - it }

    /** [ends] gives b0 = b2 and b1 for the cosine of the corner. */
    private inline fun section(corner: Double, q: Double, rate: Double, ends: (Double) -> Pair<Double, Double>): BiquadCascade.Section {
        val w = 2 * PI * corner / rate
        val alpha = sin(w) / (2 * q)
        val a0 = 1 + alpha
        val (outer, inner) = ends(cos(w))
        return BiquadCascade.Section(outer / a0, inner / a0, outer / a0, -2 * cos(w) / a0, (1 - alpha) / a0)
    }

    private companion object {
        /** Of the four sections of an 8th-order Butterworth filter. */
        val Q = listOf(0.5098, 0.6013, 0.9000, 2.5629)
    }
}
