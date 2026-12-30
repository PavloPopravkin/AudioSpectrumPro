package com.croscor.audiospectrumpro.room

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow

/** What the room answers to a click, computed from what it answered to a sweep. [onset] is the direct sound. */
internal class ImpulseResponse private constructor(val samples: FloatArray, val onset: Int) {
    companion object {
        /** The direct sound must stand this many dB above the noise, otherwise no sweep was heard: noise alone peaks at 14. */
        private const val AUDIBLE_PEAK = 20

        /** [recording] holds the sweep at any delay. Null if the sweep is not in it. */
        fun of(recording: FloatArray, sweep: ExponentialSweep, rate: Double): ImpulseResponse? {
            val reference = sweep.samples(rate)
            val fft = LargeFft(recording.size + reference.size)
            val answer = divide(fft.forward(recording), fft.forward(reference), sweep, rate / fft.size)
            // Distortion of the speaker comes out before the direct sound and wraps to the end, which is cut off here.
            val samples = fft.inverse(answer, recording.size)
            // Later than this the noise of the high notes is missing, because the recording ends.
            val onset = onsetIn(samples, max(0, samples.size - reference.size), rate) ?: return null
            return ImpulseResponse(samples, onset)
        }

        /**
         * H = Y·X* / (|X|² + ε), written over [y]: ε is negligible inside the sweep and large outside, where a division
         * would only raise noise.
         */
        private fun divide(y: LargeFft.Spectrum, x: LargeFft.Spectrum, sweep: ExponentialSweep, binWidth: Double): LargeFft.Spectrum {
            val power = FloatArray(x.re.size) { x.re[it] * x.re[it] + x.im[it] * x.im[it] }
            val strongest = power.max().toDouble()
            for (k in power.indices) {
                val divisor = power[k] + (strongest * regularisationAt(k * binWidth, sweep)).toFloat()
                val re = x.re[k] * y.re[k] + x.im[k] * y.im[k]
                val im = x.re[k] * y.im[k] - x.im[k] * y.re[k]
                y.re[k] = re / divisor
                y.im[k] = im / divisor
            }
            // 0 Hz and half the rate share one packed bin and carry nothing.
            y.re[0] = 0f
            y.im[0] = 0f
            return y
        }

        /**
         * 1e-8 inside, 1e-2 outside. The change happens within the sixth of an octave before each end of the sweep:
         * further out the sweep has no energy left and the noise there would be blown up.
         */
        private fun regularisationAt(hz: Double, sweep: ExponentialSweep): Double {
            if (hz <= 0) return 1e-2
            val octavesOutside = max(log2(sweep.low / hz), log2(hz / sweep.high))
            val share = (1 + 6 * octavesOutside).coerceIn(0.0, 1.0)
            return 10.0.pow(-8 + 6 * (0.5 - 0.5 * cos(PI * share)))
        }

        /** The first sample within 20 dB of the strongest of the first [count], at most 100 ms before it. */
        private fun onsetIn(samples: FloatArray, count: Int, rate: Double): Int? {
            if (count == 0) return null
            var peak = 0
            for (i in 0 until count) if (abs(samples[i]) > abs(samples[peak])) peak = i
            val value = abs(samples[peak])
            // The median hardly notices the room; for noise it is 0.6745 of the RMS level.
            val some = FloatArray((count + 15) / 16) { abs(samples[16 * it]) }.apply { sort() }
            val noise = max(some[some.size / 2] / 0.6745f, java.lang.Float.MIN_NORMAL)
            if (value <= 0 || 20 * log10(value / noise) <= AUDIBLE_PEAK) return null
            return (max(0, peak - (0.1 * rate).toInt())..peak).first { abs(samples[it]) >= value / 10 }
        }
    }
}
