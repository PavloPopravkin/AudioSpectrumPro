package com.croscor.audiospectrumpro.room

import android.app.Application
import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.croscor.audiospectrumpro.audio.AudioRoute
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.data.Settings
import com.croscor.audiospectrumpro.dsp.OutputSource
import com.croscor.audiospectrumpro.room.RoomModel.Stage
import com.croscor.audiospectrumpro.testing.HALF_A_SCREEN
import com.croscor.audiospectrumpro.testing.PHONE
import com.croscor.audiospectrumpro.testing.PHONE_ON_ITS_SIDE
import com.croscor.audiospectrumpro.testing.PictureTest
import com.croscor.audiospectrumpro.testing.TABLET
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.SharePicture
import com.croscor.audiospectrumpro.ui.Sharing
import com.croscor.audiospectrumpro.ui.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.Locale

private const val SMALL = "w320dp-h568dp-320dpi"

class RoomScreenTest : PictureTest() {
    @get:Rule val folder = TemporaryFolder()

    private fun modelOf(env: AppEnvironment, store: File = File(folder.root, "rooms.json")) =
        env.model { RoomModel(env, context as Application, RoomStore(store)) }

    /** The whole screen in a state that a debug build can be asked for. */
    private fun open(state: String? = null, theme: Theme = Theme.DARK, prepare: (RoomModel) -> Unit = {}): RoomModel {
        val env = environment(demoState = state)
        val model = modelOf(env)
        prepare(model)
        show(theme) { RoomScreen(env) }
        settle(200)
        waitFor {
            when (state) {
                "result", "rough", "failed" -> model.stage != Stage.Ready
                "history" -> model.store.rooms.isNotEmpty()
                "saved", "target" -> model.opened != null
                else -> true
            }
        }
        settle(400)
        return model
    }

    private fun waitFor(isDone: () -> Boolean) {
        repeat(200) { if (isDone()) return else settle(100) }
        throw AssertionError("nothing happened")
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick().also { settle(400) }

    /** Scrolling to a place needs a clock that runs. */
    private fun scrollTo(text: String) {
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(text).performScrollTo()
        compose.mainClock.autoAdvance = false
        settle()
    }

    // Before a measurement

    @Test fun ready() { open(); shoot("ready") }
    @Test fun readyLight() { open(theme = Theme.LIGHT); shoot("ready-light") }
    @Test fun readyStage() { open(theme = Theme.STAGE); shoot("ready-stage") }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun readyOnItsSide() { open(); shoot("ready-side") }
    @Test @Config(qualifiers = TABLET) fun readyOnATablet() { open("history"); shoot("ready-tablet") }
    @Test @Config(fontScale = 1.5f) fun readyWithLargeText() { open(); shoot("ready-large") }
    @Test @Config(qualifiers = SMALL) fun readyOnASmallPhone() { open(); shoot("ready-small") }
    @Test @Config(qualifiers = "uk-$PHONE") fun readyInUkrainian() { open(); shoot("ready-uk") }
    @Test @Config(qualifiers = "de-$SMALL", fontScale = 1.5f) fun readyInGerman() { open(); shoot("ready-de-small-large") }
    @Test @Config(qualifiers = "ar-$PHONE") fun readyInArabic() { open(); shoot("ready-ar") }

    @Test @Config(qualifiers = HALF_A_SCREEN) fun readyInHalfAScreen() { open(); shoot("ready-half") }

    /** With a hub that is no demo, so that volume and noise are watched. */
    private fun openByHand(prepare: (HandHub, RoomModel) -> Unit): RoomModel {
        val hub = HandHub().apply { start() }
        val env = AppEnvironment(hub, Settings(context), events, Sharing()).apply { isReducedMotion = true }
        val model = modelOf(env)
        prepare(hub, model)
        show { RoomScreen(env) }
        settle(1_000)
        return model
    }

    @Test fun lowVolumeAndNoise() {
        val model = openByHand { hub, _ -> hub.ring.write(FloatArray(96_000) { if (it / 8 % 2 == 0) 0.05f else -0.05f }) }
        waitFor { model.isLoud && model.volume < RoomModel.ENOUGH_VOLUME }
        settle(200)
        shoot("notes-volume-noise")
    }

    @Test fun generatorPlaying() {
        openByHand { hub, _ -> hub.play(Endless, Player.GENERATOR) }
        shoot("notes-generator")
        compose.onNodeWithText("Measure").assertIsNotEnabled()
        compose.onNodeWithText("Use a clap instead").assertIsNotEnabled()
    }

    private object Endless : OutputSource {
        override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double) = true
        override fun finish() {}
    }

