//  Made by tools/l10n.py from Resources/en.lproj/Levels.strings. Do not edit.

struct LevelsStrings {
    let table: StringTable

    /// Sound level
    var modeLevel: String { table["modeLevel"] }
    /// Loudness
    var modeLoudness: String { table["modeLoudness"] }
    /// File
    var modeFile: String { table["modeFile"] }
    /// Frequency weighting
    var frequencyWeighting: String { table["frequencyWeighting"] }
    /// Time weighting
    var timeWeighting: String { table["timeWeighting"] }
    /// Fast
    var fast: String { table["fast"] }
    /// Slow
    var slow: String { table["slow"] }
    /// Estimate, not calibrated
    var estimate: String { table["estimate"] }
    /// Calibrated on %@
    func calibratedOn(_ a0: String) -> String { table.format("calibratedOn", a0) }
    /// Calibrate
    var calibrate: String { table["calibrate"] }
    /// Like a bedroom at night
    var likeBedroom: String { table["likeBedroom"] }
    /// Like a library
    var likeLibrary: String { table["likeLibrary"] }
    /// Like a quiet office
    var likeOffice: String { table["likeOffice"] }
    /// Like a conversation
    var likeConversation: String { table["likeConversation"] }
    /// Like a busy restaurant
    var likeRestaurant: String { table["likeRestaurant"] }
    /// Like a busy street
    var likeStreet: String { table["likeStreet"] }
    /// Like a lawn mower
    var likeMower: String { table["likeMower"] }
    /// Like a loud concert
    var likeConcert: String { table["likeConcert"] }
    /// Like a siren close by
    var likeSiren: String { table["likeSiren"] }
    /// Safe for about %@ a day
    func safeTime(_ a0: String) -> String { table.format("safeTime", a0) }
    /// Too loud for this microphone. The real level is higher.
    var clipping: String { table["clipping"] }
    /// Close to the noise of the microphone itself. The real level can be lower.
    var belowMicrophone: String { table["belowMicrophone"] }
    /// Min
    var minimum: String { table["minimum"] }
    /// Average
    var average: String { table["average"] }
    /// Max
    var maximum: String { table["maximum"] }
    /// Time
    var time: String { table["time"] }
    /// Start over
    var startOver: String { table["startOver"] }
    /// Last %d minutes
    func lastMinutes(_ a0: Int) -> String { table.format("lastMinutes", a0) }
    /// Now
    var now: String { table["now"] }
    /// Sound level over time
    var levelChart: String { table["levelChart"] }
    /// Calibrate
    var calibrateTitle: String { table["calibrateTitle"] }
    /// Hold the phone beside a sound level meter, microphones together.
    var calibrateStepPlace: String { table["calibrateStepPlace"] }
    /// Play a steady noise of 70 to 80 dB, for example pink noise from a speaker.
    var calibrateStepNoise: String { table["calibrateStepNoise"] }
    /// Set the meter to A and Slow, then enter what it shows.
    var calibrateStepSettings: String { table["calibrateStepSettings"] }
    /// Your meter shows
    var meterShows: String { table["meterShows"] }
    /// This phone shows
    var phoneShows: String { table["phoneShows"] }
    /// The meter and the phone are too far apart. Check that both hear the same sound and the meter is set to A.
    var calibrateTooFar: String { table["calibrateTooFar"] }
    /// The calibration is kept for this phone and the microphone in use. The phone does not become a certified meter.
    var calibrateNote: String { table["calibrateNote"] }
    /// Save
    var save: String { table["save"] }
    /// Remove calibration
    var removeCalibration: String { table["removeCalibration"] }
    /// LUFS
    var unitLUFS: String { table["unitLUFS"] }
    /// LU
    var unitLU: String { table["unitLU"] }
    /// dBTP
    var unitDBTP: String { table["unitDBTP"] }
    /// Momentary
    var momentary: String { table["momentary"] }
    /// Short-term
    var shortTerm: String { table["shortTerm"] }
    /// Integrated
    var integrated: String { table["integrated"] }
    /// Range
    var range: String { table["range"] }
    /// True peak
    var truePeak: String { table["truePeak"] }
    /// Loudest 3 s
    var loudestShortTerm: String { table["loudestShortTerm"] }
    /// %@ above the target
    func aboveTarget(_ a0: String) -> String { table.format("aboveTarget", a0) }
    /// %@ below the target
    func belowTarget(_ a0: String) -> String { table.format("belowTarget", a0) }
    /// On the target
    var onTarget: String { table["onTarget"] }
    /// Target
    var target: String { table["target"] }
    /// Streaming
    var targetStreaming: String { table["targetStreaming"] }
    /// Podcast
    var targetPodcast: String { table["targetPodcast"] }
    /// Broadcast, Europe
    var targetEurope: String { table["targetEurope"] }
    /// Broadcast, America
    var targetAmerica: String { table["targetAmerica"] }
    /// Pause
    var pause: String { table["pause"] }
    /// Resume
    var resume: String { table["resume"] }
    /// Paused
    var paused: String { table["paused"] }
    /// Waiting for sound
    var tooQuiet: String { table["tooQuiet"] }
    /// The microphone hears the room and the distance too. For a finished mix use File.
    var microphoneLoudness: String { table["microphoneLoudness"] }
    /// Peaks above −1 dBTP can distort after encoding.
    var peakTooHigh: String { table["peakTooHigh"] }
    /// Start
    var start: String { table["start"] }
    /// Loudness over time
    var loudnessChart: String { table["loudnessChart"] }
    /// How loud is your file
    var fileTitle: String { table["fileTitle"] }
    /// Choose audio or video. It is measured on this phone and compared with streaming, podcasts and broadcast. Nothing is uploaded.
    var fileText: String { table["fileText"] }
    /// Choose a file
    var chooseFile: String { table["chooseFile"] }
    /// Choose another file
    var chooseAnother: String { table["chooseAnother"] }
    /// Measuring
    var measuringFile: String { table["measuringFile"] }
    /// Mono
    var mono: String { table["mono"] }
    /// Stereo
    var stereo: String { table["stereo"] }
    /// %d channels, mixed to stereo
    func mixedChannels(_ a0: Int) -> String { table.format("mixedChannels", a0) }
    /// Turned down by %@
    func turnedDown(_ a0: String) -> String { table.format("turnedDown", a0) }
    /// Can go up by %@
    func turnedUp(_ a0: String) -> String { table.format("turnedUp", a0) }
    /// Can go up by %@, then peaks reach the limit
    func turnedUpToPeak(_ a0: String) -> String { table.format("turnedUpToPeak", a0) }
    /// Cannot go up, peaks are at the limit
    var noRoomToTurnUp: String { table["noRoomToTurnUp"] }
    /// Plays as it is
    var unchanged: String { table["unchanged"] }
    /// This file could not be measured
    var fileFailedTitle: String { table["fileFailedTitle"] }
    /// The format is not supported or the file is damaged. Try WAV, MP3, M4A, FLAC, MP4 or MOV.
    var fileUnreadable: String { table["fileUnreadable"] }
    /// There is no sound track in this file.
    var fileNoSound: String { table["fileNoSound"] }
    /// The file is copy-protected and cannot be read.
    var fileProtected: String { table["fileProtected"] }
    /// The file is silent or shorter than half a second.
    var fileSilent: String { table["fileSilent"] }
    /// About levels
    var helpTitle: String { table["helpTitle"] }
    /// A, C and Z
    var helpWeightingTitle: String { table["helpWeightingTitle"] }
    /// A follows the ear and is used in noise rules. C is nearly flat and shows bass at concerts. Z changes nothing. Changing them does not restart the measurement.
    var helpWeightingText: String { table["helpWeightingText"] }
    /// Fast and Slow
    var helpSpeedTitle: String { table["helpSpeedTitle"] }
    /// Fast follows single beats and words, 0.125 s. Slow is calmer, 1 s. Average is Leq, the steady level with the same energy.
    var helpSpeedText: String { table["helpSpeedText"] }
    /// How exact it is
    var helpAccuracyTitle: String { table["helpAccuracyTitle"] }
    /// Without calibration the number can be off by 10 dB. Compare the phone once with a real meter and it usually stays within 2 dB. It is still not a certified meter.
    var helpAccuracyText: String { table["helpAccuracyText"] }
    /// Safe time
    var helpSafeTitle: String { table["helpSafeTitle"] }
    /// 85 dBA is considered safe for 8 hours a day, and every 3 dB more halves the time. This is the NIOSH recommendation for people at work.
    var helpSafeText: String { table["helpSafeText"] }
    /// Loudness in LUFS
    var helpLoudnessTitle: String { table["helpLoudnessTitle"] }
    /// Measured by ITU-R BS.1770 and EBU R 128. Integrated is the whole programme without the silent parts, momentary the last 0.4 s, short-term the last 3 s. Range is the distance between quiet and loud passages.
    var helpLoudnessText: String { table["helpLoudnessText"] }
    /// Targets
    var helpTargetsTitle: String { table["helpTargetsTitle"] }
    /// −14 LUFS is used by most music services, −16 for podcasts, −23 in European and −24 in American broadcasting. A file that is louder is turned down, so extra loudness is lost.
    var helpTargetsText: String { table["helpTargetsText"] }
    /// True peak
    var helpPeakTitle: String { table["helpPeakTitle"] }
    /// The wave between two samples can be higher than both. Keep it below −1 dBTP so that MP3 or AAC does not distort.
    var helpPeakText: String { table["helpPeakText"] }
}
