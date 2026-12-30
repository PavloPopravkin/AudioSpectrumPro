//  SpectrumDSPTests.swift
//  AudioSpectrumProTests

import XCTest
@testable import AudioSpectrumPro

/// Made-up sounds, one sample after another.
private struct Sound {
    static let rate = 48_000.0
    private var seed: UInt64 = 0x2545F4914F6CDD1D
    private var rows = [Double](repeating: 0, count: 7)

    mutating func white() -> Double {
        seed ^= seed << 13; seed ^= seed >> 7; seed ^= seed << 17
        return Double(Int64(bitPattern: seed)) / Double(Int64.max)
    }

    /// Paul Kellet's filter, within 0.05 dB of -3 dB per octave above 10 Hz at 44.1 kHz.
    mutating func pink() -> Double {
        let white = white()
        rows[0] = 0.99886 * rows[0] + white * 0.0555179
        rows[1] = 0.99332 * rows[1] + white * 0.0750759
        rows[2] = 0.96900 * rows[2] + white * 0.1538520
        rows[3] = 0.86650 * rows[3] + white * 0.3104856
        rows[4] = 0.55000 * rows[4] + white * 0.5329522
        rows[5] = -0.7616 * rows[5] - white * 0.0168980
        let sum = rows.reduce(0, +) + white * 0.5362
        rows[6] = white * 0.115926
        return sum * 0.11
    }

    static func sine(_ hz: Double, _ index: Int) -> Double { sin(2 * .pi * hz * Double(index) / rate) }

    static func make(seconds: Double, _ sample: (Int) -> Double) -> [Float] {
        (0..<Int(seconds * rate)).map { Float(sample($0)) }
    }

    static func pinkNoise(seconds: Double, gain: Double = 0.1) -> [Float] {
        var sound = Sound()
        return make(seconds: seconds) { _ in gain * sound.pink() }
    }
}

/// A peaking equalizer after the Audio EQ Cookbook.
private func resonance(_ hz: Double, gain: Double, q: Double, _ input: [Float]) -> [Float] {
    let a = pow(10, gain / 40), w = 2 * .pi * hz / Sound.rate, alpha = sin(w) / (2 * q)
    let a0 = 1 + alpha / a
    let b0 = (1 + alpha * a) / a0, b1 = -2 * cos(w) / a0, b2 = (1 - alpha * a) / a0, a2 = (1 - alpha / a) / a0
    var x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0
    return input.map {
        let x = Double($0), y = b0 * x + b1 * x1 + b2 * x2 - b1 * y1 - a2 * y2
        (x2, x1, y2, y1) = (x1, x, y1, y)
        return Float(y)
    }
}

/// Feeds a sound as the app does, 60 times a second.
private func play(_ sound: [Float], into analyzer: SpectrumAnalyzer, hop: Int = 800, each: (Int) -> Void = { _ in }) {
    var end = SpectrumAnalyzer.longSize
    while end <= sound.count {
        analyzer.process(Array(sound[(end - SpectrumAnalyzer.longSize)..<end]), fresh: hop)
        each(end)
        end += hop
    }
}

final class SpectrumLevelTests: XCTestCase {
    private func line(of sound: [Float]) -> (SpectrumLine, SpectrumAnalyzer) {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        play(sound, into: analyzer)
        let line = SpectrumLine(analyzer: analyzer)
        line.update(from: analyzer.fast)
        return (line, analyzer)
    }

    func testSineReadsItsLevelInTheLineAndInItsBand() throws {
        for level in [0.0, -20.0] {
            let gain = pow(10, level / 20)
            let (line, analyzer) = line(of: Sound.make(seconds: 1) { gain * Sound.sine(1_000, $0) })
            XCTAssertEqual(Double(try XCTUnwrap(line.values.max())), level, accuracy: 0.4)
            let bank = BandBank(edges: (0..<ThirdOctave.count).map(ThirdOctave.edges), analyzer: analyzer)
            XCTAssertEqual(ThirdOctave.index(of: 1_000), 17)
            XCTAssertEqual(Double(Decibel.level(power: bank.power(17, in: analyzer.fast))), level, accuracy: 0.1)
        }
    }

