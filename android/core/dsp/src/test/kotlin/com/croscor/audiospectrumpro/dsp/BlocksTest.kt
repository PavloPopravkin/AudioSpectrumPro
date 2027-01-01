package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchTest {
    @Test fun namesAndOctaves() {
        val lowE = Pitch.of(82.41)!!
        assertEquals("E2", lowE.label)
        assertEquals(0.0, lowE.cents, 0.2)
        assertEquals("A4", Pitch.of(440.0)?.label)
        assertEquals("B0", Pitch.of(30.87)?.label)
        assertEquals(19.56, Pitch.of(445.0)!!.cents, 0.05)
        assertEquals("A4", Pitch.of(432.0, a4 = 432.0)?.label)
        assertEquals("C-2", Pitch.of(Pitch.frequency(-12))?.label)
        assertNull(Pitch.of(0.0))
        assertNull(Pitch.of(Double.NaN))
    }

    @Test fun frequencyAxis() {
        assertEquals(0.0, FrequencyScale.position(20.0), 1e-9)
        assertEquals(1.0, FrequencyScale.position(20_000.0), 1e-9)
        assertEquals(632.0, FrequencyScale.hz(FrequencyScale.position(632.0)), 1e-6)
        assertEquals(28, FrequencyScale.lines.size)
        assertEquals(20.0, FrequencyScale.lines.first(), 0.0)
        assertEquals(20_000.0, FrequencyScale.lines.last(), 0.0)
    }
}

class OutputSlotTest {
    /** Two seconds of a tone must not contain a step larger than the tone itself makes. */
    @Test fun aToneStartsPlaysAndEndsWithoutClicks() {
        val tone = TestTone(440.0)
        val slot = OutputSlot()
        slot.put(tone)
        val left = FloatArray(480)
        val right = FloatArray(480)
        val output = ArrayList<Float>()
        for (block in 0 until 200) {
            if (block == 100) tone.frequency = 880.0
            if (block == 180) slot.put(null)
            slot.render(left, right, 480, 48_000.0)
            output += left.asList()
        }
        val step = output.zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue("$step", step < 0.5 * 2 * PI * 880 / 48_000 * 1.1)
        assertEquals(0.5f, output.maxOf { abs(it) }, 0.01f)
        assertFalse(slot.isActive)
        assertEquals(0f, output.last(), 0f)
    }

    @Test fun theOldSoundFadesUnderTheNewOne() {
        val slot = OutputSlot()
        val left = FloatArray(480)
        val right = FloatArray(480)
        slot.put(TestTone(440.0))
        repeat(20) { slot.render(left, right, 480, 48_000.0) }
        slot.put(TestTone(880.0))
        repeat(20) { assertTrue(slot.render(left, right, 480, 48_000.0)) }
        assertEquals("only the new one is left", 0.5f / sqrt(2f), sqrt(left.meanSquare()).toFloat(), 0.02f)
        assertTrue(slot.isActive)
    }

    /** A call stops the output: the sound must not count as playing for ever because nobody renders its end. */
    @Test fun aStoppedOutputLeavesNothingPlaying() {
        val slot = OutputSlot()
        slot.put(TestTone(440.0))
        slot.put(TestTone(550.0))
        assertTrue(slot.isActive)
        slot.clear()
        assertFalse(slot.isActive)
    }
}

class FilterTest {
    private fun level(samples: DoubleArray, from: Int) = 10 * log10(2 * samples.drop(from).sumOf { it * it } / (samples.size - from))

    /** The peaking filter of the test signals: known gain at its centre, none far away. What sounds is what `gain` says. */
    @Test fun aCascadeSoundsAsItsCurveSays() {
        val section = BiquadCascade.Section(0.2, 0.1, 0.05, -0.9, 0.3)
        for (hz in listOf(50.0, 1_000.0, 9_000.0)) {
            val filter = BiquadCascade(section, section.scaled(2.0))
            val sound = DoubleArray(48_000) { sin(2 * PI * hz * it / 48_000) }
            for (start in sound.indices step 1_000) {      // in blocks, as live sound comes
                val block = sound.copyOfRange(start, start + 1_000)
                filter.process(block)
                block.copyInto(sound, start)
            }
            assertEquals("$hz Hz", 20 * log10(filter.gain(hz, 48_000.0)), level(sound, 4_800), 0.01)
        }
    }

    @Test fun resonanceLiftsItsCentreOnly() {
        for ((hz, gain) in listOf(160.0 to 10.0, 5_000.0 to 0.0)) {
            val input = TestSound.make(1.0) { 0.1 * TestSound.sine(hz, it) }
            val output = TestSound.resonance(160.0, gain = 10.0, q = 4.0, input)
            val change = 10 * log10(output.meanSquare(24_000) / input.meanSquare(24_000))
            assertEquals("$hz Hz", gain, change, 0.05)
        }
    }

