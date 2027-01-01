package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.annotation.Config

private const val DAY = 1_798_000_000_000

class LevelsScreenTest : PictureTest() {
    /** With the room that the bar of the system and the tabs take away. */
    private fun open(state: String, theme: Theme = Theme.DARK, prepare: (AppEnvironment) -> Unit = {}): LevelsModel {
        val env = environment(demoState = state)
        prepare(env)
        show(theme) { Box(Modifier.fillMaxSize().padding(top = 24.dp, bottom = 80.dp)) { LevelsScreen(env) } }
        settle(900)
        return env.model { error("the screen makes it") }
    }

    /** As if this microphone had been compared with another meter. */
    private fun AppEnvironment.calibrate(offset: Double) =
        CalibrationStore(settings.levelsCalibrations).run { select(hub.route); save(offset, Date(DAY)) }

    @Test fun level() { open("level"); shoot("level") }
    @Test fun levelLight() { open("level", Theme.LIGHT) { it.calibrate(118.0) }; shoot("level-loud-light") }
    @Test fun levelStage() { open("level", Theme.STAGE) { it.calibrate(126.0) }; shoot("level-very-loud-stage") }
    @Test fun levelQuiet() {
        open("level") { it.calibrate(60.0); it.settings.levelsWeighting.value = "c"; it.settings.levelsSpeed.value = "slow" }
        shoot("level-quiet-c-slow")
    }
    @Test fun levelWithoutSoundYet() {
        val env = environment(demoState = "level")
        show { LevelsScreen(env) }
        compose.waitForIdle()
        shoot("level-first-moment")
    }
    @Test fun loudness() { open("loudness"); shoot("loudness") }
    @Test fun loudnessLight() { open("loudness", Theme.LIGHT); shoot("loudness-light") }
    @Test fun loudnessStage() { open("loudness", Theme.STAGE); shoot("loudness-stage") }
    @Test fun file() { open("file"); shoot("file") }
    @Test fun fileLight() { open("file", Theme.LIGHT); shoot("file-light") }
    @Test fun fileStage() { open("file", Theme.STAGE); shoot("file-stage") }

    private fun openFile(name: String, state: FileSession.State) {
        val model = open("file")
        model.file.state = state
        settle(300)
        shoot(name)
    }

