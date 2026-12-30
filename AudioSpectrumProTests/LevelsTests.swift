//  LevelsTests.swift
//  AudioSpectrumProTests

import AVFoundation
import XCTest
@testable import AudioSpectrumPro

/// A sine; `peak` in dBFS as in EBU documents, where a full-scale sine is 0.
private func sine(_ hz: Double, peak: Double, seconds: Double, rate: Double = 48_000, phase: Double = 0) -> [Float] {
    let amplitude = pow(10, peak / 20)
    return (0..<Int(seconds * rate)).map { Float(amplitude * sin(2 * .pi * hz * Double($0) / rate + phase)) }
}

private extension StreamMeter {
    /// In pieces of an odd size, as the microphone brings them.
    func hear(_ samples: [Float], piece: Int = 1_237) {
        for start in stride(from: 0, to: samples.count, by: piece) {
            process(Array(samples[start..<min(start + piece, samples.count)]))
        }
    }
}

final class LevelsWeightingTests: XCTestCase {
    private let hz = [31.5, 63, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 12_500, 16_000]
    private let a = [-39.4, -26.2, -16.1, -8.6, -3.2, 0, 1.2, 1.0, -1.1, -4.3, -6.6]
    private let c = [-3.0, -0.8, -0.2, 0, 0, 0, -0.2, -0.8, -3.0, -6.2, -8.5]

    func testCurvesFollowTheStandard() {
        for rate in [44_100.0, 48_000, 96_000] {
            for (weighting, table) in [(Weighting.a, a), (.c, c)] {
                let filter = weighting.filter(sampleRate: rate)
                for (hz, expected) in zip(hz, table) {
                    // The table uses exact third-octave frequencies: 31.5 stands for 31.62.
                    let exact = 1_000 * pow(10, (log10(hz / 1_000) * 10).rounded() / 10)
                    XCTAssertEqual(20 * log10(filter.gain(at: exact, sampleRate: rate)), expected,
                                   accuracy: hz == 16_000 ? 1 : 0.5, "\(weighting) \(hz) Hz at \(rate)")
                }
            }
        }
    }

    /// The same through the meter itself: filters, squares and averages together.
    func testToneThroughTheMeter() throws {
        let meter = SoundLevelMeter(sampleRate: 44_100)
        meter.hear(sine(125, peak: -10, seconds: 3, rate: 44_100))
        let channels = meter.reading.channels
        XCTAssertEqual(try XCTUnwrap(channels[.z]).average, -13.01, accuracy: 0.05)
        XCTAssertEqual(try XCTUnwrap(channels[.a]).average, -13.01 - 16.1, accuracy: 0.3)
        XCTAssertEqual(try XCTUnwrap(channels[.c]).average, -13.01 - 0.2, accuracy: 0.2)
    }
}

final class LevelsSoundLevelTests: XCTestCase {
    private let rate = 48_000.0

    private func level(_ meter: SoundLevelMeter, _ speed: TimeWeighting) throws -> LevelReading.Trace {
        try XCTUnwrap(meter.reading.channels[.z]).trace(speed)
    }

