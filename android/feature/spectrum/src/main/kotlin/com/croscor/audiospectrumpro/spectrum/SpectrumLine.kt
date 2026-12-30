package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.Decibel
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min

/**
 * One narrowband curve from 20 Hz to 20 kHz in dB, 0 dB = a full-scale sine.
 *
 * A short transform collects four times as much noise per bin as a long one, 6 dB. A hard switch would draw a step, so
 * both are mixed over two octaves around 250 Hz. A tone has the same height in both and keeps it.
 */
internal class SpectrumLine(analyzer: SpectrumAnalyzer) {
    /** [index]: place of the centre between that point and the next one. [from] until [to]: the points inside the column. */
    private class Column(val index: Int, val fraction: Float, val from: Int, val to: Int)
    private class Blend(val index: Int, val fraction: Float, val share: Float)

    /** Centre frequencies of [points]: bins of the long transform up to 500 Hz, of the short one above. */
    val frequencies: DoubleArray
    val points: FloatArray

    /** The curve on the logarithmic axis of [FrequencyScale], one value per column. */
    val values = FloatArray(COLUMNS) { Decibel.SILENCE }

    private val columns: Array<Column>

    /** For every point of the long transform: where it lies in the short one and how much of that one it takes. */
    private val blends: Array<Blend>
    private val firstShortBin: Int
    private val longLevels = FloatArray(analyzer.fast.long.size) { Decibel.SILENCE }
    private val shortLevels = FloatArray(analyzer.fast.short.size) { Decibel.SILENCE }
    private val summits: FloatArray

    init {
        val longStep = analyzer.longStep
        val shortStep = analyzer.shortStep
        val longCount = (SpectrumAnalyzer.BLEND_HIGH / longStep).toInt()
        firstShortBin = (longCount * longStep / shortStep).toInt() + 1
        val lastShortBin = min((FrequencyScale.HIGH * 1.02 / shortStep).toInt(), SpectrumAnalyzer.SHORT_SIZE / 2 - 1)
        frequencies = DoubleArray(longCount + lastShortBin - firstShortBin + 1) {
            if (it < longCount) (it + 1) * longStep else (it - longCount + firstShortBin) * shortStep
        }
        points = FloatArray(frequencies.size) { Decibel.SILENCE }
        summits = points.copyOf()

        blends = Array(longCount) {
            val hz = (it + 1) * longStep
            val place = hz / shortStep
            val way = (log2(hz / SpectrumAnalyzer.BLEND_LOW) / log2(SpectrumAnalyzer.BLEND_HIGH / SpectrumAnalyzer.BLEND_LOW)).coerceIn(0.0, 1.0)
            Blend(place.toInt(), (place - place.toInt()).toFloat(), (way * way * (3 - 2 * way)).toFloat())
        }

        val last = COLUMNS - 1.0
        var next = 0
        columns = Array(COLUMNS) { column ->
            val low = FrequencyScale.hz((column - 0.5) / last)
            val high = FrequencyScale.hz((column + 0.5) / last)
            val centre = FrequencyScale.hz(column / last)
            while (next < frequencies.size && frequencies[next] < low) next++
            var end = next
            while (end < frequencies.size && frequencies[end] < high) end++
            var index = next
            while (index > 0 && (index >= frequencies.size || frequencies[index] > centre)) index--
            index = min(index, frequencies.size - 2)
            val fraction = (centre - frequencies[index]) / (frequencies[index + 1] - frequencies[index])
            Column(index, fraction.coerceIn(0.0, 1.0).toFloat(), next, end)
        }
    }

    fun update(average: AveragedPower) {
        Decibel.convert(average.long, longLevels)
        Decibel.convert(average.short, shortLevels)
        join()
        // A tone between two bins reads up to 1.4 dB low in both; the parabola through its top brings that back.
        for (index in points.indices) summits[index] = if (isSummit(index)) summit(index) { _, level -> level } else points[index]
        for (index in columns.indices) {
            val column = columns[index]
            var level = cubic(points, column.index, column.fraction)
            // The highest point in reach of the column, so that a tone never falls between two columns.
            for (point in column.from until column.to) level = max(level, summits[point])
            values[index] = level
        }
    }

    /** Hands over the exact top of the curve at the local maximum [index]. */
    inline fun <R> summit(index: Int, use: (hz: Double, level: Float) -> R): R {
        if (index <= 0 || index >= points.size - 1) return use(frequencies[index], points[index])
        val left = frequencies[index - 1] - frequencies[index]
        val right = frequencies[index + 1] - frequencies[index]
        val a = (points[index - 1] - points[index]).toDouble()
        val b = (points[index + 1] - points[index]).toDouble()
        // Parabola y = p x^2 + q x through the point and both neighbours, which may be unequally far.
        val p = (a / left - b / right) / (left - right)
        val q = a / left - p * left
        if (p >= 0) return use(frequencies[index], points[index])
        val x = (-q / (2 * p)).coerceIn(left, right)
        return use(frequencies[index] + x, points[index] + ((p * x + q) * x).toFloat())
    }

    fun isSummit(index: Int): Boolean =
        index > 0 && index < points.size - 1 && points[index] > points[index - 1] && points[index] >= points[index + 1]

    private fun join() {
        for (index in blends.indices) {
            val blend = blends[index]
            val long = longLevels[index + 1]
            points[index] = if (blend.share == 0f) long else long + blend.share * (cubic(shortLevels, blend.index, blend.fraction) - long)
        }
        shortLevels.copyInto(points, blends.size, firstShortBin, firstShortBin + points.size - blends.size)
    }

    companion object {
        const val COLUMNS = 640

        /** Catmull-Rom between [index] and the next value. */
        private fun cubic(values: FloatArray, index: Int, t: Float): Float {
            val last = values.size - 1
            val a = values[max(index - 1, 0)]
            val b = values[index]
            val c = values[min(index + 1, last)]
            val d = values[min(index + 2, last)]
            return b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)))
        }
    }
}
