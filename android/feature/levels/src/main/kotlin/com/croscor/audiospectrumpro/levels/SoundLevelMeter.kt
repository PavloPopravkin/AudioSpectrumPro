package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.dsp.BiquadCascade
import com.croscor.audiospectrumpro.dsp.peak
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * What the sound level meter knows at one moment. Levels are in dBFS (mean square, a full-scale sine is −3); the
 * calibration turns them into decibels of sound pressure where they are shown.
 */
internal class LevelReading(
    /** In the order of [Weighting]. Null during the first half second. */
    private val channels: List<Channel>? = null,
    /** Measured time in seconds. */
    val elapsed: Double = 0.0,
    /** The microphone reached its limit within the last two seconds. */
    val isClipping: Boolean = false,
) {
    /** Current, highest and lowest level of one time weighting. */
    class Trace(val now: Double, val max: Double, val min: Double)

    /** Half a second of the past. */
    class Slot(val average: Double, private val fast: Span, private val slow: Span) {
        fun span(speed: TimeWeighting) = if (speed == TimeWeighting.FAST) fast else slow
    }

    class Span(val low: Double, val high: Double)

    class Channel(
        private val fast: Trace,
        private val slow: Trace,
        /** Equivalent continuous level, Leq. */
        val average: Double,
        /** Oldest first; null where the measurement was interrupted. */
        val history: List<Slot?>,
    ) {
        fun trace(speed: TimeWeighting) = if (speed == TimeWeighting.FAST) fast else slow
    }

    operator fun get(weighting: Weighting): Channel? = channels?.get(weighting.ordinal)
}

/**
 * Sound level by IEC 61672-1 with every weighting measured at once, so that changing A to C or Fast to Slow shows the
 * other view of the same measurement instead of starting a new one.
 */
internal class SoundLevelMeter(private val sampleRate: Double) : StreamMeter<LevelReading> {
    private val levels = Weighting.entries.map { WeightedLevel(it, sampleRate) }
    private var sinceClipping = Double.POSITIVE_INFINITY

    override fun process(first: FloatArray, second: FloatArray?, count: Int) {
        if (count == 0) return
        sinceClipping = if (first.peak(0, count) > CLIPPING_PEAK) 0.0 else sinceClipping + count / sampleRate
        for (level in levels) level.process(first, count)
    }

    override fun interrupt() = levels.forEach { it.interrupt() }

    override fun reset() {
        levels.forEach { it.reset() }
        sinceClipping = Double.POSITIVE_INFINITY
    }

    override val reading
        get() = LevelReading(
            channels = if (levels.all { it.isSettled }) levels.map { it.reading() } else null,
            elapsed = levels[Weighting.Z.ordinal].elapsed,
            isClipping = sinceClipping < 2,
        )

    companion object {
        /** The microphone and the filters need this long before the numbers mean something. */
        const val SETTLING_TIME = 0.5
        const val SLOT_DURATION = 0.5
        /** Three minutes. */
        const val SLOT_COUNT = 360
        private val CLIPPING_PEAK = 10.0.pow(-1.0 / 20).toFloat()
    }
}

/** The level behind one frequency weighting. */
private class WeightedLevel(weighting: Weighting, private val sampleRate: Double) {
    /** Exponential averaging of the squared signal, with its extremes. */
    private class Ballistic(tau: Double, sampleRate: Double) {
        private val alpha = 1 - exp(-1 / (sampleRate * tau))
        private var highest = 0.0
        private var lowest = Double.POSITIVE_INFINITY
        private var slotHighest = 0.0
        private var slotLowest = Double.POSITIVE_INFINITY
        var value = 0.0

        fun add(square: Double) {
            value += alpha * (square - value)
            if (value > slotHighest) slotHighest = value
            if (value < slotLowest) slotLowest = value
        }

        fun closeSlot(): LevelReading.Span {
            val span = LevelReading.Span(decibels(slotLowest), decibels(slotHighest))
            highest = max(highest, slotHighest)
            lowest = min(lowest, slotLowest)
            slotHighest = 0.0
            slotLowest = Double.POSITIVE_INFINITY
            return span
        }

        fun forget() {
            highest = 0.0
            lowest = Double.POSITIVE_INFINITY
            slotHighest = 0.0
            slotLowest = Double.POSITIVE_INFINITY
        }

        fun trace() = LevelReading.Trace(
            now = decibels(value),
            max = decibels(max(max(highest, slotHighest), value)),
            min = decibels(min(min(lowest, slotLowest), value)),
        )
    }

    private val filter: BiquadCascade = weighting.filter(sampleRate)
    private val fast = Ballistic(TimeWeighting.FAST.tau, sampleRate)
    private val slow = Ballistic(TimeWeighting.SLOW.tau, sampleRate)
    private val settlingSamples = (sampleRate * SoundLevelMeter.SETTLING_TIME).toInt()
    private val slotSamples = (sampleRate * SoundLevelMeter.SLOT_DURATION).toInt()
    private var samples = DoubleArray(0)

    private var settling = settlingSamples
    /** Energy of the second half of the settling time: the averages start from it instead of climbing from silence. */
    private var seed = 0.0
    private var energy = 0.0
    private var count = 0L
    private var slotEnergy = 0.0
    private var slotFill = 0
    private val history = ArrayDeque<LevelReading.Slot?>()

    val isSettled get() = settling == 0
    val elapsed get() = count / sampleRate

    fun process(input: FloatArray, count: Int) {
        if (samples.size < count) samples = DoubleArray(count)
        for (i in 0 until count) samples[i] = input[i].toDouble()
        filter.process(samples, count)
        for (i in 0 until count) {
            val square = samples[i] * samples[i]
            if (settling > 0) {
                settle(square)
                continue
            }
            fast.add(square)
            slow.add(square)
            slotEnergy += square
            if (++slotFill == slotSamples) closeSlot()
        }
    }

    private fun settle(square: Double) {
        val half = settlingSamples / 2
        settling--
        if (settling < half) seed += square
        if (settling > 0) return
        fast.value = seed / half
        slow.value = seed / half
        seed = 0.0
    }

    private fun closeSlot() {
        energy += slotEnergy
        count += slotFill
        append(LevelReading.Slot(decibels(slotEnergy / slotFill), fast.closeSlot(), slow.closeSlot()))
        slotEnergy = 0.0
        slotFill = 0
    }

    private fun append(slot: LevelReading.Slot?) {
        history.addLast(slot)
        if (history.size > SoundLevelMeter.SLOT_COUNT) history.removeFirst()
    }

    fun interrupt() {
        settling = settlingSamples
        seed = 0.0
        // The unfinished half second counts in the average and the extremes; the history has only whole ones.
        if (slotFill > 0) {
            energy += slotEnergy
            count += slotFill
            fast.closeSlot()
            slow.closeSlot()
        }
        slotEnergy = 0.0
        slotFill = 0
        if (history.lastOrNull() != null) append(null)
    }

    fun reset() {
        fast.forget()
        slow.forget()
        energy = 0.0
        count = 0
        slotEnergy = 0.0
        slotFill = 0
        history.clear()
    }

    fun reading(): LevelReading.Channel {
        val slow = slow.trace()
        val total = count + slotFill
        val average = if (total > 0) decibels((energy + slotEnergy) / total) else slow.now
        return LevelReading.Channel(fast.trace(), slow, average, history.toList())
    }
}

/** Mean square to dBFS. Digital silence stops at −120, far below any microphone. */
private fun decibels(meanSquare: Double) = 10 * log10(max(meanSquare, 1e-12))
