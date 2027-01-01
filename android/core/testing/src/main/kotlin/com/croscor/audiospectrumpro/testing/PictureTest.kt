package com.croscor.audiospectrumpro.testing

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.data.Analytics
import com.croscor.audiospectrumpro.data.Settings
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppTheme
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Sharing
import com.croscor.audiospectrumpro.ui.Theme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Screens to test with, for `@Config(qualifiers = PHONE)`. A language goes in front: `"ar-$PHONE"`, `"de-$PHONE"`. */
const val PHONE = "w411dp-h891dp-420dpi"
const val PHONE_ON_ITS_SIDE = "w891dp-h411dp-land-420dpi"
const val TABLET = "w1280dp-h800dp-land-240dpi"
/** A phone held upright with another app in the other half. */
const val HALF_A_SCREEN = "w411dp-h420dp-420dpi"

/**
 * Base of the tests that look at a screen. It has a made-up microphone whose sound is the same in every run.
 *
 *     class TunerScreenTest : PictureTest() {
 *         @Test fun guitar() {
 *             val env = environment(DemoSignal.Sound.GUITAR)
 *             show { TunerScreen(env) }
 *             settle()
 *             shoot("guitar")          // android/shots/tuner/guitar.png
 *         }
 *     }
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = PHONE)
abstract class PictureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    val context: Context get() = ApplicationProvider.getApplicationContext()

    /** What the screens told the statistics. */
    val events = EventList()

    /** Listens already. Change the settings in it before [show]. */
    fun environment(sound: DemoSignal.Sound = DemoSignal.Sound.MUSIC, demoState: String? = null, isListening: Boolean = true): AppEnvironment {
        val hub = DemoAudioHub(sound, isLive = false)
        if (isListening) hub.start()
        return AppEnvironment(hub, Settings(context), events, Sharing(), demoState = demoState).apply { isReducedMotion = true }
    }

    /** Time stands still from here on, so that nothing waits for the end of an endless animation. [settle] moves it. */
    fun show(theme: Theme = Theme.DARK, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        // As in the manifest of the app: without it the sheets of a module stay left to right in Arabic.
        compose.activity.applicationInfo.flags = compose.activity.applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
        compose.setContent {
            AppTheme(theme, reducedMotion = true) {
                Box(Modifier.fillMaxSize().background(LocalPalette.current.background)) { content() }
            }
        }
    }

    /** Gives the analysis threads [milliseconds] of real time and the screen the same time in frames. */
    fun settle(milliseconds: Long = 600) {
        repeat((milliseconds / 50).toInt()) {
            Thread.sleep(50)
            compose.mainClock.advanceTimeBy(50, ignoreFrameDuration = true)
            compose.waitForIdle()
        }
    }

    fun shoot(name: String) = shootScreen(name)
}

/** Writes everything on the screen, sheets and menus too, to `android/shots/<module>/<name>.png`. */
@OptIn(ExperimentalRoborazziApi::class)
fun shootScreen(name: String) = captureScreenRoboImage(File(System.getProperty("shots.dir")!!, "$name.png"))

/** Statistics that stay here, to be looked at. */
class EventList : Analytics {
    override val isOn = true
    val all = ArrayList<String>()
    override fun screen(path: String) { all += path }
    override fun event(name: String, data: Map<String, String>) { all += if (data.isEmpty()) name else "$name $data" }
}
