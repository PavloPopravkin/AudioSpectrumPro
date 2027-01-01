package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Files that the app reads itself. What the decoders of the phone do is tested in an emulator, see `CodecFileTest`. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class WavFileTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun file(name: String = "test.wav") = File.createTempFile("levels", name, context.cacheDir)

    /** [tag] 1 = whole numbers, 3 = floating point. With a [mask] the header is the long one. */
    private fun wav(vararg channels: FloatArray, rate: Int = 48_000, tag: Int = 3, bytes: Int = 4, mask: Int? = null, name: String = "RIFF"): File {
        val frames = channels[0].size
        val size = frames * channels.size * bytes
        val isLarge = name != "RIFF"
        val out = ByteBuffer.allocate(size + 200).order(ByteOrder.LITTLE_ENDIAN)
        fun word(text: String) { out.put(text.toByteArray(Charsets.ISO_8859_1)) }
        word(name); out.putInt(if (isLarge) -1 else size + 36); word("WAVE")
        if (isLarge) { word("ds64"); out.putInt(28).putLong(size + 80L).putLong(size.toLong()).putLong(frames.toLong()).putInt(0) }
        // Something else with an odd length first, as cameras and recorders write it.
        word("junk"); out.putInt(3).put(ByteArray(4))
        word("fmt "); out.putInt(if (mask == null) 16 else 40)
        out.putShort((if (mask == null) tag else 0xFFFE).toShort()).putShort(channels.size.toShort()).putInt(rate)
        out.putInt(rate * channels.size * bytes).putShort((channels.size * bytes).toShort()).putShort((bytes * 8).toShort())
        if (mask != null) { out.putShort(22).putShort((bytes * 8).toShort()).putInt(mask).putShort(tag.toShort()).put(ByteArray(14)) }
        word("data"); out.putInt(if (isLarge) -1 else size)
        for (frame in 0 until frames) for (channel in channels) {
            val sample = channel[frame].toDouble()
            when {
                tag == 3 && bytes == 4 -> out.putFloat(channel[frame])
                tag == 3 -> out.putDouble(sample)
                bytes == 1 -> out.put((sample * 127 + 128).roundToInt().toByte())
                bytes == 2 -> out.putShort((sample * 32_767).roundToInt().toShort())
                bytes == 3 -> (sample * 8_388_607).roundToInt().let { out.putShort(it.toShort()).put((it shr 16).toByte()) }
                else -> out.putInt((sample * Int.MAX_VALUE).toInt())
            }
        }
        return file().apply { outputStream().use { it.write(out.array(), 0, out.position()) } }
    }

    private fun measure(file: File, progress: (Double) -> Unit = {}) =
        runBlocking { FileLoudness.measure(context, Uri.fromFile(file), "test.final.wav", progress) }

    @Test fun fileGivesTheSameNumbersAsTheLiveMeter() {
        val quiet = sine(400.0, -30.0, 8.0, 44_100.0)
        val loud = sine(3_000.0, -12.0, 12.0, 44_100.0)
        val left = quiet + loud
        val right = loud + quiet
        val live = LoudnessMeter(44_100.0, 2)
        for (start in left.indices step 480) {
            val end = minOf(start + 480, left.size)
            live.process(left.copyOfRange(start, end), right.copyOfRange(start, end))
        }
        val expected = live.reading
        val shares = ArrayList<Double>()
        val file = measure(wav(left, right, rate = 44_100), shares::add)
        assertEquals(expected.integrated, file.integrated, 0.01)
        assertEquals(expected.truePeak, file.truePeak, 0.01)
        assertEquals(expected.range, file.range, 0.02)
        assertEquals(20.0, file.duration, 0.01)
        assertEquals(44_100.0, file.sampleRate, 0.0)
        assertEquals(2, file.channels)
        assertEquals("test.final", file.name)
        assertEquals(shares.sorted(), shares)
        assertTrue("${shares.size} reports", shares.size in 20..101)
    }

    @Test fun peakBetweenTheLastSamplesOfAFile() {
        val file = measure(wav(silence(47_998) + floatArrayOf(1f, 1f)))
        assertEquals(2.07, file.truePeak, 0.01)
        assertEquals(1.0, file.duration, 1e-6)
    }

    @Test fun everyKindOfSamples() {
        val tone = sine(1_000.0, -20.0, 4.0)
        for ((tag, bytes) in listOf(1 to 1, 1 to 2, 1 to 3, 1 to 4, 3 to 4, 3 to 8)) {
            val file = measure(wav(tone, tag = tag, bytes = bytes))
            assertEquals("$tag, $bytes bytes", -23.0, file.integrated, 0.1)
            assertEquals("$tag, $bytes bytes", 1, file.channels)
        }
        assertEquals(-23.0, measure(wav(tone, name = "RF64")).integrated, 0.1)
        assertEquals(4.0, measure(wav(tone, name = "RF64")).duration, 1e-6)
    }

    /** Floating point can go above full scale, and what goes above is what a person wants to know. */
    @Test fun peaksAboveFullScaleAreKept() = assertEquals(3.0, measure(wav(sine(997.0, 3.0, 2.0).fadedIn())).truePeak, 0.05)

    @Test fun surroundIsMixedToStereo() {
        val tone = sine(1_000.0, -20.0, 4.0)
        val nothing = silence(tone.size)
        val front = measure(wav(tone, tone, nothing, nothing, nothing, nothing))
        assertEquals(6, front.channels)
        assertTrue(front.integrated <= -19.9)
        assertTrue(front.integrated > -30)
        // By BS.775: the front as it is, the centre 3 dB lower on both sides, the bass channel not at all.
        assertEquals(-20.0, front.integrated, 0.1)
        assertEquals(-23.0, measure(wav(nothing, nothing, tone, nothing, nothing, nothing, mask = 0x3F)).integrated, 0.1)
        assertEquals(-26.0, measure(wav(nothing, nothing, nothing, nothing, tone, nothing, mask = 0x60F)).integrated, 0.1)
        assertEquals(FileProblem.SILENT, problem(wav(nothing, nothing, nothing, tone, nothing, nothing, mask = 0x3F)))
    }

    private fun problem(file: File) = assertThrows(FileLoudnessException::class.java) { measure(file) }.problem

    @Test fun filmsWithoutTheirEnd() {
        fun part(name: String, content: Int, long: Boolean = false) = ByteBuffer.allocate(content + if (long) 16 else 8).apply {
            putInt(if (long) 1 else capacity()).put(name.toByteArray())
            if (long) putLong(capacity().toLong())
        }.array()
        fun isCutOff(bytes: ByteArray) = file(".mp4").apply { writeBytes(bytes) }.inputStream().use { it.channel.isCutOff() }
        for (isLong in listOf(false, true)) {
            val film = part("ftyp", 16) + part("moov", 300) + part("mdat", 5_000, isLong)
            assertEquals(false, isCutOff(film))
            assertEquals(false, isCutOff(film + ByteArray(5)))
            assertEquals(true, isCutOff(film.copyOf(film.size - 1)))
            assertEquals(true, isCutOff(film.copyOf(1_000)))
        }
        assertEquals("to the end of the file", false, isCutOff(part("ftyp", 16) + ByteBuffer.allocate(100).putInt(0).put("mdat".toByteArray()).array()))
        assertEquals("another kind of file", false, isCutOff("ID3 and a lot of sound".toByteArray()))
        assertEquals(false, isCutOff(ByteArray(0)))
    }

    @Test fun filesThatCannotBeMeasured() {
        assertEquals(FileProblem.SILENT, problem(wav(silence(96_000))))
        assertEquals(FileProblem.UNREADABLE, problem(file("not-a-sound.mp3").apply { writeText("words") }))
        assertEquals(FileProblem.UNREADABLE, problem(File(context.cacheDir, "gone.wav")))
    }

    /** 32767 channels in the header would ask for half a gigabyte. */
    @Test fun aDamagedHeaderTakesNoMemory() {
        val bytes = wav(sine(1_000.0, -20.0, 1.0), tag = 1, bytes = 2).readBytes()
        val format = String(bytes, 0, 100, Charsets.ISO_8859_1).indexOf("fmt ") + 8
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putShort(format + 2, 0x7FFF).putShort(format + 12, 0xFFFE.toShort())
        val file = file().apply { writeBytes(bytes) }
        assertEquals(null, WavFile.open(context, Uri.fromFile(file)))
    }

    /** A recorder that lost its power has not written the length. */
    @Test fun aFileThatWasCutOffIsMeasuredToItsEnd() {
        val whole = wav(sine(1_000.0, -20.0, 4.0)).readBytes()
        val file = file().apply { writeBytes(whole.copyOf(whole.size / 2 + 1)) }
        assertEquals(2.0, measure(file).duration, 0.01)
        assertEquals(-23.0, measure(file).integrated, 0.1)
    }

    @Test fun cancelling() {
        val file = wav(sine(1_000.0, -20.0, 60.0))
        runBlocking {
            val work = async(Dispatchers.Default) { FileLoudness.measure(context, Uri.fromFile(file), "test.wav") }
            work.cancel()
            val result = runCatching { work.await() }
            assertTrue("$result", result.exceptionOrNull() is CancellationException)
        }
    }

    /** 20 s of sound: how long they take shows how long a person waits for a song. */
    @Test fun speedOfAFile() {
        val noise = FloatArray(960_000) { sine0[it % sine0.size] }
        val file = wav(noise, noise)
        measure(file)
        val start = System.nanoTime()
        measure(file)
        val seconds = (System.nanoTime() - start) * 1e-9
        println("A stereo file is measured ${(20 / seconds).roundToInt()} times faster than it plays")
        assertTrue("$seconds s", seconds < 4)
    }

    private val sine0 = sine(1_000.0, -20.0, 1.0)
}

/** How long one step of the analysis takes: it comes 20 times a second, so it must stay far below 50 ms. */
class StepTimeTest {
    @Test fun step() {
        val tone = sine(1_000.0, -20.0, 0.05)
        for ((name, meter) in listOf("sound level" to SoundLevelMeter(48_000.0), "loudness, stereo" to LoudnessMeter(48_000.0, 2))) {
            // Long enough for the compiler and for full histories.
            repeat(4_000) { meter.process(tone, tone) }
            val times = LongArray(400) {
                val start = System.nanoTime()
                meter.process(tone, tone)
                if (it % 3 == 0) meter.reading
                System.nanoTime() - start
            }.sorted()
            println("One step of $name: ${log(times[200])} ms, 95 % below ${log(times[380])} ms")
            assertTrue(times[200] < 5_000_000)
        }
    }

    private fun log(nanoseconds: Long) = "%.3f".format(nanoseconds * 1e-6)
}
