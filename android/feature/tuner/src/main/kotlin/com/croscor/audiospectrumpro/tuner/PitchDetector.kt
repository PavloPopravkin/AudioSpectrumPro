package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.dsp.correlate
import com.croscor.audiospectrumpro.dsp.mean
import com.croscor.audiospectrumpro.dsp.meanSquare
import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What one window of sound contains.
 *
 * [level] is the RMS in dB relative to a full-scale square wave. [frequency] is the first partial in Hz, or null: silence,
 * noise, a chord.
 */
internal data class PitchFrame(val level: Double, val frequency: Double?)

/**
 * Finds the pitch of one string in two steps.
 *
 * 1. YIN (de Cheveigné and Kawahara, 2002) gives the period from the waveform, so a strong overtone or a missing
 *    fundamental does not matter. It is good to a few cents.
 * 2. The partials at that period are measured by how far their phase turns between two windows. That is good to a
 *    hundredth of a cent, shows a mistaken octave (empty odd partials) and, through the stretched overtones of a stiff
 *    string, gives the frequency of the first partial even when the phone hardly hears it.
 *
 * [lowest] is the lowest pitch to expect in Hz. The higher it is, the shorter the window and the quicker the answer.
 * Belongs to one thread.
 */
internal class PitchDetector(sampleRate: Double, lowest: Double = 27.0) {
    private val rate = maxOf(sampleRate, 8_000.0)
    private val shortestLag = maxOf(2, (rate / HIGHEST).toInt())
    private val longestLag = (rate / maxOf(lowest, 20.0)).toInt() + 2
    private val yinWindow = longestLag * 3 / 2

    /** Newest samples [detect] needs. */
    val frameLength = Windows(rate / longestLag, rate).let { maxOf(yinWindow + longestLag, it.length + it.hop) + 2 }

    private val sound = FloatArray(frameLength)
    private val pattern = FloatArray(yinWindow)
    private val correlation = FloatArray(longestLag + 1)
    private val dips = FloatArray(longestLag + 1) { 1f }
    private val hann = DoubleArray(frameLength)

    fun detect(samples: FloatArray): PitchFrame {
        if (samples.size < frameLength) return PitchFrame(-120.0, null)
        val start = samples.size - frameLength
        val mean = samples.mean(start).toFloat()
        for (i in sound.indices) sound[i] = samples[start + i] - mean
        val level = 10 * log10(maxOf(sound.meanSquare(), 1e-12))
        val period = (if (level > -100) period() else null) ?: return PitchFrame(level, null)
        return PitchFrame(level, refine(rate / period))
    }

    // Period

    private class Dip(val lag: Double, val depth: Float)

    /** The shortest lag, in samples, after which the waveform repeats. */
    private fun period(): Double? {
        val start = frameLength - yinWindow - longestLag
        sound.copyInto(pattern, 0, start, start + yinWindow)
        correlate(sound, pattern, yinWindow, correlation, start)
        val still = correlation[0].toDouble()
        var moved = still
        var sum = 0.0
        dips[0] = 1f
        for (lag in 1..longestLag) {
            val entering = sound[start + lag + yinWindow - 1].toDouble()
            val leaving = sound[start + lag - 1].toDouble()
            moved += entering * entering - leaving * leaving
            val difference = maxOf(still + moved - 2 * correlation[lag], 0.0)
            sum += difference
            dips[lag] = if (sum > 0) (difference * lag / sum).toFloat() else 1f
        }
        val candidates = ArrayList<Dip>()
        for (lag in shortestLag until longestLag) {
            val before = dips[lag - 1]
            val here = dips[lag]
            val after = dips[lag + 1]
            if (here >= CLEAREST * 2 || here > before || here >= after) continue
            val bend = before - 2 * here + after
            val shift = if (bend > 0) 0.5f * (before - after) / bend else 0f
            candidates += Dip(lag + shift.toDouble(), maxOf(here - 0.25f * (before - after) * shift, 0f))
        }
        val deepest = candidates.minOfOrNull { it.depth } ?: return null
        if (deepest >= CLEAREST) return null
        // Every multiple of the period repeats as well: take the first that is as good as the best.
        return candidates.first { it.depth <= deepest + 0.01f }.lag
    }

    // Partials

    private class Partial(val number: Int, val frequency: Double, val power: Double)

