package com.croscor.audiospectrumpro.room

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10

/** Level of the sound every 10 ms in dBFS, without the rumble below 200 Hz that a room is always full of. */
internal class LevelMeter(rate: Double) {
    val blockLength = maxOf(1, (rate * BLOCK).toInt())
    private val keep = 1 - exp(-2 * PI * 200 / rate)
    private var lowEnd = 0.0
    private var sum = 0.0
    private var count = 0

    /** Levels of the blocks that [samples] complete. */
    fun feed(samples: FloatArray): FloatArray {
        val levels = FloatArray((count + samples.size) / blockLength)
        var done = 0
        for (sample in samples) {
            lowEnd += keep * (sample - lowEnd)
            val rest = sample - lowEnd
            sum += rest * rest
            if (++count == blockLength) {
                levels[done++] = maxOf(SILENCE, (10 * log10(sum / count + 1e-12)).toFloat())
                sum = 0.0
                count = 0
            }
        }
        return levels
    }

    companion object {
        const val BLOCK = 0.01
        const val SILENCE = -120f
    }
}

/** Numbers that come one after another: more at the end, the oldest let go. */
internal class FloatRow(capacity: Int = 1_024) {
    private var values = FloatArray(capacity)
    var size = 0
        private set

    fun add(new: FloatArray) {
        if (size + new.size > values.size) values = values.copyOf(maxOf(2 * values.size, size + new.size))
        new.copyInto(values, size)
        size += new.size
    }

    fun add(value: Float) {
        if (size == values.size) values = values.copyOf(2 * size)
        values[size++] = value
    }

    fun removeFirst(count: Int) {
        values.copyInto(values, 0, count, size)
        size -= count
    }

    fun toArray() = values.copyOf(size)

    /** The value in the middle of the last [count] ones, or null if there are none. */
    fun medianOfLast(count: Int): Float? {
        if (size == 0) return null
        val part = values.copyOfRange(maxOf(0, size - count), size).apply { sort() }
        return part[part.size / 2]
    }
}
