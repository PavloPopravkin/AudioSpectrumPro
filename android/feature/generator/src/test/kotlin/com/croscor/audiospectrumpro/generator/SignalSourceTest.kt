package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.dsp.Fade
import com.croscor.audiospectrumpro.dsp.OutputSlot
import com.croscor.audiospectrumpro.dsp.RealFft
import com.croscor.audiospectrumpro.dsp.peak
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `GeneratorSourceTests` of the iPhone app: the same signals, seeds and tolerances. */
class SignalSourceTest {
    private class Stereo(val left: FloatArray, val right: FloatArray)

    private fun source(core: SignalCore, frequency: Double = 1_000.0, level: Double = -20.0, output: SignalOutput = SignalOutput.BOTH) =
        SignalSource(core, SignalSource.Settings(frequency, level, output))

    private fun play(source: SignalSource, seconds: Double, rate: Double = RATE, onBlock: (Int) -> Unit = {}): Stereo {
        val left = FloatArray(BLOCK)
        val right = FloatArray(BLOCK)
        val blocks = (seconds * rate / BLOCK).toInt()
        val allLeft = FloatArray(blocks * BLOCK)
        val allRight = FloatArray(blocks * BLOCK)
        var count = 0
        for (block in 0 until blocks) {
            onBlock(block)
            if (!source.render(left, right, BLOCK, rate)) break
            left.copyInto(allLeft, count)
            right.copyInto(allRight, count)
            count += BLOCK
        }
        return Stereo(allLeft.copyOf(count), allRight.copyOf(count))
    }

    private fun FloatArray.after(count: Int) = copyOfRange(count, size)
    private fun FloatArray.last(count: Int) = copyOfRange(size - count, size)
    private fun level(samples: FloatArray) = 10 * log10(2 * samples.sumOf { it.toDouble() * it } / samples.size)
    private fun steepest(samples: FloatArray) = (1 until samples.size).maxOf { abs(samples[it] - samples[it - 1]) }.toDouble()
    private fun rising(samples: FloatArray) = (0 until samples.size - 1).filter { samples[it] < 0 && samples[it + 1] >= 0 }

    /** The power around one frequency, in dB of a full-scale sine. */
    private fun levelAt(hz: Double, part: FloatArray, rate: Double): Double {
        var re = 0.0
        var im = 0.0
        for (i in part.indices) {
            val sample = part[i] * (0.5 - 0.5 * cos(2 * PI * i / part.size))
            re += sample * cos(2 * PI * hz * i / rate)
            im += sample * sin(2 * PI * hz * i / rate)
        }
        return 20 * log10(maxOf(hypot(re, im) / part.size * 4, 1e-9))
    }

    @Test fun everySignalHasTheLevelOnTheScreen() {
        val cores = WaveShape.entries.map { Triple("$it", { ToneCore(it) }, 0.1) } + listOf<Triple<String, () -> SignalCore, Double>>(
            Triple("sweep", { SweepCore(50.0, 5_000.0, 5.0, false, SweepPlace(0.0)) }, 0.1),
            Triple("white", { NoiseCore(isPink = false, seed = 7) }, 0.1), Triple("pink", { NoiseCore(isPink = true, seed = 7) }, 0.6))
        for ((name, make, tolerance) in cores) {
            val core = make()
            for (wanted in listOf(-40.0, -20.0)) {
                val sound = play(source(core, 440.0, wanted), if (name == "sweep") 2.0 else 10.0).left
                val measured = level(sound.after(4_800))
                println("level of $name: $measured, wanted $wanted")
                assertEquals(name, wanted, measured, tolerance)
            }
        }
    }

    @Test fun nothingIsCutOffAtTheLoudestLevel() {
        for (shape in WaveShape.entries) {
            val sound = play(source(ToneCore(shape), 97.0, shape.loudest), 1.0).left
            assertEquals("$shape", shape.loudest, level(sound.after(4_800)), 0.05)
        }
        val pink = play(source(NoiseCore(isPink = true, seed = 3), level = -12.0), 20.0).left
        assertTrue(pink.count { abs(it) >= 1 } < 5)
    }

