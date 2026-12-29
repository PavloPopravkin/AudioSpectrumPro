//  RoomAnalysisTests.swift
//  AudioSpectrumProTests

import XCTest
@testable import AudioSpectrumPro

final class RoomAnalysisTests: XCTestCase {
    private let sweep = ExponentialSweep()

    private func measure(_ room: SyntheticRoom, delay: Double = 0.05, noise: Double) -> Result<RoomMeasurement, RoomFailure> {
        RoomAnalysis.sweep(room.recording(of: sweep, delay: delay, noise: noise), sweep: sweep, rate: room.rate)
    }

    // MARK: - Sweep

    func testSweepReachesTheRightFrequencyAtTheRightTime() {
        XCTAssertEqual(sweep.frequency(at: 0), 100, accuracy: 1e-9)
        XCTAssertEqual(sweep.frequency(at: 7), 16_000, accuracy: 1e-6)
        XCTAssertEqual(sweep.time(of: 1_000), 7 * log(10) / log(160), accuracy: 1e-9)
        // Counted on the signal itself: rising zero crossings around the moment of 1 kHz.
        let rate = 48_000.0, samples = sweep.samples(rate: rate)
        let middle = Int(sweep.time(of: 1_000) * rate), window = 2_400
        let part = samples[(middle - window)..<(middle + window)]
        let crossings = zip(part, part.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count
        XCTAssertEqual(Double(crossings) / (Double(2 * window) / rate), 1_000, accuracy: 15)
    }

    func testSweepSourceStartsAndEndsWithoutAStep() {
        let source = SweepSource(sweep), output = play(source, blocks: 800)
        XCTAssertEqual(output.count, 7 * 48_000, accuracy: 480)
        XCTAssertLessThan(abs(output[0]), 1e-4)
        XCTAssertLessThan(output.prefix(48).map(abs).max() ?? 1, 0.001)
        XCTAssertLessThan(abs(output[7 * 48_000 - 1]), 0.001)
        XCTAssertEqual(output.map(abs).max() ?? 0, 0.501, accuracy: 0.002)
        // Halfway, where one sample can still be told from a click.
        let step = zip(output[..<160_000], output[1..<160_001]).map { abs($1 - $0) }.max() ?? 1
        XCTAssertLessThan(step, Float(0.501 * 2 * .pi * sweep.frequency(at: 160_000 / 48_000.0) / 48_000 * 1.01))
    }

    func testSweepSourceFadesWhenStopped() {
        let source = SweepSource(sweep)
        var output = play(source, blocks: 100)
        source.finish()
        let ending = play(source, blocks: 100)
        XCTAssertLessThanOrEqual(ending.count, 3 * 480)
        XCTAssertEqual(ending.last, 0)
        output += ending
        let step = zip(output, output.dropFirst()).map { abs($1 - $0) }.max() ?? 1
        XCTAssertLessThan(step, Float(0.501 * 2 * .pi * sweep.frequency(at: 1.1) / 48_000 * 1.05))
    }

    private func play(_ source: SweepSource, blocks: Int) -> [Float] {
        var output: [Float] = []
        var left = [Float](repeating: 0, count: 480), right = left
        for _ in 0..<blocks {
            guard source.render(left: &left, right: &right, frames: 480, sampleRate: 48_000) else { break }
            output += left
        }
        return output
    }

    // MARK: - Rooms

    /// A decay of noise scatters around its reverberation time, by about 5 % at 0.4 s and 500 Hz (ISO 3382-2). One room
    /// must stay within three standard deviations, and the average of six shows whether the method itself is right.
    private func check(_ seconds: Double, _ measure: (SyntheticRoom) throws -> RoomMeasurement, file: StaticString = #filePath, line: UInt = #line) throws {
        let rooms = 6
        let results = try (1...rooms).map { seed in
            var room = SyntheticRoom(seconds: seconds)
            room.seed = UInt64(seed)
            return try measure(room)
        }
        func average(_ values: [Double]) -> Double { values.reduce(0, +) / Double(values.count) }
        let times = try results.map { try XCTUnwrap($0.seconds) }
        XCTAssertEqual(average(times), seconds, accuracy: 0.03 * seconds, "\(times)", file: file, line: line)
        for result in results {
            let tolerance = max(0.05 * seconds, 3.2 * (result.deviation ?? 0))
            XCTAssertEqual(result.seconds ?? 0, seconds, accuracy: tolerance, file: file, line: line)
        }
        for hz in [250.0, 500, 1_000, 2_000, 4_000, 8_000] {
            let bands = try results.map { result in try XCTUnwrap(result.bands.first { $0.hz == hz }) }
            let tolerance = max(0.05 * seconds, 3 * (bands[0].deviation ?? 0) / Double(rooms).squareRoot())
            XCTAssertEqual(average(try bands.map { try XCTUnwrap($0.seconds) }), seconds, accuracy: tolerance, "\(hz) Hz", file: file, line: line)
        }
    }

    func testSweepFindsTheReverberationTimeOfARoom() throws {
        for seconds in [0.4, 1.0, 2.0] { try check(seconds) { try measure($0, noise: -75).get() } }
    }

    func testEveryBandGetsItsOwnTime() throws {
        let times: [(hz: Double, seconds: Double)] = [(125, 1.7), (250, 1.5), (500, 1.3), (1_000, 1.15), (2_000, 1.0), (4_000, 0.88), (8_000, 0.75)]
        let result = try measure(SyntheticRoom(times: times), noise: -75).get()
        for band in result.bands {
            let expected = try XCTUnwrap(times.first { $0.hz == band.hz }).seconds
            XCTAssertEqual(try XCTUnwrap(band.seconds), expected, accuracy: 0.08 * expected, "\(band.hz) Hz")
        }
    }

    func testOtherSampleRateGivesTheSameTime() throws {
        let result = try measure(SyntheticRoom(seconds: 1, rate: 44_100), noise: -75).get()
        XCTAssertEqual(try XCTUnwrap(result.seconds), 1, accuracy: 0.05)
    }

    func testDelayBetweenPlayingAndRecordingDoesNotMatter() throws {
        let times = try [0, 0.013, 0.08, 0.2].map { try XCTUnwrap(measure(SyntheticRoom(seconds: 1), delay: $0, noise: -75).get().seconds) }
        for time in times { XCTAssertEqual(time, times[0], accuracy: 0.01) }
    }

    /// Loud noise takes numbers away, band by band; it never makes them wrong.
    func testNoiseGivesNoNumberInsteadOfAWrongOne() throws {
        for noise in stride(from: -65.0, through: -25, by: 5) {
            guard case .success(let result) = measure(SyntheticRoom(seconds: 1), noise: noise) else { continue }
            for band in result.bands {
                if let seconds = band.seconds {
                    XCTAssertGreaterThanOrEqual(band.range, DecayAnalysis.rangeT10)
                    XCTAssertEqual(seconds, 1, accuracy: band.isRough ? 0.15 : 0.10, "\(band.hz) Hz, noise \(noise)")
                } else {
                    XCTAssertEqual(band.flaw, .tooQuiet, "\(band.hz) Hz, noise \(noise)")
                    XCTAssertLessThan(band.range, DecayAnalysis.rangeT10)
                }
            }
        }
    }

    func testRoughResultIsStillWithinTenPercentAndCalledRough() throws {
        let result = try measure(SyntheticRoom(seconds: 1), noise: -45).get()
        XCTAssertTrue(result.bands.contains { $0.basis == .t10 })
        XCTAssertFalse(result.isReliable)
        XCTAssertEqual(try XCTUnwrap(result.seconds), 1, accuracy: 0.10)
    }

    func testDrownedSweepSaysWhy() {
        guard case .failure(.tooQuiet(let band)) = measure(SyntheticRoom(seconds: 1), noise: -22) else {
            return XCTFail("expected too quiet")
        }
        XCTAssertLessThan(band.range, DecayAnalysis.rangeT10)
    }

    func testSilentSpeakerIsNotHeard() {
        var room = SyntheticRoom(seconds: 1)
        room.direct = -200
        let quiet = room.recording(of: ExponentialSweep(amplitude: 0), noise: -60)
        XCTAssertEqual(RoomAnalysis.sweep(quiet, sweep: sweep, rate: 48_000), .failure(.notHeard))
    }

    // MARK: - Clap

    private func catchClap(_ sound: [Float]) -> ClapTake {
        var take = ClapTake(rate: 48_000)
        for start in stride(from: 0, to: sound.count, by: 1_024) where !take.isComplete {
            take.feed(Array(sound[start..<min(start + 1_024, sound.count)]))
        }
        return take
    }

    func testClapFindsTheReverberationTimeOfARoom() throws {
        for seconds in [0.4, 1.0, 2.0] {
            try check(seconds) { room in
                let take = catchClap(room.clap(noise: -85))
                XCTAssertTrue(take.isComplete)
                return try take.analyse().get()
            }
        }
    }

    func testInterruptedNoiseIsMeasuredFromItsEnd() throws {
        let take = catchClap(SyntheticRoom(seconds: 1).clap(noiseLength: 3, noise: -95))
        XCTAssertTrue(take.isComplete)
        XCTAssertEqual(try XCTUnwrap(take.analyse().get().seconds), 1, accuracy: 0.10)
    }

    func testTriggerWaitsForAnImpulse() {
        var take = ClapTake(rate: 48_000)
        let room = SyntheticRoom(seconds: 0.5)
        let quiet = Array(room.clap(after: 5, noise: -60).prefix(4 * 48_000))
        for start in stride(from: 0, to: quiet.count, by: 1_000) { take.feed(Array(quiet[start..<min(start + 1_000, quiet.count)])) }
        XCTAssertEqual(take.step, .armed)
        XCTAssertNil(take.remaining)
        XCTAssertFalse(take.isComplete)
        XCTAssertEqual(take.trace.background, -60, accuracy: 1)
    }

    func testTheTapThatStartsIsNotAClap() {
        var sound = SyntheticRoom(seconds: 0.5).clap(after: 5, noise: -70)
        for i in 2_000..<2_400 { sound[i] = i % 2 == 0 ? 0.5 : -0.5 }
        var take = ClapTake(rate: 48_000)
        for start in stride(from: 0, to: 3 * 48_000, by: 1_000) { take.feed(Array(sound[start..<start + 1_000])) }
        XCTAssertEqual(take.step, .armed)
    }

    // MARK: - Course of a take

    func testSweepTakeGoesThroughItsSteps() throws {
        let rate = 48_000.0, room = SyntheticRoom(seconds: 0.6)
        let sound = room.recording(of: sweep, noise: -70)
        var take = SweepTake(sweep: sweep, rate: rate, silence: 0.7), steps: [RoomStep] = []
        for start in stride(from: 0, to: sound.count, by: 480) where !take.isComplete {
            take.feed(Array(sound[start..<min(start + 480, sound.count)]))
            if steps.last != take.step { steps.append(take.step) }
        }
        XCTAssertEqual(steps, [.silence, .sweep, .fade])
        XCTAssertTrue(take.isComplete)
        XCTAssertEqual(take.trace.background, -70, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(take.analyse().get().seconds), 0.6, accuracy: 0.03)
    }
}
