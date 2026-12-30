package com.croscor.audiospectrumpro.room

import com.croscor.audiospectrumpro.dsp.OutputSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * A sine that rises by the same number of octaves every second (Farina, AES 122). [duration] is in seconds; the peak
 * [amplitude] of -6 dBFS leaves the speaker amplifier some room.
 *
 * It is a function of time and not a table, so the speaker and the analysis can each sample it at their own rate.
 */
internal data class ExponentialSweep(val low: Double = 100.0, val high: Double = 16_000.0, val duration: Double = 7.0, val amplitude: Double = 0.501) {
    /** Time in which the frequency grows by the factor e. */
    private val growth = duration / ln(high / low)

    fun frequencyAt(time: Double) = low * exp(time.coerceIn(0.0, duration) / growth)

    fun timeOf(hz: Double) = (growth * ln(hz / low)).coerceIn(0.0, duration)

    fun valueAt(time: Double): Double {
        if (time < 0 || time >= duration) return 0.0
        val phase = 2 * PI * low * growth * (exp(time / growth) - 1)
        return amplitude * envelopeAt(time) * sin(phase)
    }

    fun samples(rate: Double) = FloatArray((duration * rate).toInt()) { valueAt(it / rate).toFloat() }

    private fun envelopeAt(time: Double): Double {
        if (time < FADE_IN) return 0.5 - 0.5 * cos(PI * time / FADE_IN)
        val rest = duration - time
        return if (rest < FADE_OUT) 0.5 - 0.5 * cos(PI * rest / FADE_OUT) else 1.0
    }

    private companion object {
        const val FADE_IN = 0.1
        const val FADE_OUT = 0.01
    }
}

/** Plays one sweep. */
internal class SweepSource(private val sweep: ExponentialSweep) : OutputSource {
    @Volatile private var isFinishing = false
    // Audio thread only.
    private var frame = 0
    private var gain = 1.0

    override fun finish() { isFinishing = true }

    override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean {
        if (frame / sampleRate >= sweep.duration || gain <= 0) return false
        val fall = if (isFinishing) 1 / (STOP_FADE * sampleRate) else 0.0
        for (i in 0 until frames) {
            gain = max(0.0, gain - fall)
            val sample = (gain * sweep.valueAt((frame + i) / sampleRate)).toFloat()
            left[i] = sample
            right[i] = sample
        }
        frame += frames
        return true
    }

    private companion object { const val STOP_FADE = 0.02 }
}
