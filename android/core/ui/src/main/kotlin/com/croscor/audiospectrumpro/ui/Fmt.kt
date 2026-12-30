package com.croscor.audiospectrumpro.ui

import android.content.res.Resources
import androidx.compose.runtime.staticCompositionLocalOf
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Numbers with units, in the way of the chosen language: 1,25 kHz in German, 1.25 kHz in English.
 * The space between them does not break, so a value never loses its unit to the next line.
 * Digits are always 0-9: a measuring instrument is read together with mixers and documents that use them.
 */
class Fmt(val locale: Locale, private val hz: String, private val kiloHz: String, private val decibel: String, private val second: String) {
    constructor(resources: Resources) : this(resources.configuration.locales[0], resources.getString(R.string.app_unit_hz),
        resources.getString(R.string.app_unit_k_hz), resources.getString(R.string.app_unit_d_b), resources.getString(R.string.app_unit_seconds))

    private val latin = Locale.Builder().setLocale(locale.stripExtensions()).setUnicodeLocaleKeyword("nu", "latn").build()
    /** Without this mark a line from right to left puts the sign behind the number. */
    private val mark = if (locale.isRightToLeft) "\u200E" else ""
    private val symbols = DecimalFormatSymbols.getInstance(latin).apply {
        zeroDigit = '0'
        // The minus of typography, as wide as a plus: a hyphen gets lost in front of a large number.
        minusSign = MINUS
    }
    private val formats = List(4) { digits -> DecimalFormat(if (digits == 0) "0" else "0." + "0".repeat(digits), symbols) }

    fun number(value: Double, digits: Int = 0): String {
        if (!value.isFinite()) return NONE
        if (isZero(value, digits)) return write(0.0, digits)        // never "-0.0"
        return if (value < 0) mark + write(value, digits) else write(value, digits)
    }

    /** With an explicit plus: "+2.3". */
    fun signed(value: Double, digits: Int = 1): String =
        if (value.isFinite() && value > 0 && !isZero(value, digits)) "$mark+${write(value, digits)}" else number(value, digits)

    private fun isZero(value: Double, digits: Int) = abs(value) < 0.5 * 10.0.pow(-digits)

    // One format is not safe on two threads, and an analysis may write text too.
    private fun write(value: Double, digits: Int): String = formats[digits].let { synchronized(it) { it.format(value) } }

    /** 82.4 / Hz, 440 / Hz, 1.25 / kHz, 12.5 / kHz */
    fun hzParts(value: Double): Pair<String, String> = when {
        value < 100 -> number(value, 1) to hz
        value < 1_000 -> number(value) to hz
        value < 9_995 -> number(value / 1_000, 2) to kiloHz
        else -> number(value / 1_000, 1) to kiloHz
    }

    fun hz(value: Double): String = hzParts(value).let { (number, unit) -> join(number, unit) }

    /** For chart axes: 50, 100, 1k, 10k. */
    fun axis(value: Double): String =
        if (value >= 1_000) "${number(value / 1_000, if (value % 1_000 == 0.0) 0 else 1)}k" else number(value)

    fun db(value: Double, digits: Int = 1): String = join(number(value, digits), decibel)
    fun seconds(value: Double, digits: Int = 2): String = join(number(value, digits), second)

    /** A number that is already written and any other unit. */
    fun join(number: String, unit: String) = "$number\u00A0$unit"

    fun percent(share: Double): String = latinDigits(NumberFormat.getPercentInstance(latin).format(share))
    fun date(date: Date): String = latinDigits(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, latin).format(date))

    companion object {
        /** Shown instead of a number that is not there yet. */
        const val NONE = "\u2013"
        const val MINUS = '\u2212'

        /**
         * A number that a person typed: with a point, a comma or an Arabic decimal sign, in the digits of any keyboard.
         * Null = no number.
         */
        fun parse(text: String): Double? {
            val plain = latinDigits(text.trim()).map { if (it == ',' || it == '\u066B') '.' else if (it == MINUS) '-' else it }
            return String(plain.toCharArray()).toDoubleOrNull()?.takeIf { it.isFinite() }
        }

        private fun latinDigits(text: String) = String(CharArray(text.length) { i -> text[i].let { if (it.isDigit()) '0' + Character.digit(it, 10) else it } })
    }
}

val Locale.isRightToLeft get() = android.text.TextUtils.getLayoutDirectionFromLocale(this) == android.view.View.LAYOUT_DIRECTION_RTL

val LocalFmt = staticCompositionLocalOf { Fmt(Locale.ENGLISH, "Hz", "kHz", "dB", "s") }
