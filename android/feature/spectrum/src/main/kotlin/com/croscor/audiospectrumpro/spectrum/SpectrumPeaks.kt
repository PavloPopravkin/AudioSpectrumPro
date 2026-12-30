package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.FrequencyScale
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** [level] in dBFS, without tilt and sensitivity. */
internal data class SpectrumPeak(val hz: Double, val level: Double)

/** Distance in octaves. */
internal fun octaves(a: Double, b: Double): Double = abs(log2(a / b))

/** Finds the tones that stand out of a narrowband curve. */
internal object PeakFinder {
    /** A peak is a tone when it rises this far over the mean of the octave around it. Averaged noise stays under it. */
    const val EXCESS = 11f

    /** In the slow average noise is calmer, so a lower tone can be told from it. */
    const val CALM_EXCESS = 7.5f
    const val LIMIT = 5
    private const val QUIETEST = -100f

    /** Two peaks closer than a sixth of an octave are one for the eye. */
    private const val DISTANCE = 1.0 / 6

    /** The axis with a hair to spare: the measured top of a tone of exactly 20 Hz lies at 19.96. */
    private val range = FrequencyScale.LOW * 0.995..FrequencyScale.HIGH * 1.0005

    /** Strongest first. */
    fun find(line: SpectrumLine, excess: Float = EXCESS): List<SpectrumPeak> {
        val around = means(line.values)
        val found = ArrayList<SpectrumPeak>()
        for (index in line.points.indices) {
            if (line.points[index] <= QUIETEST || !line.isSummit(index)) continue
            line.summit(index) { hz, level ->
                if (hz in range) {
                    val column = (FrequencyScale.position(hz) * (around.size - 1)).roundToInt().coerceIn(around.indices)
                    if (level - around[column] >= excess) found += SpectrumPeak(hz, level.toDouble())
                }
            }
        }
        val kept = ArrayList<SpectrumPeak>()
        for (peak in found.sortedByDescending { it.level }) {
            if (kept.size < LIMIT && kept.none { octaves(it.hz, peak.hz) < DISTANCE }) kept += peak
        }
        return kept
    }

    /** Mean over half an octave to each side. */
    private fun means(values: FloatArray): FloatArray {
        val reach = (values.size / log2(FrequencyScale.HIGH / FrequencyScale.LOW) / 2).toInt()
        val sums = FloatArray(values.size + 1)
        for (index in values.indices) sums[index + 1] = sums[index] + values[index]
        return FloatArray(values.size) { index ->
            val low = max(index - reach, 0)
            val high = min(index + reach + 1, values.size)
            (sums[high] - sums[low]) / (high - low)
        }
    }
}

/** Keeps the main readout on one tone while another one is only a little stronger. */
internal class SteadyPeak {
    var current: SpectrumPeak? = null
        private set

    fun update(peaks: List<SpectrumPeak>) {
        val strongest = peaks.firstOrNull()
        val same = current?.let { last -> peaks.firstOrNull { octaves(it.hz, last.hz) < 1.0 / 24 } }
        current = if (strongest != null && same != null && strongest.level - same.level < LEAD) same else strongest
    }

    private companion object { const val LEAD = 2.0 }
}
