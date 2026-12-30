package com.croscor.audiospectrumpro.room

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

class RoomAnalysisTest {
    private val sweep = ExponentialSweep()

    private fun outcome(room: SyntheticRoom, delay: Double = 0.05, noise: Double) =
        RoomAnalysis.sweep(room.recording(sweep, delay = delay, noise = noise), sweep, room.rate)

    private fun measure(room: SyntheticRoom, delay: Double = 0.05, noise: Double) = outcome(room, delay, noise) as RoomMeasurement

    // Sweep

    @Test fun sweepReachesTheRightFrequencyAtTheRightTime() {
        assertEquals(100.0, sweep.frequencyAt(0.0), 1e-9)
        assertEquals(16_000.0, sweep.frequencyAt(7.0), 1e-6)
        assertEquals(7 * ln(10.0) / ln(160.0), sweep.timeOf(1_000.0), 1e-9)
        // Counted on the signal itself: rising zero crossings around the moment of 1 kHz.
        val rate = 48_000.0
        val samples = sweep.samples(rate)
        val middle = (sweep.timeOf(1_000.0) * rate).toInt()
        val window = 2_400
        val crossings = (middle - window until middle + window - 1).count { samples[it] < 0 && samples[it + 1] >= 0 }
        assertEquals(1_000.0, crossings / (2 * window / rate), 15.0)
    }

    @Test fun sweepSourceStartsAndEndsWithoutAStep() {
        val output = play(SweepSource(sweep), 800)
        assertEquals(7 * 48_000.0, output.size.toDouble(), 480.0)
        assertTrue(abs(output[0]) < 1e-4)
        assertTrue(output.take(48).maxOf(::abs) < 0.001)
        assertTrue(abs(output[7 * 48_000 - 1]) < 0.001)
        assertEquals(0.501f, output.maxOf(::abs), 0.002f)
        // Halfway, where one sample can still be told from a click.
        assertTrue(largestStep(output.take(160_001)) < 0.501 * 2 * PI * sweep.frequencyAt(160_000 / 48_000.0) / 48_000 * 1.01)
    }

    @Test fun sweepSourceFadesWhenStopped() {
        val source = SweepSource(sweep)
        val output = play(source, 100)
        source.finish()
        val ending = play(source, 100)
        assertTrue(ending.size <= 3 * 480)
        assertEquals(0f, ending.last(), 0f)
        assertTrue(largestStep(output + ending) < 0.501 * 2 * PI * sweep.frequencyAt(1.1) / 48_000 * 1.05)
    }

    private fun largestStep(sound: List<Float>) = sound.zipWithNext { a, b -> abs(b - a) }.max()

    private fun play(source: SweepSource, blocks: Int): List<Float> {
        val output = ArrayList<Float>()
        val left = FloatArray(480)
        val right = FloatArray(480)
        for (block in 0 until blocks) {
            if (!source.render(left, right, 480, 48_000.0)) break
            output.addAll(left.asList().toList())
        }
        return output
    }

    // Rooms

    /**
     * A decay of noise scatters around its reverberation time, by about 5 % at 0.4 s and 500 Hz (ISO 3382-2). One room
     * must stay within three standard deviations, and the average of six shows whether the method itself is right.
     */
    private fun check(way: String, seconds: Double, measure: (SyntheticRoom) -> RoomMeasurement) {
        val rooms = 6
        val results = (1..rooms).map { measure(SyntheticRoom(seconds, seed = it.toLong())) }
        val times = results.map { it.seconds!! }
        println("RT60 by $way, $seconds s: average ${"%.4f".format(times.average())}, worst ${"%.4f".format(times.maxBy { abs(it - seconds) })}")
        assertEquals("$times", seconds, times.average(), 0.03 * seconds)
        for (result in results) assertEquals(seconds, result.seconds!!, max(0.05 * seconds, 3.2 * (result.deviation ?: 0.0)))
        for (hz in listOf(250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0)) {
            val bands = results.map { result -> result.bands.first { it.hz == hz } }
            val tolerance = max(0.05 * seconds, 3 * (bands[0].deviation ?: 0.0) / sqrt(rooms.toDouble()))
            val average = bands.map { it.seconds!! }.average()
            println("  %5.0f Hz: %.4f, tolerance %.4f".format(hz, average, tolerance))
            assertEquals("$hz Hz", seconds, average, tolerance)
        }
    }

    @Test fun sweepFindsTheReverberationTimeOfARoom() {
        for (seconds in listOf(0.4, 1.0, 2.0)) check("sweep", seconds) { measure(it, noise = -75.0) }
    }

    @Test fun everyBandGetsItsOwnTime() {
        val times = listOf(125.0 to 1.7, 250.0 to 1.5, 500.0 to 1.3, 1_000.0 to 1.15, 2_000.0 to 1.0, 4_000.0 to 0.88, 8_000.0 to 0.75)
        for (band in measure(SyntheticRoom(times), noise = -75.0).bands) {
            val expected = times.first { it.first == band.hz }.second
            assertEquals("${band.hz} Hz", expected, band.seconds!!, 0.08 * expected)
        }
    }

    @Test fun otherSampleRateGivesTheSameTime() {
        assertEquals(1.0, measure(SyntheticRoom(1.0, rate = 44_100.0), noise = -75.0).seconds!!, 0.05)
    }

    @Test fun delayBetweenPlayingAndRecordingDoesNotMatter() {
        val times = listOf(0.0, 0.013, 0.08, 0.2).map { measure(SyntheticRoom(1.0), it, -75.0).seconds!! }
        for (time in times) assertEquals(times[0], time, 0.01)
    }