    @Test fun fileEmpty() = openFile("file-empty", FileSession.State.Empty)
    @Test fun fileMeasuring() = openFile("file-measuring", FileSession.State.Measuring("Morning light, final mix with a name that is much too long for one line.wav", 0.42))
    @Test fun fileFailed() = openFile("file-failed", FileSession.State.Failed(FileProblem.UNREADABLE))
    @Test fun fileProtected() = openFile("file-protected", FileSession.State.Failed(FileProblem.PROTECTED))
    @Test fun fileShortAndQuiet() = openFile("file-short-surround", FileSession.State.Done(
        FileLoudness("Bell", 2.4, 44_100.0, 6, -31.4, -12.6, Double.NaN, Double.NaN, DoubleArray(24) { Double.NaN })))

    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun levelOnItsSide() { open("level"); shoot("level-landscape") }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun loudnessOnItsSide() { open("loudness"); shoot("loudness-landscape") }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun fileOnItsSide() { open("file"); shoot("file-landscape") }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun calibrateOnItsSide() { open("calibrate"); shoot("calibrate-landscape") }
    @Test @Config(qualifiers = TABLET) fun levelOnATablet() { open("level"); shoot("level-tablet") }
    @Test @Config(qualifiers = TABLET) fun loudnessOnATablet() { open("loudness"); shoot("loudness-tablet") }
    @Test @Config(qualifiers = TABLET) fun fileOnATablet() { open("file", Theme.LIGHT); shoot("file-tablet-light") }
    @Test @Config(qualifiers = TABLET) fun calibrateOnATablet() { open("calibrate"); shoot("calibrate-tablet") }
    @Test @Config(qualifiers = "w800dp-h1280dp-240dpi") fun loudnessOnATabletUpright() { open("loudness"); shoot("loudness-tablet-upright") }
    @Test @Config(qualifiers = HALF_A_SCREEN) fun levelOnHalfAScreen() { open("level"); shoot("level-half") }
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun levelOnASmallPhone() { open("level") { it.calibrate(118.0) }; shoot("level-small") }
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.3f) fun levelOfThreeDigits() { open("level") { it.calibrate(145.0) }; shoot("level-three-digits") }
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun loudnessOnASmallPhone() { open("loudness"); shoot("loudness-small") }

    @Test @Config(qualifiers = "uk-$PHONE") fun levelUkrainian() { open("level") { it.calibrate(118.0) }; shoot("level-uk") }
    @Test @Config(qualifiers = "uk-$PHONE") fun loudnessUkrainian() { open("loudness") { it.settings.levelsTarget.value = -23 }; shoot("loudness-uk") }
    @Test @Config(qualifiers = "uk-$PHONE") fun fileUkrainian() { open("file"); shoot("file-uk") }
    @Test @Config(qualifiers = "de-$PHONE") fun levelGerman() { open("level", Theme.LIGHT) { it.calibrate(118.0) }; shoot("level-de") }
    @Test @Config(qualifiers = "de-$PHONE") fun loudnessGerman() { open("loudness", Theme.LIGHT) { it.settings.levelsTarget.value = -24 }; shoot("loudness-de") }
    @Test @Config(qualifiers = "de-$PHONE") fun fileGerman() { open("file", Theme.LIGHT); shoot("file-de") }
    @Test @Config(qualifiers = "de-$PHONE") fun calibrateGerman() { open("calibrate", Theme.LIGHT); shoot("calibrate-de") }
    @Test @Config(qualifiers = "ar-$PHONE") fun levelArabic() { open("level") { it.calibrate(118.0) }; shoot("level-ar") }
    @Test @Config(qualifiers = "ar-$PHONE") fun loudnessArabic() { open("loudness"); shoot("loudness-ar") }
    @Test @Config(qualifiers = "ar-$PHONE") fun fileArabic() { open("file"); shoot("file-ar") }
    @Test @Config(qualifiers = "ar-$PHONE") fun calibrateArabic() { open("calibrate"); shoot("calibrate-ar") }

    @Test @Config(qualifiers = "uk-$PHONE", fontScale = 1.5f) fun levelLarge() { open("level") { it.calibrate(118.0) }; shoot("level-large-uk") }
    @Test @Config(qualifiers = "de-$PHONE", fontScale = 1.5f) fun loudnessLarge() { open("loudness"); shoot("loudness-large-de") }
    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun fileLarge() { open("file"); shoot("file-large-ar") }
    @Test @Config(qualifiers = "de-$PHONE", fontScale = 1.5f) fun calibrateLarge() { open("calibrate"); shoot("calibrate-large-de") }
    @Test @Config(fontScale = 1.3f) fun levelLargerText() { open("level") { it.calibrate(118.0) }; shoot("level-font-1.3") }

    /** The whole way: a number that cannot be right, a right one, what is kept, and taking it back. */
    @Test fun calibrating() {
        val model = open("level")
        compose.onNodeWithText("Calibrate").performClick()
        settle(900)
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("160")
        settle(200)
        compose.onNodeWithText("Save").assertIsNotEnabled()
        shoot("calibrate-too-far")
        compose.onNode(hasSetTextAction()).performTextReplacement("74.5")
        settle(200)
        shoot("calibrate-typed")
        val average = model.level.recentAverage()!!
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        settle(900)
        assertFalse(model.level.isCalibrating)
        assertEquals(74.5, average + model.level.calibration.offset, 0.05)
        assertEquals(listOf("levels_calibrate"), events.all)
        shoot("level-calibrated")

        compose.onNodeWithText("Calibrate").performClick()
        settle(900)
        assertEquals("a new comparison begins empty", "", model.level.comparison.typed)
        compose.onNodeWithText("Remove calibration").performClick()
        settle(900)
        assertNull(model.level.calibration.current)
        assertFalse(model.level.isCalibrating)
    }

    @Test fun pausing() {
        val model = open("loudness")
        compose.onNodeWithText("Pause").performClick()
        settle(300)
        shoot("loudness-paused")
        assertNotEquals(0.0, model.loudness.reading.elapsed)
        compose.onNodeWithText("Start over").performClick()
        settle(300)
        assertFalse("starting over goes on listening", model.loudness.isPaused)
        assertEquals(0.0, model.loudness.reading.elapsed, 0.0)
        shoot("loudness-waiting")
    }

    @Test fun choosingATarget() {
        open("loudness")
        compose.onNodeWithContentDescription("Target: Streaming", substring = true).performClick()
        settle(600)
        shoot("loudness-targets")
        compose.onNodeWithText("Podcast", substring = true).performClick()
        settle(600)
        compose.onNodeWithContentDescription("Target: Podcast", substring = true).assertExists()
    }

    @Test fun help() {
        open("level")
        compose.onNodeWithContentDescription("Help").performClick()
        settle(900)
        shoot("help-level")
    }

    @Test fun modes() {
        val model = open("level")
        compose.onNodeWithText("Loudness").performClick()
        settle(600)
        compose.onNodeWithText("File").performClick()
        settle(300)
        assertEquals(listOf("levels_mode {mode=loudness}", "levels_mode {mode=file}"), events.all)
        assertNotEquals("the measurement stays while another part is open", 0.0, model.level.reading.elapsed)
    }

    @Test @Config(qualifiers = "w640dp-h1000dp-320dpi") fun sharedPicture() {
        show { SharePicture("Loudness", Date(DAY)) { FilePicture(FileLoudness.example()) } }
        settle(100)
        shoot("shared")
    }
}
