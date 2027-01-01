package com.croscor.audiospectrumpro.spectrum

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.audio.AnalysisLoop
import com.croscor.audiospectrumpro.audio.isPlaying
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.ui.AppEnvironment
import kotlin.math.log10
import kotlin.math.max
import kotlin.reflect.KProperty
import kotlinx.coroutines.delay

/** A curve that was kept to compare the live one with. */
internal class SpectrumReference(val line: FloatArray, val bands: FloatArray)

/** The numbers of the large readout. [difference] is the one to the reference. */
internal data class SpectrumReading(val hz: Double, val level: Double, val difference: Double?, val isCursor: Boolean)

/** What the chart has to know besides the newest [SpectrumFrame]. It changes a few times a second at most. */
internal data class PlotLook(
    val mode: SpectrumMode,
    val range: SpectrumRange = SpectrumRange.AUTOMATIC,
    val gain: Double = 0.0,
    val isTilted: Boolean = false,
    /** Enlargement of the wave, 0 = automatic. */
    val scopeHeight: Double = 0.0,
    val showsHold: Boolean = false,
    val reference: SpectrumReference? = null,
    val cursor: Double? = null,
    val labels: List<SpectrumPeak> = emptyList(),
    val strongest: Double? = null,
    val tone: Double? = null,
)

internal class SpectrumModel(private val env: AppEnvironment) {
    private val hub = env.hub
    private val settings = env.settings
    private val main = Handler(Looper.getMainLooper())

    val frame = LiveBox(SpectrumFrame())
    val hasPicture get() = frame.value.began != 0L
    private val options = LiveBox(SpectrumOptions())
    private val loop = AnalysisLoop("spectrum")
    private var engine: SpectrumEngine? = null
    private var engineCapture = 0
    private var stoppedAt = 0L

    /** A state that was asked for, for a picture, is not remembered. */
    private val storedMode: MutableState<SpectrumMode> =
        SpectrumMode.entries.firstOrNull { it.name.equals(env.demoState, ignoreCase = true) }?.let { mutableStateOf(it) }
            ?: settings.spectrumMode.choice()
    var mode: SpectrumMode
        get() = storedMode.value
        set(new) {
            if (new == storedMode.value) return
            storedMode.value = new
            env.analytics.event("spectrum_mode", mapOf("mode" to new.name.lowercase()))
        }

    var isFrozen by mutableStateOf(false)
        private set
    var reference by mutableStateOf<SpectrumReference?>(null)
        private set

    /** Hz. Stays where it was put until it is removed. */
    var cursor by mutableStateOf<Double?>(null)
    var isAdviceOpen by mutableStateOf(false)

    var isSlow by Told(settings.spectrumSlow)
    var holdsPeaks by Told(settings.spectrumHold)
    var isTilted by Told(settings.spectrumTilt)
    var gain by Told(settings.spectrumGain)
    var range: SpectrumRange by settings.spectrumRange.choice<SpectrumRange>()
    var scopeTime by Told(settings.scopeTime)
    var scopeHeight by settings.scopeHeight

    /** Every new one counts, also when it says the same: the level under a still cursor moves on. */
    var summary by mutableStateOf(SpectrumSummary(), neverEqualPolicy())
        private set

    /** The same once a second, for TalkBack. */
    var spoken by mutableStateOf<SpectrumReading?>(null)
        private set
    private var spokenAt = 0L

    init { tellOptions() }

    /** A setting that the analysis has to know at once. */
    private inner class Told<T>(private val state: MutableState<T>) {
        operator fun getValue(owner: Any?, property: KProperty<*>): T = state.value
        operator fun setValue(owner: Any?, property: KProperty<*>, new: T) {
            state.value = new
            tellOptions()
        }
    }

    private fun tellOptions() {
        options.value = SpectrumOptions(isSlow, holdsPeaks, isFrozen, gain, isTilted, scopeTime)
    }

    // Analysis

