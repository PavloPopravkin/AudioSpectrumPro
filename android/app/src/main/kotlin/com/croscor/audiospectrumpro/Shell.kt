package com.croscor.audiospectrumpro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.AudioHub.Phase
import com.croscor.audiospectrumpro.audio.isPlaying
import com.croscor.audiospectrumpro.generator.GeneratorScreen
import com.croscor.audiospectrumpro.levels.LevelsScreen
import com.croscor.audiospectrumpro.room.RoomScreen
import com.croscor.audiospectrumpro.settings.SettingsSheet
import com.croscor.audiospectrumpro.spectrum.SpectrumScreen
import com.croscor.audiospectrumpro.tuner.TunerScreen
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Message
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Section
import com.croscor.audiospectrumpro.ui.isCompactHeight
import com.croscor.audiospectrumpro.ui.textOf
import com.croscor.audiospectrumpro.ui.windowWidth
import kotlinx.coroutines.delay

/** The five tabs, and what holds for all of them: when the microphone runs, when the screen stays on, what is counted. */
@Composable
fun Shell(env: AppEnvironment, microphone: MicrophoneAccess, isVisible: Boolean) {
    val hub = env.hub
    val section = env.section
    val levelsMode by env.settings.levelsMode
    // Neither the generator nor the loudness of a file listens: opening them must not ask for the microphone.
    val needsMicrophone = section != Section.GENERATOR && !(section == Section.LEVELS && levelsMode == "file")
    var isSettingsOpen by rememberSaveable { mutableStateOf(env.demoState == "settings") }
    SideEffect { env.openSettings = { isSettingsOpen = true } }

    // A tab starts measuring by itself once the microphone is allowed: half of all visits are shorter than a minute.
    LaunchedEffect(section, needsMicrophone, isVisible) { if (isVisible && needsMicrophone) microphone.listen() }
    // Lets go of the microphone where nothing uses it. Not at once, so that a short look into another tab does not
    // start it again, and not while something plays.
    LaunchedEffect(needsMicrophone) {
        if (needsMicrophone) return@LaunchedEffect
        do delay(5_000) while (hub.isPlaying)
        hub.stop()
    }
    KeepScreenOn(hub.phase == Phase.LISTENING || hub.isPlaying)
    Statistics(env)

    val palette = LocalPalette.current
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // The spectrum of a phone on its side takes the whole screen. Half of a split screen is as low, but narrow: it keeps the tabs.
    val isFullScreen = section == Section.SPECTRUM && isCompactHeight && windowWidth >= PHONE_LENGTH && microphone.isGateOpen(hub.phase)
    Column(Modifier.fillMaxSize().background(palette.background)) {
        val sides = WindowInsetsSides.Horizontal + WindowInsetsSides.Top
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .windowInsetsPadding(edges.only(if (isFullScreen) sides + WindowInsetsSides.Bottom else sides)),
        ) {
            val states = rememberSaveableStateHolder()
            states.SaveableStateProvider(section.name) {
                when (section) {
                    Section.SPECTRUM -> SpectrumScreen(env)
                    Section.LEVELS -> LevelsScreen(env)
                    Section.ROOM -> RoomScreen(env)
                    Section.TUNER -> TunerScreen(env)
                    Section.GENERATOR -> GeneratorScreen(env)
                }
            }
        }
        if (!isFullScreen) {
            Box(Modifier.fillMaxWidth().background(palette.surface).windowInsetsPadding(edges.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                SectionBar(section) { env.section = it; env.settings.lastSection.value = it.name.lowercase() }
            }
        }
    }
    if (isSettingsOpen) SettingsSheet(env, BuildConfig.VERSION_NAME) { isSettingsOpen = false }
}

private val PHONE_LENGTH = 530.dp

/** Whether a screen itself is shown and not what stands in for it. */
private fun MicrophoneAccess.isGateOpen(phase: Phase) = when (phase) {
    Phase.DENIED, Phase.FAILED -> false
    Phase.IDLE -> !asksFirst
    else -> true
}

/** Stands in for a screen while there is no sound to work with: asks for the microphone or says what is wrong with it. */
@Composable
fun Gate(env: AppEnvironment, microphone: MicrophoneAccess, screen: @Composable () -> Unit) {
    val phase = env.hub.phase
    when {
        phase == Phase.DENIED -> Message(R.drawable.ic_microphone_slash, textOf(R.string.app_mic_denied_title), textOf(R.string.app_mic_denied_text),
            action = textOf(R.string.app_open_settings) to microphone::openPhoneSettings)
        phase == Phase.FAILED -> Message(R.drawable.ic_warning, textOf(R.string.app_mic_failed_title), textOf(R.string.app_mic_failed_text),
            action = textOf(R.string.app_try_again) to env.hub::start)
        !microphone.isGateOpen(phase) -> WelcomeScreen(microphone::ask)
        else -> screen()
    }
}

/** A phone that locks itself stops listening and falls silent. */
@Composable
private fun KeepScreenOn(isNeeded: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isNeeded) {
        view.keepScreenOn = isNeeded
        onDispose { view.keepScreenOn = false }
    }
}

/** What has been counted. Lives as long as the app, so that a turn of the phone or a look into another app counts nothing again. */
private class Counted {
    var section: Section? = null
    var phase: Phase? = null
    var hasListened = false
}

/** As on the iPhone: a tab when it comes up, the first listening of a start, a refused microphone. */
@Composable
private fun Statistics(env: AppEnvironment) {
    val counted = env.model { Counted() }
    val section = env.section
    val phase = env.hub.phase
    LaunchedEffect(section) {
        if (counted.section == section) return@LaunchedEffect
        counted.section = section
        env.analytics.screen(section.route)
    }
    LaunchedEffect(phase) {
        if (counted.phase == phase) return@LaunchedEffect
        counted.phase = phase
        if (phase == Phase.DENIED) env.analytics.event("microphone_denied")
        if (phase == Phase.LISTENING && !counted.hasListened) {
            counted.hasListened = true
            env.analytics.event("analysis_start", mapOf("mode" to section.name.lowercase()))
        }
    }
}
