package com.croscor.audiospectrumpro

import android.app.Application
import android.content.Context
import android.content.Intent
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.DeviceAudioHub
import com.croscor.audiospectrumpro.data.ReviewCounter
import com.croscor.audiospectrumpro.data.Settings
import com.croscor.audiospectrumpro.data.SilentAnalytics
import com.croscor.audiospectrumpro.data.UmamiAnalytics
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppLanguage
import com.croscor.audiospectrumpro.ui.Section
import com.croscor.audiospectrumpro.ui.Sharing

class App : Application() {
    private var environment: AppEnvironment? = null

    /** Made with the first screen and not before: the start of a debug build can ask for a demo. */
    fun environment(start: Intent): AppEnvironment {
        // The language may have been changed in the settings of the phone since the last screen.
        environment?.let { AppLanguage.restore(this, it.settings); return it }
        return makeEnvironment(start).also { environment = it }
    }

    private fun makeEnvironment(start: Intent): AppEnvironment {
        val settings = Settings(this)
        val extras = DebugExtras.of(start)
        AppLanguage.restore(this, settings)
        extras?.language?.let { AppLanguage.choose(settings, it) }
        extras?.theme?.let { settings.theme.value = it }
        if (extras?.sound == DemoSignal.Sound.GUITAR) settings.tunerInstrument.value = "guitar"
        val analytics = if (BuildConfig.DEBUG) SilentAnalytics else UmamiAnalytics(
            BuildConfig.STATISTICS_ENDPOINT, BuildConfig.STATISTICS_WEBSITE, settings, BuildConfig.VERSION_NAME, UmamiAnalytics.screenSize(this))
        val hub = extras?.sound?.let { DemoAudioHub(it) } ?: DeviceAudioHub(this)
        val reviews = ReviewCounter(settings, BuildConfig.VERSION_NAME)
        return AppEnvironment(hub, settings, analytics, Sharing(), demoState = extras?.state).apply {
            section = Section.entries.firstOrNull { it.name.equals(extras?.section ?: settings.lastSection.value, ignoreCase = true) } ?: Section.SPECTRUM
            // Only counted for now: the window of the store that asks for a rating is not part of AndroidX.
            onGoodMoment = { reviews.goodMoment() }
        }
    }
}

val Context.app get() = applicationContext as App

/**
 * What a debug build can be started with, for emulators and store pictures:
 *
 *     adb shell am start -S -n com.croscor.audiospectrumpro/.MainActivity -e demo guitar -e section tuner -e language uk -e theme stage
 *
 * `-S` ends the running app first: the extras count at a fresh start only.
 * `demo`: music, howl, tone, guitar, quiet. `demo_state`: welcome, denied, failed, settings, or a word that a screen knows.
 */
class DebugExtras private constructor(start: Intent) {
    val sound = start.getStringExtra("demo")?.let { name -> DemoSignal.Sound.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DemoSignal.Sound.MUSIC }
    val state = start.getStringExtra("demo_state")
    val section = start.getStringExtra("section")
    val language = start.getStringExtra("language")
    val theme = start.getStringExtra("theme")

    companion object {
        fun of(start: Intent) = if (BuildConfig.DEBUG) DebugExtras(start) else null
    }
}
