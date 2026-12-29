//  TuningJudge.swift
//  AudioSpectrumPro

import Foundation

/// What the tuner shows: the note to reach and how far the sound is from it.
struct TunerFrame: Equatable {
    /// MIDI number of the note the sound is compared with.
    var target: Int
    /// Position in the tuning, nil in the chromatic mode.
    var string: Int?
    var cents: Double
    var frequency: Double
    var isHeld = false
    /// The string has stayed on the note long enough to be done.
    var isInTune = false

    /// What the eye is told: a string that is just passing the note is neither low nor high.
    var isClose: Bool { isInTune || abs(cents) <= TuningJudge.inTune }
}

/// Chooses the string that is being tuned, decides when it is in tune and remembers which ones are done.
struct TuningJudge {
    static let inTune = 3.0
    private static let settleTime = 0.35
    private static let forgetTime = 0.6

    /// Notes of the strings as they sound, capo included. Empty = every note of the scale.
    var strings: [Int] = [] { didSet { if strings != oldValue { reset() } } }
    var a4 = 440.0 { didSet { if a4 != oldValue { reset() } } }
    /// The note the person chose by a tap; nil = the nearest one.
    var locked: Int? { didSet { if locked != oldValue { target = nil } } }
    private(set) var tuned: Set<Int> = []

    private var target: Int?
    private var closeSince: Double?
    private var farSince: Double?
    private var isInTune = false

    mutating func reset() {
        tuned = []
        startOver()
    }

    /// Forgets the current sound but not the strings that are done.
    mutating func startOver() {
        target = nil
        closeSince = nil
        farSince = nil
        isInTune = false
    }

    mutating func judge(_ reading: PitchTracker.Reading, at time: Double) -> TunerFrame {
        let note = 69 + 12 * log2(reading.frequency / a4)
        let chosen = locked ?? nearest(to: note)
        if chosen != target {
            target = chosen
            closeSince = nil
            farSince = nil
            isInTune = false
        }
        let cents = (note - Double(chosen)) * 100
        let string = strings.firstIndex(of: chosen)
        if reading.isHeld {
            // Silence is not time on the note.
            closeSince = nil
            farSince = nil
        } else {
            settle(cents, string: string, at: time)
        }
        return TunerFrame(target: chosen, string: string, cents: cents, frequency: reading.frequency,
                          isHeld: reading.isHeld, isInTune: isInTune)
    }

    /// The current note keeps a small advantage, so that a sound halfway between two does not flicker.
    private func nearest(to note: Double) -> Int {
        let best = strings.min { abs(Double($0) - note) < abs(Double($1) - note) } ?? Int(note.rounded())
        guard let target, target != best else { return best }
        return abs(Double(target) - note) < abs(Double(best) - note) + 0.2 ? target : best
    }

    private mutating func settle(_ cents: Double, string: Int?, at time: Double) {
        if abs(cents) <= Self.inTune {
            farSince = nil
            let since = closeSince ?? time
            closeSince = since
            if time - since >= Self.settleTime {
                isInTune = true
                if let string { tuned.insert(string) }
            }
            return
        }
        closeSince = nil
        if abs(cents) > Self.inTune + 2 { isInTune = false }
        guard abs(cents) > 8, let string, tuned.contains(string) else { farSince = nil; return }
        let since = farSince ?? time
        farSince = since
        if time - since >= Self.forgetTime { tuned.remove(string) }
    }
}
