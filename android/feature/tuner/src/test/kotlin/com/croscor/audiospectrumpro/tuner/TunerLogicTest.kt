package com.croscor.audiospectrumpro.tuner

import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.dsp.peak
import com.croscor.audiospectrumpro.ui.Palette
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunerLogicTest {
    private fun frame(hz: Double?, level: Double = -30.0) = PitchFrame(level, hz)
    private fun heard(hz: Double, isHeld: Boolean = false) = PitchTracker.Reading(hz, isHeld)

    @Test fun aNewNoteNeedsThreeEqualAnswers() {
        val tracker = PitchTracker()
        assertNull(tracker.add(frame(110.0), 0.0))
        assertNull(tracker.add(frame(110.0), 0.025))
        assertEquals(110.0, tracker.add(frame(110.0), 0.05)!!.frequency, 0.001)
        // A single mistaken octave changes nothing.
        assertEquals(110.0, tracker.add(frame(220.0), 0.075)!!.frequency, 0.001)
        assertEquals(110.0, tracker.add(frame(110.0), 0.1)!!.frequency, 0.001)
        for (step in 0 until 3) tracker.add(frame(146.83), 0.125 + step * 0.025)
        assertEquals(146.83, tracker.add(frame(146.83), 0.2)!!.frequency, 0.001)
    }

    @Test fun medianIgnoresJitter() {
        val tracker = PitchTracker()
        var last = 0.0
        for (step in 0 until 40) {
            val jump = if (step % 5 == 4) 1.01 else 1.0        // 17 cents every fifth time
            last = tracker.add(frame(440 * jump), step * 0.025)?.frequency ?: last
        }
        assertEquals(440.0, last, 0.01)
    }

    @Test fun theLastNoteStaysWhileTheStringFades() {
        val tracker = PitchTracker()
        for (step in 0 until 4) tracker.add(frame(110.0), step * 0.025)
        assertEquals(false, tracker.add(frame(null, -80.0), 0.15)?.isHeld)
        assertEquals(true, tracker.add(frame(null, -80.0), 1.0)?.isHeld)
        assertEquals(110.0, tracker.add(frame(null, -80.0), 1.0)!!.frequency, 0.001)
        assertNull(tracker.add(frame(null, -80.0), 4.0))
    }

    @Test fun theGateAndTheNoiseOfTheRoom() {
        val tracker = PitchTracker(gate = -50.0)
        for (step in 0 until 5) assertNull(tracker.add(frame(110.0, -55.0), step * 0.025))
        for (step in 5 until 300) tracker.add(frame(null, -40.0), step * 0.025)
        assertEquals(-40.0, tracker.floor, 1.0)
        for (step in 300 until 305) assertNull(tracker.add(frame(110.0, -38.0), step * 0.025))
        for (step in 305 until 308) tracker.add(frame(110.0, -30.0), step * 0.025)
        assertNotNull(tracker.add(frame(110.0, -30.0), 7.75))
    }

    @Test fun nearestStringAndCents() {
        val judge = TuningJudge()
        judge.strings = listOf(40, 45, 50, 55, 59, 64)
        val low = judge.judge(heard(80.0), 0.0)
        assertEquals(0, low.string)
        assertEquals(-51.3, low.cents, 0.1)
        assertEquals(1, judge.judge(heard(112.0), 1.0).string)
        judge.locked = 64
        assertEquals(64, judge.judge(heard(112.0), 2.0).target)
        judge.locked = null
        judge.strings = emptyList()
        assertEquals(60, judge.judge(heard(263.0), 3.0).target)
        // Halfway to the next note the old one stays.
        assertEquals(60, judge.judge(heard(261.63 * 2.0.pow(0.55 / 12)), 4.0).target)
        assertEquals(61, judge.judge(heard(261.63 * 2.0.pow(0.7 / 12)), 5.0).target)
    }

    @Test fun aStringIsInTuneOnlyWhenItStaysThere() {
        val judge = TuningJudge()
        judge.strings = listOf(45, 50)
        fun at(cents: Double, time: Double) = judge.judge(heard(110 * 2.0.pow(cents / 1200)), time)
        assertFalse(at(2.0, 0.0).isInTune)
        assertFalse(at(2.0, 0.2).isInTune)
        assertTrue(at(1.0, 0.4).isInTune)
        assertTrue("a small margin on the way out", at(4.0, 0.5).isInTune)
        assertFalse(at(6.0, 0.6).isInTune)
        assertEquals(setOf(0), judge.tuned)
        at(20.0, 1.0)
        assertEquals("one bad moment does not undo a string", setOf(0), judge.tuned)
        at(20.0, 1.7)
        assertEquals(emptySet<Int>(), judge.tuned)
    }

    @Test fun silenceIsNotTimeOnTheNote() {
        for (isHeld in listOf(true, false)) {
            val judge = TuningJudge()
            judge.strings = listOf(45, 50)
            fun at(cents: Double, time: Double, isHeld: Boolean = false) = judge.judge(heard(110 * 2.0.pow(cents / 1200), isHeld), time).isInTune
            // Nothing is heard: the last note is held, or there is none any more.
            fun silence(time: Double) { if (isHeld) at(1.0, time, isHeld = true) else judge.startOver() }
            at(1.0, 0.0)
            at(1.0, 0.05)
            silence(2.0)
            assertFalse(at(1.0, 4.0))
            assertFalse(at(1.0, 4.3))
            assertEquals(emptySet<Int>(), judge.tuned)
            assertTrue(at(1.0, 4.4))
            silence(6.0)
            assertEquals("a string that is done stays done", setOf(0), judge.tuned)
            at(20.0, 7.0)
            silence(9.0)
            at(20.0, 11.0)
            assertEquals("nor does silence undo it", setOf(0), judge.tuned)
        }
    }

    @Test fun theNeedleNeverOvershoots() {
        for (rate in listOf(30, 60, 120)) {
            val needle = Needle()
            needle.move(0.0, 0.0)
            for (step in 1..rate) {
                val before = needle.position
                needle.move(40.0, step.toDouble() / rate)
                assertTrue(needle.position >= before)
                assertTrue(needle.position <= 40)
                if (step == (rate * 0.35).toInt()) assertTrue("$rate", needle.position > 38)
            }
        }
    }

    @Test fun theReferenceToneIsSoftAndEnds() {
        val tone = StringTone(82.4)
        val left = FloatArray(480)
        val right = FloatArray(480)
        val all = ArrayList<Float>()
        while (tone.render(left, right, 480, 48_000.0) && all.size < 480_000) all += left.asList().toList()
        assertEquals(StringTone.DURATION, all.size / 48_000.0, 0.05)
        assertTrue(all.toFloatArray().peak() <= 0.4f)
        assertEquals(0f, all.last(), 0.0001f)
        assertTrue(abs(all.first()) < 0.0001f)
    }

    /** WCAG 2: 4.5:1 for text. */
    @Test fun aSwitchedOnButtonIsReadableInEveryTheme() {
        fun channel(value: Float) = if (value <= 0.04045f) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        for ((name, palette) in listOf("light" to Palette.light, "dark" to Palette.dark, "stage" to Palette.stage)) {
            val (a, b) = listOf(palette.onAccent, palette.accent).map { 0.2126 * channel(it.red) + 0.7152 * channel(it.green) + 0.0722 * channel(it.blue) }
            assertTrue(name, (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5)
        }
    }
}

class TunerInstrumentTest {
    @Test fun everyTuningIsWhole() {
        for (instrument in TunerInstrument.entries) {
            assertEquals(instrument == TunerInstrument.CHROMATIC, instrument.tunings.isEmpty())
            assertEquals(instrument.tunings.size, instrument.tunings.map { it.name }.toSet().size)
            for (tuning in instrument.tunings) {
                assertTrue("$instrument ${tuning.name}", tuning.strings.size >= 2)
                assertEquals(tuning.strings.size, tuning.strings.toSet().size)
                assertTrue("$instrument ${tuning.name}", tuning.strings.all { it in 23..88 })
            }
        }
        assertEquals(TunerInstrument.entries.size, TunerInstrument.entries.map { it.title }.toSet().size)
        assertEquals(Tuning.Name.entries.size, Tuning.Name.entries.map { it.title }.toSet().size)
    }

    /** The position of a tuning is stored. */
    @Test fun tuningsKeepTheirPlaces() {
        assertEquals(listOf(Tuning.Name.STANDARD, Tuning.Name.DROP_D, Tuning.Name.OPEN_G, Tuning.Name.DADGAD), TunerInstrument.GUITAR.tunings.take(4).map { it.name })
        assertEquals(listOf(38, 43, 50, 55, 59, 62), TunerInstrument.GUITAR.tunings[2].strings)
        assertEquals(listOf(23, 28, 33, 38, 43), TunerInstrument.BASS.tunings[1].strings)
        assertEquals(listOf(67, 50, 55, 59, 62), TunerInstrument.BANJO.tunings[0].strings)
        assertEquals("chromatic guitar bass ukulele violin viola cello mandolin banjo bouzouki balalaika", TunerInstrument.entries.joinToString(" ") { it.key })
        assertTrue(TunerInstrument.entries.all { TunerInstrument.of(it.key) == it })
    }

    @Test fun stringsAreCountedAsPlayersDo() {
        for ((instrument, note, number) in listOf(
            Triple(TunerInstrument.GUITAR, "E2", 6), Triple(TunerInstrument.GUITAR, "E4", 1), Triple(TunerInstrument.BASS, "E1", 4),
            Triple(TunerInstrument.VIOLIN, "E5", 1), Triple(TunerInstrument.UKULELE, "G4", 4), Triple(TunerInstrument.UKULELE, "A4", 1),
            Triple(TunerInstrument.BANJO, "G4", 5), Triple(TunerInstrument.BANJO, "D4", 1),
        )) {
            val strings = instrument.tunings[0].strings
            assertEquals("$instrument $note", number, Tuning.number(strings.indexOf(NoteName.midi(note)), strings.size))
        }
    }

    @Test fun noteNames() {
        assertEquals(23, NoteName.midi("B0"))
        assertEquals(66, NoteName.midi("F♯4"))
        assertEquals(39, NoteName.midi("E♭2"))
        assertNull(NoteName.midi("H2"))
        assertEquals("E♭2", NoteName.label(39, flats = true))
        assertEquals(Pitch.of(Pitch.frequency(39))?.label, NoteName.label(39))
        assertEquals("E♭ A♭ D♭ G♭ B♭ E♭", TunerInstrument.GUITAR.tunings[4].letters)
    }
}