    @Test fun frequencyIsExact() {
        var worst = 0.0
        for (frequency in listOf(20.0, 82.4, 440.0, 1_000.0, 9_999.0, 20_000.0)) for (shape in listOf(WaveShape.SINE, WaveShape.SQUARE)) {
            val sound = play(source(ToneCore(shape), frequency), 20.0).left
            val rising = rising(sound).map { it + (-sound[it] / (sound[it + 1] - sound[it])).toDouble() }
            val measured = (rising.size - 1) * RATE / (rising.last() - rising.first())
            assertEquals("$shape $frequency", 1.0, measured / frequency, 1e-5)
            worst = maxOf(worst, abs(measured / frequency - 1))
        }
        println("frequency: worst error $worst")
    }

    @Test fun tonesStartGlideAndStopWithoutClicks() {
        val source = source(ToneCore(WaveShape.SINE), 300.0, -6.0)
        val sound = play(source, 3.0) { block ->
            if (block == 100) source.settings = SignalSource.Settings(600.0, -6.0)
            if (block == 150) source.settings = SignalSource.Settings(600.0, -12.0, SignalOutput.RIGHT)
            if (block == 200) source.settings = SignalSource.Settings(600.0, -6.0, SignalOutput.BOTH)
            if (block == 250) source.finish()
        }
        val slope = 10.0.pow(-6.0 / 20) * 2 * PI * 600 / RATE
        assertTrue(steepest(sound.left) < slope * 1.02)
        assertTrue(steepest(sound.right) < slope * 1.02)
        assertEquals(2.5 * RATE + Fade.DURATION * RATE, sound.left.size.toDouble(), 960.0)
        assertEquals(0f, sound.left.first(), 1e-4f)
        assertEquals(0f, sound.left.last(), 0f)
        assertEquals("left is silent", -200.0, level(sound.left.copyOfRange(96_000 - 9_600, 96_000)), 100.0)
    }

    @Test fun changeOfTypeFadesOneIntoTheOther() {
        val slot = OutputSlot()
        slot.put(source(ToneCore(WaveShape.SINE), 200.0))
        val left = FloatArray(BLOCK)
        val right = FloatArray(BLOCK)
        var all = FloatArray(0)
        for (block in 0 until 100) {
            if (block == 50) slot.put(source(ToneCore(WaveShape.SINE), 300.0))
            slot.render(left, right, BLOCK, RATE)
            all += left
        }
        assertTrue(steepest(all) < 0.1 * 2 * PI * 500 / RATE * 1.05)
    }

    @Test fun noiseStartsAndStopsSoftly() {
        val source = source(NoiseCore(isPink = false, seed = 11))
        val sound = play(source, 1.0) { if (it == 50) source.finish() }.left
        assertTrue(sound.peak(0, 48) < 0.002)
        assertEquals(0f, sound.last(), 0f)
        assertTrue(sound.last(240).peak() < 0.002)
    }

    @Test fun sidesAndPolarity() {
        for (output in SignalOutput.entries) {
            val (l, r) = when (output) {
                SignalOutput.BOTH -> 1.0 to 1.0
                SignalOutput.LEFT -> 1.0 to 0.0
                SignalOutput.RIGHT -> 0.0 to 1.0
                SignalOutput.OPPOSITE -> 1.0 to -1.0
            }
            val sound = play(source(ToneCore(WaveShape.SINE), output = output), 0.2)
            val peak = sound.left.indices.maxBy { maxOf(abs(sound.left[it]), abs(sound.right[it])) }
            val sign = if (l * sound.left[peak] + r * sound.right[peak] >= 0) 1 else -1
            assertEquals("$output", 0.1 * l, (sign * sound.left[peak]).toDouble(), 0.001)
            assertEquals("$output", 0.1 * r, (sign * sound.right[peak]).toDouble(), 0.001)
        }
    }