    func testTonesAreFoundEverywhereOnTheAxis() throws {
        for hz in [40.0, 249, 251, 440, 505, 997, 12_345, 16_000] {
            let (line, _) = line(of: Sound.make(seconds: 1) { 0.1 * Sound.sine(hz, $0) })
            let peak = try XCTUnwrap(PeakFinder.find(in: line).first, "\(hz) Hz")
            XCTAssertEqual(peak.hz, hz, accuracy: hz * 0.01)
            XCTAssertEqual(peak.level, -20, accuracy: 0.7, "\(hz) Hz")
            // The drawn curve must reach the same height, or the label would hang in the air.
            XCTAssertEqual(Double(try XCTUnwrap(line.values.max())), -20, accuracy: 0.7, "\(hz) Hz")
        }
    }

    /// The nearest bin lies outside the axis, the tone does not.
    func testTonesAtBothEndsOfTheAxisAreFound() throws {
        for (rate, hz) in [(48_000.0, 19_999.0), (44_100, 19_999), (48_000, 20), (44_100, 20.1)] {
            let analyzer = SpectrumAnalyzer(sampleRate: rate)
            play((0..<Int(rate)).map { Float(0.1 * sin(2 * .pi * hz * Double($0) / rate)) }, into: analyzer, hop: Int(rate / 60))
            let line = SpectrumLine(analyzer: analyzer)
            line.update(from: analyzer.fast)
            XCTAssertEqual(try XCTUnwrap(PeakFinder.find(in: line).first, "\(hz) Hz at \(rate)").hz, hz, accuracy: hz * 0.005)
        }
    }

    func testOtherSampleRate() throws {
        let analyzer = SpectrumAnalyzer(sampleRate: 44_100)
        let sound = Sound.make(seconds: 1) { 0.1 * sin(2 * .pi * 1_000 * Double($0) / 44_100) }
        play(sound, into: analyzer, hop: 735)
        let line = SpectrumLine(analyzer: analyzer)
        line.update(from: analyzer.fast)
        XCTAssertEqual(try XCTUnwrap(PeakFinder.find(in: line).first).hz, 1_000, accuracy: 2)
    }

    func testPinkNoiseIsFlatOverTheBandsAndHasNoStepInTheLine() {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        let bank = BandBank(edges: (0..<ThirdOctave.count).map(ThirdOctave.edges), analyzer: analyzer)
        let line = SpectrumLine(analyzer: analyzer)
        var power = [Double](repeating: 0, count: ThirdOctave.count)
        var curve = [Double](repeating: 0, count: SpectrumLine.columns)
        var frames = 0.0
        play(Sound.pinkNoise(seconds: 40), into: analyzer, hop: 4_096) { _ in
            for band in power.indices { power[band] += Double(bank.power(band, in: analyzer.slow)) }
            line.update(from: analyzer.slow)
            for column in curve.indices { curve[column] += Double(line.values[column]) }
            frames += 1
        }
        let levels = power[ThirdOctave.index(of: 100)...ThirdOctave.index(of: 10_000)].map { 10 * log10($0 / frames) }
        let mean = levels.reduce(0, +) / Double(levels.count)
        for (index, level) in levels.enumerated() { XCTAssertEqual(level, mean, accuracy: 1.5, "band \(index)") }

        // Two neighbouring twelfths of an octave around the joint differ by the slope of the noise and no more.
        func average(_ hz: Double) -> Double {
            let middle = Int(FrequencyScale.position(hz) * Double(curve.count - 1))
            return curve[middle - 2...middle + 2].reduce(0, +) / 5 / frames
        }
        for hz in stride(from: 110.0, to: 600, by: 10) {
            XCTAssertLessThan(abs(average(hz * pow(2, 1.0 / 12)) - average(hz)), 1.5, "\(hz) Hz")
        }
    }