    func testRiseAfterAStep() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear([Float](repeating: 0, count: Int(rate)))
        let tone = sine(1_000, peak: 0, seconds: 1)
        meter.hear(Array(tone[..<Int(0.125 * rate)]))
        XCTAssertEqual(try level(meter, .fast).now, -3.01 - 1.99, accuracy: 0.1)
        meter.hear(Array(tone[Int(0.125 * rate)...]))
        XCTAssertEqual(try level(meter, .slow).now, -3.01 - 1.99, accuracy: 0.1)
        XCTAssertEqual(try level(meter, .fast).now, -3.01, accuracy: 0.05)
    }

    func testDecayRates() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: 0, seconds: 2))
        let before = (try level(meter, .fast).now, try level(meter, .slow).now)
        meter.hear([Float](repeating: 0, count: Int(rate)))
        XCTAssertEqual(before.0 - (try level(meter, .fast).now), 34.7, accuracy: 0.2)
        XCTAssertEqual(before.1 - (try level(meter, .slow).now), 4.34, accuracy: 0.05)
    }

    func testAverageMaximumAndMinimumAfterStartingOver() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: -20, seconds: 5))
        XCTAssertEqual(try level(meter, .slow).min, -23.01, accuracy: 0.05, "no climb from silence at the start")
        meter.reset()
        meter.hear(sine(1_000, peak: -20, seconds: 5) + sine(1_000, peak: -40, seconds: 5))
        let channel = try XCTUnwrap(meter.reading.channels[.z])
        // Half of the time at −23.01, the other half a hundred times weaker.
        XCTAssertEqual(channel.average, -23.01 + 10 * log10((1 + 0.01) / 2), accuracy: 0.05)
        XCTAssertEqual(channel.fast.max, -23.01, accuracy: 0.05)
        XCTAssertEqual(channel.fast.min, -43.01, accuracy: 0.05)
        XCTAssertEqual(meter.reading.elapsed, 10, accuracy: 0.51)
        XCTAssertEqual(channel.history.count, 20)
    }

    func testFirstHalfSecondIsDropped() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: 0, seconds: 0.2))
        XCTAssertNil(meter.reading.channels[.a])
        meter.hear([Float](repeating: 0, count: Int(0.3 * rate)) + sine(1_000, peak: -40, seconds: 2))
        XCTAssertLessThan(try level(meter, .fast).max, -40)
    }

    func testUnfinishedHalfSecondStaysInTheAverage() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: -40, seconds: 5.5) + sine(1_000, peak: -10, seconds: 0.2))
        meter.interrupt()
        meter.hear(sine(1_000, peak: -40, seconds: 1.5))
        let channel = try XCTUnwrap(meter.reading.channels[.z])
        // The first half second of each part is dropped: 6 s at −43.01 and 0.2 s a thousand times stronger.
        XCTAssertEqual(channel.average, -43.01 + 10 * log10((6 + 0.2 * 1_000) / 6.2), accuracy: 0.02)
        XCTAssertEqual(meter.reading.elapsed, 6.2, accuracy: 0.001)
        XCTAssertGreaterThan(channel.fast.max, -16)
        let last = try XCTUnwrap(channel.history.last ?? nil)
        XCTAssertEqual(last.fast.upperBound, -43.01, accuracy: 0.05, "the loud end is not in the next half second")
    }

    func testRecentAverageBeginsAfterThePause() throws {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: -10, seconds: 6))
        XCTAssertEqual(try XCTUnwrap(meter.reading.channels[.z]).recentAverage, -13.01, accuracy: 0.05)
        meter.interrupt()
        meter.hear(sine(1_000, peak: -40, seconds: 0.7))
        XCTAssertEqual(try XCTUnwrap(meter.reading.channels[.z]).recentAverage, -43.01, accuracy: 0.05, "no whole half second yet")
        meter.hear(sine(1_000, peak: -40, seconds: 2))
        XCTAssertEqual(try XCTUnwrap(meter.reading.channels[.z]).recentAverage, -43.01, accuracy: 0.05)
    }

    func testClippingIsReportedAndForgotten() {
        let meter = SoundLevelMeter(sampleRate: rate)
        meter.hear(sine(1_000, peak: -0.5, seconds: 1))
        XCTAssertTrue(meter.reading.isClipping)
        meter.hear(sine(1_000, peak: -10, seconds: 3))
        XCTAssertFalse(meter.reading.isClipping)
    }

    func testHistoryIsBoundedAndShowsInterruptions() throws {
        let meter = SoundLevelMeter(sampleRate: 8_000)
        meter.hear(sine(500, peak: -20, seconds: 10, rate: 8_000))
        meter.interrupt()
        meter.interrupt()
        meter.hear(sine(500, peak: -20, seconds: 10, rate: 8_000))
        XCTAssertEqual(try XCTUnwrap(meter.reading.channels[.a]).history.filter { $0 == nil }.count, 1)
        meter.hear(sine(500, peak: -20, seconds: 200, rate: 8_000))
        XCTAssertEqual(try XCTUnwrap(meter.reading.channels[.a]).history.count, SoundLevelMeter.slotCount)
    }
}

