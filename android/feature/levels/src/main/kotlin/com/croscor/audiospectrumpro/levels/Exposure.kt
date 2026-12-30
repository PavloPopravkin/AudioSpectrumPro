package com.croscor.audiospectrumpro.levels

import androidx.annotation.StringRes
import com.croscor.audiospectrumpro.ui.R
import kotlin.math.floor
import kotlin.math.pow

/** How long a day a level is safe by the NIOSH recommendation: 85 dBA for 8 hours, half the time for every 3 dB more. */
internal object Exposure {
    /** Below this the time is longer than a day. */
    const val CONCERN = 80.0
    const val LIMIT = 85.0
    const val DANGER = 100.0

    /** Seconds. */
    fun safeTime(dBA: Double) = 8 * 3_600 / 2.0.pow((dBA - LIMIT) / 3)

    /** Rounded down to a time people say: hours, half hours, five minutes, minutes, ten seconds, seconds. */
    fun spoken(seconds: Double): Double {
        val step = when {
            seconds >= 7_200 -> 3_600.0
            seconds >= 3_600 -> 1_800.0
            seconds >= 600 -> 300.0
            seconds >= 60 -> 60.0
            seconds >= 10 -> 10.0
            else -> 1.0
        }
        return (floor(seconds / step + 1e-9) * step).coerceIn(1.0, 24.0 * 3_600)
    }
}

/** A familiar place that is about as loud. [ceiling] is its upper end in dBA. */
internal enum class Surroundings(private val ceiling: Double, @StringRes val text: Int) {
    BEDROOM(35.0, R.string.levels_like_bedroom),
    LIBRARY(45.0, R.string.levels_like_library),
    OFFICE(55.0, R.string.levels_like_office),
    CONVERSATION(65.0, R.string.levels_like_conversation),
    RESTAURANT(75.0, R.string.levels_like_restaurant),
    STREET(85.0, R.string.levels_like_street),
    MOWER(95.0, R.string.levels_like_mower),
    CONCERT(108.0, R.string.levels_like_concert),
    SIREN(Double.POSITIVE_INFINITY, R.string.levels_like_siren);

    companion object {
        fun at(dBA: Double) = entries.firstOrNull { dBA < it.ceiling } ?: SIREN
    }
}

/**
 * Follows a level in whole decibels and ignores small movements, so that words chosen by it do not jump back and forth.
 * It rises sooner than it falls: a safe time must not be based on a level that has already been passed.
 */
internal class SteadyLevel {
    var value: Double? = null
        private set

    fun follow(level: Double) {
        val old = value
        if (old == null || level !in old - 1.5..old + 0.5) value = floor(level + 0.5)
    }

    fun forget() { value = null }
}
