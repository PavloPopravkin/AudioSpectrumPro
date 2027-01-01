package com.croscor.audiospectrumpro.audio

import android.Manifest
import android.app.Application
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.RingReader
import com.croscor.audiospectrumpro.dsp.TestSound
import com.croscor.audiospectrumpro.dsp.TestTone
import com.croscor.audiospectrumpro.dsp.peak
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAudioRecord

@RunWith(AndroidJUnit4::class)
class AudioHubTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val main = shadowOf(Looper.getMainLooper())

    /** The main thread of a test runs only when asked, the audio threads run on their own. */
    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("$what did not happen", System.nanoTime() < end)
            Thread.sleep(5)
            main.idleFor(Duration.ofMillis(5))
        }
    }

    /** A microphone that hears a tone at the speed of a real one. */
    private class Tone : ShadowAudioRecord.AudioRecordSource {
        private val start = System.nanoTime()
        private var sent = 0
        override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
            val due = ((System.nanoTime() - start) * 48e-6).toInt() - sent
            val count = due.coerceIn(0, sizeInFloats)
            for (i in 0 until count) audioData[offsetInFloats + i] = (0.5 * TestSound.sine(1_000.0, sent + i)).toFloat()
            sent += count
            return count
        }
    }

    @After fun quiet() = ShadowAudioRecord.clearSource()

    @Test fun withoutThePermissionItIsDenied() {
        val hub = DeviceAudioHub(app)
        hub.start()
        assertEquals(AudioHub.Phase.DENIED, hub.phase)
    }

    @Test fun listensGoesQuietInACallAndComesBack() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // One for the whole test: the provider is asked at every single read.
        val tone = Tone()
        ShadowAudioRecord.setSourceProvider { tone }
        val hub = DeviceAudioHub(app)
        hub.start()
        assertEquals(AudioHub.Phase.STARTING, hub.phase)
        until("listening") { hub.phase == AudioHub.Phase.LISTENING }
        until("sound") { hub.ring.end > 4_800 }
        val heard = FloatArray(2_400)
        hub.ring.latest(heard)
        assertEquals(0.5f, heard.peak(), 0.01f)

        val manager = app.getSystemService(AudioManager::class.java)
        manager.mode = AudioManager.MODE_IN_CALL
        until("interruption") { hub.phase == AudioHub.Phase.INTERRUPTED }
        manager.mode = AudioManager.MODE_NORMAL
        until("return") { hub.phase == AudioHub.Phase.LISTENING }
        assertEquals(2, hub.capture)

        hub.stop()
        assertEquals(AudioHub.Phase.IDLE, hub.phase)
        Thread.sleep(50)
        val end = hub.ring.end
        Thread.sleep(50)
        assertEquals(end, hub.ring.end)
    }

    @Test fun aMicrophoneThatGivesNothingFails() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean) = 0
            }
        }
        val hub = DeviceAudioHub(app)
        hub.start()
        until("failure") { hub.phase == AudioHub.Phase.FAILED }
    }

    @Test fun aSoundPlaysUntilItIsStopped() {
        val hub = DeviceAudioHub(app)
        hub.play(TestTone(), Player.TUNER)
        assertEquals(Player.TUNER, hub.playing)
        hub.stopPlaying()
        until("silence") { hub.playing == null }
        assertFalse(hub.isPlaying)
    }

    @Test fun theDemoStandsStillOrRuns() {
        val still = DemoAudioHub(DemoSignal.Sound.TONE, isLive = false)
        still.start()
        assertEquals(AudioHub.Phase.LISTENING, still.phase)
        assertEquals(4 * 48_000L, still.ring.end)
        still.play(TestTone(), Player.GENERATOR)
        still.advance(4_800)
        assertEquals(Player.GENERATOR, still.playing)
        still.stopPlaying()
        // The fade, and the block in which the source says that it is over.
        repeat(2) { still.advance(4_800) }
        main.idle()
        assertNull(still.playing)

        val live = DemoAudioHub(DemoSignal.Sound.TONE)
        live.start()
        val reader = RingReader(live.ring)
        until("sound") { reader.read() == 0L && reader.count > 0 }
        live.stop()
        assertEquals(AudioHub.Phase.IDLE, live.phase)
    }

    @Test fun aLoopSkipsBeatsItMissedAndStops() {
        val loop = AnalysisLoop("test")
        val beats = AtomicInteger()
        loop.start(0.01) { if (beats.incrementAndGet() == 1) Thread.sleep(105) }
        Thread.sleep(200)
        loop.stop()
        assertFalse(loop.isRunning)
        Thread.sleep(30)
        val counted = beats.get()
        assertTrue("$counted beats", counted in 2..13)
        Thread.sleep(50)
        assertEquals(counted, beats.get())
    }
}