    func testBandEdgesCoverTheAxisWithoutGaps() {
        for index in 1..<ThirdOctave.count {
            XCTAssertEqual(ThirdOctave.edges(index - 1).upperBound, ThirdOctave.edges(index).lowerBound, accuracy: 1e-6)
        }
        XCTAssertLessThan(ThirdOctave.edges(0).lowerBound, 20)
        XCTAssertGreaterThan(ThirdOctave.edges(30).upperBound, 20_000)
        for index in 0..<ThirdOctave.count {
            XCTAssertEqual(ThirdOctave.index(of: ThirdOctave.nominal(index)), index)
            XCTAssertEqual(ThirdOctave.hz(ThirdOctave.position(ThirdOctave.nominal(index))), ThirdOctave.nominal(index), accuracy: 0.01)
        }
    }

    /// Splitting a band must not lose or double power.
    func testBinsOnAnEdgeAreShared() {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        play(Sound.pinkNoise(seconds: 2), into: analyzer)
        let whole = BandBank(edges: [1_000...2_000], analyzer: analyzer).power(0, in: analyzer.fast)
        let parts = BandBank(edges: [1_000...1_333, 1_333...2_000], analyzer: analyzer)
        XCTAssertEqual(parts.power(0, in: analyzer.fast) + parts.power(1, in: analyzer.fast), whole, accuracy: whole * 1e-3)
    }

    func testAfterAPauseTheOldSoundIsForgotten() {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        play(Sound.make(seconds: 1) { 0.5 * Sound.sine(1_000, $0) }, into: analyzer)
        analyzer.process([Float](repeating: 0, count: SpectrumAnalyzer.longSize), fresh: 200_000)
        XCTAssertEqual(analyzer.slow.short.max(), 0)
    }
}

final class SpectrumFeedbackTests: XCTestCase {
    private func detections(in sound: [Float]) -> [Double] {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        let detector = FeedbackDetector(sampleRate: Sound.rate)
        var found: [Double] = []
        play(sound, into: analyzer, hop: FeedbackDetector.hop) { _ in
            detector.add(analyzer.newest)
            if let hz = detector.frequency { found.append(hz) }
        }
        return found
    }

    func testSteadyToneInPinkNoiseIsReported() throws {
        let noise = Sound.pinkNoise(seconds: 3)
        for hz in [315.0, 2_510, 6_000] {
            let found = detections(in: Sound.make(seconds: 3) { Double(noise[$0]) + 0.1 * Sound.sine(hz, $0) })
            XCTAssertEqual(try XCTUnwrap(found.last, "\(hz) Hz"), hz, accuracy: hz * 0.02)
        }
    }

    func testGrowingToneIsReported() throws {
        let noise = Sound.pinkNoise(seconds: 4)
        let sound = Sound.make(seconds: 4) { Double(noise[$0]) + 0.004 * pow(10, Double($0) / Sound.rate * 8 / 20) * Sound.sine(1_250, $0) }
        XCTAssertEqual(try XCTUnwrap(detections(in: sound).last), 1_250, accuracy: 15)
    }

    func testQuietOnNoiseAndOnAnInstrument() {
        XCTAssertTrue(detections(in: Sound.pinkNoise(seconds: 30)).isEmpty)
        let noise = Sound.pinkNoise(seconds: 4, gain: 0.01)
        let string = Sound.make(seconds: 4) { index in
            (1...4).reduce(Double(noise[index])) { $0 + 0.1 / Double($1) * Sound.sine(220 * Double($1), index) }
        }
        XCTAssertTrue(detections(in: string).isEmpty)
    }

    func testToneBelowEightyHertzIsIgnored() {
        XCTAssertTrue(detections(in: Sound.make(seconds: 3) { 0.1 * Sound.sine(50, $0) }).isEmpty)
    }
}

final class SpectrumAdviceTests: XCTestCase {
    /// The list as it changes over the sound, eight times a second.
    private func lists(for sound: [Float]) -> [[Advice]] {
        let analyzer = SpectrumAnalyzer(sampleRate: Sound.rate)
        var finder = ResonanceFinder(analyzer: analyzer)
        var list = AdviceList()
        var lists: [[Advice]] = []
        play(sound, into: analyzer, hop: 6_000) { _ in
            list.update(finder.find(in: analyzer.slow), elapsed: 0.125)
            lists.append(list.shown)
        }
        return lists
    }

