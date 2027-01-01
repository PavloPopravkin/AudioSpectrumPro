package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.Decibel
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.dsp.SampleRing
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

internal enum class SpectrumMode {
    SPECTRUM, BARS, SCOPE;

    /** Where a frequency lies on the axis of the chart, 0..1. */
    fun position(hz: Double): Double = if (this == BARS) ThirdOctave.position(hz) else FrequencyScale.position(hz)

    /** The frequency at a place of the axis: the name of the band under it, where there are bars. */
    fun hz(position: Double): Double {
        val place = position.coerceIn(0.0, 1.0)
        return if (this == BARS) ThirdOctave.nominal(ThirdOctave.index(ThirdOctave.hz(place))) else FrequencyScale.hz(place)
    }
}

/**
 * Everything the chart draws. Levels are dBFS as measured: tilt, sensitivity and range are applied while drawing.
 * Never changed once it is published.
 */
internal class SpectrumFrame(
    /** One value per column of [SpectrumLine]. */
    val line: FloatArray = silence(SpectrumLine.COLUMNS),
    /** The slow average of the same curve, the source of a reference. */
    val average: FloatArray = line,
    val hold: FloatArray = line,
    val bands: FloatArray = silence(ThirdOctave.COUNT),
    val bandAverage: FloatArray = bands,
    val bandMarks: FloatArray = bands,
    val wave: Wave = Wave.NONE,
    /** Upper ends of the automatic ranges in dB. */
    val lineTop: Double = 0.0,
    val bandTop: Double = 0.0,
    /** The same for the wave, as an amplitude. */
    val waveTop: Double = 1.0,
    /** `System.nanoTime` of the first frame, from where the chart grows in. 0 = there is no picture yet. */
    val began: Long = 0,
) {
    companion object {
        /** Level of a curve at a frequency. The best of three columns, because a tone is one column wide. */
        fun level(values: FloatArray, hz: Double): Float {
            val column = (FrequencyScale.position(hz) * (values.size - 1)).roundToInt().coerceIn(values.indices)
            return maxOf(values[max(column - 1, 0)], values[column], values[min(column + 1, values.size - 1)])
        }
    }
}

private fun silence(count: Int) = FloatArray(count) { Decibel.SILENCE }

/** What is said in words and numbers a few times a second. */
internal data class SpectrumSummary(
    val strongest: SpectrumPeak? = null,
    /** Strongest first. */
    val peaks: List<SpectrumPeak> = emptyList(),
    val loudestBand: Int? = null,
    val advice: List<Advice> = emptyList(),
    val feedback: Double? = null,
    /** Frequency of the wave, if it repeats. */
    val tone: Double? = null,
    val isClipping: Boolean = false,
)

/** The choices of the person that the analysis has to know. */
internal data class SpectrumOptions(
    val isSlow: Boolean = false,
    val holdsPeaks: Boolean = false,
    val isFrozen: Boolean = false,
    /** Added to every shown level; only the automatic range needs it here. */
    val gain: Double = 0.0,
    val isTilted: Boolean = false,
    /** Seconds per screen, 0 = from the period of the wave. */
    val scopeSpan: Double = 0.0,
)

