package com.croscor.audiospectrumpro.spectrum

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.dsp.DemoSignal.Sound
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.TestSound
import com.croscor.audiospectrumpro.testing.HALF_A_SCREEN
import com.croscor.audiospectrumpro.testing.PHONE
import com.croscor.audiospectrumpro.testing.PHONE_ON_ITS_SIDE
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.testing.TABLET
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.SharePicture
import com.croscor.audiospectrumpro.ui.Theme
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val SMALL_PHONE = "w360dp-h640dp-320dpi"

/** What the screen looks like. The pictures are looked at by a person; the tests only see to it that they can be taken. */
class SpectrumPicturesTest : SpectrumTest() {
    private fun picture(name: String, sound: Sound = Sound.MUSIC, theme: Theme = Theme.DARK, seconds: Double = 0.5, prepare: SpectrumModel.() -> Unit = {}) {
        open(sound, theme)
        hear(seconds)
        model.prepare()
        settle(300)
        shoot(name)
    }

    @Test fun spectrum() = picture("spectrum")
    @Test fun light() = picture("spectrum-light", theme = Theme.LIGHT)
    @Test fun stage() = picture("spectrum-stage", theme = Theme.STAGE)
    @Test fun advice() = picture("advice", seconds = 4.0)
    @Test fun adviceSheet() = picture("advice-sheet", seconds = 4.0) { openAdvice() }
    @Test fun adviceSheetWithoutAdvice() = picture("advice-sheet-empty", Sound.QUIET, Theme.LIGHT) { openAdvice() }
    @Test fun cursor() = picture("cursor") { cursor = 2_500.0 }
    @Test fun frozen() = picture("frozen", seconds = 2.0) { cursor = 162.0; toggleFreeze() }
    @Test fun frozenLight() = picture("frozen-light", theme = Theme.LIGHT, seconds = 2.0) { toggleFreeze() }
    @Test fun tilt() = picture("tilt") { isTilted = true }
    @Test fun quiet() = picture("quiet", Sound.QUIET)
    @Test fun feedback() = picture("feedback", Sound.HOWL, seconds = 2.5)
    @Test fun feedbackSheet() = picture("feedback-sheet", Sound.HOWL, seconds = 2.5) { openAdvice() }
    @Test fun bars() = picture("bars") { mode = SpectrumMode.BARS }
    @Test fun barsWithCursor() = picture("bars-cursor") { mode = SpectrumMode.BARS; toggleCompare(); cursor = 160.0 }
    @Test fun barsLight() = picture("bars-light", theme = Theme.LIGHT) { mode = SpectrumMode.BARS }
    @Test fun scope() = picture("scope", Sound.GUITAR, seconds = 1.0) { mode = SpectrumMode.SCOPE }
    @Test fun scopeTone() = picture("scope-tone", Sound.TONE, Theme.LIGHT, 1.0) { mode = SpectrumMode.SCOPE; scopeTime = 0.005; scopeHeight = 2.0 }
    @Test fun scopeWithoutTone() = picture("scope-quiet", Sound.QUIET) { mode = SpectrumMode.SCOPE }

    @Test fun holdAndCompare() {
        open()
        model.holdsPeaks = true
        hear(1.0)
        model.toggleCompare()
        model.cursor = 162.0
        hear(1.0)
        shoot("hold-compare")
    }

    @Test fun clipping() {
        open(Sound.TONE)
        model.mode = SpectrumMode.SCOPE
        hear(0.7) { frame -> FloatArray(HOP) { (1.6 * TestSound.sine(220.0, frame * HOP + it)).coerceIn(-1.0, 1.0).toFloat() } }
        shoot("scope-clipping")
    }

    @Test fun options() {
        open()
        hear(0.5)
        compose.onNodeWithContentDescription("Chart settings").performClick()
        settle(500)
        shoot("options")
    }

    @Test fun help() {
        open()
        hear(0.5)
        compose.onNodeWithContentDescription("Help").performClick()
        settle(500)
        shoot("help")
    }

    @Test fun scopeTimes() {
        open(Sound.GUITAR)
        model.mode = SpectrumMode.SCOPE
        hear(0.5)
        compose.onNodeWithContentDescription("Time per screen, Automatic").performClick()
        settle(300)
        shoot("scope-times")
    }