final class LevelsLoudnessTests: XCTestCase {
    /// Stereo 1 kHz tone made of parts with their own level and length, as in EBU Tech 3341 and 3342.
    private func measure(_ parts: [(peak: Double, seconds: Double)], rate: Double = 48_000) -> LoudnessReading {
        let meter = LoudnessMeter(sampleRate: rate, channels: 2)
        for part in parts {
            let second = sine(1_000, peak: part.peak, seconds: 1, rate: rate)
            var rest = Int((part.seconds * rate).rounded())
            while rest > 0 {
                let piece = Array(second.prefix(rest))
                meter.process([piece, piece])
                rest -= piece.count
            }
        }
        return meter.reading
    }

    func testTech3341SteadyTones() throws {
        for rate in [44_100.0, 48_000] {
            for level in [-23.0, -33] {
                let reading = measure([(level, 20)], rate: rate)
                XCTAssertEqual(try XCTUnwrap(reading.integrated), level, accuracy: 0.1)
                XCTAssertEqual(try XCTUnwrap(reading.momentary), level, accuracy: 0.1)
                XCTAssertEqual(try XCTUnwrap(reading.shortTerm), level, accuracy: 0.1)
            }
        }
    }

    func testTech3341Gates() throws {
        XCTAssertEqual(try XCTUnwrap(measure([(-36, 10), (-23, 60), (-36, 10)]).integrated), -23, accuracy: 0.1)
        XCTAssertEqual(try XCTUnwrap(measure([(-72, 10), (-36, 10), (-23, 60), (-36, 10), (-72, 10)]).integrated), -23, accuracy: 0.1)
        XCTAssertEqual(try XCTUnwrap(measure([(-26, 20), (-20, 20.1), (-26, 20)]).integrated), -23, accuracy: 0.1)
    }

    func testTech3342Ranges() throws {
        XCTAssertEqual(try XCTUnwrap(measure([(-20, 20), (-30, 20)]).range), 10, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(measure([(-20, 20), (-15, 20)]).range), 5, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(measure([(-40, 20), (-20, 20)]).range), 20, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(measure([(-50, 20), (-35, 20), (-20, 20), (-35, 20), (-50, 20)]).range), 15, accuracy: 1)
    }

    func testOneChannelIsThreeUnitsQuieterThanTwo() throws {
        let meter = LoudnessMeter(sampleRate: 48_000)
        meter.hear(sine(1_000, peak: -20, seconds: 5))
        XCTAssertEqual(try XCTUnwrap(meter.reading.integrated), -23, accuracy: 0.1)
    }

    /// At a quarter of the sample rate with this phase every sample is 3 dB below the real top of the wave.
    func testTruePeakBetweenTheSamples() throws {
        for piece in [7, 480, 4_800] {
            let meter = LoudnessMeter(sampleRate: 48_000)
            let tone = sine(12_000, peak: -6, seconds: 0.5, phase: .pi / 4)
            XCTAssertEqual(20 * log10(Double(tone.map(abs).max() ?? 0)), -9.01, accuracy: 0.05)
            // Fades in, because a sudden start really does make a higher peak.
            meter.hear(tone.enumerated().map { $1 * min(Float($0) / 2_000, 1) }, piece: piece)
            XCTAssertEqual(try XCTUnwrap(meter.reading.truePeak), -6, accuracy: 0.2)
        }
    }

