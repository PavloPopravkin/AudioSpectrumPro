package com.croscor.audiospectrumpro.audio

import androidx.compose.runtime.Stable
import com.croscor.audiospectrumpro.dsp.OutputSource
import com.croscor.audiospectrumpro.dsp.SampleRing

/** What the phone listens with and plays through right now. */
data class AudioRoute(
    val input: String = "",
    /** Tells two microphones of the same name apart, and the ways the phone reads one: a calibration belongs to it. */
    val inputID: String = "",
    val output: String = "",
    val isBuiltInMicrophone: Boolean = true,
    /** The phone hands over the sound as it is. Otherwise it may filter it, and its sensitivity is another one. */
    val isUnprocessed: Boolean = true,
    val isBuiltInSpeaker: Boolean = true,
    /** Bluetooth and casting add a codec, a delay and another clock: no good for measuring a room. */
    val isWirelessOutput: Boolean = false,
)

/** Who makes the sound that plays. */
enum class Player { GENERATOR, TUNER, ROOM }

/**
 * Owns the only microphone and the only output of the app.
 *
 * Screens never touch `AudioRecord` or `AudioTrack`. They read samples from [ring] on their own [AnalysisLoop] and give
 * the hub an [OutputSource] to play. Listening and playing work at the same time. The shell starts and stops listening.
 *
 * Everything except [ring], [sampleRate] and [channels] belongs to the main thread and can be read in a composable.
 */
@Stable
interface AudioHub {
    enum class Phase {
        /** Not listening. */
        IDLE,
        STARTING,
        LISTENING,
        /** No permission for the microphone. */
        DENIED,
        /** A call, or another app has the microphone: comes back by itself. */
        INTERRUPTED,
        FAILED,
    }

    val phase: Phase
    val route: AudioRoute

    /** Null = silence. A sound that fades out still counts. */
    val playing: Player?

    /** Grows with every new start of the microphone. The sample rate and the number of channels may be others after it. */
    val capture: Int

    /** About 21 seconds at 48 kHz. Any thread may read it. */
    val ring: SampleRing

    /** Of the microphone. */
    val sampleRate: Double

    /** 1, or 2 when a stereo interface is connected. */
    val channels: Int

    /** Needs the permission; without it the phase becomes [Phase.DENIED]. */
    fun start()
    fun stop()

    /** Plays [source] until it ends or [stopPlaying]. A source that was playing fades out underneath. */
    fun play(source: OutputSource, by: Player)
    fun stopPlaying()
}

val AudioHub.isPlaying get() = playing != null

internal const val RING_FRAMES = 1 shl 20
