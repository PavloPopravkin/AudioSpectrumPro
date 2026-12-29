//  AudioCoreTests.swift
//  AudioSpectrumProTests

import XCTest
@testable import AudioSpectrumPro

final class AudioCoreTests: XCTestCase {
    func testRingGivesTheLatestSamplesInOrder() {
        let ring = SampleRing(capacity: 1 << 4)
        for start in stride(from: 0, to: 40, by: 5) {
            let part = (start..<start + 5).map(Float.init)
            part.withUnsafeBufferPointer { ring.write($0.baseAddress!, count: 5) }
        }
        var latest = [Float](repeating: 0, count: 8)
        ring.latest(into: &latest)
        XCTAssertEqual(latest, (32..<40).map(Float.init))
    }

    func testRingReaderSeesEverySampleOnceAndCountsTheLost() {
        let ring = SampleRing(capacity: 1 << 4)
        var position = ring.end
        var buffer: [Float] = []
        let ten = (0..<10).map(Float.init)
        ten.withUnsafeBufferPointer { ring.write($0.baseAddress!, count: 10) }
        XCTAssertEqual(ring.read(from: &position, into: &buffer, limit: 100), 0)
        XCTAssertEqual(buffer, ten)
        for _ in 0..<3 { ten.withUnsafeBufferPointer { ring.write($0.baseAddress!, count: 10) } }
        XCTAssertGreaterThan(ring.read(from: &position, into: &buffer, limit: 100), 0)
        XCTAssertEqual(position, ring.end)
    }

    func testRingKeepsTheSecondChannelBesideTheFirst() {
        let ring = SampleRing(capacity: 1 << 4)
        var position = ring.end
        var left: [Float] = [], right: [Float] = []
        let ten = (0..<10).map(Float.init), minus = ten.map { -$0 }
        for _ in 0..<2 { ring.write(ten, second: minus, count: 10) }
        XCTAssertEqual(ring.read(from: &position, into: &left, second: &right), 4)
        XCTAssertEqual(left, Array((ten + ten).suffix(16)))
        XCTAssertEqual(right, left.map { -$0 })
    }

    func testRingForgetsTheSoundOfAnotherRateButKeepsPositions() {
        let ring = SampleRing(capacity: 1 << 4)
        let ten = [Float](repeating: 1, count: 10)
        ring.write(ten, second: ten, count: 10)
        var position = ring.end
        ring.hush()
        XCTAssertEqual(ring.end, position)
        ring.write([2, 3], second: [4, 5], count: 2)
        var latest = [Float](repeating: 9, count: 6)
        ring.latest(into: &latest)
        XCTAssertEqual(latest, [0, 0, 0, 0, 2, 3])
        var left: [Float] = [], right: [Float] = []
        XCTAssertEqual(ring.read(from: &position, into: &left, second: &right), 0)
        XCTAssertEqual(left, [2, 3])
        XCTAssertEqual(right, [4, 5])
    }

    func testPitchNamesAndOctaves() throws {
        let lowE = try XCTUnwrap(Pitch(frequency: 82.41))
        XCTAssertEqual(lowE.label, "E2")
        XCTAssertEqual(lowE.cents, 0, accuracy: 0.2)
        XCTAssertEqual(Pitch(frequency: 440)?.label, "A4")
        XCTAssertEqual(Pitch(frequency: 30.87)?.label, "B0")
        XCTAssertEqual(try XCTUnwrap(Pitch(frequency: 445)).cents, 19.56, accuracy: 0.05)
        XCTAssertEqual(Pitch(frequency: 432, a4: 432)?.label, "A4")
        XCTAssertNil(Pitch(frequency: 0))
    }

    func testFrequencyAxis() {
        XCTAssertEqual(FrequencyScale.position(20), 0, accuracy: 1e-9)
        XCTAssertEqual(FrequencyScale.position(20_000), 1, accuracy: 1e-9)
        XCTAssertEqual(FrequencyScale.hz(FrequencyScale.position(632)), 632, accuracy: 1e-6)
    }

    /// Two seconds of a tone must not contain a step larger than the tone itself makes.
    func testToneStartsPlaysAndEndsWithoutClicks() {
        var settings = SignalSource.Settings(frequency: 440, level: 20 * log10(0.5))
        let tone = SignalSource(core: ToneCore(shape: .sine), settings: settings)
        let slot = OutputSlot()
        slot.put(tone)
        var output: [Float] = []
        var left = [Float](repeating: 0, count: 480), right = left
        for block in 0..<200 {
            if block == 100 { settings.frequency = 880; tone.set(settings) }
            if block == 180 { slot.put(nil) }
            _ = slot.render(left: &left, right: &right, frames: 480, sampleRate: 48_000)
            output += left
        }
        let step = zip(output, output.dropFirst()).map { abs($1 - $0) }.max() ?? 1
        XCTAssertLessThan(step, Float(0.5 * 2 * .pi * 880 / 48_000 * 1.1))
        XCTAssertEqual(output.map(abs).max() ?? 0, 0.5, accuracy: 0.01)
        XCTAssertFalse(slot.isActive)
        XCTAssertEqual(output.last, 0)
    }

    /// A call stops the engine: the sound must not count as playing for ever because nobody renders its end.
    func testAStoppedEngineLeavesNothingPlaying() {
        let slot = OutputSlot()
        slot.put(SignalSource(core: ToneCore(shape: .sine), settings: .init()))
        slot.put(SignalSource(core: NoiseCore(isPink: true), settings: .init()))
        XCTAssertTrue(slot.isActive)
        slot.clear()
        XCTAssertFalse(slot.isActive)
    }
}

final class TextTests: XCTestCase {
    func testNumbersFollowTheLanguageButKeepLatinDigits() {
        XCTAssertEqual(L10n(code: "en").fmt.hz(1250), "1.25\u{A0}kHz")
        XCTAssertEqual(L10n(code: "en").fmt.hz(82.41), "82.4\u{A0}Hz")
        XCTAssertEqual(L10n(code: "de").fmt.number(1.25, digits: 2), "1,25")
        XCTAssertEqual(L10n(code: "ar").fmt.number(125), "125")
        XCTAssertEqual(L10n(code: "en").fmt.signed(-0.01), "0.0")
        XCTAssertEqual(L10n(code: "en").fmt.signed(2.34), "+2.3")
        XCTAssertEqual(L10n(code: "en").fmt.number(.nan), Fmt.none)
    }

    func testDirectionOfWriting() {
        XCTAssertEqual(L10n(code: "ar").layoutDirection, .rightToLeft)
        XCTAssertEqual(L10n(code: "he").layoutDirection, .rightToLeft)
        XCTAssertEqual(L10n(code: "uk").layoutDirection, .leftToRight)
    }

    /// `tools/l10n.py check` compares keys and placeholders; this one makes sure the files are inside the app.
    func testEveryLanguageIsInTheBundle() {
        for code in L10n.available {
            let l10n = L10n(code: code)
            XCTAssertNotEqual(l10n.app.settings, "settings", code)
            XCTAssertFalse(L10n.name(of: code).isEmpty)
        }
    }
}
