package com.croscor.audiospectrumpro.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf

/** Small physical answers. Silent while a measurement listens: the motor is loud enough to be recorded. */
class Haptics {
    /** Set by a measurement for its time. */
    var isMuted = false
    internal var view: View? = null

    /** The next step of a scale, another choice. */
    fun tick() = play(HapticFeedbackConstants.CLOCK_TICK)
    fun press() = play(HapticFeedbackConstants.CONTEXT_CLICK)
    fun success() = play(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
    fun failure() = play(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    private fun play(constant: Int) { if (!isMuted) view?.performHapticFeedback(constant) }
}

val LocalHaptics = staticCompositionLocalOf { Haptics() }
