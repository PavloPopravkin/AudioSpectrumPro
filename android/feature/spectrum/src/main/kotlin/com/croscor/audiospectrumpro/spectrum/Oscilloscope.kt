package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.peak
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A piece of sound to draw. Point `i` lies at `start + i * step`, a share of the width; the width lasts [span] seconds.
 * Never changed once it is made.
 */
internal class Wave(val values: FloatArray, val start: Double, val step: Double, val span: Double, val peak: Float) {
    companion object { val NONE = Wave(FloatArray(0), 0.0, 0.0, 0.02, 0f) }
}

/** Cuts a piece out of the newest sound that starts at the same place of the wave every time, so that it stands still. */
internal class Oscilloscope {
    var wave = Wave.NONE
        private set

    private val candidates = DoubleArray(MAX_CANDIDATES)
    private val memory = FloatArray(PROBES)
    private var memorySpan = 0

    /** [samples] holds the newest sound, longer than [span] and the search together. */
    fun capture(samples: FloatArray, span: Double, sampleRate: Double) {
        val length = (span * sampleRate).toInt()
        if (length <= 1 || samples.size <= length + 4) return
        if (length != memorySpan) {
            memorySpan = length
            memory.fill(0f)
        }
        val newest = samples.size - length - 3
        val start = trigger(samples, max(newest - SEARCH, 1), newest, length)
        for (probe in memory.indices) memory[probe] = sample(samples, start, probe, length)
        wave = cut(samples, start, length, span)
    }

    /**
     * The rising zero crossing after which the sound looks most like the last picture, or [last] when there is none. A
     * crossing counts only when the wave was clearly below zero before it (hysteresis), so noise around zero does not trigger.
     */
    private fun trigger(samples: FloatArray, first: Int, last: Int, length: Int): Double {
        var low = 0f
        for (index in first until last) low = min(low, samples[index])
        val threshold = low * 0.3f
        if (threshold >= -1e-6f) return last.toDouble()
        var isArmed = false
        var count = 0
        for (index in first until last) {
            if (samples[index] < threshold) isArmed = true
            if (!isArmed || samples[index] < 0) continue
            isArmed = false
            val before = samples[index - 1]
            // The exact place between two samples: whole samples would make a short time base tremble.
            candidates[count % MAX_CANDIDATES] = index - 1 + (before / (before - samples[index])).toDouble()
            count++
        }
        if (count == 0) return last.toDouble()
        var best = candidates[(count - 1) % MAX_CANDIDATES]
        var bestError = Float.POSITIVE_INFINITY
        for (offset in 1..min(count, MAX_CANDIDATES)) {
            val candidate = candidates[(count - offset) % MAX_CANDIDATES]
            var error = 0f
            for (probe in memory.indices) error += abs(sample(samples, candidate, probe, length) - memory[probe])
            // A later one of two equal pictures wins: it is the newer sound.
            if (error < bestError * 0.98f) {
                bestError = error
                best = candidate
            }
        }
        return best
    }

    private fun sample(samples: FloatArray, start: Double, probe: Int, length: Int): Float {
        val place = start + (probe * length).toDouble() / PROBES
        val index = place.toInt()
        return samples[index] + (place - index).toFloat() * (samples[index + 1] - samples[index])
    }

    private fun cut(samples: FloatArray, start: Double, length: Int, span: Double): Wave {
        val first = start.toInt()
        val peak = samples.peak(first, first + length)
        if (length + 2 <= POINTS) {
            return Wave(samples.copyOfRange(first, first + length + 2), (first - start) / length, 1.0 / length, span, peak)
        }
        val columns = POINTS / 2
        val values = FloatArray(columns * 2)
        for (column in 0 until columns) {
            val from = first + column * length / columns
            var low = from
            var high = from
            for (index in from until first + (column + 1) * length / columns) {
                if (samples[index] < samples[low]) low = index
                if (samples[index] > samples[high]) high = index
            }
            values[2 * column] = samples[min(low, high)]
            values[2 * column + 1] = samples[max(low, high)]
        }
        return Wave(values, 0.0, 1.0 / (values.size - 1), span, peak)
    }

    companion object {
        /** A drawn wave has at most this many points; longer pieces keep the lowest and highest sample of each column. */
        const val POINTS = 1_282

        /** At 0.98 of full scale the converter has nothing left. */
        const val CLIPPING = 0.98f

        /** How far back a starting point may lie. */
        private const val SEARCH = 4_096
        private const val MAX_CANDIDATES = 48
        private const val PROBES = 96
    }
}