    func testResonanceIsFoundInPinkNoise() throws {
        let lists = lists(for: resonance(160, gain: 10, q: 4, Sound.pinkNoise(seconds: 12)))
        let last = try XCTUnwrap(lists.last)
        XCTAssertEqual(last.count, 1)
        let advice = try XCTUnwrap(last.first)
        XCTAssertEqual(advice.hz, 160, accuracy: 8)
        // The skirts of the resonance lift its surroundings by 2.5 dB and the window rounds its top by 0.7 dB.
        XCTAssertEqual(advice.excess, 6.8, accuracy: 1.5)
        XCTAssertEqual(advice.region, .boom)
        XCTAssertLessThanOrEqual(advice.cut, Advice.deepestCut)
        XCTAssertTrue((2.0...8.7).contains(advice.q), "Q \(advice.q)")
        XCTAssertEqual(Set(lists.flatMap { $0 }.map(\.id)).count, 1, "one entry that stays, not many that hop")
    }

    func testPlainPinkNoiseGivesNoAdvice() {
        XCTAssertTrue(lists(for: Sound.pinkNoise(seconds: 30)).allSatisfy(\.isEmpty))
    }

    func testEntryNeedsASecondAndLeavesSlowly() {
        var list = AdviceList()
        let boom = Resonance(hz: 160, excess: 9, octaves: 0.3)
        for _ in 0..<7 { list.update([boom], elapsed: 0.125) }
        XCTAssertTrue(list.shown.isEmpty)
        list.update([boom], elapsed: 0.125)
        XCTAssertEqual(list.shown.count, 1)
        for _ in 0..<16 { list.update([], elapsed: 0.125) }
        XCTAssertEqual(list.shown.count, 1)
        for _ in 0..<24 { list.update([], elapsed: 0.125) }
        XCTAssertTrue(list.shown.isEmpty)
    }

    func testAtMostFiveInOrderOfFrequency() {
        var list = AdviceList()
        let many = [8_000.0, 100, 4_000, 200, 2_000, 400, 1_000].map { Resonance(hz: $0, excess: 8, octaves: 0.3) }
        for _ in 0..<10 { list.update(many, elapsed: 0.125) }
        XCTAssertEqual(list.shown.count, AdviceList.limit)
        XCTAssertEqual(list.shown.map(\.hz), list.shown.map(\.hz).sorted())
    }

    func testCutIsCareful() {
        XCTAssertEqual(Advice(id: 0, resonance: Resonance(hz: 100, excess: 30, octaves: 0.2)).cut, 6)
        XCTAssertEqual(Advice(id: 0, resonance: Resonance(hz: 100, excess: 7, octaves: 0.2)).cut, 3.5)
        XCTAssertEqual(Advice(id: 0, resonance: Resonance(hz: 100, excess: 7, octaves: 1)).q, 1.41, accuracy: 0.01)
    }
}

final class SpectrumScopeTests: XCTestCase {
    func testWaveStandsStill() {
        let scope = Oscilloscope()
        var noise = Sound()
        // Two rising zero crossings in every period: a plain trigger would jump between them.
        let sound = Sound.make(seconds: 3) { 0.2 * Sound.sine(220, $0) + 0.2 * Sound.sine(440, $0 + 20) + 0.002 * noise.white() }
        var first: [Float]?
        for end in stride(from: 16_384, to: sound.count, by: 811) {
            scope.capture(Array(sound[(end - 16_384)..<end]), span: 0.01, sampleRate: Sound.rate)
            let wave = scope.wave
            let picture = (0..<40).map { place -> Float in
                let at = (Double(place) / 40 - wave.start) / wave.step
                let index = Int(at), part = Float(at - Double(index))
                return wave.values[index] * (1 - part) + wave.values[index + 1] * part
            }
            if let first { for (a, b) in zip(first, picture) { XCTAssertEqual(a, b, accuracy: 0.03) } } else { first = picture }
        }
    }

    func testLongWaveKeepsItsPeaks() {
        let scope = Oscilloscope()
        let sound = Sound.make(seconds: 1) { 0.5 * Sound.sine(5_000, $0) }
        scope.capture(Array(sound.suffix(16_384)), span: 0.1, sampleRate: Sound.rate)
        XCTAssertEqual(scope.wave.count, Oscilloscope.points)
        XCTAssertEqual(scope.wave.values.max() ?? 0, 0.5, accuracy: 0.03)
        XCTAssertEqual(scope.wave.values.min() ?? 0, -0.5, accuracy: 0.03)
    }

