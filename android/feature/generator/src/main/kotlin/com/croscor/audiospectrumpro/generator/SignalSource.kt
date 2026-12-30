package com.croscor.audiospectrumpro.generator

import com.croscor.audiospectrumpro.dsp.Fade
import com.croscor.audiospectrumpro.dsp.OutputSlot
import com.croscor.audiospectrumpro.dsp.OutputSource
import kotlin.math.exp
import kotlin.math.pow

/** Which speakers play. Opposite = the right one upside down: if a pair then sounds fuller, one cable is swapped. */
internal enum class SignalOutput(val left: Double, val right: Double) {
    BOTH(1.0, 1.0), LEFT(1.0, 0.0), RIGHT(0.0, 1.0), OPPOSITE(1.0, -1.0)
}

/** Plays a core with a level, a side and a frequency that can change while it sounds, and without a click at either end. */
internal class SignalSource(private val core: SignalCore, settings: Settings) : OutputSource {
    /** [level] in dB relative to a full-scale sine (AES17). */
    class Settings(val frequency: Double = 1_000.0, val level: Double = -20.0, val output: SignalOutput = SignalOutput.BOTH)

    /** A new object for every change, so the audio thread never sees half of one and never waits. */
    @Volatile var settings = settings
    @Volatile private var isFinishing = false

    // Only the audio thread touches these.
    private val mono = FloatArray(OutputSlot.MAX_FRAMES)
    private var gainLeft = Double.NaN
    private var gainRight = Double.NaN
    private val fade = Fade()

    override fun finish() { isFinishing = true }

    override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double): Boolean {
        val isOpen = !isFinishing
        val wanted = settings
        if (!isOpen && fade.isClosed) return false
        if (frames > mono.size || !core.fill(mono, frames, sampleRate, wanted.frequency)) return false
        val amplitude = 10.0.pow(wanted.level / 20)
        val goalLeft = amplitude * wanted.output.left
        val goalRight = amplitude * wanted.output.right
        if (gainLeft.isNaN()) { gainLeft = goalLeft; gainRight = goalRight }
        val glide = 1 - exp(-1 / (0.02 * sampleRate))
        for (i in 0 until frames) {
            gainLeft += glide * (goalLeft - gainLeft)
            gainRight += glide * (goalRight - gainRight)
            val sample = mono[i] * fade.next(isOpen, sampleRate)
            left[i] = (sample * gainLeft).coerceIn(-1.0, 1.0).toFloat()
            right[i] = (sample * gainRight).coerceIn(-1.0, 1.0).toFloat()
        }
        return true
    }
}
