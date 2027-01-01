package com.croscor.audiospectrumpro.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Process
import com.croscor.audiospectrumpro.dsp.SampleRing
import java.util.concurrent.locks.LockSupport

/**
 * One run of the microphone, from opening to closing, on its own thread. It tries the sources from the most honest one
 * down until one of them delivers. Every event comes on the main thread and none after [close].
 */
internal class Microphone(
    private val context: Context,
    private val main: Handler,
    private val ring: SampleRing,
    private val device: AudioDeviceInfo?,
    private val events: Events,
    previous: Microphone?,
) {
    interface Events {
        /** Before the first sample goes into the ring, on the thread of the microphone. */
        fun willDeliver(sampleRate: Double, channels: Int)
        /** The first sample is there. [device] is what it came from: the system may refuse the wished one. */
        fun opened(isUnprocessed: Boolean, device: AudioDeviceInfo?)
        /** Another app took the sound, or gave it back. */
        fun silenced(isSilent: Boolean)
        /** It worked and stopped working. */
        fun lost()
        /** No source gave a sample. */
        fun failed()
    }

    private enum class End { CLOSED, SILENT, LOST }

    @Volatile private var isOpen = true
    private val thread: Thread = Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        previous?.thread?.join(JOIN_MS)
        run()
    }, "microphone")

    fun open() = thread.start()
    fun close() { isOpen = false }

    private fun tell(event: Events.() -> Unit) { main.post { if (isOpen) events.event() } }

    private fun run() {
        for (source in sources(context)) {
            val record = openRecord(source) ?: continue
            val effects = withoutProcessing(record.audioSessionId)
            val end = try {
                listen(record, source)
            } catch (_: IllegalStateException) {
                End.SILENT
            } finally {
                effects.forEach { it.release() }
                record.release()
            }
            when (end) {
                End.CLOSED -> return
                End.LOST -> return tell { lost() }
                End.SILENT -> Unit
            }
        }
        tell { failed() }
    }

    // The hub has checked the permission; when it is taken away in between, the record is not initialized.
    @SuppressLint("MissingPermission")
    private fun openRecord(source: Int): AudioRecord? {
        val isStereo = device != null && device.isUsb && device.channelCounts.any { it >= 2 }
        for (mask in if (isStereo) listOf(AudioFormat.CHANNEL_IN_STEREO, AudioFormat.CHANNEL_IN_MONO) else listOf(AudioFormat.CHANNEL_IN_MONO)) {
            for (rate in RATES) {
                val least = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_FLOAT)
                if (least <= 0) continue
                val format = AudioFormat.Builder().setSampleRate(rate).setChannelMask(mask).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
                val fifthOfSecond = rate / 5 * format.channelCount * Float.SIZE_BYTES
                val record = try {
                    AudioRecord.Builder().setAudioSource(source).setAudioFormat(format).setBufferSizeInBytes(maxOf(2 * least, fifthOfSecond)).build()
                } catch (_: UnsupportedOperationException) {
                    continue
                } catch (_: SecurityException) {
                    return null
                }
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    if (device != null) record.preferredDevice = device
                    return record
                }
                record.release()
            }
        }
        return null
    }

    /** The phone's own processing for speech would bend every measurement. Kept until the end: a released one may return. */
    private fun withoutProcessing(session: Int): List<AudioEffect> = listOfNotNull(
        if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(session) else null,
        if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(session) else null,
        if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(session) else null,
    ).onEach { runCatching { it.enabled = false } }

    /**
     * Reads without blocking: a dead input blocks a read for ever, and here one thread both reads and keeps watch.
     * The system collects a fifth of a second meanwhile, so a pause of a few milliseconds loses nothing.
     */
    private fun listen(record: AudioRecord, source: Int): End {
        val channels = record.channelCount.coerceAtMost(2)
        val mixed = FloatArray(BLOCK * record.channelCount)
        val first = FloatArray(BLOCK)
        val second = if (channels == 2) FloatArray(BLOCK) else null
        val watch = SilenceWatch.on(record) { isSilent -> if (isOpen) events.silenced(isSilent) }
        record.startRecording()
        try {
            var hasStarted = false
            var lastSample = System.nanoTime()
            while (isOpen) {
                val count = record.read(mixed, 0, mixed.size, AudioRecord.READ_NON_BLOCKING)
                if (count < 0) return if (hasStarted) End.LOST else End.SILENT
                val now = System.nanoTime()
                if (count == 0) {
                    if (now - lastSample > PATIENCE_NS) return if (hasStarted) End.LOST else End.SILENT
                    LockSupport.parkNanos(PAUSE_NS)
                    continue
                }
                lastSample = now
                val frames = count / record.channelCount
                if (second == null) {
                    for (i in 0 until frames) first[i] = mixed[i * record.channelCount]
                } else {
                    for (i in 0 until frames) { first[i] = mixed[2 * i]; second[i] = mixed[2 * i + 1] }
                }
                if (!isOpen) return End.CLOSED
                if (!hasStarted) events.willDeliver(record.sampleRate.toDouble(), channels)
                ring.write(first, frames, second)
                if (!hasStarted) {
                    hasStarted = true
                    val routed = record.routedDevice
                    tell { opened(source == MediaRecorder.AudioSource.UNPROCESSED, routed) }
                }
            }
            return End.CLOSED
        } finally {
            watch?.close()
            runCatching { record.stop() }
        }
    }

    /** Android gives silence instead of an error while another app has the microphone, and says so since version 10. */
    private class SilenceWatch private constructor(private val record: AudioRecord, private val changed: (Boolean) -> Unit) {
        private var wasSilent = false

        @androidx.annotation.RequiresApi(29)
        private val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                val isSilent = configs.any { it.isClientSilenced }
                if (isSilent != wasSilent) { wasSilent = isSilent; changed(isSilent) }
            }
        }

        fun close() { if (Build.VERSION.SDK_INT >= 29) record.unregisterAudioRecordingCallback(callback) }

        companion object {
            fun on(record: AudioRecord, changed: (Boolean) -> Unit): SilenceWatch? {
                if (Build.VERSION.SDK_INT < 29) return null
                val main = Handler(android.os.Looper.getMainLooper())
                return SilenceWatch(record, changed).also { record.registerAudioRecordingCallback({ work -> main.post(work) }, it.callback) }
            }
        }
    }

    companion object {
        private val RATES = listOf(48_000, 44_100)
        private const val BLOCK = 2_048
        private const val PAUSE_NS = 4_000_000L
        private const val PATIENCE_NS = 1_000_000_000L
        private const val JOIN_MS = 1_000L

        /** `UNPROCESSED` where the phone promises it; `VOICE_RECOGNITION` has to be free of gain control everywhere. */
        private fun sources(context: Context): List<Int> {
            val isPromised = context.getSystemService(AudioManager::class.java)
                .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            return listOfNotNull(MediaRecorder.AudioSource.UNPROCESSED.takeIf { isPromised },
                MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        }
    }
}