    func testPeriod() throws {
        let finder = PeriodFinder()
        for hz in [41.2, 82.41, 440, 1_000, 3_000] {
            let sound = Sound.make(seconds: 0.2) { 0.1 * Sound.sine(hz, $0) + 0.1 * Sound.sine(2 * hz, $0) }
            XCTAssertEqual(try XCTUnwrap(finder.frequency(of: sound, sampleRate: Sound.rate)), hz, accuracy: hz * 0.005)
        }
        for rate in [44_100.0, 48_000] {
            for hz in [20, 27.5, 55, 440, 2_500, 7_350, 8_000, 11_025, 12_345, 16_000, 19_000, 20_000] {
                let phases = (0..<9_600).map { 2 * .pi * hz * Double($0) / rate + 0.3 }
                // A square without the partials that would fold back.
                let square = phases.map { phase in
                    stride(from: 1.0, to: 0.46 * rate / hz, by: 2).prefix(40).reduce(0) { $0 + 0.1 * sin($1 * phase) / $1 }
                }
                var random = Sound()
                let noisy = phases.map { 0.1 * sin($0) + 0.036 * random.white() }        // 11 dB between them
                for (name, sound, accuracy) in [("sine", phases.map { 0.1 * sin($0) }, 0.005), ("square", square, 0.005), ("noisy", noisy, 0.01)] {
                    let found = try XCTUnwrap(finder.frequency(of: sound.map { Float($0) }, sampleRate: rate), "\(name) \(hz) Hz at \(rate)")
                    XCTAssertEqual(found / hz, 1, accuracy: accuracy, "\(name) \(hz) Hz at \(rate)")
                }
            }
        }
        XCTAssertNil(finder.frequency(of: Sound.pinkNoise(seconds: 0.2), sampleRate: Sound.rate))
        XCTAssertNil(finder.frequency(of: [Float](repeating: 0, count: 8_192), sampleRate: Sound.rate))
    }
}

final class SpectrumRangeTests: XCTestCase {
    /// The top of this wave is narrow and full of ripples: a parabola through its surroundings would say 140 Hz.
    func testPeriodOfAWaveWithAStrongHighPartial() throws {
        let sound = (0..<PeriodFinder.samples).map { n -> Float in
            let t = 2 * Double.pi * 206.25 * Double(n) / 48_000
            return Float(0.4 * (sin(t) + 0.5 * sin(3 * t) + 0.65 * sin(16 * t)))
        }
        XCTAssertEqual(try XCTUnwrap(PeriodFinder().frequency(of: sound, sampleRate: 48_000)), 206.25, accuracy: 0.1)
    }

    func testRangeRisesAtOnceAndComesDownLate() {
        var top = SteadyTop(steps: stride(from: -50.0, through: 0, by: 10).map { $0 }, margin: 4)
        top.update(peak: -36, elapsed: 0.02)
        XCTAssertEqual(top.value, -30)
        for _ in 0..<60 { top.update(peak: -20, elapsed: 0.02) }
        XCTAssertEqual(top.value, -10, accuracy: 0.1)
        for _ in 0..<150 { top.update(peak: -48, elapsed: 0.02) }
        XCTAssertEqual(top.value, -10, accuracy: 0.1, "three quiet seconds change nothing")
        for _ in 0..<150 { top.update(peak: -48, elapsed: 0.02) }
        XCTAssertEqual(top.value, -40, accuracy: 0.1)
    }

    func testRangeDoesNotPumpWithABeat() {
        var top = SteadyTop(steps: stride(from: -50.0, through: 0, by: 10).map { $0 }, margin: 4)
        for frame in 0..<1_200 { top.update(peak: frame % 60 < 10 ? -15 : -40, elapsed: 1.0 / 60) }
        XCTAssertEqual(top.value, -10, accuracy: 0.1)
    }
}

final class SpectrumLabelTests: XCTestCase {
    private let bounds = CGRect(x: 8, y: 2, width: 360, height: 300)
    private let size = CGSize(width: 60, height: 30)