    @Test fun shared() {
        val env = environment()
        val model = env.model { SpectrumModel(env) }
        show(Theme.LIGHT) {
            WhileListening(env.hub, model::start, model::stop)
            SharePicture("Spectrum", Date(1_798_000_000_000)) { SharedChart(model, 440.0) }
        }
        this.env = env
        hear(2.0)
        shoot("shared")
    }

    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun fullScreen() = picture("full-screen", seconds = 1.0) { cursor = 162.0 }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun fullScreenFrozen() = picture("full-screen-frozen", theme = Theme.LIGHT, seconds = 2.0) { toggleFreeze() }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun fullScreenFeedback() = picture("full-screen-feedback", Sound.HOWL, seconds = 2.5)
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun fullScreenScope() = picture("full-screen-scope", Sound.GUITAR) { mode = SpectrumMode.SCOPE }
    @Test @Config(qualifiers = "ar-w640dp-h360dp-land-320dpi", fontScale = 1.5f) fun fullScreenSmallArabic() =
        picture("full-screen-small-arabic", Sound.HOWL, seconds = 2.5) { cursor = 1_250.0 }
    @Test @Config(qualifiers = TABLET) fun tablet() = picture("tablet", seconds = 4.0)
    @Test @Config(qualifiers = TABLET) fun tabletLight() = picture("tablet-light", Sound.HOWL, Theme.LIGHT, 2.5) { mode = SpectrumMode.BARS }
    @Test @Config(qualifiers = HALF_A_SCREEN) fun halfAScreen() = picture("half-a-screen")
    @Test @Config(qualifiers = SMALL_PHONE) fun smallPhone() = picture("small-phone", seconds = 1.0) { cursor = 162.0; toggleCompare() }
    @Test @Config(qualifiers = PHONE, fontScale = 1.5f) fun largeText() = picture("large-text", seconds = 4.0) { cursor = 162.0; toggleFreeze() }
    @Test @Config(qualifiers = "uk-$PHONE") fun ukrainian() = picture("ukrainian", seconds = 4.0) { cursor = 162.0; toggleCompare() }
    @Test @Config(qualifiers = "uk-$SMALL_PHONE", fontScale = 1.5f) fun ukrainianSmallLargeText() =
        picture("ukrainian-small-large-text", theme = Theme.LIGHT) { cursor = 1_250.0; toggleCompare() }
    @Test @Config(qualifiers = "de-$PHONE") fun german() = picture("german", theme = Theme.LIGHT, seconds = 4.0) { openAdvice() }
    @Test @Config(qualifiers = "de-$SMALL_PHONE") fun germanSmall() = picture("german-small", seconds = 4.0) { toggleFreeze() }
    @Test @Config(qualifiers = "ar-$PHONE") fun arabic() = picture("arabic", seconds = 4.0) { cursor = 162.0 }
    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun arabicLargeText() = picture("arabic-large-text", Sound.GUITAR) { mode = SpectrumMode.SCOPE }
    @Test @Config(qualifiers = "ar-$TABLET") fun arabicTablet() = picture("arabic-tablet", seconds = 4.0) { cursor = 162.0 }

    @Test @Config(qualifiers = "uk-$PHONE") fun ukrainianOptions() {
        open(theme = Theme.LIGHT)
        hear(0.5)
        compose.onNodeWithContentDescription("Параметри графіка").performClick()
        settle(500)
        shoot("ukrainian-options")
    }
}

/** What the screen does. */
class SpectrumScreenTest : SpectrumTest() {
    private val chart: SemanticsNodeInteraction get() = compose.onNodeWithContentDescription("Spectrum")

    /** A place on the chart, in pixels from its left edge. */
    private fun x(hz: Double) = (chart.fetchSemanticsNode().size.width * FrequencyScale.position(hz)).toFloat()

    @Test fun theCursorFollowsTheFingerAndATapRemovesIt() {
        open()
        hear(1.0)
        val quiet = 7_000.0
        chart.performTouchInput { down(center.copy(x = x(quiet))) }
        settle(50)
        assertEquals(quiet, model.cursor!!, quiet * 0.02)
        chart.performTouchInput { moveTo(center.copy(x = x(12_000.0))); up() }
        settle(50)
        assertEquals(12_000.0, model.cursor!!, 240.0)
        // A tap somewhere else moves it, a tap on it takes it away.
        chart.performTouchInput { click(center.copy(x = x(quiet))) }
        settle(50)
        assertEquals(quiet, model.cursor!!, quiet * 0.02)
        chart.performTouchInput { click(center.copy(x = x(quiet) + 4)) }
        settle(50)
        assertNull(model.cursor)
    }

    @Test fun aPeakCatchesTheCursor() {
        open()
        hear(1.0)
        val peak = model.summary.peaks.first().hz
        chart.performTouchInput { click(center.copy(x = x(peak) + 8.dp.toPx())) }
        settle(50)
        assertEquals(peak, model.cursor!!, 0.001)
    }

