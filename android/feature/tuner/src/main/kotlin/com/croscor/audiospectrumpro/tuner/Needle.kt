package com.croscor.audiospectrumpro.tuner

import kotlin.math.exp

/** A critically damped pointer: as quick as possible without swinging past the value, like that of a good meter. */
internal class Needle {
    var position = 0.0
        private set
    private var velocity = 0.0
    private var time = Double.NaN

    /** [now] in seconds. The exact solution of the motion, so the frame rate does not change it. */
    fun move(goal: Double, now: Double) {
        if (time.isNaN()) { time = now; position = goal; return }
        val step = (now - time).coerceIn(0.0, 0.25)
        time = now
        val distance = position - goal
        val push = velocity + STIFFNESS * distance
        val decay = exp(-STIFFNESS * step)
        position = goal + (distance + push * step) * decay
        velocity = (velocity - STIFFNESS * push * step) * decay
    }

    private companion object {
        /** 1/s. The needle covers 95 % of a step in 4.7 / stiffness = 0.3 s. */
        const val STIFFNESS = 15.0
    }
}