    func testLabelsKeepApartAndInside() {
        // Neighbours, both edges and a point at the very top.
        let points = [CGPoint(x: 100, y: 120), CGPoint(x: 118, y: 125), CGPoint(x: 2, y: 150), CGPoint(x: 374, y: 90), CGPoint(x: 220, y: 6)]
        let frames = LabelPlacer.place(points.map { ($0, size) }, in: bounds)
        XCTAssertEqual(frames.count, points.count)
        let placed = frames.compactMap { $0 }
        XCTAssertGreaterThanOrEqual(placed.count, 4)
        for (index, frame) in placed.enumerated() {
            XCTAssertTrue(bounds.contains(frame))
            XCTAssertFalse(placed[(index + 1)...].contains(where: frame.intersects))
            XCTAssertFalse(points.contains(where: frame.contains))
        }
    }

    func testLabelStandsBesideTheCursor() throws {
        let frame = try XCTUnwrap(LabelPlacer.place([(CGPoint(x: 100, y: 120), size)], in: bounds, beside: 100)[0])
        XCTAssertFalse(frame.minX <= 100 && 100 <= frame.maxX)
    }

    func testTimeBaseShowsAFewPeriodsAndStaysCalm() {
        XCTAssertEqual(ScopeTime.automatic(for: 440, now: 0.05), 0.01)
        XCTAssertEqual(ScopeTime.automatic(for: 82.4, now: 0.01), 0.05)
        XCTAssertEqual(ScopeTime.automatic(for: 440, now: 0.01), 0.01)
        XCTAssertEqual(ScopeTime.automatic(for: nil, now: 0.02), 0.02)
    }
}

/// The whole way from the ring to the words and the picture.
final class SpectrumEngineTests: XCTestCase {
    @MainActor func testNothingIsKeptForComparingBeforeTheFirstPicture() {
        let model = SpectrumModel(hub: AudioHub())
        model.toggleCompare()
        XCTAssertNil(model.reference)
        model.frame.update { $0.began = Date() }
        model.toggleCompare()
        XCTAssertNotNil(model.reference)
        model.toggleCompare()
        XCTAssertNil(model.reference)
    }

    private func run(_ sound: [Float], each: (SpectrumSummary) -> Void) -> SpectrumFrame {
        let ring = SampleRing(capacity: 1 << 16), frame = LiveBox(SpectrumFrame())
        var latest = SpectrumSummary()
        let engine = SpectrumEngine(ring: ring, sampleRate: Sound.rate, options: LiveBox(SpectrumOptions()), frame: frame) { latest = $0 }
        for start in stride(from: 0, to: sound.count - 800, by: 800) {
            Array(sound[start..<(start + 800)]).withUnsafeBufferPointer { ring.write($0.baseAddress!, count: $0.count) }
            engine.tick()
            if frame.value.began != nil { each(latest) }
        }
        return frame.value
    }

    func testFirstWordsAreAlreadyRight() throws {
        var first: SpectrumSummary?
        let frame = run(Sound.make(seconds: 0.6) { 0.1 * Sound.sine(162, $0) }) { if first == nil { first = $0 } }
        XCTAssertEqual(try XCTUnwrap(first?.strongest).hz, 162, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(first?.strongest).level, -20, accuracy: 0.7)
        XCTAssertEqual(SpectrumFrame.level(of: frame.line, at: 162), -20, accuracy: 0.7)
    }

    func testNoiseHasHardlyAnyPeaksAndTonesKeepTheirNames() {
        var noisy = 0, count = 0
        _ = run(Sound.pinkNoise(seconds: 12)) { summary in count += 1; noisy += summary.peaks.isEmpty ? 0 : 1 }
        XCTAssertLessThan(Double(noisy) / Double(count), 0.2)

        let noise = Sound.pinkNoise(seconds: 4, gain: 0.05)
        let sound = noise.indices.map { noise[$0] + Float(0.05 * Sound.sine(440, $0) + 0.02 * Sound.sine(2_500, $0)) }
        var last = SpectrumSummary()
        _ = run(sound) { last = $0 }
        for tone in [440.0, 2_500] { XCTAssertTrue(last.peaks.contains { abs($0.hz / tone - 1) < 0.01 }, "\(tone)") }
    }
}