    @Test fun wirelessSpeaker() {
        openByHand { hub, _ -> hub.route = AudioRoute(output = "JBL Flip 6", isBuiltInSpeaker = false, isWirelessOutput = true) }
        shoot("notes-wireless")
        compose.onNodeWithText("Measure").assertIsNotEnabled()
    }

    @Test fun wiredSpeaker() {
        openByHand { hub, _ -> hub.route = AudioRoute(output = "USB-C to jack", isBuiltInSpeaker = false) }
        shoot("ready-wired")
    }

    @Test fun anotherSpeakerInTheMiddle() {
        lateinit var hand: HandHub
        openByHand { hub, _ -> hand = hub }
        tap("Use a clap instead")
        compose.runOnIdle { hand.route = AudioRoute(output = "USB", isBuiltInSpeaker = false) }
        settle()
        compose.onNodeWithText("The measurement stopped because the speaker or the microphone changed.").assertExists()
        shoot("notes-stopped")
    }

    // Measuring

    private fun duringSweep(name: String, theme: Theme = Theme.DARK) {
        val model = open("measuring", theme)
        waitFor { model.trace.value.sweepTime > 3.5 }
        shoot(name)
    }

    @Test fun sweep() = duringSweep("measuring")
    @Test fun sweepInStageTheme() = duringSweep("measuring-stage", Theme.STAGE)
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun sweepOnItsSide() = duringSweep("measuring-side")
    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun sweepInArabic() = duringSweep("measuring-ar-large")

    @Test fun sweepUntilTheResult() {
        val model = open("measuring", Theme.LIGHT)
        waitFor { model.progress.step == RoomStep.FADE }
        settle(500)
        shoot("measuring-fade-light")
        waitFor { model.stage is Stage.Done }
        assertEquals(1.14, model.shown!!.seconds!!, 0.08)
        assertEquals(listOf("rt60_measure {method=sweep, result=good}"), events.all)
    }

    @Test fun clap() {
        val model = open("clap")
        waitFor { model.progress.step == RoomStep.ARMED }
        settle(1_500)
        shoot("clap-armed")
        waitFor { model.progress.step == RoomStep.FADE }
        settle(700)
        shoot("clap-fade")
        waitFor { model.stage is Stage.Done }
    }

    @Test fun cancelling() {
        val model = open("measuring")
        tap("Cancel")
        assertEquals(Stage.Ready, model.stage)
        assertNull(model.interruption)
    }

    // Results

    @Test fun result() { open("result"); shoot("result") }
    @Test fun resultLight() { open("result", Theme.LIGHT); shoot("result-light") }
    @Test fun resultStage() { open("result", Theme.STAGE); shoot("result-stage") }
    @Test @Config(qualifiers = PHONE_ON_ITS_SIDE) fun resultOnItsSide() { open("result"); shoot("result-side") }
    @Test @Config(qualifiers = TABLET) fun resultOnATablet() { open("saved"); shoot("saved-tablet") }
    @Test @Config(fontScale = 1.5f) fun resultWithLargeText() { open("result"); shoot("result-large") }
    @Test @Config(qualifiers = "uk-$PHONE") fun resultInUkrainian() { open("result"); shoot("result-uk") }
    @Test @Config(qualifiers = "de-$SMALL") fun resultInGerman() { open("result"); shoot("result-de-small") }
    @Test @Config(qualifiers = "ar-$PHONE") fun roughResultInArabic() { open("rough"); shoot("rough-ar") }
    @Test @Config(qualifiers = HALF_A_SCREEN) fun resultInHalfAScreen() { open("result"); shoot("result-half") }
    @Test fun roughResult() { open("rough"); shoot("rough") }
    @Test fun failure() { open("failed"); shoot("failed") }
    @Test @Config(qualifiers = "de-$PHONE_ON_ITS_SIDE") fun failureOnItsSide() { open("failed"); shoot("failed-de-side") }

