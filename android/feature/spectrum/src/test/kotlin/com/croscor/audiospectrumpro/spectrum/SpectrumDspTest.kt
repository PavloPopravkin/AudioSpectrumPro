package com.croscor.audiospectrumpro.spectrum

import com.croscor.audiospectrumpro.dsp.Decibel
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.dsp.SampleRing
import com.croscor.audiospectrumpro.dsp.TestSound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = TestSound.RATE
private fun sine(hz: Double, index: Int) = TestSound.sine(hz, index)
private fun make(seconds: Double, sample: (Int) -> Double) = TestSound.make(seconds) { sample(it) }

/** Feeds a sound as the app does, 60 times a second. */
private fun play(sound: FloatArray, analyzer: SpectrumAnalyzer, hop: Int = 800, each: () -> Unit = {}) {
    for (end in SpectrumAnalyzer.LONG_SIZE..sound.size step hop) {
        analyzer.process(sound.copyOfRange(end - SpectrumAnalyzer.LONG_SIZE, end), fresh = hop)
        each()
    }
}

/** The signals, seeds and tolerances of `SpectrumDSPTests.swift`. */
class SpectrumLevelTest {
    private fun bands(analyzer: SpectrumAnalyzer) = BandBank(List(ThirdOctave.COUNT, ThirdOctave::edges), analyzer)

    private fun line(sound: FloatArray, rate: Double = RATE, hop: Int = 800): Pair<SpectrumLine, SpectrumAnalyzer> {
        val analyzer = SpectrumAnalyzer(rate)
        play(sound, analyzer, hop)
        return SpectrumLine(analyzer).apply { update(analyzer.fast) } to analyzer
    }

    @Test fun sineReadsItsLevelInTheLineAndInItsBand() {
        for (level in listOf(0.0, -20.0)) {
            val gain = 10.0.pow(level / 20)
            val (line, analyzer) = line(make(1.0) { gain * sine(1_000.0, it) })
            assertEquals(level, line.values.max().toDouble(), 0.4)
            assertEquals(17, ThirdOctave.index(1_000.0))
            assertEquals(level, Decibel.level(bands(analyzer).power(17, analyzer.fast)).toDouble(), 0.1)
        }
    }

    @Test fun tonesAreFoundEverywhereOnTheAxis() {
        for (hz in listOf(40.0, 249.0, 251.0, 440.0, 505.0, 997.0, 12_345.0, 16_000.0)) {
            val (line, _) = line(make(1.0) { 0.1 * sine(hz, it) })
            val peak = PeakFinder.find(line).first()
            assertEquals(hz, peak.hz, hz * 0.01)
            assertEquals("$hz Hz", -20.0, peak.level, 0.7)
            // The drawn curve must reach the same height, or the label would hang in the air.
            assertEquals("$hz Hz", -20.0, line.values.max().toDouble(), 0.7)
        }
    }

    /** The nearest bin lies outside the axis, the tone does not. */
    @Test fun tonesAtBothEndsOfTheAxisAreFound() {
        for ((rate, hz) in listOf(48_000.0 to 19_999.0, 44_100.0 to 19_999.0, 48_000.0 to 20.0, 44_100.0 to 20.1)) {
            val (line, _) = line(FloatArray(rate.toInt()) { (0.1 * sin(2 * PI * hz * it / rate)).toFloat() }, rate, (rate / 60).toInt())
            assertEquals("$hz Hz at $rate", hz, PeakFinder.find(line).first().hz, hz * 0.005)
        }
    }

    @Test fun otherSampleRate() {
        val (line, _) = line(make(1.0) { 0.1 * sin(2 * PI * 1_000 * it / 44_100) }, 44_100.0, 735)
        assertEquals(1_000.0, PeakFinder.find(line).first().hz, 2.0)
    }

    @Test fun pinkNoiseIsFlatOverTheBandsAndHasNoStepInTheLine() {
        val analyzer = SpectrumAnalyzer(RATE)
        val bank = bands(analyzer)
        val line = SpectrumLine(analyzer)
        val power = DoubleArray(ThirdOctave.COUNT)
        val curve = DoubleArray(SpectrumLine.COLUMNS)
        var frames = 0
        play(TestSound.pinkNoise(40.0), analyzer, hop = 4_096) {
            for (band in power.indices) power[band] += bank.power(band, analyzer.slow).toDouble()
            line.update(analyzer.slow)
            for (column in curve.indices) curve[column] += line.values[column].toDouble()
            frames++
        }
        val levels = (ThirdOctave.index(100.0)..ThirdOctave.index(10_000.0)).map { 10 * log10(power[it] / frames) }
        levels.forEachIndexed { index, level -> assertEquals("band $index", levels.average(), level, 1.5) }

        // Two neighbouring twelfths of an octave around the joint differ by the slope of the noise and no more.
        fun average(hz: Double): Double {
            val middle = (FrequencyScale.position(hz) * (curve.size - 1)).toInt()
            return (middle - 2..middle + 2).sumOf { curve[it] } / 5 / frames
        }
        for (hz in 110..600 step 10) {
            assertTrue("$hz Hz", abs(average(hz * 2.0.pow(1.0 / 12)) - average(hz.toDouble())) < 1.5)
        }
    }

