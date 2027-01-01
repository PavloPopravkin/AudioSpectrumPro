package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.cos

object Window {
    /** Periodic Hann: `0.5 (1 - cos(2πn/size))`, the peak is 1. */
    fun hann(size: Int) = FloatArray(size) { (0.5 * (1 - cos(2 * PI * it / size))).toFloat() }
}

/** A Hann-windowed FFT that gives power per bin, scaled so that a full-scale sine reads 1 whatever the size. */
class PowerSpectrum(val size: Int) {
    /** Bin `k` is centred on `k * rate / size`. Bin 0 is always empty. Written anew by every [process]. */
    val power = FloatArray(size / 2)

    private val fft = RealFft(size)
    private val window = Window.hann(size)
    private val windowed = FloatArray(size)
    private val re = FloatArray(size / 2)
    private val im = FloatArray(size / 2)

    // RealFft gives twice the mathematical transform, so a sine of amplitude A reads |Z| = A * sum(window).
    private val scale = window.sum().let { 1 / (it * it) }

    /** Reads `size` samples of [samples] from [from] on. */
    fun process(samples: FloatArray, from: Int = 0) {
        for (i in 0 until size) windowed[i] = samples[from + i] * window[i]
        fft.forward(windowed, re, im)
        // The first pair holds 0 Hz and half the sample rate packed together; neither is a sound.
        re[0] = 0f
        im[0] = 0f
        for (k in power.indices) power[k] = (re[k] * re[k] + im[k] * im[k]) * scale
    }

    companion object {
        /** Equivalent noise bandwidth of the Hann window, in bins: a sine spreads this much power over its bins. */
        const val NOISE_BANDWIDTH = 1.5f
    }
}
