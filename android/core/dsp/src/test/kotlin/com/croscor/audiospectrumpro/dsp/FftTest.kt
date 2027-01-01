package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FftTest {
    private fun noise(size: Int) = TestSound().let { sound -> FloatArray(size) { sound.white().toFloat() } }

    /** The sum of the textbook, slow and in Double. */
    private fun direct(samples: FloatArray, bin: Int): Pair<Double, Double> {
        var re = 0.0
        var im = 0.0
        for (n in samples.indices) {
            val angle = 2 * PI * ((bin.toLong() * n) % samples.size) / samples.size
            re += samples[n] * cos(angle)
            im -= samples[n] * sin(angle)
        }
        return re to im
    }

    @Test fun forwardIsTwiceTheDirectTransform() {
        for (size in listOf(4, 8, 16, 64, 1_024, 4_096)) {
            val samples = noise(size)
            val re = FloatArray(size / 2)
            val im = FloatArray(size / 2)
            RealFft(size).forward(samples, re, im)
            val tolerance = 1e-6 * size
            assertEquals("0 Hz of $size", 2 * direct(samples, 0).first, re[0].toDouble(), tolerance)
            assertEquals("the top of $size", 2 * direct(samples, size / 2).first, im[0].toDouble(), tolerance)
            for (k in 1 until size / 2) {
                val (wantedRe, wantedIm) = direct(samples, k)
                assertEquals("re $k of $size", 2 * wantedRe, re[k].toDouble(), tolerance)
                assertEquals("im $k of $size", 2 * wantedIm, im[k].toDouble(), tolerance)
            }
        }
    }

    @Test fun inverseUndoesForwardUpToTwiceTheSize() {
        for (size in listOf(4, 8, 1_024, 1 shl 18)) {
            val samples = noise(size)
            val re = FloatArray(size / 2)
            val im = FloatArray(size / 2)
            val back = FloatArray(size)
            val fft = RealFft(size)
            fft.forward(samples, re, im)
            fft.inverse(re, im, back)
            for (i in back.indices) back[i] /= 2f * size
            assertArrayEquals("$size", samples, back, 2e-6f)
        }
    }

    /** `-0.5 a` in the imaginary part of a bin is a sine of amplitude a: the wave tables of the generator are made this way. */
    @Test fun inverseAddsUpPartials() {
        val size = 256
        val re = FloatArray(size / 2)
        val im = FloatArray(size / 2)
        im[3] = -0.5f * 0.8f
        re[5] = 0.5f * 0.3f
        val wave = FloatArray(size)
        RealFft(size).inverse(re, im, wave)
        for (n in wave.indices) {
            val wanted = 0.8 * sin(2 * PI * 3 * n / size) + 0.3 * cos(2 * PI * 5 * n / size)
            assertEquals(wanted, wave[n].toDouble(), 1e-6)
        }
    }

    @Test fun aFullScaleSineReadsZeroDecibel() {
        for (size in listOf(4_096, 16_384)) {
            val spectrum = PowerSpectrum(size)
            val bin = size / 16
            val tone = FloatArray(size + 7) { sin(2 * PI * bin * it / size).toFloat() }
            spectrum.process(tone, from = 7)
            assertEquals(0f, Decibel.level(spectrum.power[bin]), 0.001f)
            assertEquals("the neighbour of a Hann window", -6.02f, Decibel.level(spectrum.power[bin + 1]), 0.01f)
            assertEquals("all bins together", 0.0, 10 * log10(spectrum.power.sum() / PowerSpectrum.NOISE_BANDWIDTH.toDouble()), 0.001)
        }
    }

    /** Rounding in Float must stay far below what a microphone can hear. */
    @Test fun theFloorBesideASineIsBelowMinus130() {
        val spectrum = PowerSpectrum(16_384)
        spectrum.process(FloatArray(16_384) { sin(2 * PI * 1_000 * it / 16_384).toFloat() })
        val loudest = spectrum.power.withIndex().filter { abs(it.index - 1_000) > 4 }.maxOf { it.value }
        assertTrue("${10 * log10(loudest)} dB", loudest < 1e-13f)
    }

    @Test fun zeroHertzAndSilence() {
        val spectrum = PowerSpectrum(1_024)
        spectrum.process(FloatArray(1_024) { 1f })
        assertEquals("a constant is no sound", 0f, spectrum.power[0], 0f)
        val levels = FloatArray(3)
        Decibel.convert(floatArrayOf(0f, 1f, 1e-20f), levels)
        assertArrayEquals(floatArrayOf(Decibel.SILENCE, 0f, Decibel.SILENCE), levels, 0.001f)
    }

    @Test fun windowIsPeriodic() {
        val window = Window.hann(8)
        assertEquals(0f, window[0], 0f)
        assertEquals(1f, window[4], 1e-7f)
        assertEquals(window[1], window[7], 1e-7f)
        assertEquals(4f, window.sum(), 1e-6f)
    }
}
