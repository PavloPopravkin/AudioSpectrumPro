package com.croscor.audiospectrumpro.dsp

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** A made-up room for emulators, tests and store pictures, which have no microphone. */
class DemoSignal(private val sound: Sound) {
    enum class Sound { MUSIC, HOWL, TONE, GUITAR, QUIET }

    private var written = 0L
    private var noise = -0x61c8864680b583ebL      // 0x9E3779B97F4A7C15
    private var pink0 = 0f
    private var pink1 = 0f
    private var pink2 = 0f

    /** The next [count] samples. */
    fun fill(out: FloatArray, count: Int = out.size, sampleRate: Double) {
        for (i in 0 until count) out[i] = sample((written + i) / sampleRate)
        written += count
    }

    private fun sample(t: Double): Float {
        noise = noise xor (noise shl 13)
        noise = noise xor (noise ushr 7)
        noise = noise xor (noise shl 17)
        val white = noise.toFloat() / Long.MAX_VALUE.toFloat()
        pink0 = 0.99765f * pink0 + white * 0.0990460f
        pink1 = 0.96300f * pink1 + white * 0.2965164f
        pink2 = 0.57000f * pink2 + white * 1.0526913f
        val bed = (pink0 + pink1 + pink2 + white * 0.1848f) * 0.12f
        fun tone(hz: Double, amplitude: Double) = (amplitude * sin(2 * PI * hz * t)).toFloat()
        return when (sound) {
            Sound.TONE -> tone(1_000.0, 0.25) + bed * 0.01f
            Sound.GUITAR -> {
                // Low E a little flat, with the strong overtones of a real string.
                val f = 82.41 * 2.0.pow(-7.0 / 1200)
                tone(f, 0.05) + tone(2 * f, 0.09) + tone(3 * f, 0.06) + tone(4 * f, 0.03) + bed * 0.01f
            }
            Sound.QUIET -> bed * 0.004f
            Sound.MUSIC, Sound.HOWL -> {
                // A band in a small hall: beat, a boomy 160 Hz, a harsh 2.5 kHz. The harshness wavers like an instrument;
                // in HOWL it stands still, as a loudspeaker does that begins to feed back.
                val beat = maxOf(0.0, 1 - (t * 2) % 1.0 * 2.2).pow(2)
                val swell = 0.75 + 0.25 * sin(2 * PI * 0.31 * t)
                val harsh = if (sound == Sound.HOWL) tone(2_510.0, 0.05)
                    else (0.022 * sin(2 * PI * 2_510 * t + 2.6 * sin(2 * PI * 5.3 * t))).toFloat()
                bed * (0.22 + 0.30 * beat).toFloat() + tone(55.0, 0.10 * beat) + tone(162.0, 0.075 * swell) +
                    tone(440.0, 0.020 * swell) + harsh
            }
        }
    }
}
