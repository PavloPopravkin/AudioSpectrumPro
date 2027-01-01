package com.croscor.audiospectrumpro.room

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AnalysisLoop
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.AudioRoute
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.dsp.RingReader
import com.croscor.audiospectrumpro.dsp.SampleRing
import com.croscor.audiospectrumpro.room.RoomMeasurement.Method
import com.croscor.audiospectrumpro.ui.AppEnvironment
import java.io.File
import kotlin.math.ceil

/** Measures a room and keeps the saved ones. Main thread only; the recording lives on the thread of [loop]. */
@Stable
internal class RoomModel(
    private val env: AppEnvironment, private val context: Context,
    val store: RoomStore = RoomStore(File(context.filesDir, "rooms.json")),
) {
    sealed interface Stage {
        data object Ready : Stage
        data object Measuring : Stage
        data class Done(val measurement: RoomMeasurement) : Stage
        data class Failed(val reason: RoomFailure, val method: Method) : Stage
    }

    /** [secondsLeft] is null while it depends on the person. */
    data class Progress(val step: RoomStep = RoomStep.SILENCE, val secondsLeft: Int? = null)

    /** Why a measurement ended before its time. */
    enum class Interruption { LEFT_TAB, SOUND, ROUTE }

    val hub: AudioHub = env.hub
    val trace = LiveBox(LevelTrace())

    var stage by mutableStateOf<Stage>(Stage.Ready)
        private set
    var progress by mutableStateOf(Progress())
        private set
    var interruption by mutableStateOf<Interruption?>(null)
        private set

    /** The way of the running or the last measurement. */
    var method by mutableStateOf(Method.SWEEP)
        private set

    /** The tone for the speaker that is connected. A wired one reaches an octave lower than the one in the phone. */
    val sweep get() = ExponentialSweep(if (hub.route.isBuiltInSpeaker) 100.0 else 50.0, minOf(16_000.0, 0.45 * hub.sampleRate))

    /** Volume of the phone, 0..1. */
    var volume by mutableDoubleStateOf(1.0)
        private set
    var isLoud by mutableStateOf(false)
        private set

    /** The last result is still only on the screen. */
    var isSaveFailed by mutableStateOf(false)
        private set
    /** The room that was to be deleted is still there. */
    var isDeleteFailed by mutableStateOf(false)
    private var openedID by mutableStateOf<String?>(null)
    private var comparedID by mutableStateOf<String?>(null)

    /** A saved room that is being looked at; what was measured last waits underneath. */
    val opened get() = store.rooms.firstOrNull { it.id == openedID }
    /** Stands beside the shown one in the charts. */
    val compared get() = store.rooms.firstOrNull { it.id == comparedID }
    val shown get() = opened?.measurement ?: (stage as? Stage.Done)?.measurement

    /** Something else plays. The end of the own tone does not count. */
    val isOccupied get() = hub.playing != null && hub.playing != Player.ROOM
    val isMeasuring get() = stage == Stage.Measuring

    private val isDemo = hub is DemoAudioHub
    private val loop = AnalysisLoop("room")
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    /** Changes with every start and stop, so that a late answer from the other thread is recognised. */
    private var run = 0
    private var isVisible = false
    private var hasOpenedDemo = false
    /** What the running measurement began with. Another microphone tears a hole into a recording. */
    private var route = AudioRoute()
    private var capture = 0

    // Visible or not

    fun appear() {
        isVisible = true
        if (isMeasuring) { if (hub.capture != capture) interrupt(reasonOfHub()) } else watchBackground()
        if (isDemo) openDemoState()
    }

    /** [isTurning]: the screen is only made again, for a phone on its side or another language. A measurement goes on. */
    fun disappear(isTurning: Boolean) {
        isVisible = false
        if (isMeasuring) {
            if (isTurning) return
            val hasLeft = hub.phase == AudioHub.Phase.LISTENING && hub.capture == capture
            interrupt(if (hasLeft) Interruption.LEFT_TAB else reasonOfHub())
        }
        loop.stop()
    }

    /** Call after every change of the route. */
    fun checkRoute() { if (isMeasuring && hub.route != route) interrupt(Interruption.ROUTE) }

    private fun reasonOfHub() = when {
        hub.phase == AudioHub.Phase.IDLE -> Interruption.LEFT_TAB       // the whole app went away
        hub.route != route -> Interruption.ROUTE
        else -> Interruption.SOUND
    }

    // Measuring

    fun measure(method: Method) {
        if (isMeasuring || isOccupied) return
        env.haptics.isMuted = true
        run++
        this.method = method
        openedID = null
        comparedID = null
        interruption = null
        isSaveFailed = false
        stage = Stage.Measuring
        progress = Progress()
        trace.value = LevelTrace()
        route = hub.route
        capture = hub.capture

        val rate = hub.sampleRate
        val sweep = sweep
        // TalkBack says where the focus went after the tap; the sweep waits until it has finished.
        val silence = if (context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) 4.0 else 1.0
        val take = if (method == Method.SWEEP) SweepTake(sweep, rate, silence) else ClapTake(rate)
        if (isDemo) record(take, null) { DemoRoom.source(method, sweep, silence, rate) }
        else record(take, sweep.takeIf { method == Method.SWEEP }) { RingSource(hub.ring) }
    }

    fun cancel() {
        if (!isMeasuring) return
        end()
        stage = Stage.Ready
    }

    private fun interrupt(reason: Interruption) {
        if (!isMeasuring) return
        cancel()
        interruption = reason
    }

    /** Back to the start; a result that was not saved goes away. */
    fun reset() {
        openedID = null
        comparedID = null
        interruption = null
        isSaveFailed = false
        if (!isMeasuring) stage = Stage.Ready
    }

    private fun end() {
        run++
        loop.stop()
        if (hub.playing == Player.ROOM) hub.stopPlaying()
        env.haptics.isMuted = false
        if (isVisible) watchBackground()
    }

    /** Reads the sound into [take] until it has enough. [sweep] is played as soon as the silence is over. */
    private fun record(take: RoomTake, sweep: ExponentialSweep?, open: () -> SoundSource) {
        val run = run
        fun tell(news: () -> Unit) = main.post { if (this.run == run) news() }
        var waiting = sweep
        var last: Progress? = null
        var source: SoundSource? = null
        loop.start(1 / 60.0) {
            if (take.isComplete) return@start
            val samples = (source ?: open().also { source = it }).next()
            if (samples == null) {
                tell { interrupt(reasonOfHub()) }
                return@start
            }
            take.feed(samples)
            trace.value = take.trace
            if (take.step != RoomStep.SILENCE) waiting?.let { tone ->
                waiting = null
                tell { hub.play(SweepSource(tone), Player.ROOM) }
            }
            val now = Progress(if (take.isComplete) RoomStep.COMPUTING else take.step, take.remaining?.let { ceil(it).toInt() })
            if (now != last) {
                last = now
                tell { progress = now }
            }
            if (take.isComplete) take.analyse().let { tell { finish(it) } }
        }
    }

    private fun finish(outcome: RoomOutcome) {
        end()
        val result = when (outcome) {
            is RoomMeasurement -> {
                stage = Stage.Done(outcome)
                env.haptics.success()
                if (outcome.isReliable) env.goodMoment()
                if (outcome.isReliable) "good" else "rough"
            }
            is RoomFailure -> {
                stage = Stage.Failed(outcome, method)
                env.haptics.failure()
                "failed"
            }
        }
        env.analytics.event("rt60_measure", mapOf("method" to method.name.lowercase(), "result" to result))
    }

    // Before measuring

    /** Tells while nothing is measured whether the room is quiet and the phone loud enough. */
    private fun watchBackground() {
        if (isDemo) return
        val ring = hub.ring
        val rate = hub.sampleRate
        val samples = FloatArray((0.5 * rate).toInt())
        loop.start(0.5) {
            ring.latest(samples)
            val levels = LevelMeter(rate).feed(samples).apply { sort() }
            val level = levels[levels.size / 2]
            val volume = readVolume()
            main.post {
                // 3 dB between on and off keep the line from flickering.
                isLoud = level > (if (isLoud) LOUD - 3 else LOUD)
                this.volume = volume
            }
        }
    }

    private fun readVolume(): Double {
        if (audio.isVolumeFixed) return 1.0
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / maxOf(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }

    // Saved rooms

    fun open(room: SavedRoom?) {
        if (isMeasuring) return
        openedID = room?.id
        comparedID = null
    }

    fun compare(room: SavedRoom?) { comparedID = room?.id }

    fun save(measurement: RoomMeasurement, name: String) {
        val room = SavedRoom(name, measurement)
        isSaveFailed = !store.add(room)
        if (isSaveFailed) return env.haptics.failure()
        // The comparison stays: the same result is still on the screen.
        openedID = room.id
        stage = Stage.Ready
        env.haptics.success()
        env.analytics.event("rt60_save")
    }

    fun delete(room: SavedRoom) {
        isDeleteFailed = !store.delete(room)
        if (isDeleteFailed) env.haptics.failure() else if (room.id == openedID) open(null)
    }

    // Demo

    private fun openDemoState() {
        if (hasOpenedDemo) return
        hasOpenedDemo = true
        val state = env.demoState
        when (state) {
            "measuring" -> measure(Method.SWEEP)
            "clap" -> measure(Method.CLAP)
            "result", "rough", "failed" -> loop.perform {
                val outcome = DemoRoom.outcome(state)
                main.post { stage = if (outcome is RoomFailure) Stage.Failed(outcome, Method.SWEEP) else Stage.Done(outcome as RoomMeasurement) }
            }
            "history", "saved", "target" -> loop.perform {
                val rooms = if (store.rooms.isEmpty()) DemoRoom.rooms() else emptyList()
                main.post {
                    rooms.forEach(store::add)
                    if (state == "history") return@post
                    open(store.rooms.firstOrNull())
                    if (state == "saved") compare(store.rooms.getOrNull(1))
                }
            }
        }
    }

    companion object {
        const val ENOUGH_VOLUME = 0.8
        /** Background noise in dBFS above which a phone can hardly measure. */
        private const val LOUD = -45f
    }
}

/** The microphone from now on, without a gap. */
private class RingSource(ring: SampleRing) : SoundSource {
    private val reader = RingReader(ring)
    private var lastSound = System.nanoTime()

    override fun next(): FloatArray? {
        if (reader.read() != 0L) return null
        val now = System.nanoTime()
        if (reader.count == 0) return if (now - lastSound > 1_500_000_000) null else FloatArray(0)
        lastSound = now
        return reader.first.copyOf(reader.count)
    }
}
