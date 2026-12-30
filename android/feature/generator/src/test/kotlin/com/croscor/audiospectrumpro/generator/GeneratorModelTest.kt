package com.croscor.audiospectrumpro.generator

import android.os.Looper
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.ui.AppEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** `GeneratorModelTests` of the iPhone app, and what only this version has. */
class GeneratorModelTest : PictureTest() {
    private fun AppEnvironment.pass(seconds: Double) {
        (hub as DemoAudioHub).advance((seconds * 48_000).toInt())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun choicesAreKeptButTheLevelIsNot() {
        val model = GeneratorModel(environment())
        assertEquals(-20.0, model.level, 0.0)
        model.level = -3.0
        model.kind = SignalKind.PINK
        assertEquals("noise has higher peaks", -12.0, model.level, 0.0)
        model.changeFrequency(82.44)
        model.changeSweepLow(300.0)
        model.changeSweepHigh(200.0)
        // A new environment reads the file again.
        val again = GeneratorModel(environment())
        assertEquals(SignalKind.PINK, again.kind)
        assertEquals(82.4, again.frequency, 0.0)
        assertEquals(-20.0, again.level, 0.0)
        assertTrue(again.sweepHigh > again.sweepLow)
    }

    @Test fun typedNumbers() {
        assertEquals(440.0, GeneratorModel.parse("440")!!, 0.0)
        assertEquals(82.4, GeneratorModel.parse(" 82,4 ")!!, 0.0)
        assertEquals(1_500.0, GeneratorModel.parse("1.5k")!!, 0.0)
        assertNull(GeneratorModel.parse("abc"))
        assertNull(GeneratorModel.parse(""))
        assertNull(GeneratorModel.parse("k"))
        assertNull(GeneratorModel.parse("-5"))
        // The iPhone app does not know the Arabic decimal sign.
        assertEquals(82.4, GeneratorModel.parse("٨٢٫٤")!!, 0.0)
        assertEquals(20.0, GeneratorModel.rounded(5.0), 0.0)
        assertEquals(20_000.0, GeneratorModel.rounded(99_999.0), 0.0)
    }

    /** Another tab takes the speaker: the generator must not claim that it still plays. */
    @Test fun theButtonFollowsTheSound() {
        val env = environment()
        val model = GeneratorModel(env)
        model.toggle()
        assertTrue(model.isOn)
        model.kind = SignalKind.WHITE
        env.pass(0.2)
        assertTrue("a change of the signal goes on playing", model.isOn)
        env.hub.play(SignalSource(ToneCore(WaveShape.SINE), SignalSource.Settings(level = -200.0)), Player.TUNER)
        env.pass(0.2)
        assertFalse(model.isOn)
        model.kind = SignalKind.TONE
        assertEquals("another choice does not take the speaker back", Player.TUNER, env.hub.playing)
        model.toggle()
        model.stop()
        assertFalse(model.isOn)
        env.pass(0.2)
        assertNull(env.hub.playing)
        assertEquals(listOf("generator_play {type=tone}", "generator_play {type=tone}"), events.all)
    }

    @Test fun aSweepThatDoesNotRepeatSwitchesTheButtonOff() {
        val env = environment()
        val model = GeneratorModel(env)
        model.kind = SignalKind.SWEEP
        model.sweepRepeats = false
        model.sweepDuration = 1.0
        model.toggle()
        env.pass(0.5)
        assertTrue(model.isOn)
        assertEquals(632.0, model.sweepPlace.hz, 10.0)
        env.pass(0.6)
        assertFalse(model.isOn)
    }

    @Test fun theShellStopsIt() {
        val env = environment()
        val model = GeneratorModel(env)
        model.toggle()
        env.pass(0.1)
        env.hub.stopPlaying()
        env.pass(0.1)
        assertFalse(model.isOn)
    }
}
