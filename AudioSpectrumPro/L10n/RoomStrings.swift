//  Made by tools/l10n.py from Resources/en.lproj/Room.strings. Do not edit.

struct RoomStrings {
    let table: StringTable

    /// Room
    var title: String { table["title"] }
    /// How long does this room ring?
    var readyTitle: String { table["readyTitle"] }
    /// The phone plays a rising tone for 7 seconds and listens to it dying away. Stay where you are and keep quiet.
    var readyText: String { table["readyText"] }
    /// A rising tone goes to %@ for 7 seconds, and the phone listens to it dying away. This works with a loudspeaker in the room, not with headphones on your ears.
    func readyTextOutput(_ a0: String) -> String { table.format("readyTextOutput", a0) }
    /// Measure
    var measure: String { table["measure"] }
    /// Measure again
    var measureAgain: String { table["measureAgain"] }
    /// Use a clap instead
    var useClap: String { table["useClap"] }
    /// The volume is at %@. Turn it up with the buttons on the side of the phone.
    func volumeLow(_ a0: String) -> String { table.format("volumeLow", a0) }
    /// The sound goes to %@. A wireless speaker delays and changes it, so a measurement would be wrong. Disconnect it or use a clap.
    func wireless(_ a0: String) -> String { table.format("wireless", a0) }
    /// The generator is playing. It has to stop first.
    var generatorOn: String { table["generatorOn"] }
    /// Stop
    var stop: String { table["stop"] }
    /// It is loud here right now. The result will be better when it is quiet.
    var loudHere: String { table["loudHere"] }
    /// The measurement stopped because you left this screen.
    var stoppedLeftTab: String { table["stoppedLeftTab"] }
    /// The measurement stopped because another app or a call took over the sound.
    var stoppedSound: String { table["stoppedSound"] }
    /// The measurement stopped because the speaker or the microphone changed.
    var stoppedRoute: String { table["stoppedRoute"] }
    /// Listening to the silence
    var stepSilence: String { table["stepSilence"] }
    /// Playing the tone. Keep quiet
    var stepSweep: String { table["stepSweep"] }
    /// Clap once or burst a balloon
    var stepArmed: String { table["stepArmed"] }
    /// Listening to the room fade
    var stepFade: String { table["stepFade"] }
    /// Working out the result
    var stepComputing: String { table["stepComputing"] }
    /// Two or three meters from the phone is best. A loud noise that you switch off works too.
    var armedNote: String { table["armedNote"] }
    /// Loud enough
    var loudEnough: String { table["loudEnough"] }
    /// %d seconds left
    func secondsLeft(_ a0: Int) -> String { table.format("secondsLeft", a0) }
    /// Reliable, ± %@
    func reliable(_ a0: String) -> String { table.format("reliable", a0) }
    /// Rough estimate, ± %@
    func rough(_ a0: String) -> String { table.format("rough", a0) }
    /// Very dry. Good for recording and mixing, lifeless for music on stage.
    var goodStudio: String { table["goodStudio"] }
    /// Clear speech. Good for lessons, meetings and podcasts.
    var goodSpeech: String { table["goodSpeech"] }
    /// Good for speech and for a band through loudspeakers.
    var goodStage: String { table["goodStage"] }
    /// Good for choirs and chamber music. Speech starts to blur.
    var goodMusic: String { table["goodMusic"] }
    /// The sound of a concert hall, good for orchestra, choir and organ. Speech is hard to follow.
    var goodConcert: String { table["goodConcert"] }
    /// Too boomy for speech and for a band. Slow singing and organ music can live with it.
    var goodBoomy: String { table["goodBoomy"] }
    /// Low notes ring %@ times as long as the middle. Expect boomy bass.
    func bassHeavy(_ a0: String) -> String { table.format("bassHeavy", a0) }
    /// Too quiet at %1$@: %2$@ above noise, %3$@ needed.
    func bandTooQuiet(_ a0: String, _ a1: String, _ a2: String) -> String { table.format("bandTooQuiet", a0, a1, a2) }
    /// No even decay at %@, so no number there.
    func bandNotStraight(_ a0: String) -> String { table.format("bandNotStraight", a0) }
    /// Turn the volume up, wait for quiet or use an external speaker.
    var adviceSweep: String { table["adviceSweep"] }
    /// Clap louder, wait for quiet or burst a balloon.
    var adviceClap: String { table["adviceClap"] }
    /// ≈ marks a rough value: the sound did not stand far enough above the noise, or its decay is not even.
    var roughBands: String { table["roughBands"] }
    /// The microphone was overloaded. Turn the volume down a little and measure again.
    var overloaded: String { table["overloaded"] }
    /// No result this time
    var failedTitle: String { table["failedTitle"] }
    /// The phone did not hear its own tone. Turn the volume up and keep the speaker and the microphone uncovered.
    var failedNotHeard: String { table["failedNotHeard"] }
    /// The sound did not die away evenly. Someone may have talked or moved. Try again in silence.
    var failedNotStraight: String { table["failedNotStraight"] }
    /// Time for each octave band
    var perBand: String { table["perBand"] }
    /// %1$@: %2$@
    func bandValue(_ a0: String, _ a1: String) -> String { table.format("bandValue", a0, a1) }
    /// %@: no result
    func bandNone(_ a0: String) -> String { table.format("bandNone", a0) }
    /// Decay curve
    var decay: String { table["decay"] }
    /// Measured from
    var decayFrom: String { table["decayFrom"] }
    /// Above noise
    var decayRange: String { table["decayRange"] }
    /// Bend
    var decayBend: String { table["decayBend"] }
    /// Level at %1$@, falling by 60 dB in %2$@
    func decayValue(_ a0: String, _ a1: String) -> String { table.format("decayValue", a0, a1) }
    /// Save
    var save: String { table["save"] }
    /// Name this room
    var saveTitle: String { table["saveTitle"] }
    /// The room was not saved. The phone may be full: free some space and try again.
    var saveFailed: String { table["saveFailed"] }
    /// The room was not deleted. The phone may be full: free some space and try again.
    var deleteFailed: String { table["deleteFailed"] }
    /// Room name
    var roomName: String { table["roomName"] }
    /// Room %d
    func suggestedName(_ a0: Int) -> String { table.format("suggestedName", a0) }
    /// Saved rooms
    var savedRooms: String { table["savedRooms"] }
    /// Rooms you save appear here with their date, so that you can compare them.
    var savedEmpty: String { table["savedEmpty"] }
    /// Close
    var close: String { table["close"] }
    /// Another room
    var compare: String { table["compare"] }
    /// None
    var compareNone: String { table["compareNone"] }
    /// This room
    var thisRoom: String { table["thisRoom"] }
    /// Target time
    var target: String { table["target"] }
    /// Used for
    var targetUse: String { table["targetUse"] }
    /// Talks
    var useSpeech: String { table["useSpeech"] }
    /// Lessons
    var useLessons: String { table["useLessons"] }
    /// Music
    var useMusic: String { table["useMusic"] }
    /// Mixing
    var useListening: String { table["useListening"] }
    /// Length
    var length: String { table["length"] }
    /// Width
    var width: String { table["width"] }
    /// Height
    var height: String { table["height"] }
    /// m
    var unitMetre: String { table["unitMetre"] }
    /// ft
    var unitFoot: String { table["unitFoot"] }
    /// Recommended
    var targetTime: String { table["targetTime"] }
    /// %1$@ to %2$@ is fine
    func targetRange(_ a0: String, _ a1: String) -> String { table.format("targetRange", a0, a1) }
    /// This room fits: %@.
    func targetHit(_ a0: String) -> String { table.format("targetHit", a0) }
    /// This room rings too long: %1$@. About %2$@ of thick curtain, foam or upholstery would bring it there.
    func targetLong(_ a0: String, _ a1: String) -> String { table.format("targetLong", a0, a1) }
    /// This room is drier than recommended: %@.
    func targetShort(_ a0: String) -> String { table.format("targetShort", a0) }
    /// The rule is made for rooms from %1$@ to %2$@. This room is outside.
    func targetOutside(_ a0: String, _ a1: String) -> String { table.format("targetOutside", a0, a1) }
    /// DIN 18041 for talks, lessons and music, ITU-R BS.1116 for mixing.
    var targetSource: String { table["targetSource"] }
    /// RT60
    var helpRt60Title: String { table["helpRt60Title"] }
    /// The time in which a sound becomes 60 dB quieter after its source has stopped. The large number is the average of 500 Hz and 1 kHz, as usual in room acoustics.
    var helpRt60: String { table["helpRt60"] }
    /// Getting a good number
    var helpGoodTitle: String { table["helpGoodTitle"] }
    /// Put the phone on a stand or a table away from walls, turn the volume up and keep quiet. Measure at several places in the room: each differs a little, and ± says by how much.
    var helpGood: String { table["helpGood"] }
    /// How it is measured
    var helpHowTitle: String { table["helpHowTitle"] }
    /// A tone rises from 100 Hz to 16 kHz. With a wired speaker it starts at 50 Hz. From the recording the app computes how the room answers to a click, splits it into octaves and reads the decay over 30 dB (T30) or 20 dB (T20). T10 is shown only as a rough value.
    var helpHow: String { table["helpHow"] }
    /// Missing bands
    var helpBandsTitle: String { table["helpBandsTitle"] }
    /// A band needs 45 dB between sound and noise for T30, 35 dB for T20 and 25 dB for a rough T10. With less there is no number instead of a wrong one. The speaker of a phone hardly reaches below 250 Hz.
    var helpBands: String { table["helpBands"] }
    /// What the sentence is based on
    var helpSentenceTitle: String { table["helpSentenceTitle"] }
    /// Common reference values: up to 0.6 s for classrooms (ANSI S12.60), for a hall of 1000 m³ about 1 s for talks and 1.4 s for music (DIN 18041), around 2 s in large concert halls.
    var helpSentence: String { table["helpSentence"] }
    /// Limits
    var helpLimitsTitle: String { table["helpLimitsTitle"] }
    /// Speaker and microphone sit in the same phone, so this is a careful estimate and not a measurement by ISO 3382. Values such as clarity or early decay need a speaker further away and are left out.
    var helpLimits: String { table["helpLimits"] }
}
