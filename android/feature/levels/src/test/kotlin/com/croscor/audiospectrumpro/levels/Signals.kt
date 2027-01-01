package com.croscor.audiospectrumpro.levels

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** A sine; [peak] in dBFS as in EBU documents, where a full-scale sine is 0. */
internal fun sine(hz: Double, peak: Double, seconds: Double, rate: Double = 48_000.0, phase: Double = 0.0): FloatArray {
    val amplitude = 10.0.pow(peak / 20)
    return FloatArray((seconds * rate).toInt()) { (amplitude * sin(2 * PI * hz * it / rate + phase)).toFloat() }
}

internal fun silence(frames: Int) = FloatArray(frames)

/** Fades in over the first 2000 samples, because a sudden start really does make a higher peak. */
internal fun FloatArray.fadedIn() = FloatArray(size) { this[it] * minOf(it / 2_000f, 1f) }

/** In pieces of an odd size, as the microphone brings them. */
internal fun StreamMeter<*>.hear(samples: FloatArray, piece: Int = 1_237) {
    for (start in samples.indices step piece) process(samples.copyOfRange(start, minOf(start + piece, samples.size)))
}
