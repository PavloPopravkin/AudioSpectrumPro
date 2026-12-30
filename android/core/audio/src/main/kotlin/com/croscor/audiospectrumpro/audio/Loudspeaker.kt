package com.croscor.audiospectrumpro.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Process
import com.croscor.audiospectrumpro.dsp.OutputSlot

/** One run of the output: plays what sits in [slot] on its own thread until nothing is left, then tells [ended] on the main thread. */
internal class Loudspeaker(private val slot: OutputSlot, private val main: Handler, private val ended: () -> Unit) {
    private val thread = Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        run()
        main.post(ended)
    }, "loudspeaker")

    fun open() = thread.start()

    private fun run() {
        // A track dies when the way of the sound changes; the next one goes on in the same place.
        repeat(MAX_TRACKS) {
            val track = openTrack() ?: return slot.clear()
            val hasFinished = try {
                play(track)
            } catch (_: IllegalStateException) {
                false
            } finally {
                track.release()
            }
            if (hasFinished) return
        }
        slot.clear()
    }

    private fun openTrack(): AudioTrack? {
        val rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48_000
        val format = AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        if (least <= 0) return null
        return try {
            AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setBufferSizeInBytes(2 * least)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).setTransferMode(AudioTrack.MODE_STREAM).build()
                .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        } catch (_: UnsupportedOperationException) {
            null
        }
    }

    /** False = the track died before the sound ended. */
    private fun play(track: AudioTrack): Boolean {
        val left = FloatArray(BLOCK)
        val right = FloatArray(BLOCK)
        val mixed = FloatArray(2 * BLOCK)
        val rate = track.sampleRate.toDouble()
        track.play()
        // What is still in the buffer at the end has to be heard: as much silence pushes it out.
        var silence = track.bufferSizeInFrames
        while (silence > 0) {
            val isSounding = slot.render(left, right, BLOCK, rate) || slot.isActive
            silence = if (isSounding) track.bufferSizeInFrames else silence - BLOCK
            for (i in 0 until BLOCK) { mixed[2 * i] = left[i]; mixed[2 * i + 1] = right[i] }
            // A track that is going away may take only a part.
            var written = 0
            while (written < mixed.size) {
                val count = track.write(mixed, written, mixed.size - written, AudioTrack.WRITE_BLOCKING)
                if (count <= 0) return false
                written += count
            }
        }
        track.stop()
        return true
    }

    companion object {
        private const val BLOCK = 480
        private const val MAX_TRACKS = 20

        val attributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            // Left has to stay left: a virtual room around the head would change every test signal.
            .apply { if (Build.VERSION.SDK_INT >= 32) setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER) }
            .build()
    }
}
