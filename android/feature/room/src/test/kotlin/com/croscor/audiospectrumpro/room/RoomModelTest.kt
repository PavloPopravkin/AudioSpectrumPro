package com.croscor.audiospectrumpro.room

import android.media.AudioManager
import android.os.Looper
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.AudioRoute
import com.croscor.audiospectrumpro.audio.DemoAudioHub
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.data.Settings
import com.croscor.audiospectrumpro.dsp.DemoSignal
import com.croscor.audiospectrumpro.dsp.OutputSource
import com.croscor.audiospectrumpro.room.RoomMeasurement.Method
import com.croscor.audiospectrumpro.room.RoomModel.Interruption
import com.croscor.audiospectrumpro.room.RoomModel.Stage
import com.croscor.audiospectrumpro.testing.EventList
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Sharing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.random.Random

/** A microphone and a loudspeaker for the tests of the real way through the app: the sound is written into the ring by hand. */
internal class HandHub(private val demo: DemoAudioHub = DemoAudioHub(DemoSignal.Sound.QUIET, isLive = false)) : AudioHub by demo {
    override var phase by demo::phase
    override var route by demo::route
    override var capture = 1
    fun advance(frames: Int) = demo.advance(frames)
}

@RunWith(RobolectricTestRunner::class)
class RoomModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = RuntimeEnvironment.getApplication()
    private val events = EventList()
    private val hub = HandHub().apply { start() }
    private val env = AppEnvironment(hub, Settings(context), events, Sharing())
    private val model by lazy { RoomModel(env, context, RoomStore(File(folder.root, "rooms.json"))).apply { appear() } }

    private fun waitUntil(isDone: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!isDone()) {
            assertTrue("waited too long: ${model.stage} ${model.progress}", System.nanoTime() < end)
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** Ten times faster than the sound would come. */
    private fun hear(sound: FloatArray) {
        for (start in sound.indices step 4_800) {
            hub.ring.write(sound.copyOfRange(start, minOf(start + 4_800, sound.size)))
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** The first beat of a measurement takes its place in the ring. */
    private fun measure(method: Method) {
        model.measure(method)
        assertTrue(model.isMeasuring)
        assertTrue(env.haptics.isMuted)
        waitUntil { model.progress.secondsLeft != null || model.trace.value.background == LevelMeter.SILENCE }
        Thread.sleep(100)
    }

    @Test fun aSweepThroughTheMicrophoneIsPlayedAndMeasured() {
        measure(Method.SWEEP)
        val sound = SyntheticRoom(1.0).recording(model.sweep, silence = 1.0, noise = -70.0)
        hear(sound.copyOfRange(0, 40_000))
        assertNull(hub.playing)
        hear(sound.copyOfRange(40_000, 100_000))
        assertEquals(Player.ROOM, hub.playing)
        assertFalse(model.isOccupied)
        assertEquals(RoomStep.SWEEP, model.progress.step)
        hear(sound.copyOfRange(100_000, sound.size))
        waitUntil { !model.isMeasuring }
        val result = (model.stage as Stage.Done).measurement
        assertEquals(1.0, result.seconds!!, 0.05)
        assertFalse(env.haptics.isMuted)
        assertEquals(listOf("rt60_measure {method=sweep, result=good}"), events.all)
        hub.advance(9_600)
        waitUntil { hub.playing == null }
    }

    @Test fun aClapThroughTheMicrophoneIsMeasuredWithoutASound() {
        measure(Method.CLAP)
        // At -80 dB the clap would stand 35 dB above the noise, just where "reliable" ends.
        hear(SyntheticRoom(0.6).clap(noise = -85.0))
        waitUntil { !model.isMeasuring }
        assertEquals(0.6, (model.stage as Stage.Done).measurement.seconds!!, 0.05)
        assertNull(hub.playing)
        assertEquals(listOf("rt60_measure {method=clap, result=good}"), events.all)
    }

    @Test fun aToneThatNobodyHeardIsAFailure() {
        measure(Method.SWEEP)
        val random = Random(1)
        hear(FloatArray(12 * 48_000) { 1e-4f * (2 * random.nextFloat() - 1) })
        waitUntil { !model.isMeasuring }
        assertEquals(Stage.Failed(RoomFailure.NotHeard, Method.SWEEP), model.stage)
        assertEquals(listOf("rt60_measure {method=sweep, result=failed}"), events.all)
        model.reset()
        assertEquals(Stage.Ready, model.stage)
    }

    @Test fun whatStopsAMeasurementIsSaid() {
        model.measure(Method.CLAP)
        model.disappear(isTurning = false)
        assertEquals(Interruption.LEFT_TAB, model.interruption)
        assertEquals(Stage.Ready, model.stage)

        model.appear()
        model.measure(Method.CLAP)
        assertNull(model.interruption)
        hub.route = AudioRoute(output = "USB", isBuiltInSpeaker = false)
        model.checkRoute()
        assertEquals(Interruption.ROUTE, model.interruption)

        model.measure(Method.CLAP)
        hub.phase = AudioHub.Phase.INTERRUPTED
        model.disappear(isTurning = false)
        assertEquals(Interruption.SOUND, model.interruption)

        hub.phase = AudioHub.Phase.LISTENING
        model.appear()
        model.measure(Method.CLAP)
        // The app went to the background: no screen is made again there, only the sound stays away.
        hub.phase = AudioHub.Phase.IDLE
        waitUntil { !model.isMeasuring }
        assertEquals(Interruption.LEFT_TAB, model.interruption)
        assertTrue(events.all.isEmpty())
    }

    @Test fun turningThePhoneDoesNotStopAMeasurement() {
        model.measure(Method.CLAP)
        model.disappear(isTurning = true)
        model.appear()
        assertTrue(model.isMeasuring)
        model.disappear(isTurning = true)
        hub.capture++
        model.appear()
        assertEquals(Interruption.SOUND, model.interruption)
    }

    @Test fun nothingIsMeasuredWhileTheGeneratorPlays() {
        hub.play(object : OutputSource {
            override fun render(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Double) = true
            override fun finish() {}
        }, Player.GENERATOR)
        assertTrue(model.isOccupied)
        model.measure(Method.SWEEP)
        assertEquals(Stage.Ready, model.stage)
    }

    @Test fun aWiredSpeakerGetsALowerTone() {
        assertEquals(100.0, model.sweep.low, 0.0)
        hub.route = AudioRoute(output = "USB", isBuiltInSpeaker = false)
        assertEquals(50.0, model.sweep.low, 0.0)
    }

    @Test fun volumeAndNoiseAreWatched() {
        val audio = context.getSystemService(AudioManager::class.java)
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, most / 3, 0)
        waitUntil { model.volume < RoomModel.ENOUGH_VOLUME }
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, most, 0)
        waitUntil { model.volume == 1.0 }
        hub.ring.write(FloatArray(48_000) { if (it / 8 % 2 == 0) 0.05f else -0.05f })
        waitUntil { model.isLoud }
        hub.ring.write(FloatArray(48_000))
        waitUntil { !model.isLoud }
    }

    @Test fun roomsAreSavedOpenedComparedAndDeleted() {
        val (hall, studio) = listOf(1.2, 0.3).map { DecayFixture.measurement(it) }
        model.save(hall, "Hall")
        assertEquals("Hall", model.opened?.name)
        assertEquals(hall, model.shown)
        model.save(studio, "Studio")
        model.compare(model.store.rooms[1])
        assertEquals("Hall", model.compared?.name)
        // A room that is gone cannot stay in the chart.
        model.delete(model.compared!!)
        assertNull(model.compared)
        assertNotNull(model.opened)
        model.delete(model.opened!!)
        assertNull(model.shown)
        assertEquals(listOf("rt60_save", "rt60_save"), events.all)
        assertFalse(model.isSaveFailed)
    }

    /** What was measured last comes back from underneath, without the room that stood beside the deleted one. */
    @Test fun theComparisonGoesWithTheShownRoom() {
        for ((name, seconds) in listOf("Hall" to 1.2, "Studio" to 0.3)) model.save(DecayFixture.measurement(seconds), name)
        model.compare(model.store.rooms[1])
        model.delete(model.opened!!)
        assertEquals(listOf("Hall"), model.store.rooms.map { it.name })
        assertNull(model.opened)
        assertNull(model.compared)
    }
}

/** Results without a measurement. */
internal object DecayFixture {
    fun measurement(seconds: Double) = RoomMeasurement(
        Method.SWEEP, java.util.Date(1_778_307_200_000),
        listOf(250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0).map { hz ->
            val time = seconds * (1.3 - 0.1 * kotlin.math.log2(hz / 125))
            BandDecay(hz, time, BandDecay.Basis.T30, range = 52.0, bend = 1.2, curve = List(100) { -0.7f * it }, step = time / 60 * 0.7)
        }, isOverloaded = false,
    )
}
