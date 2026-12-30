package com.croscor.audiospectrumpro.room

import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How long the sound of one octave band rings, and how far that number can be trusted. */
internal data class BandDecay(
    val hz: Double,
    /** Reverberation time in seconds, null if there is no honest number. */
    val seconds: Double? = null,
    val basis: Basis? = null,
    val flaw: Flaw? = null,
    /** How far the sound stands above the noise, dB. */
    val range: Double,
    /** Distance from a straight line, 1000·(1 − r²). */
    val bend: Double = 0.0,
    /** Level of the decay in dB, every [step] seconds. */
    val curve: List<Float> = emptyList(),
    val step: Double = 0.0,
) {
    /**
     * Which part of the decay the time comes from: 30, 20 or 10 dB, always stated for 60 dB. The line is drawn from
     * -5 dB down to [bottom]. [scatter] is the factor of ISO 3382-2 for the standard deviation; the standard has none
     * for T10, it is taken twice that of T20.
     */
    enum class Basis(val bottom: Double, val scatter: Double) { T30(-35.0, 0.59), T20(-25.0, 0.96), T10(-15.0, 1.92) }
    enum class Flaw { TOO_QUIET, NOT_STRAIGHT }

    /** Standard deviation of [seconds] for one position in the room. */
    val deviation: Double? get() = if (seconds == null || basis == null) null else basis.scatter * sqrt(seconds / (0.71 * hz))
    val isRough get() = basis == Basis.T10 || bend > DecayAnalysis.STRAIGHT
}

/**
 * Reverberation time from a decaying band signal: Lundeby's truncation, Schroeder's backward integration, a straight
 * line through the result. ISO 3382-2 asks for 35 dB above noise for T20 and 45 dB for T30.
 */
internal object DecayAnalysis {
    const val RANGE_T30 = 45.0
    const val RANGE_T20 = 35.0
    const val RANGE_T10 = 25.0

    /** Up to this bend a decay counts as straight; above [CROOKED] it gives no number at all. */
    const val STRAIGHT = 10.0
    private const val CROOKED = 50.0

    /** Resolution of the integrated decay: about a millisecond, in whole samples. */
    private fun blockAt(rate: Double) = max(1, (0.001 * rate).toInt())

    /** [signal] begins with the decay and ends well inside the noise. */
    fun measure(signal: DoubleArray, hz: Double, rate: Double): BandDecay {
        val power = DoubleArray(signal.size) { signal[it] * signal[it] }
        val noise = power.mean(power.size - max(1, power.size / 10), power.size)
        val loudest = blocks(power, (0.03 * rate).toInt()).maxOrNull() ?: 0.0
        if (noise <= 0 || loudest <= 0) return BandDecay(hz, flaw = BandDecay.Flaw.TOO_QUIET, range = 0.0)
        val range = max(0.0, 10 * log10(loudest / noise))
        if (range < RANGE_T10) return BandDecay(hz, flaw = BandDecay.Flaw.TOO_QUIET, range = range)
        val crooked = BandDecay(hz, flaw = BandDecay.Flaw.NOT_STRAIGHT, range = range)
        val end = truncation(power, noise, rate) ?: return crooked

        val decay = integrate(power, end, rate)
        val step = blockAt(rate) / rate
        val stride = max(1, decay.size / 120)
        val drawn = crooked.copy(curve = decay.indices.step(stride).map { ((decay[it] * 10).roundToInt() / 10.0).toFloat() }, step = stride * step)

        val basis = if (range >= RANGE_T30) BandDecay.Basis.T30 else if (range >= RANGE_T20) BandDecay.Basis.T20 else BandDecay.Basis.T10
        val from = decay.indexOfFirst { it <= -5 }
        val to = decay.indexOfFirst { it <= basis.bottom }
        if (from < 0 || to < 0) return drawn
        val line = Line.through(decay, from, to, step) ?: return drawn
        if (line.slope >= 0 || line.bend > CROOKED) return drawn
        return drawn.copy(seconds = -60 / line.slope, basis = basis, flaw = null, bend = line.bend)
    }

    /** Where the decay sinks into the noise, and how steeply it gets there. */
    private class End(val time: Double, val slope: Double, val noise: Double)

