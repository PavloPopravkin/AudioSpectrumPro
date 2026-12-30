package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.Pitch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val random = Random(20_260)

/** A struck string: partials at n·f·√(1 + B·n²) over √(1 + B), so that [frequency] is the first of them. */
internal fun string(
    frequency: Double, partials: List<Double>, stiffness: Double = 0.0, noise: Double = 0.0, decay: Double = 0.0,
    rate: Double = 48_000.0, seconds: Double = 0.5,
): FloatArray {
    val hz = partials.indices.map { val n = it + 1.0; n * frequency * sqrt((1 + stiffness * n * n) / (1 + stiffness)) }
    val phases = partials.map { random.nextDouble(0.0, 6.0) }
    return FloatArray((rate * seconds).toInt()) { i ->
        val t = i / rate
        var sum = 0.0
        for (n in partials.indices) sum += partials[n] * sin(2 * PI * hz[n] * t + phases[n])
        (sum * exp(-decay * t) + noise * random.nextDouble(-1.732, 1.732)).toFloat()
    }
}

class PitchDetectorTest {
    private fun cents(found: Double, wanted: Double) = 1200 * log2(found / wanted)

    private val notes = listOf("B0" to 30.868, "E1" to 41.203, "A1" to 55.0, "E2" to 82.407, "G3" to 195.998, "E4" to 329.628, "A4" to 440.0, "E5" to 659.255)

    /**
     * A plucked string, one whose second partial is much stronger than the first, and one the phone hears almost without
     * the first partial.
     */
    private val timbres = listOf(listOf(0.10, 0.05, 0.04, 0.03, 0.02, 0.01), listOf(0.05, 0.09, 0.06, 0.03, 0.02), listOf(0.005, 0.06, 0.05, 0.05, 0.03, 0.02))

    private fun check(what: String, stiffness: Double, noise: Double, rate: Double = 48_000.0, lowest: Double = 27.0) {
        val detector = PitchDetector(rate, lowest)
        var worstLow = 0.0
        var worst = 0.0
        for ((name, frequency) in notes) for ((index, timbre) in timbres.withIndex()) {
            if (frequency <= lowest) continue
            val found = detector.detect(string(frequency, timbre, stiffness, noise, 1.0, rate)).frequency
            assertNotNull("$name timbre $index: nothing found", found)
            val error = cents(found!!, frequency)
            assertEquals("$name timbre $index", 0.0, error, if (frequency < 60) 3.0 else 1.0)
            if (frequency < 60) worstLow = maxOf(worstLow, abs(error)) else worst = maxOf(worst, abs(error))
        }
        println("$what: worst below 60 Hz %.3f of 3 cents, above %.3f of 1 cent".format(worstLow, worst))
    }

    @Test fun cleanStrings() = check("clean strings", stiffness = 0.0, noise = 0.0)
    @Test fun stiffStrings() = check("stiff strings", stiffness = 0.0001, noise = 0.0)
    @Test fun noisyStrings() = check("noisy strings", stiffness = 0.00005, noise = 0.001)
    @Test fun otherRate() = check("44.1 kHz", stiffness = 0.00005, noise = 0.001, rate = 44_100.0)
    @Test fun shortWindowOfAGuitar() = check("window of a guitar", stiffness = 0.00005, noise = 0.001, lowest = 61.0)

    @Test fun steadyTonesAreExactFromBassToPiccolo() {
        val detector = PitchDetector(48_000.0)
        val worst = (23..108).maxOf { midi ->
            val frequency = Pitch.frequency(midi) * 1.004
            val error = cents(detector.detect(string(frequency, listOf(0.2, 0.02))).frequency ?: 1.0, frequency)
            assertEquals("MIDI $midi", 0.0, error, 0.3)
            abs(error)
        }
        println("steady tones: worst %.4f of 0.3 cents".format(worst))
    }

    @Test fun demoGuitarIsSevenCentsFlatAndNotAnOctaveHigher() {
        val flat = 82.41 * 2.0.pow(-7.0 / 1200)
        val found = PitchDetector(48_000.0).detect(string(flat, listOf(0.05, 0.09, 0.06, 0.03))).frequency ?: 1.0
        println("demo guitar: %.4f, wanted -7 within 0.2".format(cents(found, 82.41)))
        assertEquals(-7.0, cents(found, 82.41), 0.2)
    }

    /** One window of the demo room is up to a cent off because of its hiss. That must be chance, not a lean to one side. */
    @Test fun theHissOfTheDemoRoomAveragesOut() {
        val sound = FloatArray(4 * 48_000).also { DemoSignal(DemoSignal.Sound.GUITAR).fill(it, sampleRate = 48_000.0) }
        val detector = PitchDetector(48_000.0)
        val errors = (detector.frameLength..sound.size step 1_200).map { end ->
            cents(detector.detect(sound.copyOfRange(end - detector.frameLength, end)).frequency ?: 1.0, 82.41) + 7
        }
        println("demo room: %.3f of 0.2 cents on average, worst window %.3f".format(errors.average(), errors.maxOf { abs(it) }))
        assertEquals(0.0, errors.average(), 0.2)
    }

    /**
     * In drop D and DADGAD the string below still rings when the next D is plucked. Odd partials that weak are not a
     * reason to read an octave lower.
     */
    @Test fun aStringOverItsQuietLowerOctaveKeepsItsNote() {
        val low = string(73.416, timbres[0].map { it * 0.05 })
        val high = string(146.832, timbres[0])
        val found = PitchDetector(48_000.0).detect(FloatArray(low.size) { low[it] + high[it] }).frequency ?: 1.0
        println("over the lower octave: %.3f of 2 cents".format(cents(found, 146.832)))
        assertEquals(0.0, cents(found, 146.832), 2.0)
    }

    @Test fun silenceAndNoiseHaveNoNote() {
        val detector = PitchDetector(48_000.0)
        assertNull(detector.detect(FloatArray(24_000)).frequency)
        assertNull(detector.detect(FloatArray(0)).frequency)
        repeat(20) { assertNull(detector.detect(string(100.0, emptyList(), noise = 0.1)).frequency) }
        // The rumble of a room: noise without its high half.
        repeat(20) {
            val rumble = string(100.0, emptyList(), noise = 0.1)
            var slow = 0f
            for (i in rumble.indices) { slow += 0.03f * (rumble[i] - slow); rumble[i] = slow }
            assertNull(detector.detect(rumble).frequency)
        }
    }

    @Test fun levelIsRMS() = assertEquals(-23.01, PitchDetector(48_000.0).detect(string(1_000.0, listOf(0.1))).level, 0.05)

    @Test fun oneWindowIsQuick() {
        for ((name, lowest) in listOf("chromatic, 27 Hz" to 27.0, "guitar, 61 Hz" to 61.7)) {
            val detector = PitchDetector(48_000.0, lowest)
            val sound = string(82.4, timbres[1])
            repeat(40) { detector.detect(sound) }
            val start = System.nanoTime()
            repeat(20) { detector.detect(sound) }
            val seconds = (System.nanoTime() - start) * 1e-9 / 20
            println("one window, $name: %.2f ms of 25".format(seconds * 1_000))
            assertTrue("$name: $seconds s", seconds < 0.025)
        }
    }
}