/** Runs on the thread of the analysis: reads the newest sound, updates the picture 60 times and the summary 8 times a second. */
internal class SpectrumEngine(
    private val ring: SampleRing,
    val sampleRate: Double,
    private val options: LiveBox<SpectrumOptions>,
    private val frame: LiveBox<SpectrumFrame>,
    private val report: (SpectrumSummary) -> Unit,
) {
    private val analyzer = SpectrumAnalyzer(sampleRate)
    private val shownLine = SpectrumLine(analyzer)
    private val slowLine = SpectrumLine(analyzer)
    private val bandBank = BandBank(List(ThirdOctave.COUNT, ThirdOctave::edges), analyzer)
    private val feedback = FeedbackDetector(sampleRate)
    private val scope = Oscilloscope()
    private val periodFinder = PeriodFinder()
    private val resonances = ResonanceFinder(analyzer)
    private val advice = AdviceList()
    private val steadyPeak = SteadyPeak()

    private val samples = FloatArray(SpectrumAnalyzer.LONG_SIZE)
    private var end = 0L
    private var untilFeedback = 0
    private var untilSummary = 0.0
    private var untilPeriod = 0.0
    private var clippedFor = 0.0
    private var span = 0.02
    private var tone: Double? = null
    private var loudestBand: Int? = null
    private var wasHolding = false
    private var began = 0L
    private val isFirst get() = began == 0L

    private val line = silence(SpectrumLine.COLUMNS)
    private val hold = silence(SpectrumLine.COLUMNS)
    private val bands = silence(ThirdOctave.COUNT)
    private val bandAverage = silence(ThirdOctave.COUNT)
    private val marks = silence(ThirdOctave.COUNT)
    private val markAges = DoubleArray(ThirdOctave.COUNT)
    private val tilt = FloatArray(line.size) { SpectrumRange.tilt(FrequencyScale.hz(it / (line.size - 1.0))).toFloat() }
    private val lineTop = SteadyTop(SpectrumRange.STEPS, 5.0)
    private val bandTop = SteadyTop(SpectrumRange.STEPS, 5.0)
    private val waveTop = SteadyTop(
        doubleArrayOf(0.001, 0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1.0).let { DoubleArray(it.size) { i -> 20 * log10(it[i]) } }, 1.0)

    fun tick() {
        val options = options.value
        if (options.isFrozen) return
        val newEnd = ring.latest(samples)
        // Half a picture would show bass notes too quiet, so the first frame waits for a third of a second of sound.
        if (newEnd < samples.size || newEnd <= end) return
        val fresh = min(newEnd - end, 1L shl 20).toInt()
        end = newEnd
        val elapsed = min(fresh / sampleRate, 0.1)

        analyzer.process(samples, if (isFirst) 800 else fresh)
        updateLine(options, elapsed)
        updateBands(options, elapsed)
        updateWave(options, elapsed)
        updateFeedback(fresh)
        noteClipping(fresh, elapsed)
        if (isFirst) began = System.nanoTime()
        publish()

        untilSummary -= elapsed
        if (untilSummary <= 0) {
            untilSummary = SUMMARY_PACE
            advice.update(resonances.find(analyzer.slow), SUMMARY_PACE)
            report(summary())
        }
    }

    /** The words that belong to the last picture, when it is frozen. Null when there was none. */
    fun lastSummary(): SpectrumSummary? = if (isFirst) null else summary()

    // Picture

    private fun updateLine(options: SpectrumOptions, elapsed: Double) {
        shownLine.update(if (options.isSlow) analyzer.slow else analyzer.fast)
        slowLine.update(analyzer.slow)
        val up = if (isFirst) 1f else share(elapsed, 0.03)
        val down = if (isFirst) 1f else share(elapsed, 0.12)
        val startsHolding = options.holdsPeaks && !wasHolding
        wasHolding = options.holdsPeaks
        var peak = Decibel.SILENCE
        for (column in line.indices) {
            val way = shownLine.values[column] - line[column]
            line[column] += way * if (way > 0) up else down
            if (options.holdsPeaks) hold[column] = if (startsHolding) line[column] else max(hold[column], line[column])
            peak = max(peak, line[column] + if (options.isTilted) tilt[column] else 0f)
        }
        lineTop.update(peak + options.gain, elapsed)
    }

    private fun updateBands(options: SpectrumOptions, elapsed: Double) {
        val average = if (options.isSlow) analyzer.slow else analyzer.fast
        val up = if (isFirst) 1f else share(elapsed, 0.03)
        val down = if (isFirst) 1f else share(elapsed, 0.3)
        var peak = Decibel.SILENCE
        for (band in bands.indices) {
            val way = Decibel.level(bandBank.power(band, average)) - bands[band]
            bands[band] += way * if (way > 0) up else down
            bandAverage[band] = Decibel.level(bandBank.power(band, analyzer.slow))
            peak = max(peak, bands[band])
            // A mark waits for a second and a half and then sinks by 20 dB per second.
            markAges[band] += elapsed
            if (!options.holdsPeaks && markAges[band] > 1.5) marks[band] -= (20 * elapsed).toFloat()
            if (bands[band] >= marks[band]) {
                marks[band] = bands[band]
                markAges[band] = 0.0
            }
        }
        bandTop.update(peak + options.gain, elapsed)
    }

    private fun updateWave(options: SpectrumOptions, elapsed: Double) {
        untilPeriod -= elapsed
        if (untilPeriod <= 0) {
            untilPeriod = PERIOD_PACE
            tone = periodFinder.frequency(samples, sampleRate)
        }
        span = if (options.scopeSpan > 0) options.scopeSpan else ScopeTime.automatic(tone, span)
        scope.capture(samples, span, sampleRate)
        waveTop.update(20 * log10(max(scope.wave.peak, 1e-6f).toDouble()), elapsed)
    }

    private fun publish() {
        frame.value = SpectrumFrame(line.copyOf(), slowLine.values.copyOf(), hold.copyOf(), bands.copyOf(), bandAverage.copyOf(),
            marks.copyOf(), scope.wave, lineTop.value, bandTop.value, 10.0.pow(waveTop.value / 20), began)
    }

    /** How much of the way to its goal a value goes in [elapsed] seconds. */
    private fun share(elapsed: Double, time: Double) = (1 - exp(-elapsed / time)).toFloat()

    // Words

    private fun updateFeedback(fresh: Int) {
        untilFeedback -= fresh
        if (untilFeedback > 0) return
        untilFeedback += FeedbackDetector.HOP
        if (untilFeedback < 0) untilFeedback = FeedbackDetector.HOP
        feedback.add(analyzer.newest)
    }

    private fun noteClipping(fresh: Int, elapsed: Double) {
        clippedFor -= elapsed
        for (index in max(samples.size - fresh, 0) until samples.size) {
            if (abs(samples[index]) < Oscilloscope.CLIPPING) continue
            clippedFor = 1.0
            return
        }
    }

    private fun summary(): SpectrumSummary {
        steadyPeak.update(PeakFinder.find(shownLine))
        // The list and the names on a frozen picture come from the calm curve, as long as the tone still sounds.
        val peaks = PeakFinder.find(slowLine, PeakFinder.CALM_EXCESS)
            .map { it to SpectrumPeak(it.hz, SpectrumFrame.level(line, it.hz).toDouble()) }
            .filter { (calm, now) -> now.level > calm.level - 10 }.map { it.second }
        // Like the strongest tone, it changes only for a band that is clearly louder.
        val loudest = bands.indices.maxBy { bands[it] }
        if (loudestBand.let { it == null || bands[loudest] >= bands[it] + 2 }) loudestBand = loudest
        // The detector works with wide steps; the name of the tone comes from the finer curve.
        val howl = feedback.frequency?.let { hz -> peaks.firstOrNull { octaves(it.hz, hz) < 1.0 / 12 }?.hz ?: hz }
        return SpectrumSummary(steadyPeak.current, peaks, loudestBand, advice.shown, howl, tone, clippedFor > 0)
    }

    private companion object {
        const val SUMMARY_PACE = 0.125
        const val PERIOD_PACE = 0.1
    }
}

