package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Made-up sounds, one sample after another. The noise is the same in every run and the same as in the tests of the iPhone
 * app: thresholds depend on it.
 */
class TestSound(private var seed: Long = 0x2545F4914F6CDD1D) {
    private val rows = DoubleArray(7)

    fun white(): Double {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 7)
        seed = seed xor (seed shl 17)
        return seed.toDouble() / Long.MAX_VALUE.toDouble()
    }

    /** Paul Kellett's filter, within 0.05 dB of -3 dB per octave above 10 Hz at 44.1 kHz. */
    fun pink(): Double {
        val white = white()
        rows[0] = 0.99886 * rows[0] + white * 0.0555179
        rows[1] = 0.99332 * rows[1] + white * 0.0750759
        rows[2] = 0.96900 * rows[2] + white * 0.1538520
        rows[3] = 0.86650 * rows[3] + white * 0.3104856
        rows[4] = 0.55000 * rows[4] + white * 0.5329522
        rows[5] = -0.7616 * rows[5] - white * 0.0168980
        val sum = rows.sum() + white * 0.5362
        rows[6] = white * 0.115926
        return sum * 0.11
    }

    companion object {
        const val RATE = 48_000.0

        fun sine(hz: Double, index: Int, rate: Double = RATE): Double = sin(2 * PI * hz * index / rate)

        inline fun make(seconds: Double, rate: Double = RATE, sample: (Int) -> Double) =
            FloatArray((seconds * rate).toInt()) { sample(it).toFloat() }

        fun pinkNoise(seconds: Double, gain: Double = 0.1): FloatArray {
            val sound = TestSound()
            return make(seconds) { gain * sound.pink() }
        }

        /** A peaking equalizer after the Audio EQ Cookbook: [gain] dB around [hz]. */
        fun resonance(hz: Double, gain: Double, q: Double, input: FloatArray, rate: Double = RATE): FloatArray {
            val a = 10.0.pow(gain / 40)
            val w = 2 * PI * hz / rate
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha / a
            val filter = BiquadCascade(BiquadCascade.Section(
                b0 = (1 + alpha * a) / a0, b1 = -2 * cos(w) / a0, b2 = (1 - alpha * a) / a0,
                a1 = -2 * cos(w) / a0, a2 = (1 - alpha / a) / a0,
            ))
            val samples = DoubleArray(input.size) { input[it].toDouble() }
            filter.process(samples)
            return FloatArray(samples.size) { samples[it].toFloat() }
        }
    }
}
