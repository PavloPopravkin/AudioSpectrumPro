package com.croscor.audiospectrumpro

import android.Manifest
import android.app.Application
import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.croscor.audiospectrumpro.audio.AudioHub.Phase
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.dsp.TestTone
import com.croscor.audiospectrumpro.testing.HALF_A_SCREEN
import com.croscor.audiospectrumpro.testing.PHONE
import com.croscor.audiospectrumpro.testing.PHONE_ON_ITS_SIDE
import com.croscor.audiospectrumpro.testing.shootScreen
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app from its first screen on, with a made-up microphone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = PHONE)
class ShellTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var env: AppEnvironment

    private fun open(vararg extras: Pair<String, String>) {
        compose.mainClock.autoAdvance = false
        val context = ApplicationProvider.getApplicationContext<Application>()
        val start = Intent(context, MainActivity::class.java)
        for ((name, value) in listOf("theme" to "dark") + extras) start.putExtra(name, value)
        scenario = ActivityScenario.launch(start)
        scenario.onActivity { env = it.app.environment(it.intent) }
        settle()
    }

    private fun settle(milliseconds: Long = 500) {
        repeat((milliseconds / 50).toInt()) {
            Thread.sleep(20)
            compose.mainClock.advanceTimeBy(50, ignoreFrameDuration = true)
            compose.waitForIdle()
        }
    }

    private fun picture(name: String, vararg extras: Pair<String, String>) {
        open("demo" to "music", *extras)
        shootScreen(name)
    }

    @Test fun spectrum() = picture("tab-spectrum", "section" to "spectrum")
    @Test fun levels() = picture("tab-levels", "section" to "levels")
    @Test fun room() = picture("tab-room", "section" to "room")
    @Test fun tuner() = picture("tab-tuner", "section" to "tuner")
    @Test fun generator() = picture("tab-generator", "section" to "generator")

    @Test fun light() = picture("tab-spectrum-light", "theme" to "light")
    @Test fun stage() = picture("tab-spectrum-stage", "theme" to "stage")

    @Test @Config(qualifiers = "ar-$PHONE") fun arabic() = picture("tab-generator-arabic", "section" to "generator")

    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun spectrumOnItsSideTakesTheWholeScreen() {
        picture("tab-spectrum-side", "section" to "spectrum")
        compose.onNodeWithText("Levels").assertDoesNotExist()
        env.section = Section.TUNER
        settle()
        compose.onNodeWithText("Levels").assertIsDisplayed()
        shootScreen("tab-tuner-side")
    }

    @Test @Config(qualifiers = HALF_A_SCREEN) fun halfOfASplitScreenKeepsTheTabs() {
        picture("tab-spectrum-split", "section" to "spectrum")
        compose.onNodeWithText("Levels").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "fa-$PHONE") fun anUnknownLanguageFromRightToLeftIsPlainEnglish() {
        open("demo" to "music", "section" to "generator")
        val first = compose.onNodeWithText("Spectrum").fetchSemanticsNode().positionInRoot.x
        val last = compose.onNodeWithText("Tuner").fetchSemanticsNode().positionInRoot.x
        assertTrue("$first $last", first < last)
    }

    @Test fun settings() {
        picture("settings", "demo_state" to "settings")
        compose.onNodeWithText("Language").performClick()
        settle()
        shootScreen("languages")
        compose.onNodeWithContentDescription("Language").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "ar-$PHONE") fun settingsInArabic() = picture("settings-arabic", "demo_state" to "settings", "theme" to "light")

    @Test fun theFirstStartExplainsThenAsksThenListens() {
        open("demo_state" to "welcome")
        shootScreen("welcome")
        assertEquals(Phase.IDLE, env.hub.phase)
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        settle()
        scenario.onActivity { assertNotNull("the system asks", shadowOf(it).lastRequestedPermission) }
        assertTrue(env.settings.hasAskedForMicrophone.value)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        scenario.onActivity {
            it.onRequestPermissionsResult(shadowOf(it).lastRequestedPermission.requestCode, arrayOf(Manifest.permission.RECORD_AUDIO), intArrayOf(0))
        }
        settle()
        assertTrue(env.hub.phase.name, env.hub.phase == Phase.STARTING || env.hub.phase == Phase.LISTENING)
    }

    @Test fun aTurnOfThePhoneDoesNotAskTwice() {
        open("demo_state" to "welcome")
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        settle()
        scenario.onActivity { assertNotNull(shadowOf(it).lastRequestedPermission) }
        scenario.recreate()
        settle()
        scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
        assertEquals(Phase.IDLE, env.hub.phase)
    }

    @Test fun deniedAndFailed() {
        open("demo" to "music")
        val hub = env.hub as DemoAudioHub
        scenario.onActivity { hub.phase = Phase.DENIED }
        settle()
        shootScreen("denied")
        scenario.onActivity { hub.phase = Phase.FAILED }
        settle()
        shootScreen("failed")
        compose.onNodeWithText("Try again").performClick()
        settle()
        assertEquals(Phase.LISTENING, hub.phase)
    }

    @Test fun theMicrophoneRestsWhereNothingUsesIt() {
        open("demo" to "music")
        assertEquals(Phase.LISTENING, env.hub.phase)
        assertScreenStaysOn(true)
        compose.onNodeWithText("Generator").performClick()
        settle(2_000)
        assertEquals("not at once", Phase.LISTENING, env.hub.phase)
        settle(4_000)
        assertEquals(Phase.IDLE, env.hub.phase)
        assertScreenStaysOn(false)
        assertEquals("generator", env.settings.lastSection.value)
        compose.onNodeWithText("Tuner").performClick()
        settle()
        assertEquals(Phase.LISTENING, env.hub.phase)
    }

    private fun assertScreenStaysOn(expected: Boolean) = scenario.onActivity {
        fun anyKeeps(view: android.view.View): Boolean =
            view.keepScreenOn || view is android.view.ViewGroup && (0 until view.childCount).any { i -> anyKeeps(view.getChildAt(i)) }
        val flag = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        assertEquals(expected, flag || anyKeeps(it.window.decorView))
    }

    @Test fun theGeneratorPlaysOnAndCanBeStoppedFromEveryTab() {
        open("demo" to "music", "section" to "generator")
        scenario.onActivity { env.hub.play(TestTone(), Player.GENERATOR) }
        settle()
        compose.onNodeWithContentDescription("Stop the generator").assertDoesNotExist()
        compose.onNodeWithText("Levels").performClick()
        settle()
        shootScreen("generator-plays-on")
        assertEquals(Player.GENERATOR, env.hub.playing)
        compose.onNodeWithContentDescription("Stop the generator").performClick()
        settle(1_500)
        assertNull(env.hub.playing)
        compose.onNodeWithContentDescription("Stop the generator").assertDoesNotExist()
    }

    @Test fun nothingListensOrPlaysInTheBackground() {
        open("demo" to "music")
        scenario.onActivity { env.hub.play(TestTone(), Player.GENERATOR) }
        scenario.moveToState(Lifecycle.State.CREATED)
        settle(1_500)
        assertEquals(Phase.IDLE, env.hub.phase)
        assertNull(env.hub.playing)
        scenario.moveToState(Lifecycle.State.RESUMED)
        settle()
        assertEquals(Phase.LISTENING, env.hub.phase)
    }
}
