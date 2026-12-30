package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.PowerSpectrum
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Sums the power between two frequencies. A bin that lies across an edge is split, so no power is lost or counted twice. */
internal class BandBank(edges: List<ClosedRange<Double>>, analyzer: SpectrumAnalyzer) {
    private class Band(val usesLong: Boolean, val first: Int, val weights: FloatArray, val step: Double)

    private val bands = edges.map { edge ->
        val low = edge.start
        val high = edge.endInclusive
        val usesLong = sqrt(low * high) < SpectrumAnalyzer.SPLIT * 0.95
        val step = if (usesLong) analyzer.longStep else analyzer.shortStep
        val last = (if (usesLong) analyzer.fast.long.size else analyzer.fast.short.size) - 1
        val first = (low / step).roundToInt().coerceIn(1, last)
        val end = (high / step).roundToInt().coerceIn(first, last)
        Band(usesLong, first, FloatArray(end - first + 1) { offset ->
            val bin = first + offset
            (max(min((bin + 0.5) * step, high) - max((bin - 0.5) * step, low), 0.0) / step).toFloat()
        }, step)
    }

    /** 1 = the power of a full-scale sine, so a tone reads the same here and in the narrowband line. */
    fun power(index: Int, average: AveragedPower): Float {
        val band = bands[index]
        val bins = if (band.usesLong) average.long else average.short
        var sum = 0f
        for (offset in band.weights.indices) sum += band.weights[offset] * bins[band.first + offset]
        return sum / PowerSpectrum.NOISE_BANDWIDTH
    }

    /** Where the power of a band is concentrated. */
    fun centre(index: Int, average: AveragedPower): Double {
        val band = bands[index]
        val bins = if (band.usesLong) average.long else average.short
        var sum = 0.0
        var moment = 0.0
        for (offset in band.weights.indices) {
            val power = (band.weights[offset] * bins[band.first + offset]).toDouble()
            sum += power
            moment += power * (band.first + offset)
        }
        return (if (sum > 0) moment / sum else band.first.toDouble()) * band.step
    }
}

/**
 * The 31 third-octave bands from 20 Hz to 20 kHz with the base-10 edges of IEC 61260.
 * They are summed from an FFT and not made with filters, so no accuracy class is claimed.
 */
internal object ThirdOctave {
    const val COUNT = 31
    private val names = doubleArrayOf(20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0, 200.0, 250.0, 315.0, 400.0, 500.0,
        630.0, 800.0, 1_000.0, 1_250.0, 1_600.0, 2_000.0, 2_500.0, 3_150.0, 4_000.0, 5_000.0, 6_300.0, 8_000.0, 10_000.0, 12_500.0,
        16_000.0, 20_000.0)

    /** The name printed on graphic equalizers: 31.5, 160, 6300. */
    fun nominal(index: Int): Double = names[index.coerceIn(0, COUNT - 1)]

    fun edges(index: Int): ClosedRange<Double> {
        val middle = (index - 17) / 10.0
        return 1_000 * 10.0.pow(middle - 0.05)..1_000 * 10.0.pow(middle + 0.05)
    }

    fun index(hz: Double): Int = ((10 * log10(max(hz, 1.0) / 1_000)).roundToInt() + 17).coerceIn(0, COUNT - 1)

    /** 0..1 along an axis on which every band is equally wide. */
    fun position(hz: Double): Double = (10 * log10(max(hz, 1.0) / 1_000) + 17.5) / COUNT
    fun hz(position: Double): Double = 1_000 * 10.0.pow((position * COUNT - 17.5) / 10)
}