/** Seconds per screen of the oscilloscope. */
internal object ScopeTime {
    val CHOICES = listOf(0.005, 0.01, 0.02, 0.05, 0.1)

    /** About three periods. The present choice stays as long as it still shows the wave well. */
    fun automatic(tone: Double?, now: Double): Double =
        if (tone == null || now * tone in 1.8..7.0) now else CHOICES.firstOrNull { it * tone >= 2.5 } ?: 0.1
}

/** The levels between the lower and the upper end of the chart, in dB. */
internal enum class SpectrumRange(val bottom: Double, val top: Double) {
    /** Follows the sound, see [SteadyTop]. */
    AUTOMATIC(Double.NaN, Double.NaN),
    LOUD(-60.0, 0.0), WIDE(-90.0, 0.0), MIDDLE(-100.0, -30.0), QUIET(-120.0, -50.0);

    companion object {
        /** Ends an automatic range can choose. */
        val STEPS = DoubleArray(11) { -60.0 + 10 * it }

        /** A band collects more noise than a line, so less of the range under it stays empty. */
        fun automaticSpan(mode: SpectrumMode) = if (mode == SpectrumMode.BARS) 50.0 else 60.0

        /** 3 dB per octave, 0 at 1 kHz. */
        fun tilt(hz: Double): Double = 10 * log10(hz / 1_000)
    }
}