    @Test fun bandEdgesCoverTheAxisWithoutGaps() {
        for (index in 1 until ThirdOctave.COUNT) {
            assertEquals(ThirdOctave.edges(index - 1).endInclusive, ThirdOctave.edges(index).start, 1e-6)
        }
        assertTrue(ThirdOctave.edges(0).start < 20)
        assertTrue(ThirdOctave.edges(30).endInclusive > 20_000)
        for (index in 0 until ThirdOctave.COUNT) {
            val name = ThirdOctave.nominal(index)
            assertEquals(index, ThirdOctave.index(name))
            assertEquals(name, ThirdOctave.hz(ThirdOctave.position(name)), 0.01)
        }
    }

    /** Splitting a band must not lose or double power. */
    @Test fun binsOnAnEdgeAreShared() {
        val analyzer = SpectrumAnalyzer(RATE)
        play(TestSound.pinkNoise(2.0), analyzer)
        val whole = BandBank(listOf(1_000.0..2_000.0), analyzer).power(0, analyzer.fast)
        val parts = BandBank(listOf(1_000.0..1_333.0, 1_333.0..2_000.0), analyzer)
        assertEquals(whole, parts.power(0, analyzer.fast) + parts.power(1, analyzer.fast), whole * 1e-3f)
    }

    @Test fun afterAPauseTheOldSoundIsForgotten() {
        val analyzer = SpectrumAnalyzer(RATE)
        play(make(1.0) { 0.5 * sine(1_000.0, it) }, analyzer)
        analyzer.process(FloatArray(SpectrumAnalyzer.LONG_SIZE), fresh = 200_000)
        assertEquals(0f, analyzer.slow.short.max(), 0f)
    }
}

class SpectrumFeedbackTest {
    private fun detections(sound: FloatArray): List<Double> {
        val analyzer = SpectrumAnalyzer(RATE)
        val detector = FeedbackDetector(RATE)
        val found = ArrayList<Double>()
        play(sound, analyzer, hop = FeedbackDetector.HOP) {
            detector.add(analyzer.newest)
            detector.frequency?.let { found += it }
        }
        return found
    }

    @Test fun steadyToneInPinkNoiseIsReported() {
        val noise = TestSound.pinkNoise(3.0)
        for (hz in listOf(315.0, 2_510.0, 6_000.0)) {
            assertEquals(hz, detections(make(3.0) { noise[it] + 0.1 * sine(hz, it) }).last(), hz * 0.02)
        }
    }

    @Test fun growingToneIsReported() {
        val noise = TestSound.pinkNoise(4.0)
        val sound = make(4.0) { noise[it] + 0.004 * 10.0.pow(it / RATE * 8 / 20) * sine(1_250.0, it) }
        assertEquals(1_250.0, detections(sound).last(), 15.0)
    }

    @Test fun quietOnNoiseAndOnAnInstrument() {
        assertEquals(emptyList<Double>(), detections(TestSound.pinkNoise(30.0)))
        val noise = TestSound.pinkNoise(4.0, gain = 0.01)
        val string = make(4.0) { index -> noise[index] + (1..4).sumOf { 0.1 / it * sine(220.0 * it, index) } }
        assertEquals(emptyList<Double>(), detections(string))
    }

    @Test fun toneBelowEightyHertzIsIgnored() {
        assertEquals(emptyList<Double>(), detections(make(3.0) { 0.1 * sine(50.0, it) }))
    }
}

class SpectrumAdviceTest {
    /** The list as it changes over the sound, eight times a second. */
    private fun lists(sound: FloatArray): List<List<Advice>> {
        val analyzer = SpectrumAnalyzer(RATE)
        val finder = ResonanceFinder(analyzer)
        val list = AdviceList()
        val lists = ArrayList<List<Advice>>()
        play(sound, analyzer, hop = 6_000) {
            list.update(finder.find(analyzer.slow), 0.125)
            lists += list.shown
        }
        return lists
    }

