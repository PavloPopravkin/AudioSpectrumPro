package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.RealFft
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What `correlate(sound, sound, length, out)` gives, through the transform: for the lags of a low wave the plain sums are
 * ten times the work of everything else in a step.
 */
internal class SelfCorrelation(private val length: Int, private val lags: Int) {
    // Long enough that the end of the sound does not come round to its beginning.
    private val size = Integer.highestOneBit(length + lags - 1) * 2
    private val fft = RealFft(size)
    private val padded = FloatArray(size)
    private val re = FloatArray(size / 2)
    private val im = FloatArray(size / 2)
    private val startRe = FloatArray(size / 2)
    private val startIm = FloatArray(size / 2)

    /** Reads `length + lags` samples of [sound] and writes `lags` values to [out]. */
    fun process(sound: FloatArray, out: FloatArray) {
        sound.copyInto(padded, 0, 0, length)
        padded.fill(0f, length)
        fft.forward(padded, startRe, startIm)
        sound.copyInto(padded, 0, 0, length + lags)
        fft.forward(padded, re, im)
        // The first pair holds two real numbers, 0 Hz and half the sample rate.
        re[0] *= startRe[0]
        im[0] *= startIm[0]
        for (k in 1 until re.size) {
            val r = re[k] * startRe[k] + im[k] * startIm[k]
            im[k] = im[k] * startRe[k] - re[k] * startIm[k]
            re[k] = r
        }
        fft.inverse(re, im, padded)
        val scale = 1f / (4 * size)       // twice from each forward transform, `size` from the inverse one
        for (lag in 0 until lags) out[lag] = padded[lag] * scale
    }
}

/** Measures the period of a wave by comparing it with itself (normalised square difference, McLeod and Wyvill 2005). */
internal class PeriodFinder {
    private val newest = FloatArray(SAMPLES)
    private val selfCorrelation = SelfCorrelation(WINDOW, LAGS)
    private val correlation = FloatArray(LAGS)
    private val heights = FloatArray(2 * STEPS + 1)

    /** The place in lags and the height of the last [findTop]. */
    private var topLag = 0.0
    private var topHeight = 0f

    /** Reads the newest [SAMPLES] of the sound. Null when it does not repeat. */
    fun frequency(sound: FloatArray, sampleRate: Double): Double? {
        if (sound.size < SAMPLES) return null
        sound.copyInto(newest, 0, sound.size - SAMPLES)
        selfCorrelation.process(newest, correlation)
        val own = correlation[0]
        if (own <= 1e-7f * WINDOW) return null
        var energy = own
        for (lag in correlation.indices) {
            correlation[lag] *= 2 / max(own + energy, java.lang.Float.MIN_NORMAL)
            energy += newest[lag + WINDOW] * newest[lag + WINDOW] - newest[lag] * newest[lag]
        }
        return bestLag()?.let { sampleRate / it }
    }

    private fun bestLag(): Double? {
        val first = correlation.indexOfFirst { it < 0 }
        if (first < 0) return null
        var best = correlation[first]
        for (lag in first until LAGS) best = max(best, correlation[lag])
        if (best < CLARITY) return null
        var end = LAGS - REACH - 1
        var found = Double.NaN
        var height = 0f
        var lag = first
        while (lag < end) {
            val here = correlation[lag]
            if (here > 0.25f * best && here > correlation[lag - 1] && here >= correlation[lag + 1]) {
                findTop(lag)
                if (topHeight >= 0.92f * best && topHeight > height) {
                    // The first top that is nearly as good as the best one: later ones are whole multiples of the period.
                    // With noise it can be a ripple on the way up, so a higher one right after it still counts.
                    if (found.isNaN()) end = min(end, (1.15 * lag).toInt() + 2)
                    found = topLag
                    height = topHeight
                }
            }
            lag++
        }
        return if (found.isNaN()) null else middle(found)
    }

    /** The top between the samples: a period of 20 kHz is 2.2 samples long, and no whole lag comes near its end. */
    private fun findTop(lag: Int) {
        val first = (lag - 1) * STEPS
        var highest = 0
        for (index in heights.indices) {
            heights[index] = value(first + index)
            if (heights[index] > heights[highest]) highest = index
        }
        val index = highest.coerceIn(1, heights.size - 2)
        val a = heights[index - 1]
        val b = heights[index]
        val c = heights[index + 1]
        val bend = a - 2 * b + c
        val shift = if (bend < 0) 0.5f * (a - c) / bend else 0f
        topLag = (first + index + shift.toDouble()) / STEPS
        topHeight = b - 0.25f * (a - c) * shift
    }

    /** [place] counts steps. The correlation is the same on both sides of 0. */
    private fun value(place: Int): Float {
        val weights = WEIGHTS[place % STEPS]
        val first = place / STEPS - REACH + 1
        var sum = 0f
        for (index in weights.indices) sum += weights[index] * correlation[abs(first + index)]
        return sum
    }

    /**
     * Noise moves the highest point of a wide top but hardly the parabola through everything around it. A sound with strong
     * overtones has a top that is no parabola, and its highest point is exact.
     */
    private fun middle(lag: Double): Double {
        val centre = lag.roundToInt()
        val reach = min(centre / 16, LAGS - 1 - centre)
        if (reach < 2) return lag
        val mean = reach * (reach + 1) / 3.0          // of the squares from -reach to reach
        var slope = 0.0
        var squares = 0.0
        var bend = 0.0
        var spread = 0.0
        var sum = 0.0
        var power = 0.0
        for (offset in -reach..reach) {
            val x = offset.toDouble()
            val y = correlation[centre + offset].toDouble()
            val square = x * x - mean
            slope += x * y
            squares += x * x
            bend += square * y
            spread += square * square
            sum += y
            power += y * y
        }
        val shape = power - sum * sum / (2 * reach + 1)       // what a parabola has to explain
        if (bend >= 0 || slope * slope / squares + bend * bend / spread <= 0.95 * shape) return lag
        val shift = -0.5 * (slope / squares) / (bend / spread)
        return if (abs(shift) <= reach) centre + shift else lag
    }

    companion object {
        /** A little more than one period of 20 Hz at 48 kHz. The window is as long, or a low wave would not be in it as a whole. */
        private const val LAGS = 2_560
        private const val WINDOW = 2_560
        const val SAMPLES = LAGS + WINDOW

        /** 1 = every period is the same. Below this there is no steady tone. */
        private const val CLARITY = 0.75f

        /** The correlation between two whole lags comes from this many of them on each side, in this many steps. */
        private const val REACH = 32
        private const val STEPS = 8

        /** A sinc under a Hann window for every step. */
        private val WEIGHTS = Array(STEPS) { step ->
            FloatArray(2 * REACH) { index ->
                val x = step.toDouble() / STEPS + REACH - 1 - index
                ((if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)) * (0.5 + 0.5 * cos(PI * x / REACH))).toFloat()
            }
        }
    }
}
