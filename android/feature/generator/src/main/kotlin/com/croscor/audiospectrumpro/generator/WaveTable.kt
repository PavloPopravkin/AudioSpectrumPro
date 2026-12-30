package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.dsp.RealFft
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sqrt

/** [loudest] is the highest level in dB at which the peaks, with the ripple of a limited band, stay within full scale. */
internal enum class WaveShape(val loudest: Double) {
    SINE(0.0), SQUARE(0.0), TRIANGLE(-2.0), SAW(-4.0);

    /** Level of the [n]-th partial of a wave with the power of a full-scale sine. */
    fun partial(n: Int): Double {
        val isOdd = n % 2 == 1
        return when (this) {
            SINE -> if (n == 1) 1.0 else 0.0
            SQUARE -> if (isOdd) 4 / (PI * n) * sqrt(0.5) else 0.0
            TRIANGLE -> if (isOdd) (if (n % 4 == 1) 1 else -1) * 8 / (PI * n).pow(2) * sqrt(1.5) else 0.0
            SAW -> (if (isOdd) 1 else -1) * 2 / (PI * n) * sqrt(1.5)
        }
    }
}

/**
 * A wave made of its partials below 20 kHz, or below the band of a slower output, four tables per octave: no aliasing
 * at any frequency.
 */
internal class WaveTable private constructor(shape: WaveShape) {
    private val samples = FloatArray(TABLES * SIZE)

    init {
        val fft = RealFft(SIZE)
        val re = FloatArray(fft.bins)
        val im = FloatArray(fft.bins)
        val wave = FloatArray(SIZE)
        for (table in 0 until TABLES) {
            // A table is used up to this frequency.
            val count = maxOf(1, (BAND / (LOWEST * 2.0.pow(table / PER_OCTAVE))).toInt())
            val partials = DoubleArray(count) { shape.partial(it + 1) }
            // The partials above the band are missing; the rest makes up for their power.
            val gain = 1 / sqrt(partials.sumOf { it * it })
            re.fill(0f)
            im.fill(0f)
            for (i in partials.indices) im[i + 1] = (-0.5 * gain * partials[i]).toFloat()
            fft.inverse(re, im, wave)
            wave.copyInto(samples, table * SIZE)
        }
    }

    /** [phase] 0..<1, [top] is the end of the band of the output. */
    fun value(phase: Double, frequency: Double, top: Double): Double {
        // A lower band holds as few partials as a higher tone has below 20 kHz.
        val alike = frequency * maxOf(1.0, BAND / top)
        val place = (PER_OCTAVE * log2(alike / LOWEST)).coerceIn(0.0, TABLES - 2.0)
        // Both tables hold only partials that fit; the mix between them keeps a glide smooth.
        val table = ceil(place).toInt()
        val next = minOf(table + 1, TABLES - 1)
        val mix = place + 1 - table
        return (1 - mix) * read(table, phase) + mix * read(next, phase)
    }

    private fun read(table: Int, phase: Double): Double {
        val place = phase * SIZE
        val index = minOf(place.toInt(), SIZE - 1)
        val base = table * SIZE
        val a = samples[base + index].toDouble()
        val b = samples[base + ((index + 1) and (SIZE - 1))].toDouble()
        return a + (b - a) * (place - index)
    }

    companion object {
        private const val SIZE = 1 shl 13
        private const val PER_OCTAVE = 4.0
        /** Ten octaves and one table above the last of them. */
        private const val TABLES = 42
        private const val LOWEST = 20.0
        private const val BAND = 20_000.0

        private val square by lazy { WaveTable(WaveShape.SQUARE) }
        private val triangle by lazy { WaveTable(WaveShape.TRIANGLE) }
        private val saw by lazy { WaveTable(WaveShape.SAW) }

        /** Null for the sine, which needs none. The first call for a shape works for some milliseconds, see [prepare]. */
        fun of(shape: WaveShape): WaveTable? = when (shape) {
            WaveShape.SINE -> null
            WaveShape.SQUARE -> square
            WaveShape.TRIANGLE -> triangle
            WaveShape.SAW -> saw
        }

        /** Makes all of them on a thread of its own, so that the main thread finds them ready. */
        fun prepare() = Thread({ WaveShape.entries.forEach(::of) }, "wave tables").start()
    }
}
