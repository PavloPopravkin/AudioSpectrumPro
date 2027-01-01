package com.croscor.audiospectrumpro.levels

import androidx.annotation.StringRes
import com.croscor.audiospectrumpro.ui.R
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** Integrated loudness that a place of publication asks for. */
internal enum class LoudnessTarget(val lufs: Int, @StringRes val title: Int) {
    STREAMING(-14, R.string.levels_target_streaming),
    PODCAST(-16, R.string.levels_target_podcast),
    EUROPE(-23, R.string.levels_target_europe),
    AMERICA(-24, R.string.levels_target_america);

    /** What playing at a target does to a finished file. */
    sealed interface Adjustment {
        data object None : Adjustment
        data class Down(val gain: Double) : Adjustment
        data class Up(val gain: Double) : Adjustment
        /** There is room for this much only: then the peaks are at the limit. */
        data class UpToPeak(val gain: Double) : Adjustment
        /** Too quiet, and the peaks are at the limit already. */
        data object NoRoom : Adjustment
    }

    /** Positive = louder than the target. Rounded to what is shown, so that words and numbers agree. */
    fun distance(loudness: Double): Double {
        val tenths = (loudness - lufs) * 10
        return sign(tenths) * floor(abs(tenths) + 0.5) / 10
    }

    fun adjustment(integrated: Double, truePeak: Double): Adjustment {
        val gain = -distance(integrated)
        if (gain == 0.0) return Adjustment.None
        if (gain < 0) return Adjustment.Down(-gain)
        val room = floor((PEAK_LIMIT - truePeak) * 10) / 10
        return if (room >= gain) Adjustment.Up(gain) else if (room > 0) Adjustment.UpToPeak(room) else Adjustment.NoRoom
    }

    companion object {
        /** Encoders overshoot, so every service asks to stay under this, dBTP. */
        const val PEAK_LIMIT = -1.0

        fun of(lufs: Int) = entries.firstOrNull { it.lufs == lufs } ?: STREAMING
    }
}