    /** Loud noise takes numbers away, band by band; it never makes them wrong. */
    @Test fun noiseGivesNoNumberInsteadOfAWrongOne() {
        for (noise in -65..-25 step 5) {
            val result = outcome(SyntheticRoom(1.0), noise = noise.toDouble()) as? RoomMeasurement ?: continue
            for (band in result.bands) {
                val place = "${band.hz} Hz, noise $noise"
                if (band.seconds != null) {
                    assertTrue(place, band.range >= DecayAnalysis.RANGE_T10)
                    assertEquals(place, 1.0, band.seconds, if (band.isRough) 0.15 else 0.10)
                } else {
                    assertEquals(place, BandDecay.Flaw.TOO_QUIET, band.flaw)
                    assertTrue(place, band.range < DecayAnalysis.RANGE_T10)
                }
            }
        }
    }

    @Test fun roughResultIsStillWithinTenPercentAndCalledRough() {
        val result = measure(SyntheticRoom(1.0), noise = -45.0)
        assertTrue(result.bands.any { it.basis == BandDecay.Basis.T10 })
        assertFalse(result.isReliable)
        assertEquals(1.0, result.seconds!!, 0.10)
    }

    @Test fun drownedSweepSaysWhy() {
        val failure = outcome(SyntheticRoom(1.0), noise = -22.0) as RoomFailure.TooQuiet
        assertTrue(failure.band.range < DecayAnalysis.RANGE_T10)
    }

    @Test fun silentSpeakerIsNotHeard() {
        val quiet = SyntheticRoom(1.0, direct = -200.0).recording(ExponentialSweep(amplitude = 0.0), noise = -60.0)
        assertEquals(RoomFailure.NotHeard, RoomAnalysis.sweep(quiet, sweep, 48_000.0))
    }

    // Clap

    private fun catchClap(sound: FloatArray): ClapTake {
        val take = ClapTake(48_000.0)
        for (start in sound.indices step 1_024) if (!take.isComplete) take.feed(sound.copyOfRange(start, minOf(start + 1_024, sound.size)))
        return take
    }

    @Test fun clapFindsTheReverberationTimeOfARoom() {
        for (seconds in listOf(0.4, 1.0, 2.0)) check("clap", seconds) { room ->
            val take = catchClap(room.clap(noise = -85.0))
            assertTrue(take.isComplete)
            take.analyse() as RoomMeasurement
        }
    }

    @Test fun interruptedNoiseIsMeasuredFromItsEnd() {
        val take = catchClap(SyntheticRoom(1.0).clap(noiseLength = 3.0, noise = -95.0))
        assertTrue(take.isComplete)
        assertEquals(1.0, (take.analyse() as RoomMeasurement).seconds!!, 0.10)
    }

    @Test fun triggerWaitsForAnImpulse() {
        val take = ClapTake(48_000.0)
        val quiet = SyntheticRoom(0.5).clap(after = 5.0, noise = -60.0)
        for (start in 0 until 4 * 48_000 step 1_000) take.feed(quiet.copyOfRange(start, start + 1_000))
        assertEquals(RoomStep.ARMED, take.step)
        assertNull(take.remaining)
        assertFalse(take.isComplete)
        assertEquals(-60f, take.trace.background, 1f)
    }

    @Test fun theTapThatStartsIsNotAClap() {
        val sound = SyntheticRoom(0.5).clap(after = 5.0, noise = -70.0)
        for (i in 2_000 until 2_400) sound[i] = if (i % 2 == 0) 0.5f else -0.5f
        val take = ClapTake(48_000.0)
        for (start in 0 until 3 * 48_000 step 1_000) take.feed(sound.copyOfRange(start, start + 1_000))
        assertEquals(RoomStep.ARMED, take.step)
    }

    // Course of a take

    @Test fun sweepTakeGoesThroughItsSteps() {
        val sound = SyntheticRoom(0.6).recording(sweep, noise = -70.0)
        val take = SweepTake(sweep, 48_000.0, silence = 0.7)
        val steps = ArrayList<RoomStep>()
        for (start in sound.indices step 480) {
            if (take.isComplete) break
            take.feed(sound.copyOfRange(start, minOf(start + 480, sound.size)))
            if (steps.lastOrNull() != take.step) steps += take.step
        }
        assertEquals(listOf(RoomStep.SILENCE, RoomStep.SWEEP, RoomStep.FADE), steps)
        assertTrue(take.isComplete)
        assertEquals(-70f, take.trace.background, 1f)
        assertEquals(0.6, (take.analyse() as RoomMeasurement).seconds!!, 0.03)
    }

    /** A step runs 60 times a second on the analysis thread; the last one of a take is followed by the whole analysis. */
    @Test fun aStepFitsIntoAFrame() {
        val sound = SyntheticRoom(1.0).recording(sweep, noise = -70.0)
        repeat(3) { round ->
            val take = SweepTake(sweep, 48_000.0, silence = 0.7)
            val steps = ArrayList<Long>()
            for (start in sound.indices step 800) {
                if (take.isComplete) break
                val samples = sound.copyOfRange(start, minOf(start + 800, sound.size))
                val before = System.nanoTime()
                take.feed(samples)
                steps += System.nanoTime() - before
            }
            val before = System.nanoTime()
            assertNotNull((take.analyse() as RoomMeasurement).seconds)
            val analysis = (System.nanoTime() - before) / 1e6
            steps.sort()
            val median = steps[steps.size / 2] / 1e6
            println("Room round $round: step median %.3f ms, 99 %% %.3f ms, analysis of the take %.0f ms".format(median, steps[steps.size * 99 / 100] / 1e6, analysis))
            if (round == 2) assertTrue("$median ms", median < 4)
        }
    }
}
