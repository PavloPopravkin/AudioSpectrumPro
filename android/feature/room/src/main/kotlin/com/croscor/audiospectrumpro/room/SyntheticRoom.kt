package com.croscor.audiospectrumpro.room

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A room made of decaying noise, for emulators and the tests: its reverberation times, one for every octave band, are
 * known exactly. [direct] is the level of the direct sound against the whole room in dB: the speaker sits beside the
 * microphone.
 */
internal class SyntheticRoom(
    private val times: List<Pair<Double, Double>>, val rate: Double = 48_000.0,
    private val direct: Double = 16.0, private val seed: Long = 1,
) {
    constructor(seconds: Double, rate: Double = 48_000.0, direct: Double = 16.0, seed: Long = 1) :
        this(listOf(125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0).map { it to seconds }, rate, direct, seed)

    /** What the microphone hears of a sweep. [noise] is its RMS level in dBFS. */
    fun recording(sweep: ExponentialSweep, silence: Double = 0.7, delay: Double = 0.05, noise: Double): FloatArray {
        val random = Noise(seed)
        val count = ((silence + delay + sweep.duration + SweepTake.TAIL + 0.5) * rate).toInt()
        val room = response(random)
        for (i in room.indices) room[i] *= 0.03f
        room[0] = 0.03f * 10.0.pow(direct / 20).toFloat()
        val heard = convolve(sweep.samples(rate), room)
        return random.samples(count, noise).also { mix(it, heard, ((silence + delay) * rate).toInt(), 1f) }
    }

    /** Quiet, then a clap, or a noise of [noiseLength] seconds that is switched off. */
    fun clap(after: Double = 2.0, noiseLength: Double = 0.0, noise: Double): FloatArray {
        val random = Noise(seed)
        val room = response(random)
        val source = if (noiseLength > 0) random.samples((noiseLength * rate).toInt(), -35.0) else floatArrayOf(1f)
        val heard = convolve(source, room)
        return random.samples(((after + noiseLength + ClapTake.TAIL + 1) * rate).toInt(), noise).also { mix(it, heard, (after * rate).toInt(), 0.5f) }
    }

    private fun mix(recording: FloatArray, heard: FloatArray, start: Int, gain: Float) {
        for (i in 0 until minOf(heard.size, recording.size - start)) recording[start + i] += gain * heard[i]
    }

    /** Unit energy. */
    private fun response(random: Noise): FloatArray {
        val length = (1.5 * times.maxOf { it.second } * rate).toInt()
        val sum = DoubleArray(length)
        for ((hz, seconds) in times) {
            val band = OctaveBand(hz).filterReversed(random.samples(length, 0.0), 0, length, rate)
            val fall = ln(1_000.0) / (seconds * rate)
            for (i in 0 until length) sum[i] += band[i] * exp(-fall * i)
        }
        val scale = 1 / sqrt(sum.sumOf { it * it })
        return FloatArray(length) { (sum[it] * scale).toFloat() }
    }

    private fun convolve(a: FloatArray, b: FloatArray): FloatArray {
        val fft = LargeFft(a.size + b.size)
        val x = fft.forward(a)
        val y = fft.forward(b)
        val product = LargeFft.Spectrum(FloatArray(fft.bins), FloatArray(fft.bins))
        for (k in 1 until fft.bins) {
            product.re[k] = x.re[k] * y.re[k] - x.im[k] * y.im[k]
            product.im[k] = x.re[k] * y.im[k] + x.im[k] * y.re[k]
        }
        product.re[0] = x.re[0] * y.re[0]
        product.im[0] = x.im[0] * y.im[0]
        return fft.inverse(product, a.size + b.size)
    }

    /** White noise that is the same on every run. */
    private class Noise(seed: Long) {
        private var state = (seed * -0x61c8864680b583ebL) or 1      // 0x9E3779B97F4A7C15

        fun samples(count: Int, level: Double): FloatArray {
            // Even distribution between -1 and 1 has an RMS of 1/√3.
            val scale = (10.0.pow(level / 20) * sqrt(3.0)).toFloat()
            return FloatArray(count) {
                state = state xor (state shl 13)
                state = state xor (state ushr 7)
                state = state xor (state shl 17)
                scale * state.toFloat() / Long.MAX_VALUE.toFloat()
            }
        }
    }
}
