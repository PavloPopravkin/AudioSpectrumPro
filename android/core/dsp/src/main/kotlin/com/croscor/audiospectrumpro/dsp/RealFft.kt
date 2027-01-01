package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The FFT of real sound, scaled and packed as `vDSP_fft_zrip` of the iPhone app, so that its code can be carried over
 * line by line:
 *
 * - [forward] gives **2 times** the mathematical transform. A sine of amplitude A on a bin reads `|Z| = A * size`.
 * - Bin `k` is centred on `k * rate / size`. `re[0]` holds 0 Hz and `im[0]` half the sample rate, both real.
 * - [inverse] adds the waves up without dividing. `inverse(forward(x))` is `2 * size * x`.
 *
 * One object belongs to one thread.
 */
class RealFft(val size: Int) {
    /** Length of `re` and `im`. */
    val bins = size / 2

    private val order = IntArray(bins)
    /** exp(-2πi k / size) for k below `bins`. */
    private val cosine = FloatArray(bins) { cos(2 * PI * it / size).toFloat() }
    private val sine = FloatArray(bins) { -sin(2 * PI * it / size).toFloat() }

    init {
        require(size >= 4 && size and (size - 1) == 0) { "$size is not a power of two" }
        val shift = 32 - Integer.numberOfTrailingZeros(bins)
        for (i in 0 until bins) order[i] = Integer.reverse(i) ushr shift
    }

    /** Reads `size` samples of [samples] from [from] on. */
    fun forward(samples: FloatArray, re: FloatArray, im: FloatArray, from: Int = 0) {
        for (i in 0 until bins) {
            val place = order[i]
            re[place] = samples[from + 2 * i]
            im[place] = samples[from + 2 * i + 1]
        }
        butterflies(re, im, 1f)
        val first = re[0]
        re[0] = 2 * (first + im[0])
        im[0] = 2 * (first - im[0])
        for (k in 1..bins / 2) {
            val m = bins - k
            val evenRe = re[k] + re[m]
            val evenIm = im[k] - im[m]
            val oddRe = im[k] + im[m]
            val oddIm = re[m] - re[k]
            val turnedRe = oddRe * cosine[k] - oddIm * sine[k]
            val turnedIm = oddRe * sine[k] + oddIm * cosine[k]
            re[k] = evenRe + turnedRe
            im[k] = evenIm + turnedIm
            re[m] = evenRe - turnedRe
            im[m] = turnedIm - evenIm
        }
    }

    /** Writes `size` samples. [re] and [im] hold other numbers afterwards. */
    fun inverse(re: FloatArray, im: FloatArray, samples: FloatArray) {
        val first = re[0]
        re[0] = first + im[0]
        im[0] = first - im[0]
        for (k in 1..bins / 2) {
            val m = bins - k
            val evenRe = re[k] + re[m]
            val evenIm = im[k] - im[m]
            val turnedRe = re[k] - re[m]
            val turnedIm = im[k] + im[m]
            // The turn of `forward` backwards, and then times i.
            val oddRe = turnedRe * cosine[k] + turnedIm * sine[k]
            val oddIm = turnedIm * cosine[k] - turnedRe * sine[k]
            re[k] = evenRe - oddIm
            im[k] = evenIm + oddRe
            re[m] = evenRe + oddIm
            im[m] = oddRe - evenIm
        }
        for (i in 0 until bins) {
            val place = order[i]
            if (place > i) {
                val r = re[i]; re[i] = re[place]; re[place] = r
                val m = im[i]; im[i] = im[place]; im[place] = m
            }
        }
        butterflies(re, im, -1f)
        for (i in 0 until bins) {
            samples[2 * i] = re[i]
            samples[2 * i + 1] = im[i]
        }
    }

    /** The complex transform of `bins` values that already stand in bit-reversed order. */
    private fun butterflies(re: FloatArray, im: FloatArray, direction: Float) {
        var half = 1
        while (half < bins) {
            val step = bins / half
            for (j in 0 until half) {
                val c = cosine[j * step]
                val s = direction * sine[j * step]
                var a = j
                while (a < bins) {
                    val b = a + half
                    val r = re[b] * c - im[b] * s
                    val i = re[b] * s + im[b] * c
                    re[b] = re[a] - r
                    im[b] = im[a] - i
                    re[a] += r
                    im[a] += i
                    a += 2 * half
                }
            }
            half *= 2
        }
    }
}
