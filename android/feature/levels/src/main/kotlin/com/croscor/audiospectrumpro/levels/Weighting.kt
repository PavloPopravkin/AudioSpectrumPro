package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.dsp.BiquadCascade
import com.croscor.audiospectrumpro.dsp.BiquadCascade.Section
import kotlin.math.PI
import kotlin.math.exp

/** Frequency weighting of IEC 61672-1: how much each frequency counts in the level. */
internal enum class Weighting {
    /** Like the ear at moderate levels. */
    A,
    /** Nearly flat, for loud sound and bass. */
    C,
    /** No weighting. */
    Z;

    /**
     * The curve as digital filters for any sample rate, 0 dB at 1 kHz.
     *
     * The low poles go through the bilinear transform. The double pole at 12.2 kHz would lose 6 dB at 16 kHz that way,
     * so it is mapped directly (matched z) and a double zero at −0.11 bends the top to within 0.3 dB up to 16 kHz.
     */
    fun filter(sampleRate: Double): BiquadCascade {
        if (this == Z) return BiquadCascade()
        fun pole(hz: Double) = (1 - PI * hz / sampleRate) / (1 + PI * hz / sampleRate)
        fun highPass(a: Double, b: Double) = Section(b0 = 1.0, b1 = -2.0, b2 = 1.0, a1 = -(pole(a) + pole(b)), a2 = pole(a) * pole(b))

        val high = exp(-2 * PI * F4 / sampleRate)
        val top = Section(b0 = 1.0, b1 = 0.22, b2 = 0.0121, a1 = -2 * high, a2 = high * high)
        val low = if (this == A) listOf(highPass(F1, F1), highPass(F2, F3)) else listOf(highPass(F1, F1))
        return BiquadCascade(low + top.scaled(1 / BiquadCascade(low + top).gain(1_000.0, sampleRate)))
    }

    /** Pole frequencies of the analog curves in the standard. */
    private companion object {
        const val F1 = 20.598997
        const val F2 = 107.65265
        const val F3 = 737.86223
        const val F4 = 12_194.217
    }
}

/** Time weighting of IEC 61672-1: how quickly the level follows the sound. [tau] is the time constant in seconds. */
internal enum class TimeWeighting(val tau: Double) { FAST(0.125), SLOW(1.0) }