    /// Two full samples at the very end stand for a wave that is 2.07 dB higher between them.
    func testTruePeakAtTheEnd() throws {
        for piece in [1, 7, 480, 48_000] {
            let meter = LoudnessMeter(sampleRate: 48_000)
            meter.hear([Float](repeating: 0, count: 47_998) + [1, 1], piece: piece)
            let before = meter.reading
            meter.finish()
            XCTAssertEqual(try XCTUnwrap(meter.reading.truePeak), 2.07, accuracy: 0.01)
            XCTAssertEqual(meter.reading.integrated, before.integrated)
            XCTAssertEqual(meter.reading.elapsed, 1, accuracy: 1e-9)
        }
    }

    func testStartOverForgetsTheFilters() {
        let meter = LoudnessMeter(sampleRate: 48_000)
        meter.hear(sine(1_000, peak: -2, seconds: 1, phase: .pi / 2))
        meter.reset()
        meter.hear([Float](repeating: 0, count: 19_200))
        XCTAssertNil(meter.reading.integrated)
        XCTAssertNil(meter.reading.truePeak)
    }

    /// The tone goes on upside down. Joined, the jump would read −3.9 dB, after silence −4.9 dB.
    func testPauseMakesNoPeak() throws {
        for piece in [7, 480] {
            let meter = LoudnessMeter(sampleRate: 48_000)
            let tone = sine(1_000, peak: -6, seconds: 0.1, phase: .pi / 2)
            meter.hear(tone.enumerated().map { $1 * min(Float($0) / 2_000, 1) }, piece: piece)
            meter.interrupt()
            meter.hear(tone.map { -$0 }, piece: piece)
            XCTAssertEqual(try XCTUnwrap(meter.reading.truePeak), -6, accuracy: 0.05)
        }
    }

    /// From the ring to the number: a mixer with sound on the right only, on both sides, then a mono microphone.
    @MainActor func testBothChannelsOfAStereoInputCount() async throws {
        let hub = AudioHub()
        var reading = LoudnessReading()
        let feed = MeterFeed<LoudnessMeter>("test", hub: hub) { reading = $0 }
        defer { feed.stop() }
        let tone = sine(1_000, peak: -20, seconds: 1), nothing = [Float](repeating: 0, count: tone.count)
        for (left, right, channels, expected) in [(nothing, tone, 2, -23.0), (tone, tone, 2, -20), (tone, nothing, 1, -23)] {
            hub.channels.value = channels
            feed.reset()
            feed.start()
            // The feed hears what comes after its start.
            try await Task.sleep(nanoseconds: 300_000_000)
            hub.ring.write(left, second: channels == 2 ? right : nil, count: tone.count)
            for _ in 0..<50 where reading.elapsed < 0.95 || reading.elapsed > 1.05 { try await Task.sleep(nanoseconds: 100_000_000) }
            XCTAssertEqual(try XCTUnwrap(reading.integrated), expected, accuracy: 0.1)
            feed.stop()
            reading = LoudnessReading()
        }
    }

    /// A shout right before the tap on "Start over" is not in the new measurement, even when no beat has read it yet.
    @MainActor func testStartOverLeavesOutWhatWasHeardBefore() async throws {
        let hub = AudioHub()
        var reading = LoudnessReading()
        let feed = MeterFeed<LoudnessMeter>("test", hub: hub) { reading = $0 }
        defer { feed.stop() }
        feed.start()
        let shout = sine(1_000, peak: -6, seconds: 0.04), nothing = [Float](repeating: 0, count: 24_000)
        for _ in 0..<5 {
            try await Task.sleep(nanoseconds: 230_000_000)
            hub.ring.write(shout, count: shout.count)
            feed.reset()
            hub.ring.write(nothing, count: nothing.count)
            try await Task.sleep(nanoseconds: 400_000_000)
            XCTAssertNil(reading.truePeak)
        }
    }

    func testSilenceHasNoLoudness() {
        let meter = LoudnessMeter(sampleRate: 48_000)
        meter.hear([Float](repeating: 0, count: 200_000))
        XCTAssertNil(meter.reading.integrated)
        XCTAssertNil(meter.reading.range)
        XCTAssertNil(meter.reading.truePeak)
    }

