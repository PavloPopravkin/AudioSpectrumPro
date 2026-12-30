//  TunerTests.swift
//  AudioSpectrumProTests

import SwiftUI
import XCTest
@testable import AudioSpectrumPro

final class TunerDetectorTests: XCTestCase {
    /// A struck string: partials at n·f·√(1 + B·n²) over √(1 + B), so that `frequency` is the first of them.
    private func string(_ frequency: Double, partials: [Double], stiffness: Double = 0, noise: Double = 0, decay: Double = 0,
                        rate: Double = 48_000, seconds: Double = 0.5) -> [Float] {
        var random = SystemRandomNumberGenerator()
        let tones = partials.enumerated().map { index, level -> (Double, Double, Double) in
            let n = Double(index + 1)
            return (n * frequency * sqrt((1 + stiffness * n * n) / (1 + stiffness)), level, .random(in: 0...6, using: &random))
        }
        return (0..<Int(rate * seconds)).map { i in
            let t = Double(i) / rate
            var sum = 0.0
            for (hz, level, phase) in tones { sum += level * sin(2 * .pi * hz * t + phase) }
            return Float(sum * exp(-decay * t) + noise * .random(in: -1.732...1.732, using: &random))
        }
    }

    private func cents(_ found: Double, _ wanted: Double) -> Double { 1200 * log2(found / wanted) }

    private let notes: [(String, Double)] = [("B0", 30.868), ("E1", 41.203), ("A1", 55), ("E2", 82.407), ("G3", 195.998),
                                             ("E4", 329.628), ("A4", 440), ("E5", 659.255)]
    /// A plucked string, one whose second partial is much stronger than the first, and one the phone hears almost
    /// without the first partial.
    private let timbres = [[0.10, 0.05, 0.04, 0.03, 0.02, 0.01], [0.05, 0.09, 0.06, 0.03, 0.02], [0.005, 0.06, 0.05, 0.05, 0.03, 0.02]]

    private func check(stiffness: Double, noise: Double, rate: Double, lowest: Double, line: UInt = #line) {
        let detector = PitchDetector(sampleRate: rate, lowest: lowest)
        for (name, frequency) in notes where frequency > lowest {
            for (index, timbre) in timbres.enumerated() {
                let sound = string(frequency, partials: timbre, stiffness: stiffness, noise: noise, decay: 1, rate: rate)
                guard let found = detector.detect(sound).frequency else {
                    XCTFail("\(name) timbre \(index): nothing found", line: line)
                    continue
                }
                XCTAssertEqual(cents(found, frequency), 0, accuracy: frequency < 60 ? 3 : 1, "\(name) timbre \(index)", line: line)
            }
        }
    }

    func testCleanStrings() { check(stiffness: 0, noise: 0, rate: 48_000, lowest: 27) }
    func testStiffStrings() { check(stiffness: 0.0001, noise: 0, rate: 48_000, lowest: 27) }
    func testNoisyStrings() { check(stiffness: 0.00005, noise: 0.001, rate: 48_000, lowest: 27) }
    func testOtherRate() { check(stiffness: 0.00005, noise: 0.001, rate: 44_100, lowest: 27) }
    func testShortWindowOfAGuitar() { check(stiffness: 0.00005, noise: 0.001, rate: 48_000, lowest: 61) }

    func testSteadyTonesAreExactFromBassToPiccolo() {
        let detector = PitchDetector(sampleRate: 48_000)
        for midi in stride(from: 23, through: 108, by: 1) {
            let frequency = Pitch.frequency(midi: midi) * 1.004
            let found = detector.detect(string(frequency, partials: [0.2, 0.02])).frequency ?? 1
            XCTAssertEqual(cents(found, frequency), 0, accuracy: 0.3, "MIDI \(midi)")
        }
    }

    func testDemoGuitarIsSevenCentsFlatAndNotAnOctaveHigher() {
        let flat = 82.41 * pow(2, -7.0 / 1200)
        let found = PitchDetector(sampleRate: 48_000).detect(string(flat, partials: [0.05, 0.09, 0.06, 0.03])).frequency ?? 1
        XCTAssertEqual(cents(found, 82.41), -7, accuracy: 0.2)
    }

    /// In drop D and DADGAD the string below still rings when the next D is plucked. Odd partials that weak are not a
    /// reason to read an octave lower.
    func testAStringOverItsQuietLowerOctaveKeepsItsNote() {
        let low = string(73.416, partials: timbres[0].map { $0 * 0.05 }), high = string(146.832, partials: timbres[0])
        let found = PitchDetector(sampleRate: 48_000).detect(zip(low, high).map { $0 + $1 }).frequency ?? 1
        XCTAssertEqual(cents(found, 146.832), 0, accuracy: 2)
    }

