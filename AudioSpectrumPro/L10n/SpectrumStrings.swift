//  Made by tools/l10n.py from Resources/en.lproj/Spectrum.strings. Do not edit.

struct SpectrumStrings {
    let table: StringTable

    /// Spectrum
    var title: String { table["title"] }
    /// Spectrum
    var modeSpectrum: String { table["modeSpectrum"] }
    /// Bars
    var modeBars: String { table["modeBars"] }
    /// Scope
    var modeScope: String { table["modeScope"] }
    /// View
    var mode: String { table["mode"] }
    /// Freeze
    var freeze: String { table["freeze"] }
    /// Resume
    var resume: String { table["resume"] }
    /// Peak hold
    var hold: String { table["hold"] }
    /// Compare
    var compare: String { table["compare"] }
    /// Chart settings
    var options: String { table["options"] }
    /// Averaging
    var averaging: String { table["averaging"] }
    /// Fast, %@
    func averagingFast(_ a0: String) -> String { table.format("averagingFast", a0) }
    /// Slow, %@
    func averagingSlow(_ a0: String) -> String { table.format("averagingSlow", a0) }
    /// Tilt
    var tilt: String { table["tilt"] }
    /// None
    var tiltNone: String { table["tiltNone"] }
    /// %@ per octave
    func tiltPerOctave(_ a0: String) -> String { table.format("tiltPerOctave", a0) }
    /// Sensitivity
    var sensitivity: String { table["sensitivity"] }
    /// Level range
    var range: String { table["range"] }
    /// Automatic
    var automatic: String { table["automatic"] }
    /// %1$@ to %2$@
    func rangeFromTo(_ a0: String, _ a1: String) -> String { table.format("rangeFromTo", a0, a1) }
    /// Time per screen
    var scopeTime: String { table["scopeTime"] }
    /// Height
    var scopeHeight: String { table["scopeHeight"] }
    /// Strongest
    var strongest: String { table["strongest"] }
    /// Cursor
    var cursor: String { table["cursor"] }
    /// Remove the cursor
    var removeCursor: String { table["removeCursor"] }
    /// No steady tone
    var noTone: String { table["noTone"] }
    /// ms
    var unitMs: String { table["unitMs"] }
    /// %@ ¢
    func cents(_ a0: String) -> String { table.format("cents", a0) }
    /// %@ to reference
    func toReference(_ a0: String) -> String { table.format("toReference", a0) }
    /// Period
    var period: String { table["period"] }
    /// Too loud, clipping
    var clipping: String { table["clipping"] }
    /// Advice
    var advice: String { table["advice"] }
    /// Nothing stands out
    var adviceNone: String { table["adviceNone"] }
    /// No frequency rises clearly above its surroundings. Play the music or speak as usual and watch this list for a few seconds.
    var adviceNoneText: String { table["adviceNoneText"] }
    /// %@ above its surroundings
    func adviceExcess(_ a0: String) -> String { table.format("adviceExcess", a0) }
    /// Try %1$@ at %2$@, Q %3$@
    func adviceTry(_ a0: String, _ a1: String, _ a2: String) -> String { table.format("adviceTry", a0, a1, a2) }
    /// These are places to listen to, not orders. Move the phone and look again: what stays is the room or the loudspeaker, what goes away was only the spot. Turn down a little, compare, and trust your ears.
    var adviceNote: String { table["adviceNote"] }
    /// Feedback? %@
    func feedback(_ a0: String) -> String { table.format("feedback", a0) }
    /// Possible feedback at %@. A pure tone stands still or grows there. If a loudspeaker starts to howl, turn this frequency down first. An organ, a flute or a test tone can look the same.
    func feedbackText(_ a0: String) -> String { table.format("feedbackText", a0) }
    /// Peaks
    var peaks: String { table["peaks"] }
    /// No clear tones
    var peaksNone: String { table["peaksNone"] }
    /// rumble
    var regionRumble: String { table["regionRumble"] }
    /// boom
    var regionBoom: String { table["regionBoom"] }
    /// mud
    var regionMud: String { table["regionMud"] }
    /// boxy
    var regionBox: String { table["regionBox"] }
    /// nasal
    var regionNose: String { table["regionNose"] }
    /// harsh
    var regionHarsh: String { table["regionHarsh"] }
    /// sibilance
    var regionSibilance: String { table["regionSibilance"] }
    /// hiss
    var regionHiss: String { table["regionHiss"] }
    /// Rumble: steps on the stage, traffic, ventilation. A low cut on everything except kick and bass often helps more than a narrow band.
    var textRumble: String { table["textRumble"] }
    /// Boom: a room usually adds this itself. Bass notes swell and hang, words lose their edges.
    var textBoom: String { table["textBoom"] }
    /// Mud: too much of it covers voices and guitars like a blanket.
    var textMud: String { table["textMud"] }
    /// Boxy: sounds as if it came out of a cardboard box, typical for drums and small loudspeakers.
    var textBox: String { table["textBox"] }
    /// Nasal: voices sound as if through a telephone or a horn.
    var textNose: String { table["textNose"] }
    /// Harsh: the ear is most sensitive here. It gives clarity, but too much of it tires quickly and is the first to howl.
    var textHarsh: String { table["textHarsh"] }
    /// Sibilance: sharp S sounds and splashing cymbals.
    var textSibilance: String { table["textSibilance"] }
    /// Hiss: air and noise. Often it is the noise of the equipment and not the music.
    var textHiss: String { table["textHiss"] }
    /// Strongest %1$@, %2$@, %3$@
    func spokenStrongest(_ a0: String, _ a1: String, _ a2: String) -> String { table.format("spokenStrongest", a0, a1, a2) }
    /// Cursor at %1$@, %2$@, %3$@
    func spokenCursor(_ a0: String, _ a1: String, _ a2: String) -> String { table.format("spokenCursor", a0, a1, a2) }
    /// No sound yet
    var spokenNothing: String { table["spokenNothing"] }
    /// Touch the chart
    var helpTouchTitle: String { table["helpTouchTitle"] }
    /// Slide a finger along the curve to read frequency, note and level at any place. The cursor catches a peak when it is near one. It stays until you remove it.
    var helpTouchText: String { table["helpTouchText"] }
    /// Freeze, hold, compare
    var helpFreezeTitle: String { table["helpFreezeTitle"] }
    /// Freeze stops the picture and names the strongest tones. Peak hold keeps the highest level of every frequency. Compare keeps the present curve as a thin line and shows the difference, for example before and after a change on the equalizer.
    var helpFreezeText: String { table["helpFreezeText"] }
    /// What the level means
    var helpLevelTitle: String { table["helpLevelTitle"] }
    /// 0 dB is the loudest the microphone can take. All levels are below it. They are good for comparing frequencies with each other. For loudness in the room use Levels.
    var helpLevelText: String { table["helpLevelText"] }
    /// Tilt
    var helpTiltTitle: String { table["helpTiltTitle"] }
    /// Music has less energy in the treble. A tilt of 3 dB per octave shows it level. Only the picture is turned: the numbers stay as measured. Bars need no tilt.
    var helpTiltText: String { table["helpTiltText"] }
    /// Advice
    var helpAdviceTitle: String { table["helpAdviceTitle"] }
    /// The app compares every frequency with its surroundings and names what stands out for longer than a second. The microphone of a phone is made for speech and hears the lowest and highest tones less exactly.
    var helpAdviceText: String { table["helpAdviceText"] }
    /// Scope
    var helpScopeTitle: String { table["helpScopeTitle"] }
    /// Shows the wave itself. A steady tone stands still, and its period and frequency are measured. Parts that reach full scale are marked as clipping.
    var helpScopeText: String { table["helpScopeText"] }
}
