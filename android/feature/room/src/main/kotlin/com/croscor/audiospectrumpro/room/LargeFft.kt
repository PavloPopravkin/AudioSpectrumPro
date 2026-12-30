package com.croscor.audiospectrumpro.room

import com.croscor.audiospectrumpro.dsp.RealFft

/**
 * One real FFT over a whole recording, as large as the next power of two that holds [count] samples. [forward] gives
 * the plain sum over the samples, [inverse] undoes it.
 */
internal class LargeFft(count: Int) {
    /** `re[0]` is 0 Hz, `im[0]` is half the sample rate. */
    class Spectrum(val re: FloatArray, val im: FloatArray)

    val size = maxOf(16, if (count.countOneBits() == 1) count else count.takeHighestOneBit() * 2)
    val bins = size / 2
    private val fft = RealFft(size)

    /** Shorter input is followed by silence. */
    fun forward(samples: FloatArray): Spectrum {
        val spectrum = Spectrum(FloatArray(bins), FloatArray(bins))
        fft.forward(samples.copyOf(size), spectrum.re, spectrum.im)
        // The packed transform is twice the plain sum.
        spectrum.re.scale(0.5f)
        spectrum.im.scale(0.5f)
        return spectrum
    }

    /** The first [length] samples. [spectrum] holds other numbers afterwards. */
    fun inverse(spectrum: Spectrum, length: Int): FloatArray {
        val samples = FloatArray(size)
        fft.inverse(spectrum.re, spectrum.im, samples)
        samples.scale(1f / size)
        return samples.copyOf(length)
    }

    private fun FloatArray.scale(factor: Float) { for (i in indices) this[i] *= factor }
}
