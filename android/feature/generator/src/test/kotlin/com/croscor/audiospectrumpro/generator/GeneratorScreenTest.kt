package com.croscor.audiospectrumpro.generator

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.testing.PHONE
import com.croscor.audiospectrumpro.testing.PHONE_ON_ITS_SIDE
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.testing.TABLET
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class GeneratorScreenTest : PictureTest() {
    private fun open(theme: Theme = Theme.DARK, state: String? = null, prepare: AppEnvironment.() -> Unit = {}): AppEnvironment {
        val env = environment(demoState = state).apply(prepare)
        show(theme) { GeneratorScreen(env) }
        settle()
        return env
    }

    private fun picture(name: String, theme: Theme = Theme.DARK, state: String? = null, prepare: AppEnvironment.() -> Unit = {}) {
        open(theme, state, prepare)
        shoot(name)
    }

    private fun AppEnvironment.kind(kind: String) { settings.generatorKind.value = kind }

    // Pictures

    @Test fun tone() = picture("tone")
    @Test fun playing() = picture("tone-playing", state = "playing")
    @Test fun low() = picture("tone-low-on-the-phone-speaker", state = "playing") { settings.generatorFrequency.value = 82.4 }
    @Test fun sweep() = picture("sweep") { kind("sweep") }
    @Test fun sweepPlaying() = picture("sweep-playing", state = "sweep")
    @Test fun pink() = picture("pink") { kind("pink") }
    @Test fun white() = picture("white-light", Theme.LIGHT) { kind("white") }
    @Test fun toneLight() = picture("tone-light", Theme.LIGHT) { settings.generatorShape.value = "square"; settings.generatorOutput.value = "opposite" }
    @Test fun toneStage() = picture("tone-stage", Theme.STAGE, "playing")
    @Test fun sweepLight() = picture("sweep-light", Theme.LIGHT, "sweep")
    @Test fun sweepStage() = picture("sweep-stage", Theme.STAGE, "sweep")

    @Test @Config(qualifiers = "uk-$PHONE") fun ukrainian() = picture("tone-ukrainian", state = "playing") { settings.generatorFrequency.value = 63.0; settings.generatorShape.value = "sine" }
    @Test @Config(qualifiers = "uk-$PHONE") fun ukrainianSweep() = picture("sweep-ukrainian", state = "sweep")
    @Test @Config(qualifiers = "de-$PHONE") fun german() = picture("tone-german") { settings.generatorShape.value = "triangle"; settings.generatorOutput.value = "opposite"; settings.generatorFrequency.value = 31.5 }
    @Test @Config(qualifiers = "de-$PHONE") fun germanNoise() = picture("pink-german") { kind("pink") }
    @Test @Config(qualifiers = "ar-$PHONE") fun arabic() = picture("tone-arabic") { settings.generatorFrequency.value = 445.0 }
    @Test @Config(qualifiers = "ar-$PHONE") fun arabicSweep() = picture("sweep-arabic", state = "sweep")
    @Test @Config(qualifiers = "de-$PHONE", fontScale = 1.5f) fun largeText() = picture("tone-large-text", state = "playing") { settings.generatorFrequency.value = 50.0 }
    @Test @Config(qualifiers = "de-$PHONE", fontScale = 1.5f) fun largeTextSweep() = picture("sweep-large-text", state = "sweep")
    @Test @Config(qualifiers = "uk-$PHONE", fontScale = 1.5f) fun largeTextNoise() = picture("white-large-text") { kind("white") }
    @Test @Config(qualifiers = SMALL_PHONE) fun small() = picture("tone-small-phone")
    @Test @Config(qualifiers = SMALL_PHONE) fun smallSweep() = picture("sweep-small-phone", state = "sweep")
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun side() = picture("tone-landscape", state = "playing")
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun sideSweep() = picture("sweep-landscape", state = "sweep")
    @Test @Config(qualifiers = TABLET) fun tablet() = picture("tone-tablet", state = "playing")
    @Test @Config(qualifiers = TABLET) fun tabletSweep() = picture("sweep-tablet", state = "sweep")
    @Test @Config(qualifiers = TABLET) fun tabletNoise() = picture("pink-tablet") { kind("pink") }
    @Test @Config(qualifiers = TABLET_UPRIGHT) fun tabletUpright() = picture("tone-tablet-portrait")

    @Test fun shapes() {
        open()
        compose.onNodeWithContentDescription("Shape").performClick()
        settle()
        shoot("shapes")
        compose.onNodeWithText("Sawtooth").performClick()
        settle()
        compose.onNodeWithText("Sawtooth").assertExists()
    }

    @Test fun help() {
        open()
        compose.onNodeWithContentDescription("Help").performClick()
        settle(1_000)
        shoot("help")
    }

    // Hands

    @Test fun aTypedFrequencyIsTaken() {
        val env = open()
        compose.onNodeWithText("1000", substring = true).performClick()
        settle()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("5")
        settle(100)
        compose.onNodeWithText("Set").assertIsNotEnabled()
        field.performTextReplacement("1.5k")
        settle(100)
        shoot("enter-a-frequency")
        compose.onNodeWithText("Set").performClick()
        settle()
        assertEquals(1_500.0, env.settings.generatorFrequency.value, 0.0)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test fun theWheelFollowsTheFinger() {
        val env = open()
        // 115 of the 1150 dp are one octave: a tenth of the scale.
        compose.onNodeWithContentDescription("Frequency").performTouchInput {
            down(center)
            repeat(10) { advanceEventTime(50); moveBy(androidx.compose.ui.geometry.Offset(-11.5f * density, 0f)) }
            advanceEventTime(500)
            up()
        }
        settle(200)
        // The first part of the way, the touch slop, only tells a drag from a tap.
        assertEquals(1_900.0, env.settings.generatorFrequency.value, 110.0)
    }

    @Test fun theWheelRunsOnAfterAPushAndStopsUnderTheFinger() {
        val env = environment()
        show { CompositionLocalProvider(LocalReducedMotion provides false) { GeneratorScreen(env) } }
        settle()
        val wheel = compose.onNodeWithContentDescription("Frequency")
        val hz = env.settings.generatorFrequency

        wheel.performTouchInput { swipe(center, center.copy(x = center.x + 100 * density), 60) }
        settle(100)
        val early = hz.value
        settle(2_500)
        val end = hz.value
        assertTrue("ran from $early Hz to $end Hz", end < early * 0.7)

        wheel.performTouchInput { swipe(center, center.copy(x = center.x - 100 * density), 60) }
        settle(100)
        wheel.performTouchInput { down(center) }
        settle(50)
        val held = hz.value
        settle(500)
        assertEquals(held, hz.value, 0.0)
        wheel.performTouchInput { up() }
        settle(500)
        assertEquals(held, hz.value, 0.0)
        assertTrue("stopped at $held Hz on the way up from $end Hz", held > end)
    }

    @Test fun aQuickValueShowsItsNumberAndIsTaken() {
        val env = open { settings.generatorFrequency.value = 31.5 }
        // Wider than the least width of a key: the number has its room.
        compose.onNodeWithText("31.5").assertWidthIsAtLeast(52.dp)
        compose.onNodeWithText("100").performClick()
        settle(100)
        assertEquals(100.0, env.settings.generatorFrequency.value, 0.0)
    }

    @Test fun talkBackMovesTheWheelByAThirdOfAnOctave() {
        val env = open()
        val wheel = compose.onNodeWithContentDescription("Frequency")
        val before = wheel.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(before + 1) }
        settle(100)
        assertEquals(1_260.0, env.settings.generatorFrequency.value, 0.0)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1260\u00A0Hz, D♯6")).assertExists()
    }

    @Test fun theSpokenNoteFollowsTheConcertPitch() {
        open { settings.a4.value = 415.0; settings.generatorFrequency.value = 415.0 }
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "415\u00A0Hz, A4")).assertExists()
    }

    @Test fun theEndsOfTheSweepFollowTheConcertPitchToo() {
        open { kind("sweep"); settings.a4.value = 415.0; settings.sweepLow.value = 415.0; settings.sweepHigh.value = 830.0 }
        for (spoken in listOf("415\u00A0Hz, A4", "830\u00A0Hz, A5")) {
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, spoken)).assertExists()
        }
    }

    @Test fun aStepButtonStepsOnceAndRepeatsWhileHeld() {
        val env = open()
        val key = compose.onNodeWithText("+1\u00A0Hz")
        key.performTouchInput { click() }
        settle(100)
        assertEquals(1_001.0, env.settings.generatorFrequency.value, 0.0)
        key.performTouchInput { down(center) }
        settle(1_000)
        key.performTouchInput { up() }
        settle(200)
        val held = env.settings.generatorFrequency.value
        assertTrue("held to $held", held in 1_005.0..1_009.0)
        key.performClick()
        settle(100)
        assertEquals(held + 1, env.settings.generatorFrequency.value, 0.0)
    }

    @Test fun aFingerMovesTheNearerEndOfTheSweep() {
        val env = open { kind("sweep"); settings.sweepLow.value = 1_000.0; settings.sweepHigh.value = 1_300.0 }
        compose.onNodeWithContentDescription("To").performTouchInput {
            down(centerRight)
            moveBy(androidx.compose.ui.geometry.Offset(150 * density, 0f), 300)
            up()
        }
        settle(200)
        assertEquals(1_000.0, env.settings.sweepLow.value, 0.0)
        assertTrue(env.settings.sweepHigh.value > 8_000)
        compose.onNodeWithContentDescription("From").performTouchInput { swipeLeft(centerX, centerX - 150 * density) }
        settle(200)
        assertTrue(env.settings.sweepLow.value < 200)
    }

    @Test fun theButtonStartsAndStops() {
        val env = open()
        compose.onNodeWithText("Play").performClick()
        settle(100)
        compose.onNodeWithText("Stop").performClick()
        settle(100)
        compose.onNodeWithText("Play").assertExists()
        assertEquals(listOf("generator_play {type=tone}"), events.all)
        assertTrue(env.hub.playing != null)      // still fading: the made-up hub stands still
    }

    private companion object {
        const val SMALL_PHONE = "w360dp-h640dp-320dpi"
        const val TABLET_UPRIGHT = "w800dp-h1280dp-240dpi"
    }
}