    func testPauseDoesNotMixAndStartOverForgets() throws {
        let meter = LoudnessMeter(sampleRate: 48_000)
        meter.hear(sine(1_000, peak: -20, seconds: 5))
        meter.interrupt()
        XCTAssertNil(meter.reading.momentary)
        XCTAssertNotNil(meter.reading.integrated)
        meter.hear(sine(1_000, peak: -20, seconds: 5))
        XCTAssertEqual(try XCTUnwrap(meter.reading.integrated), -23, accuracy: 0.1)
        meter.reset()
        XCTAssertNil(meter.reading.integrated)
        XCTAssertEqual(meter.reading.elapsed, 0)
    }

    func testTimelineStaysSmallAndKeepsTheLoudest() {
        var timeline = LoudnessTimeline()
        for index in 0..<100_000 { timeline.append(index == 54_321 ? -5 : -20) }
        XCTAssertLessThan(timeline.points.count, 600)
        XCTAssertGreaterThanOrEqual(timeline.points.count, 300)
        XCTAssertEqual(timeline.points.compactMap { $0 }.max(), -5)
    }

    func testTimelineShowsAnUnfinishedEnd() {
        var timeline = LoudnessTimeline()
        for _ in 0..<600 { timeline.append(-20) }
        XCTAssertEqual(timeline.points.count, 300, "from here on a point stands for two values")
        timeline.append(-5)
        XCTAssertEqual(timeline.points.count, 301)
        XCTAssertEqual(timeline.points.last, -5)
        timeline.append(-20)
        XCTAssertEqual(timeline.points.count, 301)
        XCTAssertEqual(timeline.points.last, -5)
    }
}

