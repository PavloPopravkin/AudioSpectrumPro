package com.croscor.audiospectrumpro.generator

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Fmt
import kotlin.math.floor
import kotlin.math.pow

internal enum class SignalKind { TONE, SWEEP, PINK, WHITE }

@Stable
internal class GeneratorModel(private val env: AppEnvironment) {
    private val hub = env.hub
    private var storedKind by env.settings.generatorKind.choice<SignalKind>()
    private var storedShape by env.settings.generatorShape.choice<WaveShape>()
    private var storedOutput by env.settings.generatorOutput.choice<SignalOutput>()

    /** The last sound that was started. */
    private var source by mutableStateOf<SignalSource?>(null)

    /**
     * The generator goes on while other tabs are open. The hub knows best whether it does: a sweep comes to its end,
     * another tab plays something, headphones are pulled out, a call comes in.
     */
    val isOn get() = source != null && hub.playing == Player.GENERATOR

    var frequency by env.settings.generatorFrequency
        private set
    /** dB relative to a full-scale sine. Not kept between launches: a loud start hurts ears and speakers. */
    private var levelNow by mutableDoubleStateOf(-20.0)
    var sweepLow by env.settings.sweepLow
        private set
    var sweepHigh by env.settings.sweepHigh
        private set
    var sweepDuration by env.settings.sweepDuration
    val sweepPlace: SweepPlace

    init {
        frequency = rounded(frequency)
        sweepHigh = rounded(sweepHigh)
        sweepLow = minOf(rounded(sweepLow), sweepHigh / NARROWEST)
        sweepPlace = SweepPlace(sweepLow)
        WaveTable.prepare()
        prepareDemo()
    }

    // Playing

    fun toggle() {
        if (isOn) return stop()
        env.analytics.event("generator_play", mapOf("type" to kind.name.lowercase()))
        play()
    }

    fun stop() {
        if (!isOn) return
        source = null
        hub.stopPlaying()
    }

    private fun play() {
        val new = SignalSource(makeCore(), signal)
        source = new
        hub.play(new, Player.GENERATOR)
    }

    private fun restart() { if (isOn) play() }
    private fun update() { source?.settings = signal }

    private val signal get() = SignalSource.Settings(frequency, level, output)

    private fun makeCore(): SignalCore = when (kind) {
        SignalKind.TONE -> ToneCore(shape)
        SignalKind.SWEEP -> SweepCore(sweepLow, sweepHigh, sweepDuration, sweepRepeats, sweepPlace.also { it.hz = sweepLow })
        SignalKind.PINK -> NoiseCore(isPink = true)
        SignalKind.WHITE -> NoiseCore(isPink = false)
    }

    // Choices

    var kind: SignalKind
        get() = storedKind
        set(new) {
            if (new == storedKind) return
            storedKind = new
            limitLevel()
            restart()
        }

    var shape: WaveShape
        get() = storedShape
        set(new) {
            if (new == storedShape) return
            storedShape = new
            limitLevel()
            if (kind == SignalKind.TONE) restart()
        }

    var output: SignalOutput
        get() = storedOutput
        set(new) { storedOutput = new; update() }

    var level: Double
        get() = levelNow
        set(new) { levelNow = new; update() }

    var sweepRepeats: Boolean
        get() = env.settings.sweepRepeats.value
        set(new) { env.settings.sweepRepeats.value = new; sweepChanged() }

    /** The highest level at which the peaks of the signal are not cut off. */
    val loudest get() = when (kind) {
        SignalKind.TONE -> shape.loudest
        SignalKind.SWEEP -> 0.0
        SignalKind.PINK, SignalKind.WHITE -> -12.0
    }

    private fun limitLevel() { if (level > loudest) level = loudest }

    fun changeFrequency(hz: Double) { frequency = rounded(hz); update() }

    fun changeSweepLow(hz: Double) { sweepLow = rounded(minOf(hz, sweepHigh / NARROWEST)) }
    fun changeSweepHigh(hz: Double) { sweepHigh = rounded(maxOf(hz, sweepLow * NARROWEST)) }

    /** The range or the time has a new value for good: a running sweep begins again with it. */
    fun sweepChanged() { if (kind == SignalKind.SWEEP) restart() }

    /** `demo_state` `playing` and `sweep` open the screen while it plays. */
    private fun prepareDemo() {
        when (env.demoState) {
            "playing" -> { kind = SignalKind.TONE; play() }
            "sweep" -> { kind = SignalKind.SWEEP; play(); sweepPlace.hz = 640.0 }
        }
    }

    companion object {
        const val QUIETEST = -60.0
        /** The ends of a sweep stay at least a third of an octave apart. */
        private val NARROWEST = 2.0.pow(1.0 / 3)

        /** 0.1 Hz below 100 Hz, 1 Hz above: what the screen shows is what is played. */
        fun rounded(hz: Double): Double {
            val inside = (if (hz.isFinite()) hz else 1_000.0).coerceIn(FrequencyScale.LOW, FrequencyScale.HIGH)
            return if (inside < 100) floor(inside * 10 + 0.5) / 10 else floor(inside + 0.5)
        }

        /** "1000", "82,4" or "1.5k" as typed, in the digits and with the decimal sign of any keyboard. */
        fun parse(text: String): Double? {
            val plain = text.filterNot { it.isWhitespace() }
            val isKilo = plain.endsWith("k", ignoreCase = true)
            val value = Fmt.parse(if (isKilo) plain.dropLast(1) else plain)?.takeIf { it > 0 } ?: return null
            return if (isKilo) value * 1_000 else value
        }
    }
}
