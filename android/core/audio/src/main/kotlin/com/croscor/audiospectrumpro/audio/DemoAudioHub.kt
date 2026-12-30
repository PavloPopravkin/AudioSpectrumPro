package com.croscor.audiospectrumpro.audio

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.OutputSlot
import com.croscor.audiospectrumpro.dsp.OutputSource
import com.croscor.audiospectrumpro.dsp.SampleRing

/**
 * A room that is made up, for emulators, tests and store pictures. What the app plays goes nowhere, but takes its time.
 *
 * With [isLive] off, time stands still: the ring holds the same four seconds in every run, so a test gets the same
 * picture every time. [advance] moves such a hub on by hand.
 */
class DemoAudioHub(val sound: DemoSignal.Sound = DemoSignal.Sound.MUSIC, private val isLive: Boolean = true) : AudioHub {
    override var phase by mutableStateOf(AudioHub.Phase.IDLE)
    override var route by mutableStateOf(AudioRoute(input = "Demo", inputID = "demo", output = "Demo"))
    override var playing by mutableStateOf<Player?>(null)
        private set
    override var capture by mutableIntStateOf(0)
        private set
    override val ring = SampleRing(RING_FRAMES)
    override val sampleRate = 48_000.0
    override val channels = 1

    private val signal = DemoSignal(sound)
    private val slot = OutputSlot()
    private val loop = AnalysisLoop("demo sound")
    private val main = Handler(Looper.getMainLooper())
    private val left = FloatArray(OutputSlot.MAX_FRAMES)
    private val right = FloatArray(OutputSlot.MAX_FRAMES)
    private var clock = 0L
    /** Read on the thread of the loop. */
    @Volatile private var isListening = false

    override fun start() {
        if (phase == AudioHub.Phase.LISTENING) return
        // Fill the past first, so that the very first frame already shows a full picture.
        listen(4 * sampleRate.toInt())
        isListening = true
        capture++
        phase = AudioHub.Phase.LISTENING
        run()
    }

    override fun stop() {
        isListening = false
        phase = AudioHub.Phase.IDLE
        run()
    }

    override fun play(source: OutputSource, by: Player) {
        slot.put(source)
        playing = by
        run()
    }

    override fun stopPlaying() = slot.put(null)

    /** The next [frames] of the made-up room and of what plays. */
    fun advance(frames: Int) {
        if (isListening) listen(frames)
        var rest = frames
        while (rest > 0 && slot.isActive) {
            val part = minOf(rest, left.size)
            slot.render(left, right, part, sampleRate)
            rest -= part
        }
        if (!slot.isActive) main.post { if (!slot.isActive && playing != null) { playing = null; run() } }
    }

    /** Both threads can come here: the main one with the past, the loop with the present. */
    @Synchronized private fun listen(frames: Int) {
        val samples = FloatArray(frames)
        signal.fill(samples, sampleRate = sampleRate)
        ring.write(samples)
    }

    private fun run() {
        if (!isLive || (phase == AudioHub.Phase.LISTENING || playing != null) == loop.isRunning) return
        if (loop.isRunning) return loop.stop()
        clock = System.nanoTime()
        loop.start(0.01) {
            val due = ((System.nanoTime() - clock) * 1e-9 * sampleRate).toInt().coerceAtMost(OutputSlot.MAX_FRAMES)
            clock = if (due == OutputSlot.MAX_FRAMES) System.nanoTime() else clock + (due / sampleRate * 1e9).toLong()
            advance(due)
        }
    }
}
