package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** A sine that glides to its frequency (time constant 20 ms) and starts and ends through a [Fade], as the generator does. */
class TestTone(@Volatile var frequency: Double = 440.0, private val amplitude: Double = 0.5) : OutputSource {
    @Volatile private var isFinishing = false
    private var logFrequency = Double.NaN
    private var phase = 0.0
    private val fade = Fade()

    override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean {
        val isOpen = !isFinishing
        if (!isOpen && fade.isClosed) return false
        val goal = ln(frequency)
        val glide = 1 - exp(-1 / (0.02 * sampleRate))
        if (logFrequency.isNaN()) logFrequency = goal
        for (i in 0 until frames) {
            logFrequency += glide * (goal - logFrequency)
            left[i] = (amplitude * fade.next(isOpen, sampleRate) * sin(2 * PI * phase)).toFloat()
            right[i] = left[i]
            phase = (phase + exp(logFrequency) / sampleRate) % 1.0
        }
        return true
    }

    override fun finish() { isFinishing = true }
}
