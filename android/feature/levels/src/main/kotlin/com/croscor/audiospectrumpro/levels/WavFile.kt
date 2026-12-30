package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * WAV files with plain samples, also the large ones (RF64, BW64). Read here and not by the phone: some versions of
 * Android cut 24 bits and floating point down to 16, and with them the peaks above full scale that this tool looks for.
 */
internal class WavFile private constructor(private val input: InputStream, private val header: Header) : SoundFile {
    private class Header(
        val format: SampleFormat, val channels: Int, val mask: Int, val sampleRate: Double,
        /** Of the sound. [Long.MAX_VALUE] = to the end of the file. */
        val bytes: Long,
    )

    private val frameBytes = header.format.bytes * header.channels
    private val bytes = ByteArray(8_192 * frameBytes)
    private val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private var rest = header.bytes

    override val block = SoundBlock()
    override val duration = if (header.bytes == Long.MAX_VALUE) 0.0 else header.bytes / frameBytes / header.sampleRate

    override fun read(): Boolean {
        val wanted = minOf(rest, bytes.size.toLong()).toInt()
        var filled = 0
        while (filled < wanted) {
            val got = input.read(bytes, filled, wanted - filled)
            if (got < 0) break
            filled += got
        }
        rest -= filled
        val frames = filled / frameBytes
        if (frames == 0) return false
        block.fill(buffer, 0, frames, header.format, header.channels, header.mask, header.sampleRate)
        return true
    }

    override fun close() = input.close()

    companion object {
        /** Null = another kind of file, or samples that need a decoder. */
        fun open(context: Context, uri: Uri): WavFile? {
            val input = BufferedInputStream(context.contentResolver.openInputStream(uri) ?: return null, 1 shl 16)
            val file = try {
                readHeader(input)?.let { WavFile(input, it) }
            } catch (_: EOFException) {
                null
            } catch (error: Exception) {
                input.close()
                throw error
            }
            if (file == null) input.close()
            return file
        }

        private fun readHeader(input: InputStream): Header? {
            val start = take(input, 12)
            if (name(start, 0) !in setOf("RIFF", "RF64", "BW64") || name(start, 8) != "WAVE") return null
            var largeSize = Long.MAX_VALUE
            var sound: Header? = null
            while (true) {
                val head = take(input, 8)
                val size = head.getInt(4).toLong() and UNKNOWN
                when (name(head, 0)) {
                    "ds64" -> { val part = take(input, size.toInt()); largeSize = part.getLong(8) }
                    "fmt " -> sound = readFormat(take(input, size.toInt())) ?: return null
                    "data" -> {
                        val bytes = if (size == UNKNOWN) largeSize else if (size == 0L) Long.MAX_VALUE else size
                        return sound?.run { Header(format, channels, mask, sampleRate, bytes) }
                    }
                    else -> skip(input, size)
                }
                // Every part begins at an even place.
                if (size % 2 == 1L) skip(input, 1)
            }
        }

        private fun readFormat(part: ByteBuffer): Header? {
            var tag = part.getShort(0).toInt() and 0xFFFF
            val channels = part.getShort(2).toInt() and 0xFFFF
            val sampleRate = part.getInt(4)
            val frameBytes = part.getShort(12).toInt() and 0xFFFF
            var mask = 0
            if (tag == EXTENSIBLE && part.capacity() >= 26) {
                // From the front left on, the bits of Microsoft are those of Android, two places lower.
                mask = part.getInt(20) shl 2
                tag = part.getShort(24).toInt() and 0xFFFF
            }
            if (channels !in 1..MAX_CHANNELS || frameBytes % channels != 0 || sampleRate <= 0) return null
            val format = when (tag to frameBytes / channels) {
                1 to 1 -> SampleFormat.UNSIGNED_8
                1 to 2 -> SampleFormat.INT_16
                1 to 3 -> SampleFormat.INT_24
                1 to 4 -> SampleFormat.INT_32
                3 to 4 -> SampleFormat.FLOAT_32
                3 to 8 -> SampleFormat.FLOAT_64
                else -> return null
            }
            return Header(format, channels, mask, sampleRate.toDouble(), 0)
        }

        private fun name(bytes: ByteBuffer, at: Int) = String(bytes.array(), at, 4, Charsets.ISO_8859_1)

        private fun take(input: InputStream, count: Int): ByteBuffer {
            // Nothing before the sound is that long; a damaged size must not ask for all of the memory.
            if (count !in 0..65_536) throw EOFException()
            val bytes = ByteArray(count)
            var filled = 0
            while (filled < count) {
                val got = input.read(bytes, filled, count - filled)
                if (got < 0) throw EOFException()
                filled += got
            }
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        }

        private fun skip(input: InputStream, count: Long) {
            var rest = count
            while (rest > 0) {
                val gone = input.skip(rest)
                if (gone > 0) rest -= gone else if (input.read() < 0) throw EOFException() else rest--
            }
        }

        private const val UNKNOWN = 0xFFFF_FFFFL
        private const val EXTENSIBLE = 0xFFFE
        /** More is a damaged header, and memory is taken for each. */
        private const val MAX_CHANNELS = 64
    }
}
