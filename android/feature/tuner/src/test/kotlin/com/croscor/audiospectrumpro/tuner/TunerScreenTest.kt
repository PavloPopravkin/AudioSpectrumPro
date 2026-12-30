package com.croscor.audiospectrumpro.tuner

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.testing.HALF_A_SCREEN
import com.croscor.audiospectrumpro.testing.PHONE
import com.croscor.audiospectrumpro.testing.PHONE_ON_ITS_SIDE
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.testing.TABLET
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Every state of the tuner in pictures, and what a tap does. */
class TunerScreenTest : PictureTest() {
    private val timbre = listOf(0.10, 0.05, 0.04, 0.03)

    private fun guitar(state: String? = null) = environment(DemoSignal.Sound.GUITAR, state).apply { settings.tunerInstrument.value = "guitar" }

    private fun model(env: AppEnvironment) = env.model { TunerModel(env) }

    /** Lets the made-up room go on for so many seconds while the tuner listens. */
    private fun listen(env: AppEnvironment, seconds: Double) = repeat((seconds / 0.05).toInt()) {
        (env.hub as DemoAudioHub).advance(2_400)
        settle(50)
    }

    /** Somebody plays this note for a second. */
    private fun pluck(env: AppEnvironment, midi: Int, cents: Double = 0.0) {
        val sound = string(Pitch.frequency(midi) * Math.pow(2.0, cents / 1200), timbre, seconds = 1.0)
        for (start in sound.indices step 2_400) {
            env.hub.ring.write(sound.copyOfRange(start, start + 2_400))
            settle(50)
        }
    }

    private fun picture(name: String, env: AppEnvironment, theme: Theme = Theme.DARK) {
        show(theme) { TunerScreen(env) }
        settle()
        shoot(name)
    }

    @Test fun flat() {
        val env = guitar()
        picture("flat", env)
        val reading = model(env).reading!!
        assertEquals(40, reading.target)
        // The string is 6.93 cents low, and the hiss of the demo room moves this one window by 0.6 more. The same window
        // worked out apart from the app gives -7.532; what remains on average is in PitchDetectorTest.
        assertEquals(-7.532, reading.cents, 0.01)
        compose.onNodeWithText("Too low").assertIsDisplayed()
    }

    @Test fun inTune() {
        val env = guitar("intune")
        show(Theme.LIGHT) { TunerScreen(env) }
        listen(env, 0.8)
        shoot("in-tune-light")
        assertTrue(model(env).reading!!.isInTune)
        assertEquals(setOf(0), model(env).tuned)
    }

    @Test fun sharpInTheStageTheme() {
        val env = guitar()
        env.settings.a4.value = 432.0
        picture("sharp-stage", env, Theme.STAGE)
        compose.onNodeWithText("Too high").assertIsDisplayed()
    }

    @Test fun waiting() = picture("waiting", environment(DemoSignal.Sound.QUIET).apply { settings.tunerInstrument.value = "guitar" })

    @Test fun waitingInTheLight() = picture("waiting-chromatic-light", environment(DemoSignal.Sound.QUIET), Theme.LIGHT)

    @Test fun chromatic() {
        val env = environment(DemoSignal.Sound.TONE)
        picture("chromatic", env)
        assertEquals(83, model(env).reading?.target)
    }

    @Test fun theNoteStaysWhileTheStringFades() {
        val env = guitar()
        show { TunerScreen(env) }
        settle()
        repeat(14) { env.hub.ring.write(FloatArray(2_400)); settle(50) }
        shoot("held")
        assertTrue(model(env).reading!!.isHeld)
    }

    @Test fun aTapPlaysTheNoteAndKeepsTheTunerOnIt() {
        val env = guitar()
        val model = model(env)
        show { TunerScreen(env) }
        settle()
        assertEquals(40, model.reading?.target)
        compose.onNodeWithContentDescription("String 5, A2").performClick()
        settle(200)
        assertEquals(Player.TUNER, env.hub.playing)
        // What was heard before belongs to another string, and the phone does not listen to itself.
        assertNull(model.reading)
        compose.onNodeWithText("This is A2").assertIsDisplayed()
        compose.onNodeWithContentDescription("String 5, A2").assertIsSelected()
        shoot("tone")
        listen(env, StringTone.DURATION + 0.2)
        assertNull(env.hub.playing)
        assertNull(model.playing)
        assertNull("still deaf", model.reading)
        compose.onNodeWithText("Play A2").assertIsDisplayed()
        shoot("locked-waiting")
        listen(env, 0.6)
        assertEquals("only the chosen string counts", 45, model.reading?.target)
        shoot("locked")
        compose.onNodeWithContentDescription("String 5, A2").performClick()
        settle(200)
        assertNull(model.locked)
        assertEquals(40, model.reading?.target)
        assertEquals(listOf("tuner_tone"), events.all)
    }

    @Test fun allStringsInTune() {
        var goodMoments = 0
        val env = environment(DemoSignal.Sound.QUIET).apply { settings.tunerInstrument.value = "guitar"; onGoodMoment = { goodMoments++ } }
        show { TunerScreen(env) }
        settle(200)
        for (note in model(env).strings) pluck(env, note, cents = 0.5)
        shoot("all-in-tune")
        assertEquals((0..5).toSet(), model(env).tuned)
        compose.onNodeWithText("All strings are in tune").assertIsDisplayed()
        assertEquals(1, goodMoments)
    }

