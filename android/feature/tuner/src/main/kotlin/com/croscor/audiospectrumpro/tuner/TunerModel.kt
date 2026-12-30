package com.croscor.audiospectrumpro.tuner

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AnalysisLoop
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.dsp.SampleRing
import com.croscor.audiospectrumpro.ui.AppEnvironment
import kotlin.math.pow

/** What the tuner shows and what was chosen. Main thread. */
internal class TunerModel(private val env: AppEnvironment) {
    private val hub = env.hub
    private val settings = env.settings

    /** Eight times a second at most, at once when the note or the verdict changes. */
    var reading by mutableStateOf<TunerFrame?>(null)
        private set
    /** Positions of the strings that are in tune. */
    var tuned by mutableStateOf(emptySet<Int>())
        private set
    /** The note chosen by a tap. */
    var locked by mutableStateOf<Int?>(null)
        private set
    /** The note that sounds from the phone. */
    var playing by mutableStateOf<Int?>(null)
        private set

    /** The note whose key is lit. */
    val lit by derivedStateOf { playing ?: reading?.target }

    /** The newest frame for the needle. */
    val live = LiveBox<TunerFrame?>(null)

    private val analyzer = TunerAnalyzer(hub.ring, live, if (env.demoState == "intune") 2.0.pow(7.3 / 1200) else 1.0, ::show)
    private var hasPraised = false
    private var tone: StringTone? = null

    // Choices

    /** The made-up guitar gets its instrument, until another one is chosen. */
    private var isDemoGuitar by mutableStateOf((hub as? DemoAudioHub)?.sound == DemoSignal.Sound.GUITAR)

    val instrument: TunerInstrument get() {
        val chosen = TunerInstrument.of(settings.tunerInstrument.value) ?: TunerInstrument.CHROMATIC
        return if (isDemoGuitar && chosen == TunerInstrument.CHROMATIC) TunerInstrument.GUITAR else chosen
    }

    /** Null in the chromatic mode. */
    val tuning get() = instrument.tunings.let { if (it.isEmpty()) null else it[settings.tunerTuning.value.coerceIn(it.indices)] }

    var capo
        get() = settings.tunerCapo.value
        set(new) { settings.tunerCapo.value = new; changed() }

    /** Of the loudness, in dB. */
    var gate
        get() = settings.tunerNoiseGate.value
        set(new) { settings.tunerNoiseGate.value = new; analyzer.setGate(gate) }

    /** The notes of the strings as they sound. */
    val strings: List<Int> get() {
        val raised = if (instrument.takesCapo) capo else 0
        return tuning?.strings.orEmpty().map { it + raised }
    }

    val usesFlats get() = tuning?.usesFlats ?: false

    /** Concert pitch. It is set in several places of the app, so the screen brings it here. */
    var a4 = settings.a4.value
        set(new) { if (new != field) { field = new; changed() } }

    fun frequency(note: Int) = Pitch.frequency(note, settings.a4.value)

    init {
        analyzer.setGate(gate)
        changed()
    }

    fun choose(new: TunerInstrument) {
        if (new == instrument) return
        isDemoGuitar = false
        settings.tunerInstrument.value = new.key
        settings.tunerTuning.value = 0
        env.analytics.event("tuner_instrument", mapOf("instrument" to new.key))
        changed()
    }

    fun chooseTuning(index: Int) {
        if (index == settings.tunerTuning.value) return
        settings.tunerTuning.value = index
        changed()
    }

    /** Everything that was measured belongs to other notes now. */
    private fun changed() {
        release()
        reading = null
        tuned = emptySet()
        hasPraised = false
        analyzer.set(strings, a4)
    }

    // Listening

    fun start() = analyzer.start(hub.sampleRate)

    fun stop() {
        analyzer.stop()
        silence()
        reading = null
    }

    private fun show(frame: TunerFrame?, tuned: Set<Int>) {
        if (!analyzer.isRunning) return
        if (frame?.isInTune == true && reading?.isInTune != true) env.haptics.success()
        this.tuned = tuned
        reading = frame
        if (isAllTuned && !hasPraised) {
            hasPraised = true
            env.goodMoment()
        }
    }

    val isAllTuned get() = strings.let { it.isNotEmpty() && tuned.size == it.toSet().size }

    // Reference tone