    @Test fun aBrokenOffTouchLeavesTheCursorWhereItWas() {
        open()
        hear(0.5)
        model.cursor = 300.0
        chart.performTouchInput { down(center.copy(x = x(6_000.0))); moveBy(center.copy(x = 90f, y = 0f)); cancel() }
        settle(50)
        assertEquals(300.0, model.cursor!!, 0.0)
    }

    @Test fun aPageThatScrollsTakesTheTouchBack() {
        val env = environment()
        val model = env.model { SpectrumModel(env) }
        show {
            WhileListening(env.hub, model::start, model::stop)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SpectrumChart(model, 440.0, Modifier.height(300.dp))
                Spacer(Modifier.height(2_000.dp))
            }
        }
        this.env = env
        hear(0.5)
        chart.performTouchInput { down(center); repeat(10) { moveBy(center.copy(x = 0f, y = -30f)) }; up() }
        settle(50)
        assertNull(model.cursor)
    }

    @Test fun talkBackReadsAndMovesTheCursor() {
        open()
        hear(1.2)
        fun spoken() = chart.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
        assertTrue(spoken(), spoken().startsWith("Strongest"))
        val band = chart.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(band + 1) }
        hear(1.2)
        assertEquals(ThirdOctave.nominal(band.toInt() + 1), model.cursor!!, 0.0)
        assertTrue(spoken(), spoken().startsWith("Cursor at"))
    }

    @Test fun freezeStopsThePictureAndNamesThePeaks() {
        open()
        hear(1.5)
        compose.onNodeWithText("Freeze").performClick()
        settle(200)
        val picture = model.frame.value
        (env.hub as DemoAudioHub).advance(HOP)
        settle(200)
        assertTrue(picture === model.frame.value)
        assertTrue(model.look.labels.isNotEmpty())
        compose.onNodeWithText("Resume").performClick()
        hear(0.2)
        assertTrue(picture !== model.frame.value)
        assertTrue(model.look.labels.isEmpty())
        assertTrue("${events.all}", "spectrum_freeze" in events.all)
    }

    @Test fun compareShowsTheDifference() {
        open()
        hear(1.0)
        assertNull(model.reading()!!.difference)
        compose.onNodeWithText("Compare").performClick()
        hear(0.3)
        assertNotNull(model.reading()!!.difference)
        compose.onNodeWithText("Compare").performClick()
        assertNull(model.reference)
        assertTrue("${events.all}", "spectrum_compare" in events.all)
    }

    @Test fun silenceBeforeTheFirstPictureIsNoReference() {
        val model = SpectrumModel(environment())
        model.toggleCompare()
        assertNull(model.reference)
    }

    @Test fun anEntryOfTheAdvicePutsTheCursorThere() {
        open()
        hear(4.0)
        val advice = model.summary.advice.first()
        compose.onNodeWithText("Advice").performClick()
        settle(500)
        assertTrue(model.isAdviceOpen)
        model.show(advice.hz)
        assertTrue(model.isShown(advice.hz))
    }

    @Test fun theChosenViewIsCountedAndRemembered() {
        open()
        hear(0.2)
        compose.onNodeWithText("Bars").performClick()
        settle(100)
        assertEquals(SpectrumMode.BARS, model.mode)
        assertTrue("${events.all}", "spectrum_mode {mode=bars}" in events.all)
        assertEquals(SpectrumMode.BARS, SpectrumModel(env).mode)
    }

    @Test fun aTurnOfThePhoneKeepsTheHeldPeaks() {
        open()
        model.holdsPeaks = true
        hear(1.0)
        val began = model.frame.value.began
        model.stop()
        model.start()
        hear(0.1)
        assertEquals(began, model.frame.value.began)
    }
}

/** The screen with a made-up microphone whose time goes on by hand. */
abstract class SpectrumTest : PictureTest() {
    protected lateinit var env: AppEnvironment
    internal val model: SpectrumModel get() = env.model { SpectrumModel(env) }

    protected fun open(sound: Sound = Sound.MUSIC, theme: Theme = Theme.DARK) {
        val env = environment(sound)
        this.env = env
        show(theme) { SpectrumScreen(env) }
        settle(200)
    }

    /** Lets [seconds] of sound pass, frame by frame as in the app. [make] writes the sound of a frame instead of the demo. */
    protected fun hear(seconds: Double, make: ((frame: Int) -> FloatArray)? = null) {
        repeat((seconds * TestSound.RATE / HOP).toInt()) { index ->
            val last = model.frame.value
            if (make == null) (env.hub as DemoAudioHub).advance(HOP) else env.hub.ring.write(make(index))
            val end = System.nanoTime() + 2_000_000_000
            while (model.frame.value === last && System.nanoTime() < end) Thread.sleep(1)
            if (index % 6 == 0) settle(50)
        }
        settle(150)
    }

    protected companion object { const val HOP = 800 }
}
