package com.croscor.audiospectrumpro.levels

import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.croscor.audiospectrumpro.audio.AudioRoute
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.levels.LoudnessTarget.Adjustment
import com.croscor.audiospectrumpro.levels.LoudnessTarget.STREAMING
import com.croscor.audiospectrumpro.ui.Fmt
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MeaningTest {
    private fun fmt(language: String) = Fmt(Locale.forLanguageTag(language), "Hz", "kHz", "dB", "s")

    @Test fun safeTime() {
        assertEquals(8 * 3_600.0, Exposure.safeTime(85.0), 1.0)
        assertEquals(4 * 3_600.0, Exposure.safeTime(88.0), 1.0)
        assertEquals(15 * 60.0, Exposure.safeTime(100.0), 1.0)
        for ((level, seconds) in listOf(85 to 8 * 3_600, 86 to 6 * 3_600, 101 to 10 * 60, 80 to 24 * 3_600, 119 to 10, 121 to 7, 124 to 3, 135 to 1)) {
            assertEquals("$level", seconds.toDouble(), Exposure.spoken(Exposure.safeTime(level.toDouble())), 0.0)
        }
    }

    @Test fun timesInWords() {
        assertEquals("4 hours", fmt("en").spokenTime(4 * 3_600.0))
        assertEquals("1 hour, 30 minutes", fmt("en").spokenTime(5_400.0))
        assertEquals("15 Minuten", fmt("de").spokenTime(900.0))
        assertTrue(fmt("ar-EG").spokenTime(900.0).contains("15"))
        assertEquals("0:07", clock(7.9))
        assertEquals("2:34", clock(154.0))
        assertEquals("1:02:34", clock(3_754.0))
    }

    @Test fun wordsDoNotJump() {
        val steady = SteadyLevel()
        for (level in listOf(64.8, 65.4, 63.6, 65.2)) steady.follow(level)
        assertEquals(65.0, steady.value!!, 0.0)
        steady.follow(65.9)
        assertEquals(66.0, steady.value!!, 0.0)
        steady.follow(64.2)
        assertEquals(64.0, steady.value!!, 0.0)
        assertEquals(Surroundings.BEDROOM, Surroundings.at(20.0))
        assertEquals(Surroundings.RESTAURANT, Surroundings.at(65.0))
        assertEquals(Surroundings.SIREN, Surroundings.at(140.0))
    }

    @Test fun targets() {
        assertEquals(2.3, STREAMING.distance(-11.68), 0.0)
        assertEquals(Adjustment.Down(3.1), STREAMING.adjustment(-10.9, -0.3))
        assertEquals(Adjustment.None, STREAMING.adjustment(-14.02, -3.0))
        assertEquals(Adjustment.Up(2.0), STREAMING.adjustment(-16.0, -6.0))
        assertEquals(Adjustment.UpToPeak(2.0), STREAMING.adjustment(-20.0, -3.0))
        assertEquals(Adjustment.NoRoom, STREAMING.adjustment(-20.0, -0.5))
    }

    @Test fun numbersFromAnotherMeter() {
        assertEquals(74.5, MeterInput.parse("74.5")!!, 0.0)
        assertEquals(74.5, MeterInput.parse(" 74,5 ")!!, 0.0)
        assertEquals(74.5, MeterInput.parse("٧٤٫٥")!!, 0.0)
        assertNull(MeterInput.parse(""))
        assertNull(MeterInput.parse("7.4.5"))
        assertNull(MeterInput.parse("900"))
    }

    private val builtIn = AudioRoute("Phone", "built-in")
    private val usb = AudioRoute("USB microphone", "usb:one:1", isBuiltInMicrophone = false)

    @Test fun calibrationBelongsToOneMicrophoneOfOnePhone() {
        val stored = mutableStateOf("")
        val store = CalibrationStore(stored, "Phone 1").apply { select(usb) }
        assertNull(store.current)
        assertEquals(105.0, store.offset, 0.0)
        store.save(101.5)
        store.select(usb.copy(inputID = "usb:one:2"))
        assertNull("the same name, another microphone", store.current)
        store.save(120.0)

        val restarted = CalibrationStore(stored, "Phone 1").apply { select(usb) }
        assertEquals(101.5, restarted.offset, 0.0)
        restarted.select(usb.copy(inputID = "usb:one:2"))
        assertEquals(120.0, restarted.offset, 0.0)
        restarted.remove()
        assertNull(restarted.current)
        assertNull(CalibrationStore(stored, "Phone 2").apply { select(usb) }.current)
        assertEquals(101.5, CalibrationStore(stored, "Phone 1").apply { select(usb) }.offset, 0.0)
    }

    /** One phone has two sensitivities: the sound as it is, and the one made ready for speech. */
    @Test fun theUsualOffsetFollowsTheWayThePhoneListens() {
        val store = CalibrationStore(mutableStateOf("not JSON"), "Phone 1")
        store.select(builtIn)
        assertEquals(94.0, -36 + store.offset, 0.0)
        assertTrue(154.0 in store.allowed)
        assertFalse(156.0 in store.allowed)
        store.save(127.0)
        store.select(builtIn.copy(inputID = "built-in:processed", isUnprocessed = false))
        assertEquals(90.0, -22.35 + store.offset, 0.001)
        assertNull(store.current)
    }

    @Test fun comparison() {
        val store = CalibrationStore(mutableStateOf(""), "Phone 1").apply { select(usb) }
        var average: Double? = null
        val comparison = Comparison(store) { average }
        comparison.type("74")
        assertNull("nothing was heard yet", comparison.offset)
        average = -30.0
        comparison.type("74")
        assertEquals(104.0, comparison.offset!!, 0.0)
        assertEquals(104.0, comparison.shownOffset, 0.0)
        comparison.type("150")
        assertTrue(comparison.isTooFar)
        assertEquals("the phone does not follow a mistake", 105.0, comparison.shownOffset, 0.0)
        comparison.type("")
        comparison.step(0.1, fmt("de"))
        assertEquals("from what the phone shows, 75", "75,1", comparison.typed)
        assertEquals(105.1, comparison.offset!!, 1e-9)
        comparison.clear()
        assertNull(comparison.offset)
    }

    /** On the iPhone the average for a comparison reached back over a pause, into another place and time. */
    @Test fun comparisonUsesTheSoundSinceTheLastPause() {
        val session = LevelSession(DemoAudioHub(isLive = false), CalibrationStore(mutableStateOf(""), "Phone 1"))
        val meter = SoundLevelMeter(48_000.0)
        meter.hear(sine(1_000.0, -10.0, 5.0))
        meter.interrupt()
        meter.hear(sine(1_000.0, -40.0, 2.5))
        session.show(meter.reading)
        assertEquals(-43.01, session.recentAverage()!!, 0.05)
    }
}