    @Test fun clearForgetsTheSound() {
        val filter = BiquadCascade(BiquadCascade.Section(1.0, 0.0, 0.0, -0.99, 0.0))
        filter.process(doubleArrayOf(1.0, 0.0))
        filter.clear()
        val silence = DoubleArray(4)
        filter.process(silence)
        assertEquals(0.0, silence.sum(), 0.0)
    }

    @Test fun correlationFindsAShift() {
        val sound = TestSound()
        val signal = FloatArray(300) { sound.white().toFloat() }
        val pattern = signal.copyOfRange(40, 143)
        val out = FloatArray(100)
        correlate(signal, pattern, 103, out, from = 5)
        assertEquals(35, out.indices.maxBy { out[it] })
        assertEquals(103 * pattern.meanSquare(), out[35].toDouble(), 1e-4)
    }

    @Test fun meansAndPeak() {
        val values = floatArrayOf(9f, 1f, -3f, 2f, 9f)
        assertEquals(0.0, values.mean(1, 4), 1e-9)
        assertEquals(14.0 / 3, values.meanSquare(1, 4), 1e-9)
        assertEquals(3f, values.peak(1, 4), 0f)
        values.moveTowards(FloatArray(5), 0.5f)
        assertEquals(4.5f, values[0], 0f)
    }
}

class SignalTest {
    private fun spectrum(sound: DemoSignal.Sound): FloatArray {
        val samples = FloatArray(48_000)
        DemoSignal(sound).fill(samples, sampleRate = 48_000.0)
        return PowerSpectrum(16_384).apply { process(samples, from = 20_000) }.power
    }

    private fun bin(hz: Double) = (hz * 16_384 / 48_000).let { Math.round(it).toInt() }

    @Test fun demoToneIsATone() {
        val power = spectrum(DemoSignal.Sound.TONE)
        assertEquals(bin(1_000.0), power.indices.maxBy { power[it] })
        val around = (bin(1_000.0) - 4..bin(1_000.0) + 4).sumOf { power[it].toDouble() } / 1.5
        assertEquals("amplitude 0.25", -12.04, 10 * log10(around), 0.05)
    }

    @Test fun demoHowlStandsStillAndQuietIsQuiet() {
        val howl = spectrum(DemoSignal.Sound.HOWL)
        assertTrue(howl[bin(2_510.0)] > 20 * howl[bin(2_400.0)])
        assertTrue(spectrum(DemoSignal.Sound.QUIET).max() < 1e-6f)
        val guitar = spectrum(DemoSignal.Sound.GUITAR)
        assertEquals("the second partial is the strongest", 164.2, guitar.indices.maxBy { guitar[it] } * 48_000.0 / 16_384, 3.0)
    }

    @Test fun demoSoundGoesOnWhereItStopped() {
        val whole = FloatArray(1_000)
        DemoSignal(DemoSignal.Sound.MUSIC).fill(whole, sampleRate = 48_000.0)
        val parts = DemoSignal(DemoSignal.Sound.MUSIC)
        val a = FloatArray(300)
        val b = FloatArray(700)
        parts.fill(a, sampleRate = 48_000.0)
        parts.fill(b, sampleRate = 48_000.0)
        assertTrue(whole.contentEquals(a + b))
    }

    /** -3 dB per octave: every octave band of pink noise is equally loud. */
    @Test fun pinkNoiseFallsThreeDecibelPerOctave() {
        val sound = TestSound.pinkNoise(20.0)
        val spectrum = PowerSpectrum(4_096)
        val sum = DoubleArray(2_048)
        for (from in 0..sound.size - 4_096 step 2_048) {
            spectrum.process(sound, from)
            for (k in sum.indices) sum[k] += spectrum.power[k].toDouble()
        }
        val octaves = listOf(16, 32, 64, 128, 256, 512).map { low -> 10 * log10((low until 2 * low).sumOf { sum[it] }) }
        for (octave in octaves) assertEquals(octaves.average(), octave, 0.4)
    }

    @Test fun whiteNoiseIsTheSequenceOfTheIPhoneTests() {
        // xorshift64 13, 7, 17 from the seed 0x2545F4914F6CDD1D, worked out with whole numbers outside of Kotlin.
        val sound = TestSound()
        for (wanted in WHITE) assertEquals(wanted, sound.white(), 1e-15)
    }

    private companion object {
        val WHITE = doubleArrayOf(0.9954881723581998, -0.21529847052265672, 0.41477325621366834, 0.771915433390597)
    }
}
