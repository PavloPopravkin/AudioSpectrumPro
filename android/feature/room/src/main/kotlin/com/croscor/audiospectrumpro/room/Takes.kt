package com.croscor.audiospectrumpro.room

import kotlin.math.max

/** What a measurement is doing right now. */
internal enum class RoomStep { SILENCE, SWEEP, ARMED, FADE, COMPUTING }

/** One recording of a room. It is given the microphone sound piece by piece and knows when it has enough. */
internal interface RoomTake {
    val step: RoomStep
    /** Seconds until the end, null while that depends on the person. */
    val remaining: Double?
    val isComplete: Boolean
    val trace: LevelTrace
    fun feed(samples: FloatArray)
    fun analyse(): RoomOutcome
}

/** The picture of a take: levels every 10 ms. Nothing in it changes, a new one is made for every step. */
internal class LevelTrace(
    val levels: FloatArray = FloatArray(0),
    /** How many older levels were let go. */
    val dropped: Int = 0,
    /** Level of the quiet room. */
    val background: Float = LevelMeter.SILENCE,
    /** Seconds since the sweep began; the first level belongs to that moment. NaN = levels simply run through. */
    val sweepTime: Double = Double.NaN,
)

/**
 * Silence, the sweep, the room fading. The time is counted in recorded samples, on the clock of the speaker.
 * [silence] is the time before the sweep, in which the noise of the room is measured.
 */
internal class SweepTake(private val sweep: ExponentialSweep, private val rate: Double, private val silence: Double) : RoomTake {
    private val length = sweep.duration + DELAY + TAIL
    private val recording = FloatRow(((silence + length + 1) * rate).toInt())
    private val meter = LevelMeter(rate)
    private val quietLevels = FloatRow()
    private val levels = FloatRow()

    override var trace = LevelTrace()
        private set

    private val time get() = recording.size / rate - silence

    override val step get() = if (time < 0) RoomStep.SILENCE else if (time < sweep.duration) RoomStep.SWEEP else RoomStep.FADE
    override val remaining get() = max(0.0, length - time)
    override val isComplete get() = time >= length

    override fun feed(samples: FloatArray) {
        val wasSilent = time < 0
        recording.add(samples)
        (if (wasSilent) quietLevels else levels).add(meter.feed(samples))
        trace = LevelTrace(
            levels.toArray(), background = quietLevels.medianOfLast(50) ?: LevelMeter.SILENCE,
            sweepTime = if (time >= 0) time else Double.NaN,
        )
    }

    override fun analyse() = RoomAnalysis.sweep(recording.toArray(), sweep, rate)

    companion object {
        const val TAIL = 3.0
        /** Longest way from the speaker to the recording that is allowed for. */
        private const val DELAY = 0.3
    }
}

/** Waits for a clap, a balloon or the end of a loud noise, then records how it dies away. */
internal class ClapTake(private val rate: Double) : RoomTake {
    private val recording = FloatRow((3 * rate).toInt())
    private val levels = FloatRow()
    private val shown = FloatRow()
    private var dropped = 0
    private var background = LevelMeter.SILENCE
    private var meter = LevelMeter(rate)
    private var ignored = (SETTLING / LevelMeter.BLOCK).toInt()
    /** Index into [levels], -1 before the clap. The same for [decayStart]. */
    private var caught = -1
    private var decayStart = 0
    private var loudest = LevelMeter.SILENCE

    override var trace = LevelTrace()
        private set

    private val fadeTime get() = (levels.size - decayStart) * LevelMeter.BLOCK

    override val step get() = when {
        caught >= 0 -> RoomStep.FADE
        ignored > 0 || levels.size < 50 -> RoomStep.SILENCE
        else -> RoomStep.ARMED
    }
    override val remaining get() = if (caught < 0) null else max(0.0, TAIL - fadeTime)
    override val isComplete get() =
        caught >= 0 && (fadeTime >= TAIL || (levels.size - caught) * LevelMeter.BLOCK > LONGEST_NOISE + TAIL)

    override fun feed(samples: FloatArray) {
        val new = meter.feed(samples)
        shown.add(new)
        val old = max(0, shown.size - SHOWN)
        shown.removeFirst(old)
        dropped += old
        if (ignored > 0) {
            ignored = max(0, ignored - new.size)
            if (ignored == 0) meter = LevelMeter(rate)
        } else {
            recording.add(samples)
            for (level in new) judge(level)
            if (caught < 0) forget()
        }
        trace = LevelTrace(shown.toArray(), dropped, background)
    }

    private fun judge(level: Float) {
        levels.add(level)
        if (caught < 0) {
            if (step != RoomStep.ARMED || level < background + RISE) {
                background = levels.medianOfLast(100) ?: LevelMeter.SILENCE
                return
            }
            caught = levels.size - 1
        }
        loudest = max(loudest, level)
        if (level >= loudest - FADING) decayStart = levels.size - 1
    }

    /** While nothing happens only the last second is kept. */
    private fun forget() {
        val old = levels.size - 100
        if (old <= 100) return
        levels.removeFirst(old)
        recording.removeFirst(old * meter.blockLength)
    }

    override fun analyse() = RoomAnalysis.clap(recording.toArray(), decayStart * meter.blockLength, rate)

    companion object {
        /** How far a clap has to stand above the quiet room, dB. */
        const val RISE = 25f
        const val TAIL = 4.0
        /** The finger that started the measurement must not count as a clap. */
        private const val SETTLING = 0.5
        /** A steady noise may go on this long before it is switched off. */
        private const val LONGEST_NOISE = 15.0
        /** Below its loudest moment by this much the sound counts as fading. */
        private const val FADING = 6f
        /** Levels in the picture: six seconds. */
        private const val SHOWN = 600
    }
}