    @Test fun resonanceIsFoundInPinkNoise() {
        val lists = lists(TestSound.resonance(160.0, gain = 10.0, q = 4.0, TestSound.pinkNoise(12.0)))
        assertEquals(1, lists.last().size)
        val advice = lists.last().first()
        assertEquals(160.0, advice.hz, 8.0)
        // The skirts of the resonance lift its surroundings by 2.5 dB and the window rounds its top by 0.7 dB.
        assertEquals(6.8, advice.excess, 1.5)
        assertEquals(SoundRegion.BOOM, advice.region)
        assertTrue(advice.cut <= Advice.DEEPEST_CUT)
        assertTrue("Q ${advice.q}", advice.q in 2.0..8.7)
        assertEquals("one entry that stays, not many that hop", 1, lists.flatten().map { it.id }.toSet().size)
    }

    @Test fun plainPinkNoiseGivesNoAdvice() {
        assertTrue(lists(TestSound.pinkNoise(30.0)).all { it.isEmpty() })
    }

    @Test fun entryNeedsASecondAndLeavesSlowly() {
        val list = AdviceList()
        val boom = listOf(Resonance(160.0, 9.0, 0.3))
        repeat(7) { list.update(boom, 0.125) }
        assertEquals(0, list.shown.size)
        list.update(boom, 0.125)
        assertEquals(1, list.shown.size)
        repeat(16) { list.update(emptyList(), 0.125) }
        assertEquals(1, list.shown.size)
        repeat(24) { list.update(emptyList(), 0.125) }
        assertEquals(0, list.shown.size)
    }

    @Test fun atMostFiveInOrderOfFrequency() {
        val list = AdviceList()
        val many = listOf(8_000.0, 100.0, 4_000.0, 200.0, 2_000.0, 400.0, 1_000.0).map { Resonance(it, 8.0, 0.3) }
        repeat(10) { list.update(many, 0.125) }
        assertEquals(AdviceList.LIMIT, list.shown.size)
        assertEquals(list.shown.map { it.hz }.sorted(), list.shown.map { it.hz })
    }

    @Test fun cutIsCareful() {
        assertEquals(6.0, Advice(0, Resonance(100.0, 30.0, 0.2)).cut, 0.0)
        assertEquals(3.5, Advice(0, Resonance(100.0, 7.0, 0.2)).cut, 0.0)
        assertEquals(1.41, Advice(0, Resonance(100.0, 7.0, 1.0)).q, 0.01)
    }

    @Test fun regionsBeginWhereTheLastOneEnds() {
        val wanted = mapOf(59.9 to SoundRegion.RUMBLE, 60.0 to SoundRegion.BOOM, 200.0 to SoundRegion.MUD, 400.0 to SoundRegion.BOX,
            800.0 to SoundRegion.NOSE, 2_000.0 to SoundRegion.HARSH, 5_000.0 to SoundRegion.SIBILANCE, 9_000.0 to SoundRegion.HISS)
        for ((hz, region) in wanted) assertEquals("$hz Hz", region, SoundRegion.of(hz))
    }
}

class SpectrumScopeTest {
    @Test fun waveStandsStill() {
        val scope = Oscilloscope()
        val noise = TestSound()
        // Two rising zero crossings in every period: a plain trigger would jump between them.
        val sound = make(3.0) { 0.2 * sine(220.0, it) + 0.2 * sine(440.0, it + 20) + 0.002 * noise.white() }
        var first: FloatArray? = null
        for (end in 16_384 until sound.size step 811) {
            scope.capture(sound.copyOfRange(end - 16_384, end), 0.01, RATE)
            val wave = scope.wave
            val picture = FloatArray(40) { place ->
                val at = (place / 40.0 - wave.start) / wave.step
                val part = (at - at.toInt()).toFloat()
                wave.values[at.toInt()] * (1 - part) + wave.values[at.toInt() + 1] * part
            }
            val wanted = first ?: picture.also { first = it }
            for (index in picture.indices) assertEquals(wanted[index], picture[index], 0.03f)
        }
    }

    @Test fun longWaveKeepsItsPeaks() {
        val scope = Oscilloscope()
        val sound = make(1.0) { 0.5 * sine(5_000.0, it) }
        scope.capture(sound.copyOfRange(sound.size - 16_384, sound.size), 0.1, RATE)
        assertEquals(Oscilloscope.POINTS, scope.wave.values.size)
        assertEquals(0.5f, scope.wave.values.max(), 0.03f)
        assertEquals(-0.5f, scope.wave.values.min(), 0.03f)
    }

