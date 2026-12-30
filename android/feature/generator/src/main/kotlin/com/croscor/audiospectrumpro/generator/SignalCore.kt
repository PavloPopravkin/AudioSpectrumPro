package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.dsp.Fade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * What the generator can play. Every core gives the same power as a full-scale sine (RMS 1/√2), so that one level in dB
 * means the same for all of them. [fill] runs on the audio thread: no allocation, no waiting.
 */
internal interface SignalCore {
    /** [frequency] is where the tone should be by now. Returns false once there is nothing more to play. */
    fun fill(out: FloatArray, frames: Int, sampleRate: Double, frequency: Double): Boolean
}

/**
 * The highest frequency an output can play, a little under half of its rate. Anything above would come back as a lower,
 * wrong tone. It is above 20 kHz except on a slow output, for example a headset during a call.
 */
internal fun topOfBand(sampleRate: Double) = 0.46 * sampleRate

/** A periodic wave whose frequency glides. A tone above the band of the output is silent. */
internal class ToneCore(shape: WaveShape) : SignalCore {
    private val table = WaveTable.of(shape)
    private var phase = 0.0          // 0..<1
    private var logFrequency = Double.NaN
    private val fade = Fade()

    override fun fill(out: FloatArray, frames: Int, sampleRate: Double, frequency: Double): Boolean {
        val goal = ln(frequency)
        val glide = 1 - exp(-1 / (0.02 * sampleRate))
        val top = topOfBand(sampleRate)
        var current = if (logFrequency.isNaN()) goal else logFrequency
        for (i in 0 until frames) {
            current += glide * (goal - current)
            val wanted = exp(current)
            // A glide that leaves the band stays at its end while it fades.
            val hz = minOf(wanted, top)
            val gain = fade.next(wanted <= top, sampleRate)
            val wave = if (table != null) table.value(phase, hz, top) else sin(2 * PI * phase)
            out[i] = (gain * wave).toFloat()
            phase += hz / sampleRate
            if (phase >= 1) phase -= 1
        }
        // Land exactly on the goal, so that a steady tone has exactly the frequency on the screen.
        logFrequency = if (abs(goal - current) < 1e-9) goal else current
        return true
    }
}

/** Where a sweep is at this moment. The audio thread writes it, a drawing reads it. Not a `LiveBox`: that one would make an object for every number. */
internal class SweepPlace(hz: Double) {
    @Volatile var hz = hz
}

/**
 * A sine that rises through the octaves at a constant pace and ends early where the band of the output ends.
 * The frequency of this moment is written into [current].
 */
internal class SweepCore(
    private val low: Double, private val high: Double, private val duration: Double, private val repeats: Boolean,
    private val current: SweepPlace,
) : SignalCore {
    private var time = 0.0

    override fun fill(out: FloatArray, frames: Int, sampleRate: Double, frequency: Double): Boolean {
        val pace = ln(high / low) / duration
        val end = minOf(duration, maxOf(ln(topOfBand(sampleRate) / low) / pace, 0.0))
        // Nothing to repeat when the whole sweep lies above the band of the output.
        if (end <= 0 || (time >= end && !repeats)) return false
        for (i in 0 until frames) {
            if (time < end) {
                // Phase in closed form: no error adds up over a long sweep.
                val phase = low / pace * (exp(pace * time) - 1)
                val edge = minOf(1.0, minOf(time, end - time) / Fade.DURATION)
                out[i] = (sin(2 * PI * (phase % 1.0)) * (0.5 - 0.5 * cos(PI * edge))).toFloat()
            } else {
                out[i] = 0f
            }
            time += 1 / sampleRate
            if (repeats && time >= end + PAUSE) time -= end + PAUSE
        }
        current.hz = low * exp(pace * minOf(time, end))
        return true
    }

    private companion object {
        /** Silence between two passes, so that the ear hears where it starts again. */
        const val PAUSE = 0.3
    }
}

/** White or pink noise that never repeats. */
internal class NoiseCore(private val isPink: Boolean, seed: Long = Random.nextLong(1, Long.MAX_VALUE)) : SignalCore {
    private var state = seed
    private val filter = PinkFilter()
    // Uniform noise between -1 and 1 has the power 1/3.
    private val gain = sqrt(0.5) / (sqrt(1.0 / 3) * (if (isPink) PinkFilter.gain else 1.0))

    override fun fill(out: FloatArray, frames: Int, sampleRate: Double, frequency: Double): Boolean {
        for (i in 0 until frames) {
            state = state xor (state shl 13)
            state = state xor (state ushr 7)
            state = state xor (state shl 17)
            val white = state.toDouble() / Long.MAX_VALUE.toDouble()
            out[i] = (gain * (if (isPink) filter.next(white) else white)).toFloat()
        }
        return true
    }
}

/** Paul Kellett's filter: -3 dB per octave within 0.05 dB above 10 Hz at 44.1 kHz. */
internal class PinkFilter {
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var b3 = 0.0
    private var b4 = 0.0
    private var b5 = 0.0
    private var b6 = 0.0

    fun next(white: Double): Double {
        b0 = 0.99886 * b0 + white * 0.0555179
        b1 = 0.99332 * b1 + white * 0.0750759
        b2 = 0.96900 * b2 + white * 0.1538520
        b3 = 0.86650 * b3 + white * 0.3104856
        b4 = 0.55000 * b4 + white * 0.5329522
        b5 = -0.7616 * b5 - white * 0.0168980
        val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
        b6 = white * 0.115926
        return pink
    }

    companion object {
        /** How much louder (RMS) the noise leaves the filter: the energy of its impulse response. */
        val gain: Double = PinkFilter().let { filter ->
            var energy = 0.0
            for (i in 0 until 20_000) filter.next(if (i == 0) 1.0 else 0.0).let { energy += it * it }
            sqrt(energy)
        }
    }
}
