package com.croscor.audiospectrumpro.levels

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** From the ring to the number. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MeterFeedTest {
    /** Not a demo for the feed, and with a number of channels to choose. */
    private class Mixer(demo: DemoAudioHub = DemoAudioHub(isLive = false)) : AudioHub by demo { override var channels = 1 }

    private val hub = Mixer()
    private var reading = LoudnessReading()
    private val feed = MeterFeed("test", hub, make = ::LoudnessMeter, deliver = { reading = it })

    private fun wait(until: () -> Boolean) {
        for (turn in 0 until 100) {
            shadowOf(Looper.getMainLooper()).idle()
            if (until()) return
            Thread.sleep(50)
        }
    }

    /** A mixer with sound on the right only, on both sides, then a mono microphone. */
    @Test fun bothChannelsOfAStereoInputCount() {
        val tone = sine(1_000.0, -20.0, 1.0)
        val nothing = silence(tone.size)
        for ((sides, channels, expected) in listOf(
            Triple(nothing to tone, 2, -23.0), Triple(tone to tone, 2, -20.0), Triple(tone to nothing, 1, -23.0),
        )) {
            hub.channels = channels
            feed.reset()
            feed.start()
            // The feed hears what comes after its start.
            Thread.sleep(300)
            hub.ring.write(sides.first, second = if (channels == 2) sides.second else null)
            wait { reading.elapsed in 0.95..1.05 }
            assertEquals(expected, reading.integrated, 0.1)
            feed.stop()
            shadowOf(Looper.getMainLooper()).idle()
            reading = LoudnessReading()
        }
    }

    /** What was in the ring before the tap on "Start over" came back in the new measurement on the iPhone. */
    @Test fun startOverSkipsWhatWasHeardBefore() {
        feed.start()
        Thread.sleep(300)
        // Both come between two looks into the ring, or the loud tone is measured and then forgotten: right in either case.
        hub.ring.write(sine(1_000.0, -1.0, 2.0))
        feed.reset()
        Thread.sleep(300)
        hub.ring.write(sine(1_000.0, -20.0, 1.0))
        wait { reading.elapsed in 0.95..1.05 }
        assertEquals(1.0, reading.elapsed, 0.05)
        assertEquals(-23.0, reading.integrated, 0.1)
        assertTrue(reading.truePeak < -15)
        feed.stop()
    }
}