    @Test fun period() {
        val finder = PeriodFinder()
        for (hz in listOf(41.2, 82.41, 440.0, 1_000.0, 3_000.0)) {
            val sound = make(0.2) { 0.1 * sine(hz, it) + 0.1 * sine(2 * hz, it) }
            assertEquals(hz, finder.frequency(sound, RATE)!!, hz * 0.005)
        }
        for (rate in listOf(44_100.0, 48_000.0)) {
            for (hz in listOf(20.0, 27.5, 55.0, 440.0, 2_500.0, 7_350.0, 8_000.0, 11_025.0, 12_345.0, 16_000.0, 19_000.0, 20_000.0)) {
                fun sound(wave: (phase: Double) -> Double) = FloatArray(9_600) { wave(2 * PI * hz * it / rate + 0.3).toFloat() }
                // A square without the partials that would fold back.
                val partials = (0 until 40).map { 2.0 * it + 1 }.filter { it < 0.46 * rate / hz }
                val random = TestSound()
                val sounds = listOf(
                    Triple("sine", sound { 0.1 * sin(it) }, 0.005),
                    Triple("square", sound { phase -> partials.sumOf { 0.1 * sin(it * phase) / it } }, 0.005),
                    Triple("noisy", sound { 0.1 * sin(it) + 0.036 * random.white() }, 0.01),        // 11 dB between them
                )
                for ((name, sound, tolerance) in sounds) {
                    val found = finder.frequency(sound, rate)
                    assertNotNull("$name $hz Hz at $rate", found)
                    assertEquals("$name $hz Hz at $rate", 1.0, found!! / hz, tolerance)
                }
            }
        }
        assertNull(finder.frequency(TestSound.pinkNoise(0.2), RATE))
        assertNull(finder.frequency(FloatArray(8_192), RATE))
    }

    /** The top of this wave is narrow and full of ripples: a parabola through its surroundings would say 140 Hz. */
    @Test fun periodOfAWaveWithAStrongHighPartial() {
        val sound = FloatArray(PeriodFinder.SAMPLES) {
            val t = 2 * PI * 206.25 * it / 48_000
            (0.4 * (sin(t) + 0.5 * sin(3 * t) + 0.65 * sin(16 * t))).toFloat()
        }
        assertEquals(206.25, PeriodFinder().frequency(sound, 48_000.0)!!, 0.1)
    }

    @Test fun timeBaseShowsAFewPeriodsAndStaysCalm() {
        assertEquals(0.01, ScopeTime.automatic(440.0, now = 0.05), 0.0)
        assertEquals(0.05, ScopeTime.automatic(82.4, now = 0.01), 0.0)
        assertEquals(0.01, ScopeTime.automatic(440.0, now = 0.01), 0.0)
        assertEquals(0.02, ScopeTime.automatic(null, now = 0.02), 0.0)
    }
}

class SpectrumRangeTest {
    private val top = SteadyTop(DoubleArray(6) { -50.0 + 10 * it }, margin = 4.0)

    @Test fun rangeRisesAtOnceAndComesDownLate() {
        top.update(-36.0, 0.02)
        assertEquals(-30.0, top.value, 0.0)
        repeat(60) { top.update(-20.0, 0.02) }
        assertEquals(-10.0, top.value, 0.1)
        repeat(150) { top.update(-48.0, 0.02) }
        assertEquals("three quiet seconds change nothing", -10.0, top.value, 0.1)
        repeat(150) { top.update(-48.0, 0.02) }
        assertEquals(-40.0, top.value, 0.1)
    }

    @Test fun rangeDoesNotPumpWithABeat() {
        for (frame in 0 until 1_200) top.update(if (frame % 60 < 10) -15.0 else -40.0, 1.0 / 60)
        assertEquals(-10.0, top.value, 0.1)
    }
}

/** The whole way from the ring to the words and the picture. */
class SpectrumEngineTest {
    private val options = LiveBox(SpectrumOptions())

    private fun run(sound: FloatArray, each: (SpectrumSummary) -> Unit = {}): SpectrumFrame {
        val ring = SampleRing(1 shl 16)
        val frame = LiveBox(SpectrumFrame())
        var latest = SpectrumSummary()
        val engine = SpectrumEngine(ring, RATE, options, frame) { latest = it }
        for (start in 0 until sound.size - 800 step 800) {
            ring.write(sound.copyOfRange(start, start + 800))
            engine.tick()
            if (frame.value.began != 0L) each(latest)
        }
        return frame.value
    }

    @Test fun firstWordsAreAlreadyRight() {
        var first: SpectrumSummary? = null
        val frame = run(make(0.6) { 0.1 * sine(162.0, it) }) { if (first == null) first = it }
        assertEquals(162.0, first!!.strongest!!.hz, 1.0)
        assertEquals(-20.0, first!!.strongest!!.level, 0.7)
        assertEquals(-20f, SpectrumFrame.level(frame.line, 162.0), 0.7f)
    }

