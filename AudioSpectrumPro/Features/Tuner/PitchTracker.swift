//  PitchTracker.swift
//  AudioSpectrumPro

import Foundation

/// Turns the raw answers of the detector into a calm reading: a median against single mistakes, three equal answers
/// before a new note is believed, and the last note held while the string fades.
struct PitchTracker {
    struct Reading: Equatable {
        var frequency: Double
        /// The string is no longer heard; this is what it was.
        var isHeld = false
    }

    /// How long the last note stays.
    static let hold = 3.0
    private static let sameNote = 0.6        // semitones
    private static let needed = 3
    private static let length = 5

    /// Sounds below this level in dB are ignored.
    var gate = -60.0
    /// Level of the room while nobody plays, learned from windows without a pitch.
    private(set) var floor = -100.0

    private var recent: [Double] = []        // semitones, exact
    private var newcomers: [Double] = []
    private var smooth = 0.0
    private var heardAt = -Double.infinity

    init(gate: Double = -60) { self.gate = gate }

    /// A string must be louder than the gate and stand out from the room. Loud rooms do not close it completely.
    private var threshold: Double {
        let open = max(gate, min(floor + 6, -25))
        return recent.isEmpty ? open : open - 5
    }

    mutating func add(_ frame: PitchFrame, at time: Double) -> Reading? {
        guard let frequency = frame.frequency, frame.level > threshold else {
            if frame.frequency == nil {
                floor += (frame.level > floor ? 0.02 : 0.25) * (frame.level - floor)
            }
            newcomers = []
            return held(at: time)
        }
        let note = 12 * log2(frequency)
        if let middle = Self.median(recent), abs(note - middle) < Self.sameNote {
            newcomers = []
            recent = (recent + [note]).suffix(Self.length)
            smooth += 0.4 * ((Self.median(recent) ?? note) - smooth)
        } else {
            newcomers = newcomers.filter { abs($0 - note) < Self.sameNote } + [note]
            guard newcomers.count >= Self.needed else { return held(at: time) }
            recent = newcomers
            newcomers = []
            smooth = Self.median(recent) ?? note
        }
        heardAt = time
        return Reading(frequency: pow(2, smooth / 12))
    }

    private mutating func held(at time: Double) -> Reading? {
        guard !recent.isEmpty else { return nil }
        guard time - heardAt < Self.hold else { recent = []; return nil }
        // A few missing answers in the middle of a note are not the end of it.
        return Reading(frequency: pow(2, smooth / 12), isHeld: time - heardAt > 0.2)
    }

    static func median(_ values: [Double]) -> Double? {
        guard !values.isEmpty else { return nil }
        let sorted = values.sorted()
        return sorted.count % 2 == 1 ? sorted[sorted.count / 2]
                                     : (sorted[sorted.count / 2 - 1] + sorted[sorted.count / 2]) / 2
    }
}
