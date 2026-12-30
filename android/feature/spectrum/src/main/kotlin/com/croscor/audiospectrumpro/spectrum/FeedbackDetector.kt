package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.Decibel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hears a loudspeaker begin to howl: one pure tone, much stronger than its harmonics and neighbours, that stands still
 * or grows evenly.
 *
 * The three tests and their thresholds are those of van Waterschoot and Moonen, "Comparative evaluation of howling
 * detection criteria", JAES 58(11), 2010. Organs, flutes and synthesizers can pass them too, so the app only says "possible".
 */
internal class FeedbackDetector(sampleRate: Double) {
    /** The suspected tone. */
    var frequency: Double? = null
        private set

    private val step = sampleRate / SpectrumAnalyzer.SHORT_SIZE
    private val hopTime = HOP / sampleRate

    /** dB of the last frames, one after another; [head] is the newest. */
    private val history = FloatArray(BINS * (FRAMES + 1)) { Decibel.SILENCE }
    private var head = 0
    private var filled = 0

    private val strongest = IntArray(3)
    private var bin = 0
    private var hits = 0
    private var absent = 0.0

    /** [power] is one short transform, not averaged. Call it every [HOP] samples. */
    fun add(power: FloatArray) {
        head = (head + 1) % (FRAMES + 1)
        filled = min(filled + 1, FRAMES + 1)
        for (index in 0 until BINS) history[head * BINS + index] = Decibel.level(power[index])

        absent += hopTime
        val found = howling()
        if (found >= 0) {
            val isSame = abs(found - bin) <= 1
            if (isSame || frequency == null) {
                hits = if (isSame) hits + 1 else 1
                bin = found
                absent = 0.0
            }
            if (hits >= CONFIRMATIONS) frequency = refined(bin)
        }
        if (absent > PATIENCE) {
            frequency = null
            hits = 0
        }
    }

    private fun level(bin: Int, ago: Int = 0): Float = history[(head - ago + FRAMES + 1) % (FRAMES + 1) * BINS + bin]

    /** The first of the three strongest peaks of the newest frame that passes all tests, or -1. */
    private fun howling(): Int {
        var count = 0
        for (bin in max((LOWEST / step).toInt() + 1, 5) until BINS - 5) {
            val here = level(bin)
            if (!(here > QUIETEST && here > level(bin - 1) && here >= level(bin + 1))) continue
            var place = count
            while (place > 0 && level(strongest[place - 1]) < here) place--
            if (place >= strongest.size) continue
            for (index in min(count, strongest.size - 1) downTo place + 1) strongest[index] = strongest[index - 1]
            strongest[place] = bin
            count = min(count + 1, strongest.size)
        }
        for (index in 0 until count) if (isHowling(strongest[index])) return strongest[index]
        return -1
    }

    private fun isHowling(bin: Int) =
        filled > FRAMES && standsAlone(bin) && !hasPartials(bin) && abs(deviation(bin)) <= SLOPE_DEVIATION

    private fun standsAlone(bin: Int): Boolean {
        val here = level(bin)
        return (2..4).all { here - level(bin - it) >= NEIGHBOUR_RATIO && here - level(bin + it) >= NEIGHBOUR_RATIO }
    }

    /**
     * Harmonics make it a voice or an instrument. So do tones below it that it could be a harmonic of; there only a clear
     * tone counts, because the bass of any music is strong.
     */
    private fun hasPartials(bin: Int): Boolean {
        val here = level(bin)
        val exact = refined(bin) / step
        for (ratio in HARMONICS) {
            val other = (exact * ratio).roundToInt()
            if (other < BINS - 1 && here - maxOf(level(other - 1), level(other), level(other + 1)) < HARMONIC_RATIO) return true
        }
        for (ratio in RELATIVES) {
            val place = (exact * ratio).roundToInt()
            if (place <= 5 || place >= BINS - 6 || abs(place - bin) <= 5) continue
            val other = (place - 1..place + 1).maxBy { level(it) }
            if (here - level(other) < HARMONIC_RATIO && standsAlone(other)) return true
        }
        return false
    }

    /** Zero for a level that stands still or changes evenly in dB. */
    private fun deviation(bin: Int): Float {
        val whole = slope(bin, FRAMES)
        var sum = 0f
        for (span in 1 until FRAMES) sum += whole - slope(bin, span)
        return sum / (FRAMES - 1)
    }

    private fun slope(bin: Int, span: Int): Float {
        val start = level(bin, span)
        var sum = 0f
        for (ago in 0 until span) sum += (level(bin, ago) - start) / (span - ago)
        return sum / span
    }

    private fun refined(bin: Int): Double {
        val a = level(bin - 1)
        val b = level(bin)
        val c = level(bin + 1)
        val bend = a - 2 * b + c
        return (bin + (if (bend < 0) (0.5f * (a - c) / bend).toDouble() else 0.0)) * step
    }

    companion object {
        /** Sound time between two frames, as in the paper. */
        const val HOP = 2_048

        private const val BINS = SpectrumAnalyzer.SHORT_SIZE / 2

        /** Peak-to-harmonic power ratio. */
        private const val HARMONIC_RATIO = 23f
        private val HARMONICS = doubleArrayOf(2.0, 3.0)
        private val RELATIVES = doubleArrayOf(1.0 / 3, 0.5, 2.0 / 3, 0.75, 4.0 / 3, 1.5)

        /** Peak-to-neighbour power ratio. Neighbours are 2 to 4 bins away: the next bin belongs to the tone itself. */
        private const val NEIGHBOUR_RATIO = 8f

        /** Interframe magnitude slope deviation. */
        private const val SLOPE_DEVIATION = 0.5f

        /** Frames the slope is judged over. */
        private const val FRAMES = 16

        /** Room noise below, too quiet to be a problem. */
        private const val LOWEST = 80.0
        private const val QUIETEST = -55f

        /** Frames that agree before the tone is reported, and seconds without it before it is let go. */
        private const val CONFIRMATIONS = 3
        private const val PATIENCE = 1.0
    }
}
