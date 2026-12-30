package com.croscor.audiospectrumpro.tuner

import androidx.annotation.StringRes
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.R

/** The [notes] of the strings, in the order they lie on the instrument. */
internal class Tuning(val name: Name, notes: String) {
    enum class Name(@param:StringRes val title: Int) {
        STANDARD(R.string.tuner_tuning_standard),
        DROP_D(R.string.tuner_tuning_drop_d),
        OPEN_G(R.string.tuner_tuning_open_g),
        DADGAD(R.string.tuner_tuning_dadgad),
        HALF_STEP_DOWN(R.string.tuner_tuning_half_step_down),
        WHOLE_STEP_DOWN(R.string.tuner_tuning_whole_step_down),
        DROP_C(R.string.tuner_tuning_drop_c),
        OPEN_D(R.string.tuner_tuning_open_d),
        OPEN_E(R.string.tuner_tuning_open_e),
        SEVEN_STRING(R.string.tuner_tuning_seven_string),
        FOUR_STRING(R.string.tuner_tuning_four_string),
        FIVE_STRING(R.string.tuner_tuning_five_string),
        SIX_STRING(R.string.tuner_tuning_six_string),
        LOW_G(R.string.tuner_tuning_low_g),
        D_TUNING(R.string.tuner_tuning_d_tuning),
        BARITONE(R.string.tuner_tuning_baritone),
        DOUBLE_C(R.string.tuner_tuning_double_c),
        TENOR(R.string.tuner_tuning_tenor),
        OCTAVE(R.string.tuner_tuning_octave),
        GREEK(R.string.tuner_tuning_greek),
        IRISH(R.string.tuner_tuning_irish),
        ACADEMIC(R.string.tuner_tuning_academic),
        FOLK(R.string.tuner_tuning_folk),
    }

    /** MIDI numbers. */
    val strings = notes.split(" ").map { requireNotNull(NoteName.midi(it)) { it } }

    /** Players call the strings of some tunings E♭ and A♭, not D♯ and G♯. */
    val usesFlats = '♭' in notes

    /** "E A D G B E" */
    val letters get() = strings.joinToString(" ") { NoteName.letter(it, usesFlats) }

    companion object {
        /** Players count from the other side: the string on the right is number 1, and the short fifth string of a banjo is 5. */
        fun number(index: Int, count: Int) = count - index
    }
}

/** The names in small letters are stored. The position of a tuning is stored too: new ones go to the end. */
internal enum class TunerInstrument(@param:StringRes val title: Int, val takesCapo: Boolean, vararg tunings: Tuning) {
    CHROMATIC(R.string.tuner_instr_chromatic, false),
    GUITAR(R.string.tuner_instr_guitar, true,
        Tuning(Tuning.Name.STANDARD, "E2 A2 D3 G3 B3 E4"),
        Tuning(Tuning.Name.DROP_D, "D2 A2 D3 G3 B3 E4"),
        Tuning(Tuning.Name.OPEN_G, "D2 G2 D3 G3 B3 D4"),
        Tuning(Tuning.Name.DADGAD, "D2 A2 D3 G3 A3 D4"),
        Tuning(Tuning.Name.HALF_STEP_DOWN, "E♭2 A♭2 D♭3 G♭3 B♭3 E♭4"),
        Tuning(Tuning.Name.WHOLE_STEP_DOWN, "D2 G2 C3 F3 A3 D4"),
        Tuning(Tuning.Name.DROP_C, "C2 G2 C3 F3 A3 D4"),
        Tuning(Tuning.Name.OPEN_D, "D2 A2 D3 F♯3 A3 D4"),
        Tuning(Tuning.Name.OPEN_E, "E2 B2 E3 G♯3 B3 E4"),
        Tuning(Tuning.Name.SEVEN_STRING, "B1 E2 A2 D3 G3 B3 E4")),
    BASS(R.string.tuner_instr_bass, true,
        Tuning(Tuning.Name.FOUR_STRING, "E1 A1 D2 G2"),
        Tuning(Tuning.Name.FIVE_STRING, "B0 E1 A1 D2 G2"),
        Tuning(Tuning.Name.SIX_STRING, "B0 E1 A1 D2 G2 C3"),
        Tuning(Tuning.Name.DROP_D, "D1 A1 D2 G2"),
        Tuning(Tuning.Name.HALF_STEP_DOWN, "E♭1 A♭1 D♭2 G♭2")),
    UKULELE(R.string.tuner_instr_ukulele, true,
        Tuning(Tuning.Name.STANDARD, "G4 C4 E4 A4"),
        Tuning(Tuning.Name.LOW_G, "G3 C4 E4 A4"),
        Tuning(Tuning.Name.BARITONE, "D3 G3 B3 E4"),
        Tuning(Tuning.Name.D_TUNING, "A4 D4 F♯4 B4")),
    VIOLIN(R.string.tuner_instr_violin, false,
        Tuning(Tuning.Name.STANDARD, "G3 D4 A4 E5")),
    VIOLA(R.string.tuner_instr_viola, false,
        Tuning(Tuning.Name.STANDARD, "C3 G3 D4 A4")),
    CELLO(R.string.tuner_instr_cello, false,
        Tuning(Tuning.Name.STANDARD, "C2 G2 D3 A3")),
    MANDOLIN(R.string.tuner_instr_mandolin, true,
        Tuning(Tuning.Name.STANDARD, "G3 D4 A4 E5"),
        Tuning(Tuning.Name.OCTAVE, "G2 D3 A3 E4")),
    BANJO(R.string.tuner_instr_banjo, true,
        Tuning(Tuning.Name.STANDARD, "G4 D3 G3 B3 D4"),
        Tuning(Tuning.Name.DOUBLE_C, "G4 C3 G3 C4 D4"),
        Tuning(Tuning.Name.TENOR, "C3 G3 D4 A4")),
    BOUZOUKI(R.string.tuner_instr_bouzouki, true,
        Tuning(Tuning.Name.GREEK, "C3 F3 A3 D4"),
        Tuning(Tuning.Name.IRISH, "G2 D3 A3 D4")),
    // The two lower strings of the academic tuning are the same note.
    BALALAIKA(R.string.tuner_instr_balalaika, false,
        Tuning(Tuning.Name.ACADEMIC, "E4 A4"),
        Tuning(Tuning.Name.FOLK, "G4 B4 D5"));

    val tunings = tunings.asList()

    /** What is stored and what the statistics get. */
    val key get() = name.lowercase()

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: CHROMATIC
    }
}

internal object NoteName {
    private val FLATS = listOf("C", "D♭", "D", "E♭", "E", "F", "G♭", "G", "A♭", "A", "B♭", "B")

    fun letter(midi: Int, flats: Boolean = false) = (if (flats) FLATS else Pitch.NAMES)[midi.mod(12)]

    /** Scientific: A4 = 440 Hz. */
    fun octave(midi: Int) = midi.floorDiv(12) - 1

    fun label(midi: Int, flats: Boolean = false) = letter(midi, flats) + octave(midi)

    /** "F♯3" is 54. */
    fun midi(label: String): Int? {
        val octave = label.lastOrNull()?.digitToIntOrNull() ?: return null
        val letter = label.dropLast(1)
        val step = Pitch.NAMES.indexOf(letter).takeIf { it >= 0 } ?: FLATS.indexOf(letter).takeIf { it >= 0 } ?: return null
        return (octave + 1) * 12 + step
    }
}
