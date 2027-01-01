package com.croscor.audiospectrumpro.levels

import com.croscor.audiospectrumpro.dsp.BiquadCascade
import com.croscor.audiospectrumpro.dsp.BiquadCascade.Section
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/** Loudness of a programme by ITU-R BS.1770 and EBU R 128. A value is NaN until there is enough sound for it. */
internal class LoudnessReading(
    /** Last 400 ms, LUFS. */
    val momentary: Double = Double.NaN,
    /** Last 3 s, LUFS. */
    val shortTerm: Double = Double.NaN,
    val loudestShortTerm: Double = Double.NaN,
    /** Whole measurement with both gates, LUFS. */
    val integrated: Double = Double.NaN,
    /** Loudness range by EBU Tech 3342, LU. */
    val range: Double = Double.NaN,
    /** Highest level between the samples, dBTP. */
    val truePeak: Double = Double.NaN,
    /** Measured time in seconds. */
    val elapsed: Double = 0.0,
    /** Short-term loudness from the beginning to now, see [LoudnessTimeline]. */
    val timeline: DoubleArray = DoubleArray(0),
)

/** Loudness meter for one or two channels. Memory does not grow: the gates work on histograms, the timeline gets coarser. */
internal class LoudnessMeter(sampleRate: Double, channels: Int = 1) : StreamMeter<LoudnessReading> {
    private class Channel(sampleRate: Double) {
        val filter = kWeighting(sampleRate)
        val peak = TruePeakMeter()
        var filtered = DoubleArray(0)

        fun process(samples: FloatArray, count: Int) {
            peak.process(samples, count)
            if (filtered.size < count) filtered = DoubleArray(count)
            for (i in 0 until count) filtered[i] = samples[i].toDouble()
            filter.process(filtered, count)
        }

        fun energy(from: Int, to: Int): Double {
            var sum = 0.0
            for (i in from until to) sum += filtered[i] * filtered[i]
            return sum
        }
    }

    private val channels = List(channels) { Channel(sampleRate) }
    private val stepSamples = max((sampleRate * STEP).roundToInt(), 1)

    private var stepEnergy = 0.0
    private var stepFill = 0
    /** Energy of the last 3 seconds, one number per step, the newest at `(windowEnd - 1) % size`. */
    private val window = DoubleArray(SHORT_TERM_STEPS)
    private var windowCount = 0
    private var windowEnd = 0
    private var steps = 0L
    private val momentaryBlocks = LoudnessHistogram()
    private val shortTermBlocks = LoudnessHistogram()
    private var loudestShortTerm = 0.0
    private val timeline = LoudnessTimeline()

    override fun process(first: FloatArray, second: FloatArray?, count: Int) {
        channels[0].process(first, count)
        if (channels.size == 2) channels[1].process(requireNotNull(second), count)
        var start = 0
        while (start < count) {
            val end = min(start + stepSamples - stepFill, count)
            for (channel in channels) stepEnergy += channel.energy(start, end)
            stepFill += end - start
            start = end
            if (stepFill == stepSamples) closeStep()
        }
    }

    private fun closeStep() {
        window[windowEnd] = stepEnergy / stepSamples
        windowEnd = (windowEnd + 1) % window.size
        windowCount = min(windowCount + 1, window.size)
        stepEnergy = 0.0
        stepFill = 0
        steps++
        val momentary = mean(MOMENTARY_STEPS)
        if (!momentary.isNaN()) momentaryBlocks.add(momentary)
        val shortTerm = mean(SHORT_TERM_STEPS)
        if (!shortTerm.isNaN()) {
            shortTermBlocks.add(shortTerm)
            loudestShortTerm = max(loudestShortTerm, shortTerm)
        }
        timeline.append(loudness(shortTerm))
    }

    /** Mean energy of the last [count] steps, NaN as long as there are fewer. */
    private fun mean(count: Int): Double {
        if (windowCount < count) return Double.NaN
        var sum = 0.0
        for (back in count downTo 1) sum += window[(windowEnd - back + window.size) % window.size]
        return sum / count
    }

    /** The end of a file. Only the true peak looks ahead; loudness and time stay as they are. */
    fun finish() = channels.forEach { it.peak.finish() }

    /** A block must not join the sound before a pause with the sound after it. */
    override fun interrupt() {
        windowCount = 0
        stepEnergy = 0.0
        stepFill = 0
        for (channel in channels) {
            channel.filter.clear()
            channel.peak.interrupt()
        }
    }

    override fun reset() {
        interrupt()
        steps = 0
        momentaryBlocks.clear()
        shortTermBlocks.clear()
        loudestShortTerm = 0.0
        timeline.clear()
        for (channel in channels) channel.peak.reset()
    }

    override val reading: LoudnessReading
        get() {
            val peak = channels.maxOf { it.peak.peak }
            return LoudnessReading(
                momentary = loudness(mean(MOMENTARY_STEPS)),
                shortTerm = loudness(mean(SHORT_TERM_STEPS)),
                loudestShortTerm = if (loudestShortTerm > 0) lufs(loudestShortTerm) else Double.NaN,
                integrated = momentaryBlocks.mean(relativeGate = -10.0),
                range = shortTermBlocks.range(relativeGate = -20.0),
                truePeak = if (peak > 0) 20 * log10(peak.toDouble()) else Double.NaN,
                elapsed = steps * STEP,
                timeline = timeline.points(),
            )
        }

    private fun loudness(energy: Double) = if (energy.isNaN()) energy else lufs(energy)

    companion object {
        /** Everything is measured in steps of 100 ms, as EBU Tech 3341 asks for. */
        private const val STEP = 0.1
        private const val MOMENTARY_STEPS = 4
        private const val SHORT_TERM_STEPS = 30

        /**
         * The K curve of BS.1770: a shelf for the acoustic effect of the head, then a high pass. The standard lists
         * coefficients for 48 kHz only; these analog values give the same curve at every rate.
         */
        fun kWeighting(sampleRate: Double): BiquadCascade {
            val shelfQ = 0.7071752369554196
            val high = 10.0.pow(3.999843853973347 / 20)
            val band = high.pow(0.4996667741545416)
            var k = tan(PI * 1681.9744509555319 / sampleRate)
            var a0 = 1 + k / shelfQ + k * k
            val shelf = Section(
                b0 = (high + band * k / shelfQ + k * k) / a0, b1 = 2 * (k * k - high) / a0, b2 = (high - band * k / shelfQ + k * k) / a0,
                a1 = 2 * (k * k - 1) / a0, a2 = (1 - k / shelfQ + k * k) / a0,
            )
            val highPassQ = 0.5003270373238773
            k = tan(PI * 38.13547087602444 / sampleRate)
            a0 = 1 + k / highPassQ + k * k
            // The standard keeps the numerator of the high pass at exactly 1, −2, 1.
            val highPass = Section(b0 = 1.0, b1 = -2.0, b2 = 1.0, a1 = 2 * (k * k - 1) / a0, a2 = (1 - k / highPassQ + k * k) / a0)
            return BiquadCascade(shelf, highPass)
        }
    }
}

/** Mean square after the K curve to LUFS. */
internal fun lufs(energy: Double) = -0.691 + 10 * log10(max(energy, 1e-12))