    func testSilenceAndNoiseHaveNoNote() {
        let detector = PitchDetector(sampleRate: 48_000)
        XCTAssertNil(detector.detect([Float](repeating: 0, count: 24_000)).frequency)
        XCTAssertNil(detector.detect([]).frequency)
        for _ in 0..<20 { XCTAssertNil(detector.detect(string(100, partials: [], noise: 0.1)).frequency) }
        // The rumble of a room: noise without its high half.
        for _ in 0..<20 {
            var slow: Float = 0
            let rumble = string(100, partials: [], noise: 0.1).map { slow += 0.03 * ($0 - slow); return slow }
            XCTAssertNil(detector.detect(rumble).frequency)
        }
    }

    func testLevelIsRMS() {
        let detector = PitchDetector(sampleRate: 48_000)
        XCTAssertEqual(detector.detect(string(1_000, partials: [0.1])).level, -23.01, accuracy: 0.05)
    }

    func testOneWindowIsQuick() {
        let detector = PitchDetector(sampleRate: 48_000)
        let sound = string(41.2, partials: timbres[1])
        let start = Date()
        for _ in 0..<20 { _ = detector.detect(sound) }
        XCTAssertLessThan(Date().timeIntervalSince(start) / 20, 0.025)
    }
}

final class TunerLogicTests: XCTestCase {
    private func frame(_ hz: Double?, _ level: Double = -30) -> PitchFrame { PitchFrame(level: level, frequency: hz) }

    func testANewNoteNeedsThreeEqualAnswers() {
        var tracker = PitchTracker()
        XCTAssertNil(tracker.add(frame(110), at: 0))
        XCTAssertNil(tracker.add(frame(110), at: 0.025))
        XCTAssertEqual(tracker.add(frame(110), at: 0.05)?.frequency ?? 0, 110, accuracy: 0.001)
        // A single mistaken octave changes nothing.
        XCTAssertEqual(tracker.add(frame(220), at: 0.075)?.frequency ?? 0, 110, accuracy: 0.001)
        XCTAssertEqual(tracker.add(frame(110), at: 0.1)?.frequency ?? 0, 110, accuracy: 0.001)
        for step in 0..<3 { _ = tracker.add(frame(146.83), at: 0.125 + Double(step) * 0.025) }
        XCTAssertEqual(tracker.add(frame(146.83), at: 0.2)?.frequency ?? 0, 146.83, accuracy: 0.001)
    }

    func testMedianIgnoresJitter() {
        var tracker = PitchTracker()
        var last = 0.0
        for step in 0..<40 {
            let jump = step % 5 == 4 ? 1.01 : 1        // 17 cents every fifth time
            last = tracker.add(frame(440 * jump), at: Double(step) * 0.025)?.frequency ?? last
        }
        XCTAssertEqual(last, 440, accuracy: 0.01)
    }

    func testTheLastNoteStaysWhileTheStringFades() {
        var tracker = PitchTracker()
        for step in 0..<4 { _ = tracker.add(frame(110), at: Double(step) * 0.025) }
        XCTAssertEqual(tracker.add(frame(nil, -80), at: 0.15)?.isHeld, false)
        XCTAssertEqual(tracker.add(frame(nil, -80), at: 1)?.isHeld, true)
        XCTAssertEqual(tracker.add(frame(nil, -80), at: 1)?.frequency ?? 0, 110, accuracy: 0.001)
        XCTAssertNil(tracker.add(frame(nil, -80), at: 4))
    }

    func testTheGateAndTheNoiseOfTheRoom() {
        var tracker = PitchTracker(gate: -50)
        for step in 0..<5 { XCTAssertNil(tracker.add(frame(110, -55), at: Double(step) * 0.025)) }
        for step in 5..<300 { _ = tracker.add(frame(nil, -40), at: Double(step) * 0.025) }
        XCTAssertEqual(tracker.floor, -40, accuracy: 1)
        for step in 300..<305 { XCTAssertNil(tracker.add(frame(110, -38), at: Double(step) * 0.025)) }
        for step in 305..<308 { _ = tracker.add(frame(110, -30), at: Double(step) * 0.025) }
        XCTAssertNotNil(tracker.add(frame(110, -30), at: 7.75))
    }

