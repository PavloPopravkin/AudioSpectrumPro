package com.croscor.audiospectrumpro.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.data.Analytics
import com.croscor.audiospectrumpro.data.Settings

/**
 * Everything a tab gets from the shell. It lives as long as the app: a turn of the phone or another language makes the
 * screens again, but not this and not the models in it.
 */
@Stable
class AppEnvironment(
    val hub: AudioHub,
    val settings: Settings,
    val analytics: Analytics,
    val share: Sharing,
    val haptics: Haptics = Haptics(),
    /** The state a debug build was asked to show with the extra `demo_state`, for pictures: "frozen", "result". */
    val demoState: String? = null,
) {
    /** The person asked the phone for less motion. In a composable `LocalReducedMotion` says the same. */
    var isReducedMotion by mutableStateOf(false)

    /** The tab in sight. */
    var section by mutableStateOf(Section.SPECTRUM)

    /** Set by the shell. */
    var openSettings: () -> Unit = {}
    var microphoneGate: @Composable (content: @Composable () -> Unit) -> Unit = { it() }

    /** Called with every [goodMoment]. */
    var onGoodMoment: () -> Unit = {}

    val isGeneratorElsewhere get() = hub.playing == Player.GENERATOR && section != Section.GENERATOR

    private val models = HashMap<Class<*>, Any>()

    /**
     * The one model of a screen, made at the first call and kept, so that a tab goes on where it was left:
     *
     *     val model = env.model { TunerModel(env) }
     *
     * Main thread only.
     */
    inline fun <reified T : Any> model(noinline make: () -> T): T = model(T::class.java, make)

    fun <T : Any> model(type: Class<T>, make: () -> T): T = type.cast(models.getOrPut(type, make))!!

    /** Call when something just worked: a room was measured, a file was analysed, all strings are in tune. */
    fun goodMoment() = onGoodMoment()
}

/** The five tabs. */
enum class Section {
    SPECTRUM, LEVELS, ROOM, TUNER, GENERATOR;

    /** The name in the statistics, the same as on the iPhone. */
    val route get() = when (this) {
        LEVELS -> "/loudness"
        ROOM -> "/rt60"
        else -> "/${name.lowercase()}"
    }
}

/**
 * Shows [content] while there is sound to work with. Before that it asks for the microphone, after that it says what is
 * wrong with it. A screen puts only the part inside that needs the microphone.
 */
@Composable
fun MicrophoneGate(env: AppEnvironment, content: @Composable () -> Unit) = env.microphoneGate(content)