    fun start() {
        // A turn of the phone stops and starts within a moment. The averages and the held peaks outlive that.
        val kept = engine?.takeIf {
            engineCapture == hub.capture && it.sampleRate == hub.sampleRate && System.nanoTime() - stoppedAt < 2_000_000_000
        }
        val engine = kept ?: SpectrumEngine(hub.ring, hub.sampleRate, options, frame) { summary ->
            main.post { receive(summary) }
        }
        this.engine = engine
        engineCapture = hub.capture
        loop.start(1.0 / 60, engine::tick)
    }

    fun stop() {
        loop.stop()
        stoppedAt = System.nanoTime()
    }

    private fun receive(new: SpectrumSummary, isLast: Boolean = false) {
        if (isFrozen && !isLast) return
        // The app's own test tone is steady too, but nothing howls.
        summary = if (hub.isPlaying) new.copy(feedback = null) else new
        val now = System.nanoTime()
        if (now - spokenAt > 1_000_000_000 || isLast) {
            spoken = reading()
            spokenAt = now
        }
    }

    // Actions

    fun toggleFreeze() {
        isFrozen = !isFrozen
        tellOptions()
        if (!isFrozen) return
        env.analytics.event("spectrum_freeze")
        // The last beat may still be running: ask for the words that belong to the picture that stays.
        val engine = engine ?: return
        loop.perform { engine.lastSummary()?.let { main.post { receive(it, isLast = true) } } }
    }

    fun toggleCompare() {
        if (reference != null) {
            reference = null
            return
        }
        // Before the first picture there is only silence to keep.
        if (!hasPicture) return
        val frame = frame.value
        reference = if (isFrozen) SpectrumReference(frame.line, frame.bands) else SpectrumReference(frame.average, frame.bandAverage)
        env.analytics.event("spectrum_compare")
    }

    fun openAdvice() {
        isAdviceOpen = true
        env.analytics.event("spectrum_advice")
    }

    /** Puts the cursor on a frequency chosen from a list. */
    fun show(hz: Double) {
        if (mode == SpectrumMode.SCOPE) mode = SpectrumMode.SPECTRUM
        cursor = hz
    }

    /** An entry of the advice wanders a little while it is listened to, the cursor does not. */
    fun isShown(hz: Double): Boolean = mode != SpectrumMode.SCOPE && cursor?.let { octaves(it, hz) < 1.0 / 24 } == true

    // Reading

    /** The cursor, or the strongest tone when there is none. A composable that calls this follows it 8 times a second. */
    fun reading(): SpectrumReading? {
        val summary = summary
        val frame = frame.value
        if (!hasPicture) return null
        val cursor = cursor
        return when (mode) {
            SpectrumMode.SPECTRUM -> (cursor ?: summary.strongest?.hz)?.let { hz ->
                val level = SpectrumFrame.level(frame.line, hz).toDouble()
                SpectrumReading(hz, level + gain, reference?.let { level - SpectrumFrame.level(it.line, hz) }, cursor != null)
            }
            SpectrumMode.BARS -> (cursor?.let(ThirdOctave::index) ?: summary.loudestBand)?.let { band ->
                val level = frame.bands[band].toDouble()
                SpectrumReading(ThirdOctave.nominal(band), level + gain, reference?.let { level - it.bands[band] }, cursor != null)
            }
            SpectrumMode.SCOPE -> summary.tone?.let { tone ->
                SpectrumReading(tone, 20 * log10(max(frame.wave.peak, 1e-6f).toDouble()), null, isCursor = false)
            }
        }
    }

    val look: PlotLook
        get() = PlotLook(mode, range, gain, isTilted && mode == SpectrumMode.SPECTRUM, scopeHeight, holdsPeaks, reference, cursor,
            if (isFrozen) summary.peaks else emptyList(), summary.strongest?.hz, summary.tone)

    // Pictures without taps

    private var hasShownDemoState = false

    suspend fun showDemoState() {
        if (hasShownDemoState || env.demoState == null) return
        delay(1_300)
        while (!hasPicture) delay(100)
        hasShownDemoState = true
        when (env.demoState) {
            "frozen" -> { cursor = 162.0; toggleFreeze() }
            "compare" -> { cursor = 162.0; toggleCompare() }
            "advice" -> { delay(700); openAdvice() }
        }
    }
}