    @Test fun savedRoomWithAnotherOne() {
        val model = open("saved")
        shoot("saved")
        scrollTo("Measured from")
        shoot("saved-decay")
        scrollTo("Another room")
        tap("Another room")
        shoot("saved-choice")
        // Two rooms can have one name, the date tells them apart.
        val church = model.store.rooms.first { it.name == "St. Mary's" }
        compose.onNodeWithText("St. Mary's · ${Fmt(context.resources).date(church.measurement.date)}").assertExists()
        tap("None")
        assertNull(model.compared)
        tap("Close")
        assertNull(model.opened)
        assertEquals(Stage.Ready, model.stage)
    }

    @Test fun bothRoomsAreRead() {
        val model = open("saved")
        val (own, other) = listOf(model.opened!!, model.compared!!).map { it.name }
        val spoken = compose.onNodeWithContentDescription("Time for each octave band", substring = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue(spoken, spoken.contains("$own: 250") && spoken.contains(". $other: 250"))
    }

    /** With large letters every band has a line of its own, and the second room a bar in it. */
    @Test @Config(fontScale = 1.5f) fun twoRoomsInLargeText() {
        open("saved")
        scrollTo("Another room")
        shoot("saved-large")
    }

    /** Below 25 dB there is no number at all: this is the level that has to be reached. */
    @Test fun theNeededLevelIsTheOneOfARoughNumber() {
        open("failed")
        compose.onNodeWithText("25\u00A0dB needed", substring = true).assertExists()
    }

    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun savedRoomInArabic() {
        open("saved")
        shoot("saved-ar-large")
        scrollTo("T30")
        shoot("saved-ar-large-decay")
    }

    @Test fun savingUnderAName() {
        val model = open("result")
        tap("Save")
        shoot("save-name")
        compose.onNodeWithContentDescription("Room name").performTextReplacement("  Main hall ")
        compose.onNodeWithContentDescription("Room name").pressDone()
        settle(600)
        assertEquals("Main hall", model.opened?.name)
        assertEquals(listOf("Main hall"), RoomStore(File(folder.root, "rooms.json")).rooms.map { it.name })
        shoot("save-done")
    }

    private fun SemanticsNodeInteraction.pressDone() =
        fetchSemanticsNode().config[SemanticsActions.OnImeAction].action!!.let { action -> compose.runOnIdle { action() } }

    @Test fun aFullPhone() {
        val env = environment(demoState = "result")
        // A file where the folder should be.
        val model = modelOf(env, File(folder.newFile("full"), "rooms.json"))
        show { RoomScreen(env) }
        waitFor { model.stage is Stage.Done }
        compose.runOnIdle { model.save(model.shown!!, "Hall") }
        settle()
        assertTrue(model.isSaveFailed)
        shoot("save-failed")
    }

    // The list

    @Test fun savedRooms() {
        val model = open("history")
        shoot("list")
        // The question comes both ways, and nothing goes without an answer.
        compose.onNodeWithText("St. Mary's").performTouchInput { swipeLeft() }
        settle()
        shoot("list-delete")
        tap("Cancel")
        assertEquals(3, model.store.rooms.size)
        compose.onNodeWithText("St. Mary's").performTouchInput { longClick() }
        settle()
        tap("Delete")
        assertEquals(listOf("Main hall", "Control room"), model.store.rooms.map { it.name })
        tap("Control room")
        assertEquals("Control room", model.opened?.name)
    }

    @Test fun aRoomThatCouldNotBeDeletedSaysSo() {
        val model = open("history")
        // A folder in the place of the new file stands in for a full phone.
        File(folder.root, "rooms.json.new/inside").mkdirs()
        compose.onNodeWithText("St. Mary's").performTouchInput { longClick() }
        settle()
        tap("Delete")
        assertEquals(3, model.store.rooms.size)
        shoot("list-delete-failed")
        compose.onNodeWithText("The room was not deleted.", substring = true).assertExists()
        // The list behind has a button with this word too.
        compose.onAllNodesWithText("Done").onLast().performClick()
        settle()
        compose.onNodeWithText("The room was not deleted.", substring = true).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun savedRoomsInArabic() { open("history"); shoot("list-ar-large") }

    @Test fun noSavedRooms() {
        open()
        compose.onNodeWithContentDescription("Saved rooms").performClick()
        settle()
        shoot("list-empty")
    }

    // Target time

    @Test fun targetTime() {
        open("target")
        shoot("target")
        compose.onNodeWithText("Mixing").performClick()
        settle()
        shoot("target-outside")
        for ((title, value) in listOf("Length" to "20", "Width" to "13", "Height" to "8,9")) compose.onNodeWithContentDescription(title).performTextReplacement(value)
        settle()
        shoot("target-long")
        // A phone from the US measures in feet, the settings keep metres.
        assertEquals(8.9 * 0.3048, Settings(context).roomHeight.value, 1e-9)
    }

    @Test fun theKeyboardDoesNotCoverTheField() {
        open("target")
        val window = ShadowDialog.getLatestDialog().window!!.decorView
        val keyboard = window.height * 2 / 5
        val insets = WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard)).setVisible(WindowInsets.Type.ime(), true).build()
        compose.runOnIdle { window.dispatchApplyWindowInsets(insets) }
        settle(1_000)
        shoot("target-typing")
        val field = compose.onNodeWithContentDescription("Length").fetchSemanticsNode().boundsInRoot
        assertTrue("$field", field.height > 0 && field.bottom <= window.height - keyboard)
    }

