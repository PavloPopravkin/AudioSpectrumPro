package com.croscor.audiospectrumpro.levels

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 48_000.0

class WeightingTest {
    private val hz = listOf(31.5, 63.0, 125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0, 12_500.0, 16_000.0)
    private val a = listOf(-39.4, -26.2, -16.1, -8.6, -3.2, 0.0, 1.2, 1.0, -1.1, -4.3, -6.6)
    private val c = listOf(-3.0, -0.8, -0.2, 0.0, 0.0, 0.0, -0.2, -0.8, -3.0, -6.2, -8.5)

    @Test fun curvesFollowTheStandard() {
        for (rate in listOf(44_100.0, 48_000.0, 96_000.0)) for ((weighting, table) in listOf(Weighting.A to a, Weighting.C to c)) {
            val filter = weighting.filter(rate)
            for ((hz, expected) in hz zip table) {
                // The table uses exact third-octave frequencies: 31.5 stands for 31.62.
                val exact = 1_000 * 10.0.pow(round(log10(hz / 1_000) * 10) / 10)
                assertEquals("$weighting $hz Hz at $rate", expected, 20 * log10(filter.gain(exact, rate)), if (hz == 16_000.0) 1.0 else 0.5)
            }
        }
    }

    /** The same through the meter itself: filters, squares and averages together. */
    @Test fun toneThroughTheMeter() {
        val meter = SoundLevelMeter(44_100.0)
        meter.hear(sine(125.0, -10.0, 3.0, 44_100.0))
        assertEquals(-13.01, meter.reading[Weighting.Z]!!.average, 0.05)
        assertEquals(-13.01 - 16.1, meter.reading[Weighting.A]!!.average, 0.3)
        assertEquals(-13.01 - 0.2, meter.reading[Weighting.C]!!.average, 0.2)
    }
}

class SoundLevelMeterTest {
    private val meter = SoundLevelMeter(RATE)
    private val channel get() = meter.reading[Weighting.Z]!!
    private val fast get() = channel.trace(TimeWeighting.FAST)
    private val slow get() = channel.trace(TimeWeighting.SLOW)

    @Test fun riseAfterAStep() {
        meter.hear(silence(48_000))
        val tone = sine(1_000.0, 0.0, 1.0)
        meter.hear(tone.copyOfRange(0, 6_000))
        assertEquals(-3.01 - 1.99, fast.now, 0.1)
        meter.hear(tone.copyOfRange(6_000, tone.size))
        assertEquals(-3.01 - 1.99, slow.now, 0.1)
        assertEquals(-3.01, fast.now, 0.05)
    }

    @Test fun decayRates() {
        meter.hear(sine(1_000.0, 0.0, 2.0))
        val before = fast.now to slow.now
        meter.hear(silence(48_000))
        assertEquals(34.7, before.first - fast.now, 0.2)
        assertEquals(4.34, before.second - slow.now, 0.05)
    }

    @Test fun averageMaximumAndMinimumAfterStartingOver() {
        meter.hear(sine(1_000.0, -20.0, 5.0))
        assertEquals("no climb from silence at the start", -23.01, slow.min, 0.05)
        meter.reset()
        meter.hear(sine(1_000.0, -20.0, 5.0) + sine(1_000.0, -40.0, 5.0))
        // Half of the time at −23.01, the other half a hundred times weaker.
        assertEquals(-23.01 + 10 * log10((1 + 0.01) / 2), channel.average, 0.05)
        assertEquals(-23.01, fast.max, 0.05)
        assertEquals(-43.01, fast.min, 0.05)
        assertEquals(10.0, meter.reading.elapsed, 0.51)
        assertEquals(20, channel.history.size)
    }

    @Test fun firstHalfSecondIsDropped() {
        meter.hear(sine(1_000.0, 0.0, 0.2))
        assertNull(meter.reading[Weighting.A])
        meter.hear(silence(14_400) + sine(1_000.0, -40.0, 2.0))
        assertTrue(fast.max < -40)
    }

    @Test fun unfinishedHalfSecondStaysInTheAverage() {
        meter.hear(sine(1_000.0, -40.0, 5.5) + sine(1_000.0, -10.0, 0.2))
        meter.interrupt()
        meter.hear(sine(1_000.0, -40.0, 1.5))
        // The first half second of each part is dropped: 6 s at −43.01 and 0.2 s a thousand times stronger.
        assertEquals(-43.01 + 10 * log10((6 + 0.2 * 1_000) / 6.2), channel.average, 0.02)
        assertEquals(6.2, meter.reading.elapsed, 0.001)
        assertTrue(fast.max > -16)
        assertEquals("the loud end is not in the next half second", -43.01, channel.history.last()!!.span(TimeWeighting.FAST).high, 0.05)
    }

    @Test fun clippingIsReportedAndForgotten() {
        meter.hear(sine(1_000.0, -0.5, 1.0))
        assertTrue(meter.reading.isClipping)
        meter.hear(sine(1_000.0, -10.0, 3.0))
        assertFalse(meter.reading.isClipping)
    }

    @Test fun historyIsBoundedAndShowsInterruptions() {
        val meter = SoundLevelMeter(8_000.0)
        meter.hear(sine(500.0, -20.0, 10.0, 8_000.0))
        meter.interrupt()
        meter.interrupt()
        meter.hear(sine(500.0, -20.0, 10.0, 8_000.0))
        assertEquals(1, meter.reading[Weighting.A]!!.history.count { it == null })
        meter.hear(sine(500.0, -20.0, 200.0, 8_000.0))
        assertEquals(SoundLevelMeter.SLOT_COUNT, meter.reading[Weighting.A]!!.history.size)
    }
}
