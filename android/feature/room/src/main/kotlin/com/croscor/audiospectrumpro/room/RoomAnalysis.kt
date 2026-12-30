package com.croscor.audiospectrumpro.room

import com.croscor.audiospectrumpro.dsp.peak
import java.util.Date
import kotlin.math.sqrt

/** What comes out of a take. */
internal sealed interface RoomOutcome

/** One finished measurement of a room. */
internal data class RoomMeasurement(
    val method: Method,
    val date: Date,
    val bands: List<BandDecay>,
    /** The microphone was driven into its limit. */
    val isOverloaded: Boolean,
) : RoomOutcome {
    enum class Method { SWEEP, CLAP }

    /** The usual single number is the average of 500 Hz and 1 kHz. */
    private val middle get() = bands.filter { it.hz == 500.0 || it.hz == 1_000.0 }
    val seconds: Double? get() = middle.mapNotNull { it.seconds }.takeIf { it.isNotEmpty() }?.average()

    /** Standard deviation of [seconds]: another place in the room gives a time about this far away. */
    val deviation: Double? get() = middle.mapNotNull { it.deviation }.takeIf { it.isNotEmpty() }?.let { parts -> sqrt(parts.sumOf { it * it }) / parts.size }

    val isReliable get() = !isOverloaded && middle.size == 2 && middle.all { it.seconds != null && !it.isRough }

    /** How many times longer the low notes ring than the middle. */
    val bassRatio: Double? get() {
        val low = bands.firstOrNull { it.hz == 250.0 }?.seconds ?: return null
        return low / (seconds ?: return null)
    }
}

internal sealed interface RoomFailure : RoomOutcome {
    /** The sweep is not in the recording. */
    data object NotHeard : RoomFailure
    data class TooQuiet(val band: BandDecay) : RoomFailure
    data object NotStraight : RoomFailure
}

internal object RoomAnalysis {
    private val bands = listOf(125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0).map(::OctaveBand)
    /** The direct sound beside the microphone is much louder than the room and says nothing about it. */
    private const val DIRECT_SOUND = 0.01

    fun sweep(recording: FloatArray, sweep: ExponentialSweep, rate: Double): RoomOutcome {
        val response = ImpulseResponse.of(recording, sweep, rate) ?: return RoomFailure.NotHeard
        val decays = bands.filter { it.low >= sweep.low && it.high <= sweep.high }.mapNotNull { band ->
            // High notes are played last, so their response is known for a shorter time than that of low ones.
            val end = response.samples.size - (sweep.timeOf(2 * band.hz) * rate).toInt()
            decayOf(response.samples, response.onset, end, band, rate)
        }
        return judge(decays, RoomMeasurement.Method.SWEEP, recording)
    }

    fun clap(recording: FloatArray, decayStart: Int, rate: Double): RoomOutcome {
        val decays = bands.filter { it.high <= 0.45 * rate }.mapNotNull { decayOf(recording, decayStart, recording.size, it, rate) }
        return judge(decays, RoomMeasurement.Method.CLAP, recording)
    }

    private fun decayOf(samples: FloatArray, start: Int, end: Int, band: OctaveBand, rate: Double): BandDecay? {
        val skipped = (DIRECT_SOUND * rate).toInt()
        // Half a second is the least that can hold a decay and the noise after it.
        if (end - start - skipped <= (0.5 * rate).toInt()) return null
        val filtered = band.filterReversed(samples, start, end, rate)
        return DecayAnalysis.measure(filtered.copyOfRange(skipped, filtered.size), band.hz, rate)
    }

    private fun judge(decays: List<BandDecay>, method: RoomMeasurement.Method, recording: FloatArray): RoomOutcome {
        // Hardly any source reaches 125 Hz: the band is a bonus and its absence no failure.
        val bands = decays.filter { it.hz > 125 || it.seconds != null }
        val measurement = RoomMeasurement(method, Date(), bands, isOverloaded = recording.peak() > 0.89f)
        if (measurement.seconds != null) return measurement
        val middle = bands.firstOrNull { it.hz == 1_000.0 } ?: bands.firstOrNull { it.hz == 500.0 }
        return if (middle?.flaw == BandDecay.Flaw.TOO_QUIET) RoomFailure.TooQuiet(middle) else RoomFailure.NotStraight
    }
}
