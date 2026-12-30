package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.dsp.Fade
import com.croscor.audiospectrumpro.dsp.OutputSource
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The note of a string to compare with by ear: a soft plucked tone that dies away. */
internal class StringTone(private val frequency: Double) : OutputSource {
    // The phone speaker plays almost nothing below 200 Hz: a low string is heard through its overtones.
    private val levels = (if (frequency < 200) doubleArrayOf(0.7, 1.0, 0.8, 0.6, 0.42, 0.3, 0.2, 0.14) else doubleArrayOf(1.0, 0.42, 0.2, 0.1, 0.05))
        .let { levels -> val sum = levels.sum(); DoubleArray(levels.size) { PEAK * levels[it] / sum } }
    @Volatile private var isFinishing = false
    private var phase = 0.0
    private var time = 0.0
    private val fade = Fade()

    override fun finish() { isFinishing = true }

    override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean {
        val isEnding = isFinishing || time > DURATION
        if (isEnding && fade.isClosed) return false
        val count = minOf(levels.size, (0.46 * sampleRate / frequency).toInt())
        for (i in 0 until frames) {
            var sample = 0.0
            for (number in 0 until count) {
                sample += levels[number] * exp(-(0.9 + 0.5 * number) * time) * sin((number + 1) * phase)
            }
            sample *= fade.next(!isEnding, sampleRate)
            left[i] = sample.toFloat()
            right[i] = left[i]
            phase += 2 * PI * frequency / sampleRate
            if (phase > 2 * PI) phase -= 2 * PI
            time += 1 / sampleRate
        }
        return true
    }

    companion object {
        /** Seconds. */
        const val DURATION = 2.6
        private const val PEAK = 0.4
    }
}