    /** Lundeby et al., Acustica 81 (1995): line through the late decay and level of the noise behind it, in turns. */
    private fun truncation(power: DoubleArray, firstNoise: Double, rate: Double): End? {
        val tail = power.size - power.size / 10
        var noise = firstNoise
        var line = lateLine(power, (0.03 * rate).toInt(), noise, Double.POSITIVE_INFINITY, rate) ?: return null
        var time = line.timeAt(10 * log10(noise))
        for (round in 0 until 6) {
            // Five blocks for every 10 dB of decay.
            val block = max((2 / -line.slope * rate).toInt(), blockAt(rate)).coerceAtMost(power.size / 20)
            val start = ((time - 10 / line.slope) * rate).toInt().coerceIn(0, tail)
            noise = power.mean(start, power.size)
            if (noise <= 0) break
            line = lateLine(power, block, noise, 30.0, rate) ?: break
            val next = line.timeAt(10 * log10(noise))
            val moved = kotlin.math.abs(next - time)
            time = next
            if (moved < 0.01) break
        }
        if (time <= 0) return null
        return End(minOf(time, power.size / rate), line.slope, noise)
    }

    /** Straight line through the part of the decay that lies between [above] and 10 dB over the noise. */
    private fun lateLine(power: DoubleArray, block: Int, noise: Double, above: Double, rate: Double): Line? {
        val levels = blocks(power, block)
        for (i in levels.indices) levels[i] = 10 * log10(max(levels[i] / noise, 1e-30))
        val top = levels.indices.maxByOrNull { levels[it] } ?: return null
        val from = (top until levels.size).firstOrNull { levels[it] < above } ?: top
        val to = (top until levels.size).firstOrNull { levels[it] < 10 } ?: levels.size
        val spacing = max(1, block) / rate
        val line = Line.through(levels, from, minOf(max(to, from + 3), levels.size), spacing) ?: return null
        if (line.slope >= 0) return null
        return line.raised(10 * log10(noise) - line.slope * (from + 0.5) * spacing)
    }

    /**
     * Energy still to come at every moment, in dB of the energy at the start. The noise is taken out, and what lies
     * behind the end is replaced by the rest of an even decay.
     */
    private fun integrate(power: DoubleArray, end: End, rate: Double): DoubleArray {
        val block = blockAt(rate)
        val count = max(1, minOf((end.time * rate).toInt(), power.size) / block)
        val energy = DoubleArray(count)
        var rest = end.noise * rate * 10 / (ln(10.0) * -end.slope)
        for (index in count - 1 downTo 0) {
            rest += power.sum(index * block, minOf((index + 1) * block, power.size)) - end.noise * block
            energy[index] = rest
        }
        val all = energy[0]
        if (all <= 0) return DoubleArray(0)
        return DoubleArray(count) { 10 * log10(max(energy[it] / all, 1e-12)) }
    }

    private fun blocks(power: DoubleArray, wanted: Int): DoubleArray {
        val length = max(1, wanted)
        return DoubleArray(power.size / length) { power.mean(it * length, (it + 1) * length) }
    }
}

/** Least-squares line. [bend] is 1000·(1 − r²). */
private class Line(val slope: Double, val offset: Double, val bend: Double) {
    fun timeAt(level: Double) = (level - offset) / slope
    fun raised(by: Double) = Line(slope, offset + by, bend)

    companion object {
        /** Through `values[from until to]`, the first of them at 0. */
        fun through(values: DoubleArray, from: Int, to: Int, spacing: Double): Line? {
            val count = to - from
            if (count <= 2) return null
            val meanX = spacing * (count - 1) / 2
            val meanY = values.mean(from, to)
            var xx = 0.0
            var yy = 0.0
            var xy = 0.0
            for (i in 0 until count) {
                val dx = i * spacing - meanX
                val dy = values[from + i] - meanY
                xx += dx * dx
                yy += dy * dy
                xy += dx * dy
            }
            if (xx <= 0 || yy <= 0) return null
            val slope = xy / xx
            return Line(slope, meanY - slope * meanX, 1000 * (1 - xy * xy / (xx * yy)))
        }
    }
}

private fun DoubleArray.sum(from: Int, to: Int): Double {
    var sum = 0.0
    for (i in from until to) sum += this[i]
    return sum
}

private fun DoubleArray.mean(from: Int, to: Int) = if (to > from) sum(from, to) / (to - from) else 0.0
