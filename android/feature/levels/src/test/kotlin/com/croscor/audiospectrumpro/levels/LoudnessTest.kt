package com.croscor.audiospectrumpro.levels

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessMeterTest {
    private val meter = LoudnessMeter(48_000.0)

    /** Stereo 1 kHz tone made of parts with their own level and length, as in EBU Tech 3341 and 3342. */
    private fun measure(vararg parts: Pair<Double, Double>, rate: Double = 48_000.0): LoudnessReading {
        val meter = LoudnessMeter(rate, 2)
        for ((peak, seconds) in parts) {
            val second = sine(1_000.0, peak, 1.0, rate)
            var rest = (seconds * rate).roundToInt()
            while (rest > 0) {
                val count = minOf(rest, second.size)
                meter.process(second, second, count)
                rest -= count
            }
        }
        return meter.reading
    }

    @Test fun tech3341SteadyTones() {
        for (rate in listOf(44_100.0, 48_000.0)) for (level in listOf(-23.0, -33.0)) {
            val reading = measure(level to 20.0, rate = rate)
            assertEquals(level, reading.integrated, 0.1)
            assertEquals(level, reading.momentary, 0.1)
            assertEquals(level, reading.shortTerm, 0.1)
        }
    }

    @Test fun tech3341Gates() {
        assertEquals(-23.0, measure(-36.0 to 10.0, -23.0 to 60.0, -36.0 to 10.0).integrated, 0.1)
        assertEquals(-23.0, measure(-72.0 to 10.0, -36.0 to 10.0, -23.0 to 60.0, -36.0 to 10.0, -72.0 to 10.0).integrated, 0.1)
        assertEquals(-23.0, measure(-26.0 to 20.0, -20.0 to 20.1, -26.0 to 20.0).integrated, 0.1)
    }

    @Test fun tech3342Ranges() {
        assertEquals(10.0, measure(-20.0 to 20.0, -30.0 to 20.0).range, 1.0)
        assertEquals(5.0, measure(-20.0 to 20.0, -15.0 to 20.0).range, 1.0)
        assertEquals(20.0, measure(-40.0 to 20.0, -20.0 to 20.0).range, 1.0)
        assertEquals(15.0, measure(-50.0 to 20.0, -35.0 to 20.0, -20.0 to 20.0, -35.0 to 20.0, -50.0 to 20.0).range, 1.0)
    }

    @Test fun oneChannelIsThreeUnitsQuieterThanTwo() {
        meter.hear(sine(1_000.0, -20.0, 5.0))
        assertEquals(-23.0, meter.reading.integrated, 0.1)
    }

    /** At a quarter of the sample rate with this phase every sample is 3 dB below the real top of the wave. */
    @Test fun truePeakBetweenTheSamples() {
        for (piece in listOf(7, 480, 4_800)) {
            val meter = LoudnessMeter(48_000.0)
            val tone = sine(12_000.0, -6.0, 0.5, phase = PI / 4)
            assertEquals(-9.01, 20 * log10(tone.maxOf { abs(it) }.toDouble()), 0.05)
            meter.hear(tone.fadedIn(), piece)
            assertEquals(-6.0, meter.reading.truePeak, 0.2)
        }
    }

    /** Two full samples at the very end stand for a wave that is 2.07 dB higher between them. */
    @Test fun truePeakAtTheEnd() {
        for (piece in listOf(1, 7, 480, 48_000)) {
            val meter = LoudnessMeter(48_000.0)
            meter.hear(silence(47_998) + floatArrayOf(1f, 1f), piece)
            val before = meter.reading
            meter.finish()
            assertEquals(2.07, meter.reading.truePeak, 0.01)
            assertEquals(before.integrated, meter.reading.integrated, 0.0)
            assertEquals(1.0, meter.reading.elapsed, 1e-9)
        }
    }

    @Test fun startOverForgetsTheFilters() {
        meter.hear(sine(1_000.0, -2.0, 1.0, phase = PI / 2))
        meter.reset()
        meter.hear(silence(19_200))
        assertTrue(meter.reading.integrated.isNaN())
        assertTrue(meter.reading.truePeak.isNaN())
    }

    /** The tone goes on upside down. Joined, the jump would read −3.9 dB, after silence −4.9 dB. */
    @Test fun pauseMakesNoPeak() {
        for (piece in listOf(7, 480)) {
            val meter = LoudnessMeter(48_000.0)
            val tone = sine(1_000.0, -6.0, 0.1, phase = PI / 2)
            meter.hear(tone.fadedIn(), piece)
            meter.interrupt()
            meter.hear(FloatArray(tone.size) { -tone[it] }, piece)
            assertEquals(-6.0, meter.reading.truePeak, 0.05)
        }
    }

    @Test fun silenceHasNoLoudness() {
        meter.hear(silence(200_000))
        assertTrue(meter.reading.integrated.isNaN())
        assertTrue(meter.reading.range.isNaN())
        assertTrue(meter.reading.truePeak.isNaN())
    }

    @Test fun pauseDoesNotMixAndStartOverForgets() {
        meter.hear(sine(1_000.0, -20.0, 5.0))
        meter.interrupt()
        assertTrue(meter.reading.momentary.isNaN())
        assertFalse(meter.reading.integrated.isNaN())
        meter.hear(sine(1_000.0, -20.0, 5.0))
        assertEquals(-23.0, meter.reading.integrated, 0.1)
        meter.reset()
        assertTrue(meter.reading.integrated.isNaN())
        assertEquals(0.0, meter.reading.elapsed, 0.0)
    }

    @Test fun timelineStaysSmallAndKeepsTheLoudest() {
        val timeline = LoudnessTimeline()
        repeat(100_000) { timeline.append(if (it == 54_321) -5.0 else -20.0) }
        val points = timeline.points()
        assertTrue(points.size < 600)
        assertTrue(points.size >= 300)
        assertEquals(-5.0, points.max(), 0.0)
    }

    /** On the iPhone the last points of a long file were lost, up to the length of one joined point. */
    @Test fun timelineReachesTheVeryEnd() {
        val timeline = LoudnessTimeline()
        repeat(1_001) { timeline.append(if (it == 1_000) -5.0 else -20.0) }
        assertEquals(-5.0, timeline.points().last(), 0.0)
    }
}
