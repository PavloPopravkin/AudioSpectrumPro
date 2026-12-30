package com.croscor.audiospectrumpro.room

import java.util.Date

/** Where a take gets its sound from. */
internal fun interface SoundSource {
    /** What arrived since the last call; null once the recording has a hole or stopped. */
    fun next(): FloatArray?
}

/** A made-up hall for the emulator and store screenshots. Its sound goes through the same analysis as a real one. */
internal object DemoRoom {
    private val hall = listOf(125.0 to 1.5, 250.0 to 1.38, 500.0 to 1.2, 1_000.0 to 1.08, 2_000.0 to 1.0, 4_000.0 to 0.84, 8_000.0 to 0.6)
    private val studio = listOf(125.0 to 0.5, 250.0 to 0.42, 500.0 to 0.34, 1_000.0 to 0.3, 2_000.0 to 0.29, 4_000.0 to 0.27, 8_000.0 to 0.24)
    private val church = listOf(125.0 to 3.1, 250.0 to 2.9, 500.0 to 2.7, 1_000.0 to 2.4, 2_000.0 to 2.0, 4_000.0 to 1.5, 8_000.0 to 0.9)

    /** Plays a recording [speed] times faster than it would come from a microphone. */
    private class Player(private val sound: FloatArray, private val rate: Double, private val speed: Double) : SoundSource {
        private var position = 0
        private var start = 0L

        override fun next(): FloatArray? {
            if (start == 0L) start = System.nanoTime()
            val end = minOf(sound.size, ((System.nanoTime() - start) / 1e9 * speed * rate).toInt())
            if (end <= position) return if (position < sound.size) FloatArray(0) else null
            return sound.copyOfRange(position, end).also { position = end }
        }
    }

    fun source(method: RoomMeasurement.Method, sweep: ExponentialSweep, silence: Double, rate: Double): SoundSource {
        val room = SyntheticRoom(hall, rate)
        return if (method == RoomMeasurement.Method.SWEEP) Player(room.recording(sweep, silence, noise = -72.0), rate, 2.5)
        else Player(room.clap(after = 4.0, noise = -85.0), rate, 1.0)
    }

    fun outcome(state: String?) = measure(hall, if (state == "rough") -47.0 else if (state == "failed") -24.0 else -72.0)

    /** The oldest first. */
    fun rooms(): List<SavedRoom> = listOf(Triple("Control room", studio, 9.2), Triple("St. Mary's", church, 2.1), Triple("Main hall", hall, 0.0))
        .mapNotNull { (name, times, age) ->
            val measurement = measure(times, -72.0) as? RoomMeasurement ?: return@mapNotNull null
            SavedRoom(name, measurement.copy(date = Date(measurement.date.time - (age * 86_400_000).toLong())))
        }

    private fun measure(times: List<Pair<Double, Double>>, noise: Double): RoomOutcome {
        val sweep = ExponentialSweep()
        return RoomAnalysis.sweep(SyntheticRoom(times).recording(sweep, noise = noise), sweep, 48_000.0)
    }
}
