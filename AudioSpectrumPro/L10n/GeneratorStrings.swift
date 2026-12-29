//  Made by tools/l10n.py from Resources/en.lproj/Generator.strings. Do not edit.

struct GeneratorStrings {
    let table: StringTable

    /// Generator
    var title: String { table["title"] }
    /// Tone
    var kindTone: String { table["kindTone"] }
    /// Sweep
    var kindSweep: String { table["kindSweep"] }
    /// Pink
    var kindPink: String { table["kindPink"] }
    /// White
    var kindWhite: String { table["kindWhite"] }
    /// Play
    var play: String { table["play"] }
    /// Stop
    var stop: String { table["stop"] }
    /// Frequency
    var frequency: String { table["frequency"] }
    /// Enter a frequency
    var enterFrequency: String { table["enterFrequency"] }
    /// From 20 to 20000 Hz
    var enterFrequencyNote: String { table["enterFrequencyNote"] }
    /// Set
    var set: String { table["set"] }
    /// Tap to type a number
    var editHint: String { table["editHint"] }
    /// −⅓ oct
    var thirdDown: String { table["thirdDown"] }
    /// +⅓ oct
    var thirdUp: String { table["thirdUp"] }
    /// Down a third of an octave
    var thirdDownSpoken: String { table["thirdDownSpoken"] }
    /// Up a third of an octave
    var thirdUpSpoken: String { table["thirdUpSpoken"] }
    /// Shape
    var shape: String { table["shape"] }
    /// Sine
    var shapeSine: String { table["shapeSine"] }
    /// Square
    var shapeSquare: String { table["shapeSquare"] }
    /// Triangle
    var shapeTriangle: String { table["shapeTriangle"] }
    /// Sawtooth
    var shapeSaw: String { table["shapeSaw"] }
    /// Level
    var level: String { table["level"] }
    /// Speakers
    var output: String { table["output"] }
    /// Both
    var outputBoth: String { table["outputBoth"] }
    /// Left
    var outputLeft: String { table["outputLeft"] }
    /// Right
    var outputRight: String { table["outputRight"] }
    /// Right inverted
    var outputOpposite: String { table["outputOpposite"] }
    /// From
    var sweepFrom: String { table["sweepFrom"] }
    /// To
    var sweepTo: String { table["sweepTo"] }
    /// Time
    var sweepTime: String { table["sweepTime"] }
    /// Repeat
    var sweepRepeat: String { table["sweepRepeat"] }
    /// Pink noise
    var pinkTitle: String { table["pinkTitle"] }
    /// The same energy in every octave, close to music. For setting up speakers and looking at a room.
    var pinkText: String { table["pinkText"] }
    /// White noise
    var whiteTitle: String { table["whiteTitle"] }
    /// The same energy at every frequency, so it sounds bright. For checking a signal path.
    var whiteText: String { table["whiteText"] }
    /// The phone speaker is almost silent this low. Connect headphones or a speaker.
    var phoneSpeakerNote: String { table["phoneSpeakerNote"] }
    /// Level
    var helpLevelTitle: String { table["helpLevelTitle"] }
    /// 0 dB is the loudest clean sine the phone can send out. The generator always starts at −20 dB. Turn the volume of the amplifier up slowly: test signals can damage ears and tweeters.
    var helpLevelText: String { table["helpLevelText"] }
    /// Sweep
    var helpSweepTitle: String { table["helpSweepTitle"] }
    /// The tone rises by the same number of octaves every second. Rattles, resonances and dead spots become audible one after another.
    var helpSweepText: String { table["helpSweepText"] }
    /// Pink and white noise
    var helpNoiseTitle: String { table["helpNoiseTitle"] }
    /// Play pink noise and open the spectrum: in the bars view a good system looks level.
    var helpNoiseText: String { table["helpNoiseText"] }
    /// Speakers
    var helpOutputTitle: String { table["helpOutputTitle"] }
    /// Left and right find a swapped cable. With \"Right inverted\" a pair must sound thin and hollow in the middle. If it sounds fuller that way, one speaker is wired the wrong way round.
    var helpOutputText: String { table["helpOutputText"] }
    /// Works beside the meters
    var helpTabsTitle: String { table["helpTabsTitle"] }
    /// The signal goes on when you open another tab. The speaker button at the top stops it.
    var helpTabsText: String { table["helpTabsText"] }
}