    @Test fun anotherInstrumentForgetsWhatWasHeard() {
        val env = guitar("intune")
        show { TunerScreen(env) }
        listen(env, 0.8)
        val model = model(env)
        assertEquals(setOf(0), model.tuned)
        compose.runOnUiThread {
            model.choose(TunerInstrument.VIOLIN)
            assertNull(model.reading)
        }
        settle(200)
        assertEquals(emptySet<Int>(), model.tuned)
        assertNull("no violin goes that low", model.reading)
        compose.runOnUiThread { model.choose(TunerInstrument.BASS) }
        settle(300)
        assertEquals("the nearest string of a bass is D2", 38, model.reading?.target)
        assertEquals(listOf("tuner_instrument {instrument=violin}", "tuner_instrument {instrument=bass}"), events.all)
    }

    @Test fun capoRaisesTheStringsOnlyWhereThereIsOne() {
        val env = environment()
        env.settings.tunerInstrument.value = "guitar"
        env.settings.tunerTuning.value = 1
        env.settings.tunerCapo.value = 2
        val model = model(env)
        assertEquals(listOf(40, 47, 52, 57, 61, 66), model.strings)
        model.choose(TunerInstrument.VIOLIN)
        assertEquals(listOf(55, 62, 69, 76), model.strings)
        assertEquals("violin", env.settings.tunerInstrument.value)
        assertEquals(0, env.settings.tunerTuning.value)
    }

    @Test fun nothingChosenMeansEveryNote() = assertEquals(TunerInstrument.CHROMATIC, model(environment()).instrument)

    @Test fun setup() {
        val env = guitar("strings")
        picture("setup", env)
        repeat(3) { compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Tuning"))).performTouchInput { swipeUp() }; settle(300) }
        compose.onNodeWithContentDescription("Capo +").performClick()
        compose.onNodeWithText("442").performClick()
        settle(300)
        shoot("setup-end")
        assertEquals(1, env.settings.tunerCapo.value)
        assertEquals(442.0, env.settings.a4.value, 0.0)
        assertEquals(41, model(env).strings[0])
    }

    @Test fun help() = help("help")

    @Config(qualifiers = "de-$PHONE", fontScale = 1.5f)
    @Test fun helpWithLargeText() = help("large-text-help")

    private fun help(name: String) {
        val env = guitar()
        show { TunerScreen(env) }
        settle()
        compose.onNodeWithContentDescription(context.getString(R.string.app_help)).performClick()
        settle(600)
        shoot(name)
    }

    @Test fun manyChoicesOnOneButton() {
        val env = guitar()
        env.settings.tunerTuning.value = 4
        env.settings.tunerCapo.value = 9
        env.settings.a4.value = 443.0
        picture("setup-button", env)
    }

    @Config(qualifiers = "uk-$PHONE")
    @Test fun ukrainian() = picture("ukrainian", guitar())

    @Config(qualifiers = "de-$PHONE")
    @Test fun german() = picture("german", guitar("intune"))

    @Config(qualifiers = "de-$PHONE")
    @Test fun germanSetup() = picture("german-setup", guitar("strings").apply { settings.tunerTuning.value = 5 })

    @Config(qualifiers = "ar-$PHONE")
    @Test fun arabic() = picture("arabic", guitar())

    @Config(qualifiers = "ar-$PHONE")
    @Test fun arabicSetup() = picture("arabic-setup", guitar("strings").apply { settings.tunerTuning.value = 4 })

    @Config(qualifiers = "ar-$PHONE")
    @Test fun arabicKeyboard() = picture("arabic-keyboard", environment(DemoSignal.Sound.TONE))

    @Config(fontScale = 1.5f)
    @Test fun largeText() = picture("large-text", guitar())

    @Config(qualifiers = "de-$PHONE", fontScale = 1.5f)
    @Test fun largeTextSetup() = picture("large-text-setup", guitar("strings"))

    @Config(fontScale = 1.5f)
    @Test fun largeTextKeyboard() = picture("large-text-keyboard", environment(DemoSignal.Sound.TONE))

    @Config(qualifiers = PHONE_ON_ITS_SIDE)
    @Test fun onItsSide() = picture("side", guitar())

    @Config(qualifiers = "de-$PHONE_ON_ITS_SIDE", fontScale = 1.5f)
    @Test fun onItsSideWithLargeText() = picture("side-large-text", guitar())

    @Config(qualifiers = "w360dp-h560dp-320dpi")
    @Test fun smallPhone() = picture("small-phone", guitar())

    /** A phone of 16:9 without the bars of the system and the tabs of the app. */
    @Config(qualifiers = "w411dp-h600dp-420dpi")
    @Test fun smallPhoneKeyboard() = picture("small-phone-keyboard", environment(DemoSignal.Sound.TONE))

    @Config(qualifiers = HALF_A_SCREEN)
    @Test fun halfAScreen() = picture("half-a-screen", guitar())

    @Config(qualifiers = TABLET)
    @Test fun tablet() = picture("tablet", guitar())

    @Config(qualifiers = TABLET)
    @Test fun tabletKeyboard() = picture("tablet-keyboard-light", environment(DemoSignal.Sound.TONE), Theme.LIGHT)

    @Config(qualifiers = "w800dp-h1280dp-240dpi")
    @Test fun tabletUpright() = picture("tablet-upright", guitar())
}