final class LevelsFileTests: XCTestCase {
    private func write(_ channels: [[Float]], rate: Double, settings: [String: Any]? = nil, name: String = "test.wav") throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + name)
        let layout = try XCTUnwrap(AVAudioChannelLayout(layoutTag: channels.count > 2 ? kAudioChannelLayoutTag_MPEG_5_1_A
                                                        : channels.count == 2 ? kAudioChannelLayoutTag_Stereo : kAudioChannelLayoutTag_Mono))
        let format = AVAudioFormat(standardFormatWithSampleRate: rate, channelLayout: layout)
        let file = try AVAudioFile(forWriting: url, settings: settings ?? format.settings)
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(channels[0].count)))
        buffer.frameLength = buffer.frameCapacity
        for (index, samples) in channels.enumerated() {
            for (frame, sample) in samples.enumerated() { buffer.floatChannelData?[index][frame] = sample }
        }
        try file.write(from: buffer)
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return url
    }

    func testFileGivesTheSameNumbersAsTheLiveMeter() async throws {
        let quiet = sine(400, peak: -30, seconds: 8, rate: 44_100), loud = sine(3_000, peak: -12, seconds: 12, rate: 44_100)
        let left = quiet + loud, right = loud + quiet
        let live = LoudnessMeter(sampleRate: 44_100, channels: 2)
        for start in stride(from: 0, to: left.count, by: 480) {
            let end = min(start + 480, left.count)
            live.process([Array(left[start..<end]), Array(right[start..<end])])
        }
        let expected = live.reading
        let file = try await FileLoudness.measure(try write([left, right], rate: 44_100)) { _ in }
        XCTAssertEqual(file.integrated, try XCTUnwrap(expected.integrated), accuracy: 0.01)
        XCTAssertEqual(file.truePeak, try XCTUnwrap(expected.truePeak), accuracy: 0.01)
        XCTAssertEqual(try XCTUnwrap(file.range), try XCTUnwrap(expected.range), accuracy: 0.02)
        XCTAssertEqual(file.duration, 20, accuracy: 0.01)
        XCTAssertEqual(file.sampleRate, 44_100)
        XCTAssertEqual(file.channels, 2)
    }

    func testPeakBetweenTheLastSamplesOfAFile() async throws {
        let file = try await FileLoudness.measure(try write([[Float](repeating: 0, count: 47_998) + [1, 1]], rate: 48_000)) { _ in }
        XCTAssertEqual(file.truePeak, 2.07, accuracy: 0.01)
        XCTAssertEqual(file.duration, 1, accuracy: 1e-6)
    }

    func testCompressedMonoFile() async throws {
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 48_000, AVNumberOfChannelsKey: 1]
        let url = try write([sine(1_000, peak: -20, seconds: 6)], rate: 48_000, settings: settings, name: "test.m4a")
        let file = try await FileLoudness.measure(url) { _ in }
        XCTAssertEqual(file.integrated, -23, accuracy: 0.2)
        XCTAssertEqual(file.channels, 1)
    }

    func testSurroundIsMixedToStereo() async throws {
        let tone = sine(1_000, peak: -20, seconds: 4), nothing = [Float](repeating: 0, count: tone.count)
        let file = try await FileLoudness.measure(try write([tone, tone, nothing, nothing, nothing, nothing], rate: 48_000)) { _ in }
        XCTAssertEqual(file.channels, 6)
        XCTAssertLessThanOrEqual(file.integrated, -19.9)
        XCTAssertGreaterThan(file.integrated, -30)
    }

    func testFilesThatCannotBeMeasured() async throws {
        func error(_ url: URL) async -> FileLoudnessError? {
            do { _ = try await FileLoudness.measure(url) { _ in }; return nil } catch { return error as? FileLoudnessError }
        }
        let silent = await error(try write([[Float](repeating: 0, count: 96_000)], rate: 48_000))
        XCTAssertEqual(silent, .silent)
        let text = FileManager.default.temporaryDirectory.appendingPathComponent("not-a-sound.mp3")
        try Data("words".utf8).write(to: text)
        let damaged = await error(text)
        XCTAssertEqual(damaged, .unreadable)
    }

    @MainActor func testAFileThatDidNotArriveIsReported() {
        let session = FileSession()
        session.receive(.failure(CocoaError(.userCancelled)))
        guard case .empty = session.state else { return XCTFail("closing the browser is not an error") }
        session.receive(.failure(CocoaError(.ubiquitousFileUnavailable)))
        guard case .failed(.unreadable) = session.state else { return XCTFail("nothing is said") }
    }

    func testCancelling() async throws {
        let url = try write([sine(1_000, peak: -20, seconds: 60)], rate: 48_000)
        let task = Task.detached { try await FileLoudness.measure(url) { _ in } }
        task.cancel()
        do {
            _ = try await task.value
            XCTFail("a cancelled measurement gave a result")
        } catch {
            XCTAssertTrue(error is CancellationError)
        }
    }
}

