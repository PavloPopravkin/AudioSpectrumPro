package com.croscor.audiospectrumpro.testing

import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.RuntimeEnvironment

/**
 * Raw pictures of the store listing: a screen in every language of the listing, for `android/tools/play_shots.mjs`.
 * Nobody waits for them in a usual run of the tests. They are made with `-Pstore.pictures=<folder>`, and then nothing else is.
 *
 *     class RoomStorePictures(language: String) : StorePictures(language) {
 *         @Test fun result() {
 *             show { RoomScreen(environment(demoState = "result")) }
 *             settle()
 *             keep("room/result")          // <folder>/room/result-uk.png
 *         }
 *     }
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
abstract class StorePictures(private val language: String) : PictureTest() {
    /** Before the screen is made. */
    @get:Rule(order = -2) val inItsLanguage = object : ExternalResource() {
        // The App Store writes Norwegian as "no", a phone as "nb".
        override fun before() = RuntimeEnvironment.setQualifiers("b+${(if (language == "no") "nb" else language).replace('-', '+')}-$PHONE")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    fun keep(name: String) = captureScreenRoboImage(File(System.getProperty("store.pictures")!!, "$name-$language.png"))

    companion object {
        @JvmStatic @Parameters(name = "{0}") fun languages(): List<Array<Any>> = System.getProperty("store.languages")!!.split(",").map { arrayOf(it) }
    }
}
