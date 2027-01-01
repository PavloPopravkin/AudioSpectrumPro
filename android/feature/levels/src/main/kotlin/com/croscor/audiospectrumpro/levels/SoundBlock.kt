package com.croscor.audiospectrumpro.levels

import android.media.AudioFormat
import java.nio.ByteBuffer
import kotlin.math.sqrt

/** How a sample is written in a file or in the buffer of a decoder. */
internal enum class SampleFormat(val bytes: Int) {
    UNSIGNED_8(1), INT_16(2), INT_24(3), INT_32(4), FLOAT_32(4), FLOAT_64(8);

    fun read(from: ByteBuffer, at: Int): Float = when (this) {
        UNSIGNED_8 -> ((from.get(at).toInt() and 0xFF) - 128) / 128f
        INT_16 -> from.getShort(at) / 32_768f
        // The two low bytes, then the high one with its sign.
        INT_24 -> ((from.getShort(at).toInt() and 0xFFFF) or (from.get(at + 2).toInt() shl 16)) / 8_388_608f
        INT_32 -> (from.getInt(at) / 2_147_483_648.0).toFloat()
        FLOAT_32 -> from.getFloat(at)
        FLOAT_64 -> from.getDouble(at).toFloat()
    }
}

/**
 * A piece of sound as one or two channels. More than two are mixed to stereo by ITU-R BS.775: centre and surround come
 * in 3 dB lower, the bass channel is left out. Nothing is scaled down to make room, so the front keeps its loudness.
 */
internal class SoundBlock {
    var left = FloatArray(0)
        private set
    var right = FloatArray(0)
        private set
    var count = 0
        private set
    var sampleRate = 0.0
        private set
    /** Channels in the file. */
    var channels = 0
        private set

    private var mask = 0
    private var toLeft = FloatArray(0)
    private var toRight = FloatArray(0)

    fun clear() { count = 0 }

    /** Takes [frames] frames from the position 0 + [offset] of little-endian, interleaved [bytes]. [mask] = 0: the usual order. */
    fun fill(bytes: ByteBuffer, offset: Int, frames: Int, format: SampleFormat, channels: Int, mask: Int, sampleRate: Double) {
        if (this.channels != channels || this.mask != mask) prepareMix(channels, mask)
        this.channels = channels
        this.mask = mask
        this.sampleRate = sampleRate
        count = frames
        if (left.size < frames) { left = FloatArray(frames); right = FloatArray(frames) }
        val frameBytes = channels * format.bytes
        for (frame in 0 until frames) {
            val at = offset + frame * frameBytes
            if (channels <= 2) {
                left[frame] = format.read(bytes, at)
                if (channels == 2) right[frame] = format.read(bytes, at + format.bytes)
            } else {
                var l = 0f
                var r = 0f
                for (channel in 0 until channels) {
                    val sample = format.read(bytes, at + channel * format.bytes)
                    l += toLeft[channel] * sample
                    r += toRight[channel] * sample
                }
                left[frame] = l
                right[frame] = r
            }
        }
    }

    private fun prepareMix(channels: Int, mask: Int) {
        toLeft = FloatArray(channels)
        toRight = FloatArray(channels)
        var rest = if (Integer.bitCount(mask) == channels) mask else usualMask(channels)
        // Channels are stored in the order of their bits.
        for (channel in 0 until channels) {
            val place = Integer.lowestOneBit(rest)
            rest = rest xor place
            toLeft[channel] = when (place) {
                AudioFormat.CHANNEL_OUT_FRONT_LEFT -> 1f
                in left3 -> HALF_POWER
                in middle -> HALF_POWER
                else -> 0f
            }
            toRight[channel] = when (place) {
                AudioFormat.CHANNEL_OUT_FRONT_RIGHT -> 1f
                in right3 -> HALF_POWER
                in middle -> HALF_POWER
                else -> 0f
            }
        }
    }

    private fun usualMask(channels: Int) = when (channels) {
        3 -> AudioFormat.CHANNEL_OUT_STEREO or AudioFormat.CHANNEL_OUT_FRONT_CENTER
        4 -> AudioFormat.CHANNEL_OUT_QUAD
        5 -> AudioFormat.CHANNEL_OUT_QUAD or AudioFormat.CHANNEL_OUT_FRONT_CENTER
        6 -> AudioFormat.CHANNEL_OUT_5POINT1
        7 -> AudioFormat.CHANNEL_OUT_STEREO or AudioFormat.CHANNEL_OUT_FRONT_CENTER or AudioFormat.CHANNEL_OUT_LOW_FREQUENCY or
            AudioFormat.CHANNEL_OUT_BACK_CENTER or AudioFormat.CHANNEL_OUT_SIDE_LEFT or AudioFormat.CHANNEL_OUT_SIDE_RIGHT
        8 -> AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
        // Nobody knows what is in it: the first two are the ones that everything else is built around.
        else -> AudioFormat.CHANNEL_OUT_STEREO
    }

    private companion object {
        val HALF_POWER = sqrt(0.5f)
        val left3 = setOf(AudioFormat.CHANNEL_OUT_BACK_LEFT, AudioFormat.CHANNEL_OUT_SIDE_LEFT, AudioFormat.CHANNEL_OUT_FRONT_LEFT_OF_CENTER)
        val right3 = setOf(AudioFormat.CHANNEL_OUT_BACK_RIGHT, AudioFormat.CHANNEL_OUT_SIDE_RIGHT, AudioFormat.CHANNEL_OUT_FRONT_RIGHT_OF_CENTER)
        val middle = setOf(AudioFormat.CHANNEL_OUT_FRONT_CENTER, AudioFormat.CHANNEL_OUT_BACK_CENTER)
    }
}