final class LevelsMeaningTests: XCTestCase {
    func testSafeTime() {
        XCTAssertEqual(Exposure.safeTime(at: 85), 8 * 3_600, accuracy: 1)
        XCTAssertEqual(Exposure.safeTime(at: 88), 4 * 3_600, accuracy: 1)
        XCTAssertEqual(Exposure.safeTime(at: 100), 15 * 60, accuracy: 1)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 85)), 8 * 3_600)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 86)), 6 * 3_600)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 101)), 10 * 60)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 80)), 24 * 3_600)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 119)), 10)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 121)), 7)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 124)), 3)
        XCTAssertEqual(Exposure.spoken(Exposure.safeTime(at: 135)), 1)
        XCTAssertEqual(L10n(code: "en").spokenTime(4 * 3_600), "4 hours")
    }

    func testWordsDoNotJump() {
        var steady = SteadyLevel()
        for level in [64.8, 65.4, 63.6, 65.2] { steady.follow(level) }
        XCTAssertEqual(steady.value, 65)
        steady.follow(65.9)
        XCTAssertEqual(steady.value, 66)
        steady.follow(64.2)
        XCTAssertEqual(steady.value, 64)
        XCTAssertEqual(Surroundings(dBA: 20), .bedroom)
        XCTAssertEqual(Surroundings(dBA: 65), .restaurant)
        XCTAssertEqual(Surroundings(dBA: 140), .siren)
    }

    func testTargets() {
        XCTAssertEqual(LoudnessTarget.streaming.distance(from: -11.68), 2.3)
        XCTAssertEqual(LoudnessTarget.streaming.adjustment(integrated: -10.9, truePeak: -0.3), .down(3.1))
        XCTAssertEqual(LoudnessTarget.streaming.adjustment(integrated: -14.02, truePeak: -3), .none)
        XCTAssertEqual(LoudnessTarget.streaming.adjustment(integrated: -16, truePeak: -6), .up(2))
        XCTAssertEqual(LoudnessTarget.streaming.adjustment(integrated: -20, truePeak: -3), .upToPeak(2))
        XCTAssertEqual(LoudnessTarget.streaming.adjustment(integrated: -20, truePeak: -0.5), .noRoom)
    }

    func testNumbersFromAnotherMeter() {
        XCTAssertEqual(MeterInput.parse("74.5"), 74.5)
        XCTAssertEqual(MeterInput.parse(" 74,5 "), 74.5)
        XCTAssertEqual(MeterInput.parse("٧٤٫٥"), 74.5)
        XCTAssertNil(MeterInput.parse(""))
        XCTAssertNil(MeterInput.parse("7.4.5"))
        XCTAssertNil(MeterInput.parse("900"))
    }

    @MainActor func testCalibrationBelongsToOneMicrophoneOfOnePhone() throws {
        let name = "levels-test-\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let store = CalibrationStore(defaults: defaults, model: "iPhone1,1")
        XCTAssertNil(store.current)
        XCTAssertEqual(store.offset, 105)
        store.save(offset: 101.5)
        store.select(input: "USB microphone")
        XCTAssertNil(store.current)
        store.save(offset: 120)

        let restarted = CalibrationStore(defaults: defaults, model: "iPhone1,1")
        XCTAssertEqual(restarted.offset, 101.5)
        restarted.select(input: "USB microphone")
        XCTAssertEqual(restarted.offset, 120)
        restarted.remove()
        XCTAssertNil(restarted.current)
        XCTAssertNil(CalibrationStore(defaults: defaults, model: "iPhone2,2").current)
    }

    @MainActor func testCalibrationSurvivesTheUpdateButNotAnotherPhoneOfTheSameModel() throws {
        let name = "levels-test-\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        // As version 2.0 wrote it: without a phone.
        let old = try JSONEncoder().encode([Calibration(offset: 98.5, date: Date(), model: "iPhone1,1", input: "built-in")])
        XCTAssertFalse(String(decoding: old, as: UTF8.self).contains("device"))
        defaults.set(old, forKey: "levels_calibrations")

        XCTAssertEqual(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: nil).offset, 98.5, "a silent keychain loses nothing")
        XCTAssertEqual(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "A").offset, 98.5)
        XCTAssertEqual(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "A").offset, 98.5, "after a restart")
        XCTAssertNil(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "B").current)

        let other = CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "B")
        other.save(offset: 110)
        XCTAssertEqual(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "B").offset, 110)
        XCTAssertEqual(CalibrationStore(defaults: defaults, model: "iPhone1,1", device: "A").offset, 98.5)
    }

    func testMicrophonesOfOneNameAreToldApart() {
        let one = AudioRoute(input: "USB microphone", inputID: "usb-1", isBuiltInMicrophone: false)
        let other = AudioRoute(input: "USB microphone", inputID: "usb-2", isBuiltInMicrophone: false)
        XCTAssertNotEqual(CalibrationStore.key(of: one), CalibrationStore.key(of: other))
        XCTAssertEqual(CalibrationStore.key(of: AudioRoute(input: "iPhone Microphone", inputID: "Built-In")), "built-in")
    }
}