    /** Whole periods, so that a Hann window has its zeros on the other partials. */
    private class Windows(frequency: Double, rate: Double) {
        val length = (maxOf(4, (0.05 * frequency).roundToInt()) * rate / frequency).roundToInt()
        val hop = (maxOf(2, (0.025 * frequency).roundToInt()) * rate / frequency).roundToInt()
    }

    private fun refine(coarse: Double): Double? {
        var frequency = coarse
        // YIN can only be wrong by a whole factor when the partials between are missing: then the sound is higher.
        for (factor in FACTORS) {
            if (frequency * factor >= HIGHEST) continue
            val found = partials(frequency, factor + 1)
            val between = found.sumOf { if (it.number % factor != 0) it.power else 0.0 }
            if (between < 0.004 * found.sumOf { it.power }) frequency *= factor
        }
        repeat(2) { frequency = firstPartial(partials(frequency, 1), frequency) ?: return null }
        return frequency
    }

    /** Fits `f(n) = n · f · √(1 + B·n²)`, the partials of a stiff string, and returns the first one. */
    private fun firstPartial(partials: List<Partial>, near: Double): Double? {
        val strongest = partials.maxOfOrNull { it.power } ?: return null
        val good = partials.filter { it.power > strongest * 3e-5 && abs(it.frequency / (it.number * near) - 1) < 0.02 }
        if (good.isEmpty()) return null
        var weight = 0.0
        var meanX = 0.0
        var meanY = 0.0
        for (partial in good) {
            val n2 = (partial.number * partial.number).toDouble()
            weight += n2 * partial.power
            meanX += n2 * partial.power * n2
            meanY += n2 * partial.power * partial.frequency * partial.frequency / n2
        }
        meanX /= weight
        meanY /= weight
        if (good.size <= 2) return sqrt(meanY)
        var spread = 0.0
        var slope = 0.0
        for (partial in good) {
            val n2 = (partial.number * partial.number).toDouble()
            val w = n2 * partial.power
            spread += w * (n2 - meanX) * (n2 - meanX)
            slope += w * (n2 - meanX) * (partial.frequency * partial.frequency / n2 - meanY)
        }
        // Real strings have B up to about 0.001; anything else is a disturbance.
        val bend = (slope / maxOf(spread, java.lang.Double.MIN_NORMAL)).coerceIn(0.0, 0.001 * meanY)
        return sqrt(meanY + bend * (1 - meanX))
    }

    private fun partials(frequency: Double, atLeast: Int): List<Partial> {
        val windows = Windows(frequency, rate)
        val length = windows.length
        val hop = windows.hop
        if (length + hop > frameLength) return emptyList()
        for (i in 0 until length) hann[i] = 0.5 - 0.5 * cos(2 * PI * i / length)
        // High notes have few partials that matter, and their stretch would leave the window.
        val count = maxOf(atLeast, minOf(8, 1 + (1_200 / frequency).toInt()))
        return (1..count).mapNotNull { number ->
            val guess = number * frequency
            if (guess < 0.45 * rate) measure(number, guess, length, hop) else null
        }
    }

    /**
     * Compares the sound around [guess] Hz in the newest window with the one [hop] samples earlier. A pointer that turns by
     * one angle per sample stands in for a cosine and a sine of every sample: ten times quicker and as exact.
     */
    private fun measure(number: Int, guess: Double, length: Int, hop: Int): Partial {
        val turn = 2 * PI * guess / rate
        val stepX = cos(turn)
        val stepY = sin(turn)
        val first = frameLength - length - hop
        var x = 1.0
        var y = 0.0
        var aRe = 0.0; var aIm = 0.0; var bRe = 0.0; var bIm = 0.0
        for (i in 0 until length) {
            val re = x * hann[i]
            val im = y * hann[i]
            val a = sound[first + i]
            val b = sound[first + hop + i]
            aRe += a * re; aIm -= a * im
            bRe += b * re; bIm -= b * im
            val next = x * stepX - y * stepY
            y = x * stepY + y * stepX
            x = next
        }
        val turned = atan2(bIm * aRe - bRe * aIm, bRe * aRe + bIm * aIm)
        val error = (turned - turn * hop).IEEErem(2 * PI)
        return Partial(number, guess + error * rate / (2 * PI * hop),
            (aRe * aRe + aIm * aIm + bRe * bRe + bIm * bIm) / (length.toDouble() * length))
    }

    private companion object {
        const val HIGHEST = 4_400.0
        /** Deepest dip that still counts as a period. Noise stays above 0.5. */
        const val CLEAREST = 0.2f
        val FACTORS = intArrayOf(2, 3, 2)
    }
}
