package com.croscor.audiospectrumpro.room

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class RoomStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var file: File

    private val measurement = RoomMeasurement(
        RoomMeasurement.Method.SWEEP, Date(1_778_307_200_000), listOf(
            BandDecay(250.0, flaw = BandDecay.Flaw.TOO_QUIET, range = 21.4),
            BandDecay(500.0, 1.2, BandDecay.Basis.T20, range = 41.0, bend = 2.5, curve = listOf(0f, -5.5f, -11.3f), step = 0.1),
            BandDecay(1_000.0, 1.0, BandDecay.Basis.T30, range = 52.0, bend = 0.8),
        ), isOverloaded = false,
    )

    @Before fun place() { file = File(folder.root, "inside/rooms.json") }

    @Test fun roomsAreWrittenAndReadBack() {
        val store = RoomStore(file)
        assertTrue(store.rooms.isEmpty())
        assertTrue(store.add(SavedRoom("Main hall", measurement)))
        assertTrue(store.add(SavedRoom("Зал", measurement)))
        val again = RoomStore(file)
        assertEquals(store.rooms, again.rooms)
        assertEquals(listOf("Зал", "Main hall"), again.rooms.map { it.name })
        again.delete(again.rooms[0])
        assertEquals(listOf("Main hall"), RoomStore(file).rooms.map { it.name })
    }

    @Test fun anUnreadableFileIsKeptAside() {
        for (text in listOf("not json", """[{"id":"1","name":"x"}]""")) {
            file.parentFile!!.mkdirs()
            file.writeText(text)
            val store = RoomStore(file)
            assertTrue(store.rooms.isEmpty())
            store.add(SavedRoom("New", measurement))
            assertEquals(1, RoomStore(file).rooms.size)
        }
        // The second one does not take the place of the first.
        assertEquals("not json", File(file.path + ".unreadable").readText())
        assertEquals("""[{"id":"1","name":"x"}]""", File(file.path + ".unreadable2").readText())
    }

    @Test fun aFileWithMoreThanTheListIsKeptAside() {
        RoomStore(file).add(SavedRoom("Hall", measurement))
        file.appendText(" ")
        assertEquals(1, RoomStore(file).rooms.size)
        file.appendText("[]")
        assertTrue(RoomStore(file).rooms.isEmpty())
        assertTrue(File(file.path + ".unreadable").readText().endsWith(" []"))
    }

    /** A folder in the place of the file stands in for a file that the phone does not give out. */
    @Test fun whatCouldNotBeReadIsNotWrittenOver() {
        val kept = File(file, "kept").apply { parentFile!!.mkdirs(); writeText("rooms") }
        val store = RoomStore(file)
        assertFalse(store.add(SavedRoom("New", measurement)))
        assertTrue(store.rooms.isEmpty())
        assertEquals("rooms", kept.readText())
        assertFalse(File(file.path + ".new").exists())
    }

    @Test fun aSuggestedNameIsFree() {
        val store = RoomStore(file)
        fun suggested() = store.freeName { "Room $it" }
        assertEquals("Room 1", suggested())
        repeat(3) { store.add(SavedRoom(suggested(), measurement)) }
        assertEquals("Room 4", suggested())
        // Two are left, and one of them is called "Room 3".
        store.delete(store.rooms.first { it.name == "Room 1" })
        assertEquals("Room 4", suggested())
        store.delete(store.rooms.first { it.name == "Room 3" })
        assertEquals("Room 3", suggested())
    }

    /** A folder that cannot be written to stands in for a full phone. */
    @Test fun aRoomThatCouldNotBeWrittenIsNotInTheList() {
        file.parentFile!!.mkdirs()
        val store = RoomStore(File(file, "rooms.json"))
        file.writeText("")
        assertFalse(store.add(SavedRoom("Main hall", measurement)))
        assertTrue(store.rooms.isEmpty())
    }

    @Test fun aVeryLongNameStillMakesATable() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        for (name in listOf("a".repeat(300), family.repeat(80))) {
            val table = File(folder.root, RoomTable.fileName(name))
            assertTrue(table.name.toByteArray().size < 255)
            table.writeText(RoomTable.csv(measurement))
            assertTrue(table.delete())
        }
        assertEquals("RT60 a-b-c.csv", RoomTable.fileName("a/b:c"))
    }

    @Test fun theSingleNumberIsTheAverageOf500And1000() {
        assertEquals(1.1, measurement.seconds!!, 1e-9)
        assertTrue(measurement.isReliable)
        assertNull(measurement.bassRatio)
    }

    @Test fun tableHasOneLinePerBand() {
        assertEquals(
            "Frequency (Hz),RT60 (s),From,Above noise (dB),Non-linearity (permille)\r\n" +
                "250,,,21.4,\r\n500,1.20,T20,41.0,2.5\r\n1000,1.00,T30,52.0,0.8\r\n",
            RoomTable.csv(measurement),
        )
    }

    @Test fun recommendedTimes() {
        assertEquals(0.97, RoomUse.SPEECH.seconds(1_000.0), 1e-9)
        assertEquals(0.566, RoomUse.LESSONS.seconds(200.0), 0.001)
        assertEquals(1.42, RoomUse.MUSIC.seconds(1_000.0), 1e-9)
        assertEquals(0.25, RoomUse.LISTENING.seconds(100.0), 1e-9)
        // 200 m³ from 1.2 s to 0.6 s: 0.163 · 200 · (1/0.6 - 1/1.2)
        assertEquals(27.2, Sabine.absorption(200.0, 1.2, 0.6), 0.1)
    }
}