    @Test fun pinkNoiseFallsThreeDecibelsPerOctaveAndWhiteDoesNot() {
        for ((isPink, slope) in listOf(true to 0.0, false to 3.01)) {     // of the level per octave band
            val bands = octaveLevels(play(source(NoiseCore(isPink, seed = 5)), 60.0).left)
            val mean = bands.average()
            val middle = (bands.size - 1) / 2.0
            val measured = bands.indices.sumOf { (it - middle) * (bands[it] - mean) } / bands.indices.sumOf { (it - middle).pow(2) }
            println("noise, pink $isPink: slope $measured dB per octave, worst band ${bands.indices.maxOf { abs(bands[it] - mean - slope * (it - middle)) }} dB")
            assertEquals(slope, measured, 0.1)
            for (i in bands.indices) assertEquals("octave $i", slope * (i - middle), bands[i] - mean, 0.5)
        }
    }

    /** Levels of the octaves from 47 Hz to 12 kHz. */
    private fun octaveLevels(sound: FloatArray): List<Double> {
        val size = 1 shl 13
        val fft = RealFft(size)
        val re = FloatArray(fft.bins)
        val im = FloatArray(fft.bins)
        val power = DoubleArray(fft.bins)
        for (start in 0 until sound.size - size step size) {
            fft.forward(FloatArray(size) { (sound[start + it] * (0.5 - 0.5 * cos(2 * PI * it / size))).toFloat() }, re, im)
            for (bin in 1 until fft.bins) power[bin] += (re[bin] * re[bin] + im[bin] * im[bin]).toDouble()
        }
        return (0 until 8).map { octave -> 10 * log10((8 shl octave until (16 shl octave)).sumOf { power[it] }) }
    }

    @Test fun aliasesStayBelowTheFloorOfThePhone() {
        // 7 partials of 2.5 kHz fit below 20 kHz; anything between them would be a mirror image.
        val part = play(source(ToneCore(WaveShape.SAW), 2_500.0), 1.2).left.last(48_000)
        // The first partial of a saw with the power of a sine is 2.2 dB below that sine.
        assertEquals(-22.0, levelAt(2_500.0, part, RATE), 0.4)
        println("aliases at 48 kHz: ${loudestAlias(part, RATE, 20_000)} dB")
        assertTrue(loudestAlias(part, RATE, 20_000) < -90)
    }

    private fun loudestAlias(part: FloatArray, rate: Double, end: Int) =
        (500 until end step 500).filter { it % 2_500 != 0 }.maxOf { levelAt(it.toDouble(), part, rate) }

    /** At 32 kHz nothing above 14 720 Hz may be played: 20 kHz would sound as 12 kHz. */
    @Test fun aSlowOutputPlaysNoWrongTones() {
        for (shape in WaveShape.entries) {
            assertEquals("$shape", 0f, play(source(ToneCore(shape), 20_000.0), 0.5, 32_000.0).left.peak(), 0f)
        }
        val saw = play(source(ToneCore(WaveShape.SAW), 2_500.0), 1.5, 32_000.0).left.last(32_000)
        assertEquals(-22.0, levelAt(2_500.0, saw, 32_000.0), 0.5)
        println("aliases at 32 kHz: ${loudestAlias(saw, 32_000.0, 16_000)} dB")
        assertTrue(loudestAlias(saw, 32_000.0, 16_000) < -90)
        // 20 kHz still plays where it fits.
        for (rate in listOf(44_100.0, 48_000.0)) {
            val sound = play(source(ToneCore(WaveShape.SINE), 20_000.0), 0.5, rate).left
            assertEquals(-20.0, level(sound.last(9_600)), 0.05)
        }
    }

