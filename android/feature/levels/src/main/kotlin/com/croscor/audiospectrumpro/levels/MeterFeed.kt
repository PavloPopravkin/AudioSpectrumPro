package com.croscor.audiospectrumpro.levels

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.croscor.audiospectrumpro.audio.AnalysisLoop
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.dsp.RingReader
import kotlin.math.sin

/** A meter that has to hear every sample. */
internal interface StreamMeter<out Reading> {
    val reading: Reading

    /** The next [count] samples. [second] is the other channel, for a meter that was made for two. */
    fun process(first: FloatArray, second: FloatArray? = null, count: Int = first.size)

    /** Sound is missing here: what comes next does not continue what came before. */
    fun interrupt()
    fun reset()
}

/**
 * Carries the microphone to a meter on a background thread and its reading to the main thread about 7 times a second:
 * quick enough to follow, slow enough to read.
 *
 * [memory] in seconds: a measurement left alone for longer starts over.
 */
internal class MeterFeed<Reading>(
    name: String,
    private val hub: AudioHub,
    private val memory: Double = Double.POSITIVE_INFINITY,
    private val make: (sampleRate: Double, channels: Int) -> StreamMeter<Reading>,
    private val deliver: (Reading) -> Unit,
) {
    private val loop = AnalysisLoop(name)
    private val main = Handler(Looper.getMainLooper())

    // Only touched on the thread of the loop.
    private var meter: StreamMeter<Reading>? = null
    private var meterRate = 0.0
    private var meterChannels = 0
    private var reader: RingReader? = null
    private var beats = 0
    private var lastBeat = 0L

    /** With [isFresh] nothing of an older measurement counts, because another microphone heard it. */
    fun start(isFresh: Boolean = false) {
        val rate = hub.sampleRate
        val channels = hub.channels
        loop.perform { prepare(rate, channels, isFresh) }
        loop.start(0.05, ::beat)
    }

    fun stop() = loop.stop()

    fun reset() = loop.perform {
        meter?.reset()
        // What was heard before the tap belongs to the old measurement.
        reader?.skip()
        publish()
    }

    private fun prepare(sampleRate: Double, channels: Int, isFresh: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val old = meter
        if (old != null && !isFresh && meterRate == sampleRate && meterChannels == channels && now - lastBeat < memory * 1_000) {
            old.interrupt()
        } else {
            meter = make(sampleRate, channels).also { if (hub is DemoAudioHub) rehearse(it) }
            meterRate = sampleRate
            meterChannels = channels
        }
        lastBeat = now
        reader = RingReader(hub.ring, isStereo = channels == 2)
    }

    private fun beat() {
        val meter = meter ?: return
        val reader = reader ?: return
        lastBeat = SystemClock.elapsedRealtime()
        if (reader.read() > 0) meter.interrupt()
        meter.process(reader.first, reader.second, reader.count)
        if (++beats % 3 == 0) publish()
    }

    private fun publish() {
        val reading = meter?.reading ?: return
        main.post { deliver(reading) }
    }

    /** Two and a half minutes of the made-up room in advance, so that a picture shows a chart with a past. */
    private fun rehearse(meter: StreamMeter<Reading>) {
        val room = FloatArray((hub.sampleRate * 2).toInt())
        hub.ring.latest(room)
        val turned = FloatArray(room.size)
        for (turn in 0 until 75) {
            val gain = (0.55 + 0.35 * sin(turn * 0.23) + 0.10 * sin(turn * 1.7)).toFloat()
            for (i in room.indices) turned[i] = room[i] * gain
            meter.process(turned)
        }
    }
}
