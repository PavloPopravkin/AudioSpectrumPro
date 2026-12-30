package com.croscor.audiospectrumpro.dsp

import kotlin.math.log10
import kotlin.math.max

object Decibel {
    /** What [level] gives for no sound at all. */
    const val SILENCE = -130f
    private const val FLOOR = 1e-13f

    /** Power to dB, never below [SILENCE]. */
    fun level(power: Float): Float = 10 * log10(max(power, FLOOR))

    fun convert(power: FloatArray, levels: FloatArray) {
        for (i in 0 until minOf(power.size, levels.size)) levels[i] = level(power[i])
    }
}