    func testNearestStringAndCents() {
        var judge = TuningJudge()
        judge.strings = [40, 45, 50, 55, 59, 64]
        let low = judge.judge(.init(frequency: 80), at: 0)
        XCTAssertEqual(low.string, 0)
        XCTAssertEqual(low.cents, -51.3, accuracy: 0.1)
        XCTAssertEqual(judge.judge(.init(frequency: 112), at: 1).string, 1)
        judge.locked = 64
        XCTAssertEqual(judge.judge(.init(frequency: 112), at: 2).target, 64)
        judge.locked = nil
        judge.strings = []
        XCTAssertEqual(judge.judge(.init(frequency: 263), at: 3).target, 60)
        // Halfway to the next note the old one stays.
        XCTAssertEqual(judge.judge(.init(frequency: 261.63 * pow(2, 0.55 / 12)), at: 4).target, 60)
        XCTAssertEqual(judge.judge(.init(frequency: 261.63 * pow(2, 0.7 / 12)), at: 5).target, 61)
    }

    func testAStringIsInTuneOnlyWhenItStaysThere() {
        var judge = TuningJudge()
        judge.strings = [45, 50]
        func at(_ cents: Double, _ time: Double) -> TunerFrame { judge.judge(.init(frequency: 110 * pow(2, cents / 1200)), at: time) }
        XCTAssertFalse(at(2, 0).isInTune)
        XCTAssertFalse(at(2, 0.2).isInTune)
        XCTAssertTrue(at(1, 0.4).isInTune)
        XCTAssertTrue(at(4, 0.5).isInTune, "a small margin on the way out")
        XCTAssertFalse(at(6, 0.6).isInTune)
        XCTAssertEqual(judge.tuned, [0])
        _ = at(20, 1)
        XCTAssertEqual(judge.tuned, [0], "one bad moment does not undo a string")
        _ = at(20, 1.7)
        XCTAssertEqual(judge.tuned, [])
    }

    func testSilenceIsNotTimeOnTheNote() {
        for isHeld in [true, false] {
            var judge = TuningJudge()
            judge.strings = [45, 50]
            func at(_ cents: Double, _ time: Double, isHeld: Bool = false) -> Bool {
                judge.judge(.init(frequency: 110 * pow(2, cents / 1200), isHeld: isHeld), at: time).isInTune
            }
            // Nothing is heard: the last note is held, or there is none any more.
            func silence(_ time: Double) { if isHeld { _ = at(1, time, isHeld: true) } else { judge.startOver() } }
            _ = at(1, 0)
            _ = at(1, 0.05)
            silence(2)
            XCTAssertFalse(at(1, 4))
            XCTAssertFalse(at(1, 4.3))
            XCTAssertEqual(judge.tuned, [])
            XCTAssertTrue(at(1, 4.4))
            silence(6)
            XCTAssertEqual(judge.tuned, [0], "a string that is done stays done")
            _ = at(20, 7)
            silence(9)
            _ = at(20, 11)
            XCTAssertEqual(judge.tuned, [0], "nor does silence undo it")
        }
    }

    func testTheNeedleNeverOvershoots() {
        for rate in [30.0, 60, 120] {
            var needle = Needle()
            needle.move(to: 0, at: 0)
            for step in 1...Int(rate) {
                let before = needle.position
                needle.move(to: 40, at: Double(step) / rate)
                XCTAssertGreaterThanOrEqual(needle.position, before)
                XCTAssertLessThanOrEqual(needle.position, 40)
                if step == Int(rate * 0.35) { XCTAssertGreaterThan(needle.position, 38) }
            }
        }
    }
}

final class TunerInstrumentTests: XCTestCase {
    func testEveryTuningIsWhole() {
        let l10n = L10n(code: "en")
        for instrument in TunerInstrument.allCases {
            XCTAssertFalse(instrument.title(l10n).hasPrefix("instr"))
            XCTAssertEqual(instrument.tunings.isEmpty, instrument == .chromatic)
            XCTAssertEqual(Set(instrument.tunings.map(\.name)).count, instrument.tunings.count)
            for tuning in instrument.tunings {
                XCTAssertGreaterThanOrEqual(tuning.strings.count, 2, "\(instrument) \(tuning.name)")
                XCTAssertEqual(Set(tuning.strings).count, tuning.strings.count)
                XCTAssertTrue(tuning.strings.allSatisfy { (23...88).contains($0) }, "\(instrument) \(tuning.name)")
            }
        }
        for name in Tuning.Name.allCases { XCTAssertFalse(name.title(l10n).hasPrefix("tuning"), name.rawValue) }
    }

    /// The position of a tuning is stored on phones that come from version 1.
    func testTuningsOfVersion1KeepTheirPlaces() {
        XCTAssertEqual(TunerInstrument.guitar.tunings.prefix(4).map(\.name), [.standard, .dropD, .openG, .dadgad])
        XCTAssertEqual(TunerInstrument.guitar.tunings[2].strings, [38, 43, 50, 55, 59, 62])
        XCTAssertEqual(TunerInstrument.bass.tunings[1].strings, [23, 28, 33, 38, 43])
        XCTAssertEqual(TunerInstrument.banjo.tunings[0].strings, [67, 50, 55, 59, 62])
        XCTAssertEqual(TunerInstrument.allCases.filter { TunerInstrument(rawValue: $0.rawValue) == nil }, [])
    }

