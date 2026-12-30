package com.croscor.audiospectrumpro.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FmtTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun inLanguage(code: String): Context =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(code)) })
    private fun fmt(code: String) = Fmt(inLanguage(code).resources)

    @Test fun numbersFollowTheLanguageButKeepLatinDigits() {
        assertEquals("1.25\u00A0kHz", fmt("en").hz(1_250.0))
        assertEquals("82.4\u00A0Hz", fmt("en").hz(82.41))
        assertEquals("12.5\u00A0kHz", fmt("en").hz(12_500.0))
        assertEquals("1,25", fmt("de").number(1.25, 2))
        assertEquals("125", fmt("ar").number(125.0))
        assertEquals("0.0", fmt("en").signed(-0.01))
        assertEquals("+2.3", fmt("en").signed(2.34))
        assertEquals("\u22122.3", fmt("en").signed(-2.34))
        assertEquals(Fmt.NONE, fmt("en").number(Double.NaN))
        assertEquals("1k", fmt("en").axis(1_000.0))
        assertEquals("50", fmt("en").axis(50.0))
    }

    @Test fun noLanguageBringsOtherDigits() {
        for (code in AppLanguage.available(context.resources)) {
            val fmt = fmt(code)
            for (text in listOf(fmt.number(1_234.5, 1), fmt.percent(0.45), fmt.date(Date(0)), fmt.db(-12.3))) {
                assertTrue("$code: $text", text.none { it.isDigit() && it !in '0'..'9' })
                assertTrue("$code: $text", text.any { it in '0'..'9' })
            }
            assertTrue(code, fmt.number(-12.3, 1).trimStart('\u200E').startsWith("\u221212"))
        }
    }

    @Test fun numbersOfAnyKeyboardAreUnderstood() {
        assertEquals(442.5, Fmt.parse("442,5")!!, 0.0)
        assertEquals(442.5, Fmt.parse(" 442.5 ")!!, 0.0)
        assertEquals(442.5, Fmt.parse("٤٤٢٫٥")!!, 0.0)
        assertEquals(-3.0, Fmt.parse("\u22123")!!, 0.0)
        assertNull(Fmt.parse("1,2,3"))
        assertNull(Fmt.parse("NaN"))
        assertNull(Fmt.parse(""))
    }

    @Test fun directionOfWriting() {
        for (code in listOf("ar", "he", "ur")) assertTrue(code, Locale.forLanguageTag(code).isRightToLeft)
        assertFalse(Locale.forLanguageTag("uk").isRightToLeft)
    }

    /** `strings2android.py --check` compares the files; this one makes sure that Android finds every language. */
    @Test fun everyLanguageIsInTheApp() {
        val codes = AppLanguage.available(context.resources)
        assertEquals(46, codes.size)
        assertEquals("en", codes.first())
        val english = inLanguage("en").getString(R.string.app_mic_ask_text)
        for (code in codes.drop(1)) {
            assertNotEquals(code, english, inLanguage(code).getString(R.string.app_mic_ask_text))
            assertTrue(code, AppLanguage.name(code).isNotEmpty())
        }
        assertEquals("Deutsch", AppLanguage.name("de"))
    }

    @Test fun valuesInTextsKeepLatinDigits() {
        val text = inLanguage("ar").textOf(R.string.levels_last_minutes, 3)
        assertTrue(text, '3' in text)
    }

    @Test fun theLanguageOfThePhoneSettingsIsRecognised() {
        val codes = AppLanguage.available(context.resources)
        for (code in codes) assertEquals(code, AppLanguage.match(codes, Locale.forLanguageTag(code)))
        assertEquals("pt-BR", AppLanguage.match(codes, Locale.forLanguageTag("pt-Latn-BR")))
        assertEquals("de", AppLanguage.match(codes, Locale.forLanguageTag("de-AT")))
    }

    @Test fun coloursOfFrequencies() {
        assertEquals(Color(0xFFCF8D65), Palette.dark.hue(20.0))
        assertEquals(Color(0xFFCF8D65), Palette.dark.hue(0.0))
        assertEquals(Color(0xFF6AA4D7), Palette.dark.hue(20_000.0))
        assertEquals(Color(0xFFD0C1B2).red, Palette.dark.hue(20 * Math.pow(1_000.0, 4.0 / 9)).red, 0.003f)
    }

    @Test fun textCanBeReadOnEveryPalette() {
        fun light(color: Color): Double {
            fun linear(c: Float) = if (c <= 0.04045f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
        }
        fun contrast(a: Color, b: Color): Double = listOf(light(a), light(b)).sorted().let { (dark, bright) -> (bright + 0.05) / (dark + 0.05) }
        for (palette in listOf(Palette.dark, Palette.light, Palette.stage)) {
            assertTrue(contrast(palette.accent, palette.onAccent) >= 4.5)
            for (ground in listOf(palette.background, palette.surface)) {
                assertTrue(contrast(palette.ink, ground) >= 4.5)
                assertTrue(contrast(palette.secondary, ground) >= 4.5)
            }
        }
    }

    @Test fun aSharedResultCarriesPictureTextAndTable() {
        val picture = Uri.parse("content://a/1")
        val table = Uri.parse("content://a/2")
        val one = Sharing().intent("Room", arrayListOf(picture), ShareExtras("peaks"))
        assertEquals(Intent.ACTION_SEND, one.action)
        assertEquals("peaks", one.getStringExtra(Intent.EXTRA_TEXT))
        val two = Sharing().intent("Room", arrayListOf(picture, table), ShareExtras())
        assertEquals(Intent.ACTION_SEND_MULTIPLE, two.action)
        assertEquals(2, two.clipData!!.itemCount)
        assertTrue(two.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun aLanguageTheAppDoesNotHaveIsEnglishThroughout() {
        assertEquals(Locale.ENGLISH, fmt("fa").locale)
        assertEquals("1.25", fmt("fa").number(1.25, 2))
        assertEquals("ar", fmt("ar").locale.language)
        assertEquals("de-AT", fmt("de-AT").locale.toLanguageTag())
    }
}