    /** First tap: the note sounds and the tuner waits for it. Second tap: back to the nearest string. */
    fun tap(note: Int) {
        if (note == locked) return release()
        env.haptics.press()
        env.analytics.event("tuner_tone")
        locked = note
        analyzer.lock(note)
        playing = note
        reading = null
        // The microphone hears the phone itself: nothing is judged until the tone is over.
        analyzer.setDeaf(true)
        tone = StringTone(frequency(note)).also { hub.play(it, Player.TUNER) }
    }

    private fun release() {
        if (locked == null) return
        locked = null
        analyzer.lock(null)
        silence()
    }

    /** Ends only its own tone: the generator may be playing for another purpose. */
    private fun silence() {
        tone?.finish()
        playing = null
    }

    /** The loudspeaker has played the last of the tone, which is later than the tone was made. */
    fun toneEnded() {
        if (tone == null) return
        tone = null
        playing = null
        analyzer.setDeaf(false)
    }

    companion object {
        val GATES = -70.0..-20.0
        val CAPOS = 0..9
    }
}

/**
 * The background half of the tuner: takes windows from the ring forty times a second and judges them. [live] gets every
 * answer, [onFrame] on the main thread only what a person can read.
 */
internal class TunerAnalyzer(
    private val ring: SampleRing,
    private val live: LiveBox<TunerFrame?>,
    /** Shows the flat string of the demo as tuned. */
    private val demoShift: Double,
    private val onFrame: (TunerFrame?, Set<Int>) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val loop = AnalysisLoop("tuner")
    val isRunning get() = loop.isRunning

    // Everything below is used only on the thread of the loop.
    private var detector: PitchDetector? = null
    private var tracker = PitchTracker()
    private val judge = TuningJudge()
    private var window = FloatArray(0)
    private var rate = 48_000.0
    private var deafUntil = Double.NEGATIVE_INFINITY
    private var shown: TunerFrame? = null
    private var shownAt = Double.NEGATIVE_INFINITY

    fun setGate(gate: Double) = loop.perform { tracker.gate = gate }

    /** Deaf while the phone plays the note itself, and until that sound has left the window. */
    fun setDeaf(isDeaf: Boolean) = loop.perform {
        deafUntil = if (isDeaf) Double.POSITIVE_INFINITY else ring.end / rate + 0.35
        forget()
    }

    fun set(strings: List<Int>, a4: Double) = loop.perform {
        judge.strings = strings
        judge.a4 = a4
        judge.reset()
        forget()
        tune()
    }

    fun lock(note: Int?) = loop.perform { judge.locked = note }

    fun start(sampleRate: Double) {
        loop.perform {
            rate = sampleRate
            // Times are counted in samples: they mean nothing at another rate.
            deafUntil = Double.NEGATIVE_INFINITY
            forget()
            tune()
        }
        loop.start(0.025, ::step)
    }

    fun stop() {
        loop.stop()
        loop.perform { live.value = null }
    }

    /** The note that was heard does not belong to what comes now. Strings that are done stay done. */
    private fun forget() {
        tracker = PitchTracker(tracker.gate)
        judge.startOver()
        live.value = null
        show(null, 0.0)
    }

    /** A window for the lowest string with a fourth of slack below it: a new string starts loose. */
    private fun tune() {
        val lowest = judge.strings.minOrNull()?.let { Pitch.frequency(it - 5, judge.a4) } ?: 27.0
        detector = PitchDetector(rate, maxOf(lowest, 27.0)).also { window = FloatArray(it.frameLength) }
    }

    private fun step() {
        val detector = detector ?: return
        val time = ring.latest(window) / rate
        val reading = if (time > deafUntil) tracker.add(detector.detect(window).shifted(), time) else null
        // After silence the next sound starts afresh.
        if (reading == null) judge.startOver()
        val frame = reading?.let { judge.judge(it, time) }
        live.value = frame
        if (frame?.look != shown?.look || (time - shownAt > 0.125 && frame != shown)) show(frame, time)
    }

    private fun PitchFrame.shifted() = if (demoShift == 1.0) this else copy(frequency = frequency?.times(demoShift))

    /** What must not wait when it changes. */
    private val TunerFrame.look get() = (target shl 3) + (if (isInTune) 4 else 0) + (if (isClose) 2 else 0) + (if (isHeld) 1 else 0)

    private fun show(frame: TunerFrame?, time: Double) {
        shown = frame
        shownAt = time
        val tuned = judge.tuned
        main.post { onFrame(frame, tuned) }
    }
}