    @Test fun noiseHasHardlyAnyPeaksAndTonesKeepTheirNames() {
        var noisy = 0
        var count = 0
        run(TestSound.pinkNoise(12.0)) { summary -> count++; if (summary.peaks.isNotEmpty()) noisy++ }
        assertTrue("$noisy of $count", noisy < 0.2 * count)

        val noise = TestSound.pinkNoise(4.0, gain = 0.05)
        var last = SpectrumSummary()
        run(FloatArray(noise.size) { noise[it] + (0.05 * sine(440.0, it) + 0.02 * sine(2_500.0, it)).toFloat() }) { last = it }
        for (tone in listOf(440.0, 2_500.0)) assertTrue("$tone", last.peaks.any { abs(it.hz / tone - 1) < 0.01 })
    }

    @Test fun holdKeepsTheLoudestAndFreezeKeepsThePicture() {
        options.value = SpectrumOptions(holdsPeaks = true)
        val sound = make(3.0) { if (it < RATE) 0.1 * sine(1_000.0, it) else 0.0 }
        val frame = run(sound)
        assertEquals(-20f, SpectrumFrame.level(frame.hold, 1_000.0), 0.7f)
        assertEquals("a held mark does not sink", -20f, frame.bandMarks[17], 0.7f)
        assertTrue(SpectrumFrame.level(frame.line, 1_000.0) < -60)

        options.value = SpectrumOptions(isFrozen = true)
        assertEquals("frozen from the start", 0L, run(sound).began)
    }

    @Test fun clippingIsNoticedAndForgotten() {
        val seen = ArrayList<Boolean>()
        run(make(3.0) { if (it < RATE) 1.4 * sine(200.0, it).coerceIn(-0.7, 0.7) else 0.1 * sine(200.0, it) }) { seen += it.isClipping }
        assertTrue(seen.first())
        assertTrue(!seen.last())
    }

    /**
     * The time of one step, written down where the report of the build keeps it. A phone is several times slower than this.
     * Every round does the same work, so the fastest of them says what a step costs, without the moments in which the
     * machine did something else.
     */
    @Test fun aStepFitsIntoAFrameManyTimesOver() {
        val block = TestSound.pinkNoise(800 / RATE)
        val times = LongArray(600) { Long.MAX_VALUE }
        repeat(6) {
            val ring = SampleRing(1 shl 16)
            val engine = SpectrumEngine(ring, RATE, options, LiveBox(SpectrumFrame())) {}
            repeat(30) { ring.write(block) }
            for (step in times.indices) {
                ring.write(block)
                val start = System.nanoTime()
                engine.tick()
                times[step] = minOf(times[step], System.nanoTime() - start)
            }
        }
        println("SPECTRUM SLOWEST " + times.indices.sortedByDescending { times[it] }.take(40).joinToString { "$it:%.1f".format(times[it] / 1e6) })
        times.sort()
        val (middle, late, worst) = listOf(times[300], times[594], times.last()).map { it / 1e6 }
        println("SPECTRUM STEP ms: median %.3f, 99%% %.3f, longest %.3f of 16.667".format(middle, late, worst))
        assertTrue("$middle ms", middle < 16.667 / 4)
        assertTrue("$late ms", late < 16.667 / 2)
    }

    @Test fun whatTheRareStepsAreMadeOf() {
        val sound = TestSound.pinkNoise(2.0)
        val analyzer = SpectrumAnalyzer(RATE)
        analyzer.process(sound, 800)
        val line = SpectrumLine(analyzer).apply { update(analyzer.slow) }
        val finder = PeriodFinder()
        val resonances = ResonanceFinder(analyzer)
        val feedback = FeedbackDetector(RATE)
        for ((name, part) in listOf<Pair<String, () -> Unit>>(
            "period" to { finder.frequency(sound, RATE) },
            "resonances" to { resonances.find(analyzer.slow) },
            "peaks" to { PeakFinder.find(line, PeakFinder.CALM_EXCESS) },
            "feedback" to { feedback.add(analyzer.newest) },
            "transforms" to { analyzer.process(sound, 800) },
        )) {
            val times = LongArray(400) { val start = System.nanoTime(); part(); System.nanoTime() - start }
            println("SPECTRUM PART $name ms: early %.3f, late %.3f".format(times.copyOfRange(20, 60).sorted()[20] / 1e6, times.copyOfRange(300, 400).sorted()[50] / 1e6))
        }
    }
}
