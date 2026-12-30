package com.croscor.audiospectrumpro.ui

import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.croscor.audiospectrumpro.data.Settings
import java.text.Collator
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

/** The language of the app, which may be another one than that of the phone. */
object AppLanguage {
    /** Languages the app ships with, "en", "pt-BR", "zh-Hans": English first, then by their own names. */
    fun available(resources: Resources): List<String> {
        val codes = ArrayList<String>()
        resources.getXml(R.xml.locales_config).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "locale") codes += xml.getAttributeValue(ANDROID, "name")
            }
        }
        val order = Collator.getInstance(Locale.ROOT)
        return listOf("en") + (codes - "en").sortedWith { a, b -> order.compare(name(a), name(b)) }
    }

    /** The name of a language in that language: "Deutsch", "日本語". Or, with [locale], in another one. */
    fun name(code: String, locale: Locale = Locale.forLanguageTag(code)): String =
        Locale.forLanguageTag(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }

    /** Empty = the language of the phone. The screen is made again in the new language. */
    fun choose(settings: Settings, code: String) {
        settings.language.value = code
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
    }

    /**
     * Call when a screen starts. Since Android 13 the phone keeps the choice and has a page for it in its own settings;
     * older versions leave that to the app.
     */
    fun restore(context: Context, settings: Settings) {
        if (Build.VERSION.SDK_INT >= 33) {
            val chosen = context.getSystemService(android.app.LocaleManager::class.java).applicationLocales
            settings.language.value = if (chosen.isEmpty) "" else match(available(context.resources), chosen[0])
        } else if (settings.language.value.isNotEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(settings.language.value))
        }
    }

    /** The locale of the texts in sight. In a language the app does not have they are English, and so are numbers and direction. */
    internal fun locale(resources: Resources): Locale =
        resources.configuration.locales[0].takeIf { match(available(resources), it).isNotEmpty() } ?: Locale.ENGLISH

    /** The phone may write "pt-BR" as "pt-Latn-BR". */
    internal fun match(codes: List<String>, chosen: Locale): String {
        val tag = chosen.toLanguageTag()
        return codes.firstOrNull { it == tag }
            ?: codes.firstOrNull { Locale.forLanguageTag(it).run { language == chosen.language && country == chosen.country && script.ifEmpty { chosen.script } == chosen.script } }
            ?: codes.firstOrNull { Locale.forLanguageTag(it).language == chosen.language }
            ?: ""
    }

    private const val ANDROID = "http://schemas.android.com/apk/res/android"
}
