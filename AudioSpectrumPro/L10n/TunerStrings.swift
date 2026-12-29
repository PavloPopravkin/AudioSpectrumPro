//  Made by tools/l10n.py from Resources/en.lproj/Tuner.strings. Do not edit.

struct TunerStrings {
    let table: StringTable

    /// Tuner
    var title: String { table["title"] }
    /// Chromatic
    var instrChromatic: String { table["instrChromatic"] }
    /// Guitar
    var instrGuitar: String { table["instrGuitar"] }
    /// Bass
    var instrBass: String { table["instrBass"] }
    /// Ukulele
    var instrUkulele: String { table["instrUkulele"] }
    /// Violin
    var instrViolin: String { table["instrViolin"] }
    /// Viola
    var instrViola: String { table["instrViola"] }
    /// Cello
    var instrCello: String { table["instrCello"] }
    /// Mandolin
    var instrMandolin: String { table["instrMandolin"] }
    /// Banjo
    var instrBanjo: String { table["instrBanjo"] }
    /// Bouzouki
    var instrBouzouki: String { table["instrBouzouki"] }
    /// Balalaika
    var instrBalalaika: String { table["instrBalalaika"] }
    /// Standard
    var tuningStandard: String { table["tuningStandard"] }
    /// Drop D
    var tuningDropD: String { table["tuningDropD"] }
    /// Open G
    var tuningOpenG: String { table["tuningOpenG"] }
    /// DADGAD
    var tuningDadgad: String { table["tuningDadgad"] }
    /// Half step down
    var tuningHalfStepDown: String { table["tuningHalfStepDown"] }
    /// Whole step down
    var tuningWholeStepDown: String { table["tuningWholeStepDown"] }
    /// Drop C
    var tuningDropC: String { table["tuningDropC"] }
    /// Open D
    var tuningOpenD: String { table["tuningOpenD"] }
    /// Open E
    var tuningOpenE: String { table["tuningOpenE"] }
    /// 7 strings
    var tuningSevenString: String { table["tuningSevenString"] }
    /// 4 strings
    var tuningFourString: String { table["tuningFourString"] }
    /// 5 strings
    var tuningFiveString: String { table["tuningFiveString"] }
    /// 6 strings
    var tuningSixString: String { table["tuningSixString"] }
    /// Low G
    var tuningLowG: String { table["tuningLowG"] }
    /// D tuning
    var tuningDTuning: String { table["tuningDTuning"] }
    /// Baritone
    var tuningBaritone: String { table["tuningBaritone"] }
    /// Double C
    var tuningDoubleC: String { table["tuningDoubleC"] }
    /// Tenor
    var tuningTenor: String { table["tuningTenor"] }
    /// Octave
    var tuningOctave: String { table["tuningOctave"] }
    /// Greek
    var tuningGreek: String { table["tuningGreek"] }
    /// Irish
    var tuningIrish: String { table["tuningIrish"] }
    /// Academic
    var tuningAcademic: String { table["tuningAcademic"] }
    /// Folk
    var tuningFolk: String { table["tuningFolk"] }
    /// Play a note
    var playNote: String { table["playNote"] }
    /// Play %@
    func playString(_ a0: String) -> String { table.format("playString", a0) }
    /// This is %@
    func listenTo(_ a0: String) -> String { table.format("listenTo", a0) }
    /// In tune
    var inTune: String { table["inTune"] }
    /// Too low
    var flat: String { table["flat"] }
    /// Too high
    var sharp: String { table["sharp"] }
    /// All strings are in tune
    var allInTune: String { table["allInTune"] }
    /// cents
    var cents: String { table["cents"] }
    /// %1$@, %2$@ cents, %3$@
    func spokenReading(_ a0: String, _ a1: String, _ a2: String) -> String { table.format("spokenReading", a0, a1, a2) }
    /// Tuning
    var dial: String { table["dial"] }
    /// String %1$d, %2$@
    func stringLabel(_ a0: Int, _ a1: String) -> String { table.format("stringLabel", a0, a1) }
    /// Plays the note and tunes only this string
    var stringHint: String { table["stringHint"] }
    /// Locked
    var locked: String { table["locked"] }
    /// Octave down
    var octaveDown: String { table["octaveDown"] }
    /// Octave up
    var octaveUp: String { table["octaveUp"] }
    /// Octave %d
    func octave(_ a0: Int) -> String { table.format("octave", a0) }
    /// Instrument
    var setup: String { table["setup"] }
    /// Tuning
    var tuningSection: String { table["tuningSection"] }
    /// Reference pitch
    var referencePitch: String { table["referencePitch"] }
    /// The frequency of A4. Orchestras often use 442 Hz. The spectrum and the generator name notes by it as well.
    var referencePitchNote: String { table["referencePitchNote"] }
    /// Capo
    var capo: String { table["capo"] }
    /// The fret the capo sits on. The strings are shown as they sound with it.
    var capoNote: String { table["capoNote"] }
    /// None
    var capoNone: String { table["capoNone"] }
    /// Fret %d
    func capoFret(_ a0: Int) -> String { table.format("capoFret", a0) }
    /// Quietest sound
    var noiseGate: String { table["noiseGate"] }
    /// Anything quieter is ignored. Raise it if the needle moves while nobody plays. The noise of the room is taken into account by itself.
    var noiseGateNote: String { table["noiseGateNote"] }
    /// Strings
    var helpStringsTitle: String { table["helpStringsTitle"] }
    /// The nearest string lights up by itself. Tap a string to hear its note and to tune only that one. Tap it again to go back.
    var helpStringsText: String { table["helpStringsText"] }
    /// Cents
    var helpCentsTitle: String { table["helpCentsTitle"] }
    /// A cent is a hundredth of a semitone. Within 3 cents hardly anyone hears a difference, and the tuner says the string is in tune.
    var helpCentsText: String { table["helpCentsText"] }
    /// A clean reading
    var helpSoundTitle: String { table["helpSoundTitle"] }
    /// Pluck one string, not too hard, and mute the others. Hold the phone close to the instrument. Come up to the note from below: a string holds better when it was tightened last.
    var helpSoundText: String { table["helpSoundText"] }
}
