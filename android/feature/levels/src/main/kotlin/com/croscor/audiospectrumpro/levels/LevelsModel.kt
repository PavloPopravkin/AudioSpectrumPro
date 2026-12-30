package com.croscor.audiospectrumpro.levels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.ui.AppEnvironment
import kotlin.math.log10
import kotlin.math.pow

internal enum class LevelsMode { LEVEL, LOUDNESS, FILE }

/** The three parts of the tab. Each keeps its measurement while another one is open. */
internal class LevelsModel(env: AppEnvironment) {
    val level = LevelSession(env.hub, CalibrationStore(env.settings.levelsCalibrations))
    val loudness = LoudnessSession(env.hub)
    val file = FileSession(env.analytics, env::goodMoment)

    init {
        // A debug build that was asked for a picture.
        env.demoState?.let { state ->
            val mode = LevelsMode.entries.firstOrNull { it.name.equals(state, ignoreCase = true) } ?: LevelsMode.LEVEL
            env.settings.levelsMode.value = mode.name.lowercase()
            level.isCalibrating = state == "calibrate"
            if (mode == LevelsMode.FILE) file.state = FileSession.State.Done(FileLoudness.example())
        }
    }
}

/** Sound level from the microphone. */
internal class LevelSession(private val hub: AudioHub, val calibration: CalibrationStore) {
    var reading by mutableStateOf(LevelReading())
        private set
    /** A-weighted level that ignores small movements; words are chosen by it. Null until the first number. */
    var steadyLevel by mutableStateOf<Double?>(null)
        private set
    var isCalibrating by mutableStateOf(false)
    val comparison = Comparison(calibration, ::recentAverage)

    private val steady = SteadyLevel()
    private val feed = MeterFeed("level", hub, memory = 300.0, make = { rate, _ -> SoundLevelMeter(rate) }, deliver = ::show)

    fun start() {
        // Another microphone hears differently: what was measured with the old one does not count any more.
        val isOther = hub.route.inputID != calibration.input
        if (isOther) {
            calibration.select(hub.route)
            steady.forget()
            // What was typed belongs to the microphone it was compared with.
            comparison.clear()
        }
        feed.start(isFresh = isOther)
    }

    fun stop() = feed.stop()

    fun startOver() {
        steady.forget()
        feed.reset()
    }

    fun calibrate() {
        comparison.clear()
        isCalibrating = true
    }

    /**
     * A-weighted level averaged over the last five seconds since the last pause, dBFS: what another meter is compared with.
     */
    internal fun recentAverage(): Double? {
        val channel = reading[Weighting.A] ?: return null
        val recent = channel.history.takeLast(10).takeLastWhile { it != null }.mapNotNull { it?.average }
        if (recent.isEmpty()) return channel.trace(TimeWeighting.SLOW).now
        return 10 * log10(recent.sumOf { 10.0.pow(it / 10) } / recent.size)
    }

    internal fun show(new: LevelReading) {
        reading = new
        val level = new[Weighting.A]?.trace(TimeWeighting.SLOW)?.now ?: return
        steady.follow(level + calibration.offset)
        steadyLevel = steady.value
    }
}

/** Loudness from the microphone or a connected mixer. */
internal class LoudnessSession(hub: AudioHub) {
    var reading by mutableStateOf(LoudnessReading())
        private set
    var isPaused by mutableStateOf(false)
        private set

    private val feed = MeterFeed("loudness", hub, make = ::LoudnessMeter, deliver = { reading = it })
    private var isOnScreen = false

    fun start() {
        isOnScreen = true
        if (!isPaused) feed.start()
    }

    fun stop() {
        isOnScreen = false
        feed.stop()
    }

    fun togglePause() {
        isPaused = !isPaused
        if (isOnScreen) if (isPaused) feed.stop() else feed.start()
    }

    fun startOver() {
        feed.reset()
        if (isPaused) togglePause()
    }
}