    func testStringsAreCountedAsPlayersDo() {
        for (instrument, note, number) in [(TunerInstrument.guitar, "E2", 6), (.guitar, "E4", 1), (.bass, "E1", 4), (.violin, "E5", 1),
                                           (.ukulele, "G4", 4), (.ukulele, "A4", 1), (.banjo, "G4", 5), (.banjo, "D4", 1)] {
            let strings = instrument.tunings[0].strings
            let index = strings.firstIndex(of: NoteName.midi(note) ?? 0) ?? -1
            XCTAssertEqual(Tuning.number(at: index, of: strings.count), number, "\(instrument) \(note)")
        }
    }

    func testNoteNames() {
        XCTAssertEqual(NoteName.midi("B0"), 23)
        XCTAssertEqual(NoteName.midi("F♯4"), 66)
        XCTAssertEqual(NoteName.midi("E♭2"), 39)
        XCTAssertNil(NoteName.midi("H2"))
        XCTAssertEqual(NoteName.label(39, flats: true), "E♭2")
        XCTAssertEqual(NoteName.label(39), Pitch(frequency: Pitch.frequency(midi: 39))?.label)
    }

    func testTheLastNoteGoesAwayWhileThePhonePlays() {
        let ring = SampleRing(capacity: 1 << 16)
        let tone = (0..<48_000).map { Float(0.1 * sin(2 * .pi * 110 * Double($0) / 48_000)) }
        ring.write(tone, count: tone.count)
        let analyzer = TunerAnalyzer(ring: ring)
        let heard = expectation(description: "a note"), gone = expectation(description: "no note")
        heard.assertForOverFulfill = false
        gone.assertForOverFulfill = false
        analyzer.onFrame = { frame, _ in (frame == nil ? gone : heard).fulfill() }
        defer { analyzer.stop() }
        analyzer.start(sampleRate: 48_000)
        wait(for: [heard], timeout: 5)
        analyzer.isDeaf = true
        wait(for: [gone], timeout: 5)
    }

    @MainActor func testCapoRaisesTheStringsOnlyWhereThereIsOne() throws {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "TunerTests"))
        defaults.removePersistentDomain(forName: "TunerTests")
        defaults.set("guitar", forKey: "tuner_instrument")
        defaults.set(1, forKey: "tuner_tuning_index")
        defaults.set(2, forKey: "tuner_capo")
        let model = TunerModel(hub: AudioHub(), defaults: defaults)
        XCTAssertEqual(model.strings, [40, 47, 52, 57, 61, 66])
        model.choose(.violin)
        XCTAssertEqual(model.strings, [55, 62, 69, 76])
        XCTAssertEqual(defaults.string(forKey: "tuner_instrument"), "violin")
        XCTAssertEqual(defaults.integer(forKey: "tuner_tuning_index"), 0)
    }

    func testTheReferenceToneIsSoftAndEnds() {
        let tone = StringTone(frequency: 82.4)
        var left = [Float](repeating: 0, count: 480), right = left, all: [Float] = []
        while tone.render(left: &left, right: &right, frames: 480, sampleRate: 48_000), all.count < 480_000 { all += left }
        XCTAssertEqual(Double(all.count) / 48_000, StringTone.duration, accuracy: 0.05)
        XCTAssertLessThanOrEqual(all.map(abs).max() ?? 1, 0.4)
        XCTAssertEqual(all.last ?? 1, 0, accuracy: 0.0001)
        XCTAssertLessThan(abs(all.first ?? 1), 0.0001)
    }
}

final class QuietButtonTests: XCTestCase {
    /// WCAG 2: 4.5:1 for text.
    func testASwitchedOnButtonIsReadableInEveryTheme() {
        for (name, palette) in [("light", Palette.light), ("dark", .dark), ("stage", .stage)] {
            let a = luminance(channels(palette.onAccent)), b = luminance(channels(palette.accent))
            XCTAssertGreaterThanOrEqual((max(a, b) + 0.05) / (min(a, b) + 0.05), 4.5, name)
        }
    }

    private func channels(_ color: Color) -> [Double] {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(color).getRed(&r, green: &g, blue: &b, alpha: &a)
        return [r, g, b].map { Double($0) }
    }

    private func luminance(_ channels: [Double]) -> Double {
        zip(channels, [0.2126, 0.7152, 0.0722]).reduce(0) { $0 + $1.1 * ($1.0 <= 0.04045 ? $1.0 / 12.92 : pow(($1.0 + 0.055) / 1.055, 2.4)) }
    }
}
