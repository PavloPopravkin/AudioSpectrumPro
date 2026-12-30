package com.croscor.audiospectrumpro.dsp

import kotlin.math.abs

/*
 * The vector operations of Accelerate that more than one tool needs. Every function takes a part of an array,
 * [from until to], so that a buffer can be larger than what is in it. Sums run in Double.
 */

fun FloatArray.mean(from: Int = 0, to: Int = size): Double {
    if (to <= from) return 0.0
    var sum = 0.0
    for (i in from until to) sum += this[i]
    return sum / (to - from)
}

/** `vDSP_measqv` */
fun FloatArray.meanSquare(from: Int = 0, to: Int = size): Double {
    if (to <= from) return 0.0
    var sum = 0.0
    for (i in from until to) sum += this[i].toDouble() * this[i]
    return sum / (to - from)
}

/** `vDSP.maximumMagnitude` */
fun FloatArray.peak(from: Int = 0, to: Int = size): Float {
    var peak = 0f
    for (i in from until to) peak = maxOf(peak, abs(this[i]))
    return peak
}

/** `vDSP_vintb`: moves every value towards [goal] by [share] of the way. */
fun FloatArray.moveTowards(goal: FloatArray, share: Float) {
    for (i in indices) this[i] += share * (goal[i] - this[i])
}

/**
 * `vDSP_conv` with positive strides, which is a correlation: `out[lag] = Σ signal[from + lag + i] * pattern[i]`
 * over the first [length] values of [pattern], for every lag that [out] has room for.
 */
fun correlate(signal: FloatArray, pattern: FloatArray, length: Int, out: FloatArray, from: Int = 0) {
    for (lag in out.indices) {
        val start = from + lag
        // Four sums side by side: one alone waits for itself in every step.
        var a = 0f; var b = 0f; var c = 0f; var d = 0f
        var i = 0
        while (i + 3 < length) {
            a += signal[start + i] * pattern[i]
            b += signal[start + i + 1] * pattern[i + 1]
            c += signal[start + i + 2] * pattern[i + 2]
            d += signal[start + i + 3] * pattern[i + 3]
            i += 4
        }
        while (i < length) { a += signal[start + i] * pattern[i]; i++ }
        out[lag] = a + b + c + d
    }
}
