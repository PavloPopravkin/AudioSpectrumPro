package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.dsp.peak
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The highest point of the waveform between the samples, by 4x oversampling (BS.1770, annex 2).
 * A converter or an encoder rebuilds these points, so they can clip although no sample does.
 */
internal class TruePeakMeter {
    /** 1 = full scale. */
    var peak = 0f
        private set

    /** The last samples, which the next ones continue. */
    private val tail = FloatArray(TAPS - 1)
    private var tailCount = tail.size
    private var padded = FloatArray(0)

    fun process(samples: FloatArray, count: Int = samples.size) {
        if (count == 0) return
        val all = tailCount + count
        if (padded.size < all) padded = FloatArray(all)
        tail.copyInto(padded, 0, 0, tailCount)
        samples.copyInto(padded, tailCount, 0, count)

        var highest = max(peak, samples.peak(0, count))
        // Fewer than new samples only after an interruption, until the interpolator is full again.
        for (start in 0..all - TAPS) {
            for (phase in phases) {
                var sum = 0f
                for (i in 0 until TAPS) sum += padded[start + i] * phase[i]
                highest = max(highest, abs(sum))
            }
        }
        peak = highest
        tailCount = min(tail.size, all)
        padded.copyInto(tail, 0, all - tailCount, all)
    }

    /** The sound is over: silence behind it brings out the points between the last samples. */
    fun finish() = process(FloatArray(TAPS / 2))

    /**
     * The next samples do not continue the last ones. Neither these nor silence may stand before them: the jump would
     * make a peak that was never there.
     */
    fun interrupt() { tailCount = 0 }

    fun reset() {
        interrupt()
        peak = 0f
    }

    private companion object {
        const val TAPS = 16

        /** Interpolators for the points a quarter, a half and three quarters of the way to the next sample. */
        val phases = arrayOf(interpolator(0.25), interpolator(0.5), interpolator(0.75))

        /** A sinc under a Kaiser window (β = 4): flat within 0.15 dB up to 0.42 of the sample rate. */
        fun interpolator(fraction: Double): FloatArray {
            fun bessel(x: Double): Double {
                var term = 1.0
                var sum = 1.0
                for (k in 1..20) { term *= (x / 2 / k) * (x / 2 / k); sum += term }
                return sum
            }
            val half = TAPS / 2.0
            val kernel = DoubleArray(TAPS) { index ->
                val t = index - (half - 1) - fraction
                sin(PI * t) / (PI * t) * bessel(4 * sqrt(max(0.0, 1 - (t / half) * (t / half)))) / bessel(4.0)
            }
            val sum = kernel.sum()
            return FloatArray(TAPS) { (kernel[it] / sum).toFloat() }
        }
    }
}
