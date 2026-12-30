package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.io.IOException

/** The first sound track of anything the phone can play, decoded by the phone. */
internal class CodecFile private constructor(private val extractor: MediaExtractor, private val codec: MediaCodec, override val duration: Double) : SoundFile {
    override val block = SoundBlock()
    private val info = MediaCodec.BufferInfo()
    private var output = codec.outputFormat
    private var isFed = false
    private var isOver = false
    /** Rounds in which nothing went in or came out. */
    private var idle = 0

    override fun read(): Boolean {
        block.clear()
        if (isOver) return false
        val hasFed = feed()
        val index = codec.dequeueOutputBuffer(info, 10_000)
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) output = codec.outputFormat
        if (index >= 0) take(index)
        idle = if (hasFed || index >= 0) 0 else idle + 1
        // 10 seconds. A decoder that hangs must not leave a person waiting for good.
        if (idle > 1_000) throw IOException("The decoder does not answer")
        return true
    }

    private fun take(index: Int) {
        isOver = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        val format = sampleFormat(output)
        val channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val frames = info.size / (format.bytes * channels)
        val bytes = codec.getOutputBuffer(index)
        if (frames > 0 && bytes != null) {
            block.fill(bytes, info.offset, frames, format, channels, output.whole(MediaFormat.KEY_CHANNEL_MASK) ?: 0,
                output.getInteger(MediaFormat.KEY_SAMPLE_RATE).toDouble())
        }
        codec.releaseOutputBuffer(index, false)
    }

    /** Gives the decoder as much of the file as it takes. */
    private fun feed(): Boolean {
        var hasFed = false
        while (!isFed) {
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) break
            val size = codec.getInputBuffer(index)?.let { extractor.readSampleData(it, 0) } ?: -1
            if (size < 0) {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                isFed = true
            } else {
                if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0) throw FileLoudnessException(FileProblem.PROTECTED)
                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                extractor.advance()
            }
            hasFed = true
        }
        return hasFed
    }

    override fun close() {
        codec.release()
        extractor.release()
    }

    private fun sampleFormat(format: MediaFormat) = when (format.whole(MediaFormat.KEY_PCM_ENCODING) ?: AudioFormat.ENCODING_PCM_16BIT) {
        AudioFormat.ENCODING_PCM_16BIT -> SampleFormat.INT_16
        AudioFormat.ENCODING_PCM_FLOAT -> SampleFormat.FLOAT_32
        AudioFormat.ENCODING_PCM_8BIT -> SampleFormat.UNSIGNED_8
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> SampleFormat.INT_24
        AudioFormat.ENCODING_PCM_32BIT -> SampleFormat.INT_32
        else -> throw IOException("Unknown samples")
    }

    companion object {
        fun open(context: Context, uri: Uri): CodecFile {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                if (extractor.trackCount == 0) throw IOException("Not a sound and not a film")
                val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).mime.startsWith("audio/") }
                    ?: throw FileLoudnessException(FileProblem.NO_SOUND)
                if (extractor.psshInfo != null) throw FileLoudnessException(FileProblem.PROTECTED)
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                askForTheWholeSound(format)
                codec = MediaCodec.createDecoderByType(format.mime)
                codec.configure(format, null, null, 0)
                codec.start()
                val microseconds = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0
                return CodecFile(extractor, codec, microseconds * 1e-6)
            } catch (error: Exception) {
                codec?.release()
                extractor.release()
                throw error
            }
        }

        /** Floating point where the decoder has it, and the loudness as it is in the file, not made even for a phone. */
        private fun askForTheWholeSound(format: MediaFormat) {
            // Where the encoding is given already, it says how the samples are in the file.
            if (Build.VERSION.SDK_INT >= 28 && !format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            }
            if (format.mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                format.setInteger(MediaFormat.KEY_AAC_DRC_TARGET_REFERENCE_LEVEL, -1)
                format.setInteger(MediaFormat.KEY_AAC_DRC_ATTENUATION_FACTOR, 0)
                format.setInteger(MediaFormat.KEY_AAC_DRC_BOOST_FACTOR, 0)
                format.setInteger(MediaFormat.KEY_AAC_DRC_HEAVY_COMPRESSION, 0)
                if (Build.VERSION.SDK_INT >= 28) format.setInteger(MediaFormat.KEY_AAC_DRC_EFFECT_TYPE, -1)
            }
        }

        private val MediaFormat.mime get() = getString(MediaFormat.KEY_MIME).orEmpty()
        private fun MediaFormat.whole(key: String) = if (containsKey(key)) getInteger(key) else null
    }
}
