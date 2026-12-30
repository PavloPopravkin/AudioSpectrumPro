package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Files that the decoders of the phone read. They are written here by its encoders, so nothing has to be in the repository. */
@RunWith(AndroidJUnit4::class)
class CodecFileTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun file(name: String) = File.createTempFile("levels", name, context.cacheDir)

    private fun sine(peak: Double, seconds: Int, rate: Int = 48_000) =
        FloatArray(seconds * rate) { (10.0.pow(peak / 20) * sin(2 * PI * 1_000 * it / rate)).toFloat() }

    private class Packet(val bytes: ByteArray, val time: Long, val flags: Int)

    /** Runs [sound] through an encoder of the phone. Gives back the format it settled on and what it wrote. */
    private fun encode(sound: FloatArray, channels: Int, rate: Int, type: String): Pair<MediaFormat, List<Packet>> {
        val format = MediaFormat.createAudioFormat(type, rate, channels)
        format.setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
        if (type == MediaFormat.MIMETYPE_AUDIO_AAC) format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        if (type == MediaFormat.MIMETYPE_AUDIO_FLAC) format.setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
        val codec = MediaCodec.createEncoderByType(type)
        val packets = ArrayList<Packet>()
        val info = MediaCodec.BufferInfo()
        var position = 0
        var isFed = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            while (true) {
                val input = if (isFed) -1 else codec.dequeueInputBuffer(1_000)
                if (input >= 0) {
                    val buffer = codec.getInputBuffer(input)!!
                    val time = position * 1_000_000L / rate
                    val frames = minOf(buffer.remaining() / (2 * channels), sound.size - position)
                    repeat(frames) { frame -> repeat(channels) { buffer.putShort((sound[position + frame] * 32_767).roundToInt().toShort()) } }
                    position += frames
                    isFed = position == sound.size
                    codec.queueInputBuffer(input, 0, frames * 2 * channels, time, if (isFed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                }
                val output = codec.dequeueOutputBuffer(info, 1_000)
                if (output < 0) continue
                val bytes = ByteArray(info.size)
                codec.getOutputBuffer(output)!!.apply { position(info.offset) }.get(bytes)
                if (info.size > 0) packets += Packet(bytes, info.presentationTimeUs, info.flags)
                codec.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return codec.outputFormat to packets
            }
        } finally {
            codec.release()
        }
    }

    private fun m4a(sound: FloatArray, channels: Int = 1, rate: Int = 48_000): File {
        val (format, packets) = encode(sound, channels, rate, MediaFormat.MIMETYPE_AUDIO_AAC)
        return file(".m4a").also { file ->
            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val track = muxer.addTrack(format)
            muxer.start()
            for (packet in packets.filter { it.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 }) {
                muxer.writeSampleData(track, ByteBuffer.wrap(packet.bytes), MediaCodec.BufferInfo().apply { set(0, packet.bytes.size, packet.time, 0) })
            }
            muxer.stop()
            muxer.release()
        }
    }

    /** The encoder writes the head of the file as its first packet, but on Android 8 it leaves it out. */
    private fun flac(sound: FloatArray): File {
        val out = ByteArrayOutputStream()
        encode(sound, 1, 48_000, MediaFormat.MIMETYPE_AUDIO_FLAC).second.forEach { out.write(it.bytes) }
        val bytes = out.toByteArray()
        val hasHead = String(bytes, 0, 4, Charsets.ISO_8859_1) == "fLaC"
        return file(".flac").apply { writeBytes(if (hasHead) bytes else flacHead(bytes[2].toInt() shr 4 and 15, sound.size) + bytes) }
    }

    /** For 16 bits, mono, 48 kHz. [code] is the length of a block as the head of the first block spells it. */
    private fun flacHead(code: Int, frames: Int): ByteArray {
        val block = if (code < 8) 576 shl (code - 2) else 256 shl (code - 8)
        // Android 8 knows a FLAC file only by a second part behind the first, here an empty one.
        return ByteBuffer.allocate(46).put("fLaC".toByteArray()).putInt(34).putShort(block.toShort()).putShort(block.toShort())
            .put(ByteArray(6)).putLong((48_000L shl 44) or (15L shl 36) or frames.toLong())
            .put(ByteArray(16)).putInt(0x8100_0000.toInt()).array()
    }

    private fun measure(file: File, progress: (Double) -> Unit = {}) =
        runBlocking { FileLoudness.measure(context, Uri.fromFile(file), file.name, progress) }

    @Test fun compressedMonoFile() {
        val file = measure(m4a(sine(-20.0, 6)))
        assertEquals(-23.0, file.integrated, 0.2)
        assertEquals(1, file.channels)
    }

    @Test fun compressedStereoFileAt44100() {
        val shares = ArrayList<Double>()
        val file = measure(m4a(sine(-20.0, 6, 44_100), 2, 44_100), shares::add)
        assertEquals(-20.0, file.integrated, 0.2)
        assertEquals(2, file.channels)
        assertEquals(44_100.0, file.sampleRate, 0.0)
        assertEquals(6.0, file.duration, 0.1)
        assertTrue("${shares.size} reports", shares.size > 20)
    }

    /** Nothing is lost in this format, so the number has to be the one of the live meter. */
    @Test fun losslessFile() {
        if (MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, 48_000, 1)) == null) {
            Log.w("levels", "This phone writes no FLAC")
            return
        }
        val sound = sine(-20.0, 6)
        val expected = LoudnessMeter(48_000.0).apply { process(sound); finish() }.reading
        val file = measure(flac(sound))
        assertEquals(expected.integrated, file.integrated, 0.01)
        assertEquals(expected.truePeak, file.truePeak, 0.01)
        assertEquals(6.0, file.duration, 0.001)
    }

    private fun problem(file: File) = assertThrows(FileLoudnessException::class.java) { measure(file) }.problem

    @Test fun filesThatCannotBeMeasured() {
        assertEquals(FileProblem.UNREADABLE, problem(file(".mp3").apply { writeText("words") }))
        assertEquals(FileProblem.UNREADABLE, problem(file(".mp3")))
        assertEquals(FileProblem.SILENT, problem(m4a(FloatArray(96_000))))
        val whole = m4a(sine(-20.0, 6)).readBytes()
        assertEquals("half of a file", FileProblem.UNREADABLE, problem(file(".m4a").apply { writeBytes(whole.copyOf(whole.size / 2)) }))
    }

    @Test fun cancelling() {
        val file = m4a(sine(-20.0, 60))
        runBlocking {
            val work = async(Dispatchers.Default) { FileLoudness.measure(context, Uri.fromFile(file), "test") }
            delay(50)
            work.cancel()
            val result = runCatching { work.await() }
            assertTrue("$result", result.exceptionOrNull() is CancellationException)
        }
    }

    @Test fun speed() {
        val file = m4a(sine(-20.0, 60), 2)
        val start = System.nanoTime()
        measure(file)
        val seconds = (System.nanoTime() - start) * 1e-9
        Log.i("levels", "A minute of AAC in stereo took %.2f s".format(seconds))
        assertTrue("$seconds s", seconds < 30)
    }
}
