package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.net.Uri
import java.io.Closeable
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class FileProblem { UNREADABLE, NO_SOUND, PROTECTED, SILENT }

internal class FileLoudnessException(val problem: FileProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** Decoded sound, block by block. */
internal interface SoundFile : Closeable {
    /** What [read] has brought. */
    val block: SoundBlock
    /** Seconds by the word of the file, for the progress only. 0 = it does not say. */
    val duration: Double

    /** Takes the next block, which is empty while the decoder needs more time. False at the end. */
    fun read(): Boolean
}

/** The loudness of one finished audio or video file. */
internal class FileLoudness(
    val name: String,
    val duration: Double,
    val sampleRate: Double,
    /** Channels in the file; more than two are mixed to stereo before measuring. */
    val channels: Int,
    val integrated: Double,
    val truePeak: Double,
    /** NaN in a file shorter than 3 s, like [loudestShortTerm]. */
    val range: Double,
    val loudestShortTerm: Double,
    val timeline: DoubleArray,
) {
    companion object {
        /**
         * Reads the file on a background thread, many times faster than it plays. [progress] gets 0...1 and is called on
         * that thread. Throws [FileLoudnessException].
         */
        suspend fun measure(context: Context, uri: Uri, name: String, progress: (Double) -> Unit = {}): FileLoudness =
            withContext(Dispatchers.Default) {
                try {
                    (WavFile.open(context, uri) ?: CodecFile.open(context, uri)).use { measure(it, name, progress) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: FileLoudnessException) {
                    throw error
                } catch (error: Exception) {
                    // Decoders report a damaged file in many ways.
                    throw FileLoudnessException(FileProblem.UNREADABLE, error)
                }
            }

        private suspend fun measure(file: SoundFile, name: String, progress: (Double) -> Unit): FileLoudness {
            var meter: LoudnessMeter? = null
            var sampleRate = 0.0
            var channels = 0
            var isStereo = false
            var frames = 0L
            var reported = 0.0
            while (file.read()) {
                currentCoroutineContext().ensureActive()
                val block = file.block
                if (block.count == 0) continue
                if (meter == null) {
                    sampleRate = block.sampleRate
                    channels = block.channels
                    isStereo = channels > 1
                    meter = LoudnessMeter(sampleRate, if (isStereo) 2 else 1)
                } else if (block.sampleRate != sampleRate || block.channels > 1 != isStereo) {
                    // One number for two kinds of sound would be wrong.
                    throw FileLoudnessException(FileProblem.UNREADABLE)
                }
                meter.process(block.left, if (isStereo) block.right else null, block.count)
                frames += block.count
                val share = if (file.duration > 0) min(frames / sampleRate / file.duration, 1.0) else 0.0
                if (share - reported >= 0.01) {
                    reported = share
                    progress(share)
                }
            }
            meter?.finish()
            val reading = meter?.reading ?: throw FileLoudnessException(FileProblem.NO_SOUND)
            if (reading.integrated.isNaN() || reading.truePeak.isNaN()) throw FileLoudnessException(FileProblem.SILENT)
            return FileLoudness(
                name.substringBeforeLast('.'), frames / sampleRate, sampleRate, channels, reading.integrated, reading.truePeak,
                reading.range, reading.loudestShortTerm, reading.timeline,
            )
        }

        /** A made-up song for pictures of the screen. */
        fun example(): FileLoudness {
            val choruses = listOf(0.22..0.36, 0.52..0.66, 0.78..0.95)
            val points = DoubleArray(430) { index ->
                val t = index / 430.0
                val lift = choruses.sumOf { 1 / (1 + exp(-(it.endInclusive - t) * 250)) / (1 + exp(-(t - it.start) * 250)) }
                if (index <= 6) Double.NaN else -13.4 + 3.8 * lift + 0.7 * sin(t * 61) + 0.5 * sin(t * 173) - max(t - 0.95, 0.0) * 260
            }
            return FileLoudness("Morning light, final mix", 214.0, 48_000.0, 2, -10.9, -0.3, 5.2, -8.6, points)
        }
    }
}
