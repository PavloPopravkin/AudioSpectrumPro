package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.cos

/** A raised-cosine fade of 25 ms: sound that starts or ends through it does not click. */
class Fade {
    private var place = 0.0

    val isClosed get() = place <= 0

    /** The gain for the next sample. */
    fun next(isOpen: Boolean, sampleRate: Double): Double {
        val step = 1 / (DURATION * sampleRate)
        place = if (isOpen) minOf(place + step, 1.0) else maxOf(place - step, 0.0)
        return if (place >= 1) 1.0 else 0.5 - 0.5 * cos(PI * place)
    }

    companion object {
        const val DURATION = 0.025
    }
}
