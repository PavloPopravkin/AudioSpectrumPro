package com.croscor.audiospectrumpro.room

import kotlin.math.cbrt
import kotlin.math.log10

/** What a reverberation time is good for when nothing else is known about the room. */
internal enum class RoomCharacter {
    STUDIO, SPEECH, STAGE, MUSIC, CONCERT, BOOMY;

    companion object {
        fun of(seconds: Double) = when {
            seconds < 0.3 -> STUDIO
            seconds < 0.6 -> SPEECH
            seconds < 1.0 -> STAGE
            seconds < 1.6 -> MUSIC
            seconds < 2.5 -> CONCERT
            else -> BOOMY
        }
    }
}

/**
 * The time a room of a given size should have. DIN 18041:2016, groups A1 to A3; ITU-R BS.1116-3 for listening rooms.
 * [volumes] are the cubic metres for which the rule is made.
 */
internal enum class RoomUse(val volumes: ClosedFloatingPointRange<Double>) {
    SPEECH(50.0..5_000.0), LESSONS(30.0..5_000.0), MUSIC(30.0..1_000.0), LISTENING(30.0..300.0);

    fun seconds(volume: Double) = when (this) {
        SPEECH -> 0.37 * log10(volume) - 0.14
        LESSONS -> 0.32 * log10(volume) - 0.17
        MUSIC -> 0.45 * log10(volume) + 0.07
        LISTENING -> 0.25 * cbrt(volume / 100)
    }

    /** DIN allows 20 % in the middle bands, ITU-R 0.05 s. */
    fun range(volume: Double): ClosedFloatingPointRange<Double> {
        val seconds = seconds(volume)
        val margin = if (this == LISTENING) 0.05 else 0.2 * seconds
        return seconds - margin..seconds + margin
    }
}

internal object Sabine {
    /** Square metres of fully absorbing surface that bring a room from one time to another: A = 0.163·V/T. */
    fun absorption(volume: Double, from: Double, to: Double) = 0.163 * volume * (1 / to - 1 / from)
}
