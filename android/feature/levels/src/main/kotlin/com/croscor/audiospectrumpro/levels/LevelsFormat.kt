package com.croscor.audiospectrumpro.levels

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.textOf
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** The chosen language with the digits 0-9, like everything else that [Fmt] writes. */
private val Fmt.latin get() = Locale.Builder().setLocale(locale.stripExtensions()).setUnicodeLocaleKeyword("nu", "latn").build()

/** A running time: 2:34, 1:02:34. */
internal fun clock(seconds: Double): String {
    val whole = seconds.toLong()
    fun two(value: Long) = value.toString().padStart(2, '0')
    val rest = two(whole % 60)
    return if (whole < 3_600) "${whole / 60}:$rest" else "${whole / 3_600}:${two(whole / 60 % 60)}:$rest"
}

/** A time in words: "2 hours", "15 minutes". */
internal fun Fmt.spokenTime(seconds: Double): String {
    val whole = seconds.toInt()
    val parts = listOf(whole / 3_600 to MeasureUnit.HOUR, whole / 60 % 60 to MeasureUnit.MINUTE, whole % 60 to MeasureUnit.SECOND)
        .filter { it.first > 0 }.take(2).map { Measure(it.first, it.second) }
    return MeasureFormat.getInstance(ULocale.forLocale(latin), MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
}

internal fun Fmt.day(date: Date): String = DateFormat.getDateInstance(DateFormat.MEDIUM, latin).format(date)

/** One digit after the point, a dash for what is not there yet. */
internal fun Fmt.tenth(value: Double) = number(value, 1)

/** "dBA" */
@Composable
internal fun unitOf(weighting: Weighting) = textOf(R.string.app_unit_d_b) + weighting.name

@Composable
internal fun nameOf(speed: TimeWeighting) = textOf(if (speed == TimeWeighting.FAST) R.string.levels_fast else R.string.levels_slow)

/** "2.3 LU above the target" */
@Composable
internal fun distanceText(distance: Double): String {
    val fmt = LocalFmt.current
    val size = fmt.join(fmt.tenth(abs(distance)), textOf(R.string.levels_unit_l_u))
    return when {
        distance == 0.0 -> textOf(R.string.levels_on_target)
        distance > 0 -> textOf(R.string.levels_above_target, size)
        else -> textOf(R.string.levels_below_target, size)
    }
}

@Composable
internal fun textOf(adjustment: LoudnessTarget.Adjustment): String {
    val fmt = LocalFmt.current
    return when (adjustment) {
        LoudnessTarget.Adjustment.None -> textOf(R.string.levels_unchanged)
        is LoudnessTarget.Adjustment.Down -> textOf(R.string.levels_turned_down, fmt.db(adjustment.gain))
        is LoudnessTarget.Adjustment.Up -> textOf(R.string.levels_turned_up, fmt.db(adjustment.gain))
        is LoudnessTarget.Adjustment.UpToPeak -> textOf(R.string.levels_turned_up_to_peak, fmt.db(adjustment.gain))
        LoudnessTarget.Adjustment.NoRoom -> textOf(R.string.levels_no_room_to_turn_up)
    }
}
