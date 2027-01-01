package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.PowerSpectrum
import com.croscor.audiospectrumpro.dsp.moveTowards
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The averaged power of both transforms. Always power, never decibels: an average of decibels reads too low.
 * [time] is the exponential time constant in seconds.
 */
internal class AveragedPower(private val time: Double, longBins: Int, shortBins: Int) {
    val long = FloatArray(longBins)
    val short = FloatArray(shortBins)
    private var heard = 0.0

    /**
     * [elapsed] is the sound time since the last call. A fresh average is a plain mean until it is [time] old,
     * so the first pictures are right instead of rising from zero.
     */
    fun add(newLong: FloatArray, newShort: FloatArray, elapsed: Double) {
        val isAfterPause = elapsed > 1       // then the past no longer belongs to the picture
        val step = if (isAfterPause) 0.02 else elapsed
        heard = if (isAfterPause) step else heard + step
        val share = max(1 - exp(-step / time), min(step / heard, 1.0)).toFloat()
        long.moveTowards(newLong, share)
        short.moveTowards(newShort, share)
    }
}

/**
 * Turns the newest sound into averaged spectra.
 *
 * Two transforms run side by side: a long one that separates bass notes and a short one that follows fast changes above.
 */
internal class SpectrumAnalyzer(val sampleRate: Double) {
    val longStep = sampleRate / LONG_SIZE
    val shortStep = sampleRate / SHORT_SIZE
    private val long = PowerSpectrum(LONG_SIZE)
    private val short = PowerSpectrum(SHORT_SIZE)
    private val longBins = (BLEND_HIGH / longStep).toInt() + 4

    /** 0.125 s, "Fast" on a sound level meter. */
    val fast = AveragedPower(0.125, longBins, SHORT_SIZE / 2)

    /** 1 s, "Slow". */
    val slow = AveragedPower(1.0, longBins, SHORT_SIZE / 2)

    /** Power per bin of the newest short transform, not averaged. */
    val newest get() = short.power

    /** [samples] holds at least [LONG_SIZE] samples, the newest last; [fresh] of them were not there last time. */
    fun process(samples: FloatArray, fresh: Int) {
        if (samples.size < LONG_SIZE) return
        long.process(samples, samples.size - LONG_SIZE)
        short.process(samples, samples.size - SHORT_SIZE)
        val elapsed = fresh / sampleRate
        fast.add(long.power, short.power, elapsed)
        slow.add(long.power, short.power, elapsed)
    }

    companion object {
        const val LONG_SIZE = 16_384
        const val SHORT_SIZE = 4_096

        /** Below this the long transform is used, above it the short one. */
        const val SPLIT = 250.0

        /** The curve goes over from one transform to the other between these two. */
        const val BLEND_LOW = 125.0
        const val BLEND_HIGH = 500.0
    }
}
