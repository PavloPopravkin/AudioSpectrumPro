package com.croscor.audiospectrumpro.levels

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Block loudness counted in steps of 0.01 LU above the absolute gate of −70 LUFS.
 *
 * The gate of BS.1770 depends on the mean of the whole measurement, so every block has to be looked at again each time.
 * A list of blocks would grow for hours; this stays at one size. The energy is summed per step, so means are exact.
 */
internal class LoudnessHistogram {
    private val counts = IntArray(SIZE)
    private val energies = DoubleArray(SIZE)
    private var total = 0
    private var totalEnergy = 0.0

    fun add(energy: Double) {
        val loudness = lufs(energy)
        // Also says no to what is not a number, from a damaged file.
        if (!(loudness > ABSOLUTE_GATE)) return
        val index = min(indexOf(loudness), SIZE - 1)
        counts[index]++
        energies[index] += energy
        total++
        totalEnergy += energy
    }

    fun clear() {
        counts.fill(0)
        energies.fill(0.0)
        total = 0
        totalEnergy = 0.0
    }

    /** Mean loudness of the blocks above the relative gate, LUFS. NaN = there are none. */
    fun mean(relativeGate: Double): Double {
        if (total == 0) return Double.NaN
        var count = 0
        var energy = 0.0
        for (index in firstIndex(relativeGate) until SIZE) { count += counts[index]; energy += energies[index] }
        return if (count > 0) lufs(energy / count) else Double.NaN
    }

    /** Distance between the 10th and the 95th percentile of the blocks above the relative gate, LU. NaN = no blocks. */
    fun range(relativeGate: Double): Double {
        if (total == 0) return Double.NaN
        val first = firstIndex(relativeGate)
        var count = 0
        for (index in first until SIZE) count += counts[index]
        if (count == 0) return Double.NaN
        fun percentile(share: Double): Int {
            val rank = ((count - 1) * share).roundToInt()
            var seen = 0
            for (index in first until SIZE) {
                seen += counts[index]
                if (seen > rank) return index
            }
            return SIZE - 1
        }
        return (percentile(0.95) - percentile(0.10)) * RESOLUTION
    }

    private fun firstIndex(relativeGate: Double) = indexOf(lufs(totalEnergy / total) + relativeGate).coerceIn(0, SIZE - 1)

    private fun indexOf(loudness: Double) = floor((loudness - ABSOLUTE_GATE) / RESOLUTION).toInt()

    private companion object {
        const val ABSOLUTE_GATE = -70.0
        const val RESOLUTION = 0.01
        /** Up to +10 LUFS. */
        const val SIZE = 8_000
    }
}

/**
 * Loudness from the beginning to now in a bounded number of points: when it is full, neighbours are joined and every
 * point stands for twice the time. The louder one of the two stays, so the loudest moment never disappears.
 */
internal class LoudnessTimeline {
    private val stored = DoubleArray(CAPACITY)
    private var size = 0
    private var stride = 1
    private var pending = Double.NaN
    private var pendingCount = 0

    /** LUFS; NaN where nothing could be measured. The last point may stand for a shorter time: the end of a file is in it. */
    fun points(): DoubleArray = if (pendingCount == 0) stored.copyOf(size) else stored.copyOf(size + 1).also { it[size] = pending }

    fun append(loudness: Double) {
        pending = louder(pending, loudness)
        if (++pendingCount < stride) return
        stored[size++] = pending
        pending = Double.NaN
        pendingCount = 0
        if (size < CAPACITY) return
        size /= 2
        for (i in 0 until size) stored[i] = louder(stored[2 * i], stored[2 * i + 1])
        stride *= 2
    }

    fun clear() {
        size = 0
        stride = 1
        pending = Double.NaN
        pendingCount = 0
    }

    private fun louder(a: Double, b: Double) = if (a.isNaN()) b else if (b.isNaN()) a else max(a, b)

    private companion object { const val CAPACITY = 600 }
}