    private fun targetSheet(measured: Double, usesFeet: Boolean = false) {
        val env = environment()
        show { TargetSheet(env.settings, measured, usesFeet) {} }
        settle()
    }

    @Test fun targetInFeet() { targetSheet(0.2, usesFeet = true); shoot("target-feet-short") }
    @Test fun targetHit() { targetSheet(0.8); shoot("target-hit") }
    @Test @Config(qualifiers = "ar-$PHONE", fontScale = 1.5f) fun targetInArabic() { targetSheet(1.6); shoot("target-ar-large") }
    @Test @Config(qualifiers = "uk-$SMALL") fun targetInUkrainian() { targetSheet(1.6); shoot("target-uk-small") }

    @Test fun feetBelongToTheRegion() {
        assertTrue(usesFeet(Locale.forLanguageTag("es-US")))
        assertFalse(usesFeet(Locale.forLanguageTag("en-GB")))
        assertFalse(usesFeet(Locale.forLanguageTag("en-US-u-ms-metric")))
        assertTrue(usesFeet(Locale.forLanguageTag("de-DE-u-ms-ussystem")))
    }

    // Around it

    @Test fun help() {
        open()
        compose.onNodeWithContentDescription("Help").performClick()
        settle()
        shoot("help")
    }

    @Test fun sharedPicture() {
        val (hall, studio) = listOf("Main hall" to 1.2, "Studio" to 0.3).map { (name, seconds) -> SavedRoom(name, DecayFixture.measurement(seconds)) }
        show { SharePicture("RT60", hall.measurement.date) { RoomPicture(hall.measurement, hall, studio) } }
        settle()
        shoot("shared")
    }

    @Test fun backClosesASavedRoomFirst() {
        val env = environment(demoState = "saved")
        val model = modelOf(env)
        show { RoomScreen(env) }
        waitFor { model.opened != null }
        settle()
        val back = compose.activity.onBackPressedDispatcher
        assertTrue(back.hasEnabledCallbacks())
        compose.runOnIdle { back.onBackPressed() }
        settle()
        assertNull(model.opened)
        assertNotNull(model.store.rooms.firstOrNull())
        assertFalse(back.hasEnabledCallbacks())
    }
}