    @Test fun aGlideOutOfTheBandFadesAndComesBack() {
        val source = source(ToneCore(WaveShape.SINE))
        val sound = play(source, 3.0, 32_000.0) { block ->
            if (block == 66) source.settings = SignalSource.Settings(20_000.0)
            if (block == 133) source.settings = SignalSource.Settings(1_000.0)
        }.left
        assertEquals(0f, sound.peak(60_000, 63_000), 0f)
        assertEquals(-20.0, level(sound.last(9_600)), 0.05)
        // A click is a jump between two samples that no tone below the top of the band makes.
        val bend = (0 until sound.size - 2).maxOf { abs(sound[it] - 2 * sound[it + 1] + sound[it + 2]) }
        assertTrue(bend < 0.1 * 4 * sin(PI * 0.46).pow(2) * 1.05)
    }

    @Test fun aSweepEndsWhereASlowOutputEnds() {
        val place = SweepPlace(0.0)
        val sound = play(source(SweepCore(20.0, 20_000.0, 4.0, false, place)), 10.0, 32_000.0).left
        assertEquals(14_720.0, place.hz, 0.1)
        assertEquals(4 * ln(736.0) / ln(1_000.0), sound.size / 32_000.0, 0.03)
        assertEquals(0f, sound.last(), 1e-3f)
    }

    @Test fun aSweepAboveASlowOutputDoesNotRunInSilence() {
        val sweep = SweepCore(15_000.0, 20_000.0, 4.0, true, SweepPlace(0.0))
        assertFalse(sweep.fill(FloatArray(512), 512, 32_000.0, 0.0))
    }

    @Test fun sweepRunsFromTheFirstToTheLastFrequencyAndEnds() {
        val place = SweepPlace(0.0)
        val places = ArrayList<Double>()
        val sound = play(source(SweepCore(100.0, 1_600.0, 4.0, false, place)), 10.0) { places += place.hz }.left
        assertEquals(4.0, sound.size / RATE, 0.02)
        assertEquals(1_600.0, place.hz, 0.01)
        assertEquals(400.0, places[200], 1.0)
        // Zero crossings around the ends, after the fade.
        fun frequency(from: Double, to: Double): Double {
            val rising = rising(sound.copyOfRange((from * RATE).toInt(), (to * RATE).toInt()))
            return (rising.size - 1) * RATE / (rising.last() - rising.first())
        }
        assertEquals(100 * 16.0.pow(0.06 / 4), frequency(0.02, 0.1), 2.0)
        assertEquals(1_600 * 16.0.pow(-0.06 / 4), frequency(3.9, 3.98), 10.0)
        assertTrue(steepest(sound) < 0.1 * 2 * PI * 1_600 / RATE * 1.02)
    }

    @Test fun repeatedSweepGoesOn() {
        val sound = play(source(SweepCore(100.0, 1_600.0, 1.0, true, SweepPlace(0.0))), 5.0).left
        assertEquals(5.0, sound.size / RATE, 0.02)
        assertTrue(steepest(sound) < 0.1 * 2 * PI * 1_600 / RATE * 1.02)
        assertTrue(level(sound.last(9_600)) > -25)
    }

    /** Not in the iPhone app: a block of 10 ms has to be ready long before it is heard, also on a phone ten times slower. */
    @Test fun aBlockIsMadeInAFractionOfItsTime() {
        val cores = WaveShape.entries.map { "$it" to ToneCore(it) } +
            listOf("sweep" to SweepCore(20.0, 20_000.0, 10.0, true, SweepPlace(0.0)), "pink" to NoiseCore(true), "white" to NoiseCore(false))
        val left = FloatArray(BLOCK)
        val right = FloatArray(BLOCK)
        for ((name, core) in cores) {
            val source = source(core, 440.0)
            repeat(300) { source.render(left, right, BLOCK, RATE) }
            val began = System.nanoTime()
            repeat(300) { source.render(left, right, BLOCK, RATE) }
            val each = (System.nanoTime() - began) / 300 * 1e-6
            println("one block of 10 ms, $name: $each ms")
            assertTrue("$name: $each ms", each < 1)
        }
    }

    private companion object {
        const val RATE = 48_000.0
        const val BLOCK = 480
    }
}
