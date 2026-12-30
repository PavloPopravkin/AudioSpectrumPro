package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.Decibel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** What a region of the spectrum usually sounds like when there is too much of it. */
internal enum class SoundRegion(private val end: Double) {
    RUMBLE(60.0), BOOM(200.0), MUD(400.0), BOX(800.0), NOSE(2_000.0), HARSH(5_000.0), SIBILANCE(9_000.0), HISS(Double.POSITIVE_INFINITY);

    companion object {
        fun of(hz: Double) = entries.first { hz < it.end }
    }
}

/** A place that stands out of the smoothed spectrum: [excess] dB over the surroundings, [octaves] wide at half of that. */
internal data class Resonance(val hz: Double, val excess: Double, val octaves: Double)

internal data class Advice(val id: Int, val resonance: Resonance) {
    val hz get() = resonance.hz
    val excess get() = resonance.excess
    val region get() = SoundRegion.of(hz)

    /** In dB, positive, in steps of half a dB. */
    val cut get() = floor(min(excess / 2, DEEPEST_CUT) * 2 + 0.5) / 2

    /** Quality of an equalizer band of the same width. */
    val q: Double get() = 2.0.pow(resonance.octaves).let { ratio -> sqrt(ratio) / (ratio - 1) }

    companion object {
        /** About half of the excess and never more than this: a phone shows where to listen, it does not mix. */
        const val DEEPEST_CUT = 6.0
    }
}

/**
 * Looks for resonances in the slow average.
 *
 * The spectrum is taken in windows of 1/6 octave, every 1/24 octave from 40 Hz to 16 kHz, where pink noise is flat. The
 * surroundings are the median over 1 1/3 octaves: unlike a mean it is hardly lifted by the resonance itself. Whatever rises
 * 5.5 dB or more over it stands out.
 */
internal class ResonanceFinder(analyzer: SpectrumAnalyzer) {
    private val bank: BandBank
    private val levels = FloatArray((log2(HIGHEST / LOWEST) * PER_OCTAVE).toInt() + 1)
    private val excesses = FloatArray(levels.size)
    private val sorted = FloatArray(2 * AROUND + 1)

    init {
        val half = 2.0.pow(WINDOW / 2)
        bank = BandBank(levels.indices.map { index ->
            val hz = LOWEST * 2.0.pow(index.toDouble() / PER_OCTAVE)
            hz / half..hz * half
        }, analyzer)
    }

    /** Strongest first. */
    fun find(average: AveragedPower): List<Resonance> {
        for (index in levels.indices) levels[index] = Decibel.level(bank.power(index, average))
        for (index in levels.indices) excesses[index] = levels[index] - surroundings(index)
        return excesses.indices
            .filter { excesses[it] >= EXCESS && levels[it] > QUIETEST && isHighest(it) }
            .map { Resonance(bank.centre(it, average), excesses[it].toDouble(), width(it)) }
            .sortedByDescending { it.excess }
    }

    private fun isHighest(index: Int): Boolean {
        val near = max(index - PER_OCTAVE / 6, 0)..min(index + PER_OCTAVE / 6, excesses.size - 1)
        return near.all { if (it < index) excesses[it] < excesses[index] else excesses[it] <= excesses[index] }
    }

    private fun surroundings(index: Int): Float {
        // At the ends of the range the window is moved inwards and keeps its width.
        val start = min(max(index - AROUND, 0), levels.size - sorted.size)
        levels.copyInto(sorted, 0, start, start + sorted.size)
        sorted.sort()
        return sorted[sorted.size / 2]
    }

    private fun width(index: Int): Double = max((reach(index, -1) + reach(index, 1)) / PER_OCTAVE, WINDOW)

    private fun reach(index: Int, direction: Int): Double {
        val half = excesses[index] / 2
        var place = index
        while (place + direction in excesses.indices && excesses[place + direction] > half) place += direction
        val whole = abs(place - index).toDouble()
        if (place + direction !in excesses.indices) return whole
        val inner = excesses[place]
        return whole + (inner - half) / (inner - excesses[place + direction])
    }

    companion object {
        const val EXCESS = 5.5f

        /** Quieter than this is the noise of the microphone. */
        private const val QUIETEST = -72f
        private const val PER_OCTAVE = 24
        private const val WINDOW = 1.0 / 6

        /** Half of the surroundings, in steps of the grid. */
        private const val AROUND = 16
        private const val LOWEST = 40.0
        private const val HIGHEST = 16_000.0
    }
}

/**
 * Keeps the list calm: an entry needs a second of evidence to appear, stays while it is in doubt, leaves slowly and never
 * changes its place, because the list is ordered by frequency.
 */
internal class AdviceList {
    private class Entry(var advice: Advice, var evidence: Double, var isShown: Boolean = false)

    private val entries = ArrayList<Entry>()
    private var nextID = 0

    val shown: List<Advice> get() = entries.filter { it.isShown }.map { it.advice }.sortedBy { it.hz }

    fun update(found: List<Resonance>, elapsed: Double) {
        val open = found.toMutableList()
        val share = 1 - exp(-elapsed)
        for (entry in entries) {
            val known = entry.advice.resonance
            val match = open.indexOfFirst { octaves(it.hz, known.hz) < REACH }
            if (match >= 0) {
                val new = open.removeAt(match)
                entry.advice = entry.advice.copy(resonance = Resonance(
                    hz = known.hz * (new.hz / known.hz).pow(share),
                    excess = known.excess + share * (new.excess - known.excess),
                    octaves = known.octaves + share * (new.octaves - known.octaves),
                ))
                entry.evidence = min(entry.evidence + elapsed, EVIDENCE)
            } else {
                entry.evidence -= elapsed * if (entry.isShown) DOUBT else 1.0
            }
        }
        entries.removeAll { it.evidence <= 0 }
        for (resonance in open) entries += Entry(Advice(nextID++, resonance), elapsed)
        var places = LIMIT - entries.count { it.isShown }
        for (entry in entries) {
            if (entry.isShown || entry.evidence < EVIDENCE - 1e-9 || places <= 0) continue
            entry.isShown = true
            places--
        }
    }

    companion object {
        const val LIMIT = 5
        private const val EVIDENCE = 1.0

        /** Doubt counts a quarter: an entry stays for about four seconds after the last sign of it. */
        private const val DOUBT = 0.25
        private const val REACH = 1.0 / 6
    }
}
