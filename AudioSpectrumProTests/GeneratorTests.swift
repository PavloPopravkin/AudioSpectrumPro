//  GeneratorTests.swift
//  AudioSpectrumProTests

import Accelerate
import XCTest
@testable import AudioSpectrumPro

final class GeneratorSourceTests: XCTestCase {
    private let rate = 48_000.0
    private typealias Stereo = (left: [Float], right: [Float])

    private func play(_ source: SignalSource, seconds: Double, rate: Double = 48_000, onBlock: (Int) -> Void = { _ in }) -> Stereo {
        var left = [Float](repeating: 0, count: 480), right = left
        var all: Stereo = ([], [])
        for block in 0..<Int(seconds * rate / 480) {
            onBlock(block)
            guard source.render(left: &left, right: &right, frames: 480, sampleRate: rate) else { break }
            all.left += left
            all.right += right
        }
        return all
    }

    private func level(_ samples: ArraySlice<Float>) -> Double {
        10 * log10(2 * samples.reduce(0) { $0 + Double($1) * Double($1) } / Double(samples.count))
    }

    private func steepest(_ samples: [Float]) -> Double {
        zip(samples, samples.dropFirst()).reduce(0) { max($0, Double(abs($1.1 - $1.0))) }
    }

    func testEverySignalHasTheLevelOnTheScreen() {
        let cores: [(String, SignalCore, Double)] = WaveShape.allCases.map { ("\($0)", ToneCore(shape: $0), 0.1) }
            + [("sweep", SweepCore(from: 50, to: 5_000, duration: 5, repeats: false, current: LiveBox(0)), 0.1),
               ("white", NoiseCore(isPink: false, seed: 7), 0.1), ("pink", NoiseCore(isPink: true, seed: 7), 0.6)]
        for (name, core, tolerance) in cores {
            for wanted in [-40.0, -20] {
                let sound = play(SignalSource(core: core, settings: .init(frequency: 440, level: wanted)), seconds: name == "sweep" ? 2 : 10)
                XCTAssertEqual(level(sound.left.dropFirst(4_800)), wanted, accuracy: tolerance, name)
            }
        }
    }

    func testNothingIsCutOffAtTheLoudestLevel() {
        for shape in WaveShape.allCases {
            let sound = play(SignalSource(core: ToneCore(shape: shape), settings: .init(frequency: 97, level: shape.loudest)), seconds: 1)
            XCTAssertEqual(level(sound.left.dropFirst(4_800)), shape.loudest, accuracy: 0.05, "\(shape)")
        }
        let pink = play(SignalSource(core: NoiseCore(isPink: true, seed: 3), settings: .init(level: -12)), seconds: 20)
        XCTAssertLessThan(pink.left.filter { abs($0) >= 1 }.count, 5)
    }

    func testFrequencyIsExact() {
        for frequency in [20.0, 82.4, 440, 1_000, 9_999, 20_000] {
            for shape in [WaveShape.sine, .square] {
                let sound = play(SignalSource(core: ToneCore(shape: shape), settings: .init(frequency: frequency)), seconds: 20).left
                var rising: [Double] = []
                for (index, (before, after)) in zip(sound.indices, zip(sound, sound.dropFirst())) where before < 0 && after >= 0 {
                    let fraction = Double(-before / (after - before))
                    rising.append(Double(index) + fraction)
                }
                let measured = Double(rising.count - 1) * rate / ((rising.last ?? 1) - (rising.first ?? 0))
                XCTAssertEqual(measured / frequency, 1, accuracy: 1e-5, "\(shape) \(frequency)")
            }
        }
    }

    func testTonesStartGlideAndStopWithoutClicks() {
        let source = SignalSource(core: ToneCore(shape: .sine), settings: .init(frequency: 300, level: -6))
        let sound = play(source, seconds: 3) { block in
            if block == 100 { source.set(.init(frequency: 600, level: -6)) }
            if block == 150 { source.set(.init(frequency: 600, level: -12, output: .right)) }
            if block == 200 { source.set(.init(frequency: 600, level: -6, output: .both)) }
            if block == 250 { source.finish() }
        }
        let slope = pow(10, -6.0 / 20) * 2 * .pi * 600 / rate
        XCTAssertLessThan(steepest(sound.left), slope * 1.02)
        XCTAssertLessThan(steepest(sound.right), slope * 1.02)
        XCTAssertEqual(Double(sound.left.count), 2.5 * rate + Fade.duration * rate, accuracy: 960)
        XCTAssertEqual(sound.left.first ?? 1, 0, accuracy: 1e-4)
        XCTAssertEqual(sound.left.last, 0)
        XCTAssertEqual(level(sound.left[96_000 - 9_600..<96_000]), -200, accuracy: 100, "left is silent")
    }

    func testChangeOfTypeFadesOneIntoTheOther() {
        let slot = OutputSlot()
        slot.put(SignalSource(core: ToneCore(shape: .sine), settings: .init(frequency: 200, level: -20)))
        var left = [Float](repeating: 0, count: 480), right = left, all: [Float] = []
        for block in 0..<100 {
            if block == 50 { slot.put(SignalSource(core: ToneCore(shape: .sine), settings: .init(frequency: 300, level: -20))) }
            _ = slot.render(left: &left, right: &right, frames: 480, sampleRate: rate)
            all += left
        }
        XCTAssertLessThan(steepest(all), 0.1 * 2 * .pi * 500 / rate * 1.05)
    }

    func testNoiseStartsAndStopsSoftly() {
        let source = SignalSource(core: NoiseCore(isPink: false, seed: 11), settings: .init(level: -20))
        let sound = play(source, seconds: 1) { if $0 == 50 { source.finish() } }.left
        XCTAssertLessThan(sound.prefix(48).map(abs).max() ?? 1, 0.002)
        XCTAssertEqual(sound.last, 0)
        XCTAssertLessThan(sound.suffix(480 * 3).suffix(240).map(abs).max() ?? 1, 0.002)
    }

    func testSidesAndPolarity() {
        for (output, l, r) in [(SignalOutput.both, 1.0, 1.0), (.left, 1, 0), (.right, 0, 1), (.opposite, 1, -1)] {
            let sound = play(SignalSource(core: ToneCore(shape: .sine), settings: .init(output: output)), seconds: 0.2)
            let peak = sound.left.indices.max { max(abs(sound.left[$0]), abs(sound.right[$0])) < max(abs(sound.left[$1]), abs(sound.right[$1])) } ?? 0
            let sign: Float = l * Double(sound.left[peak]) + r * Double(sound.right[peak]) >= 0 ? 1 : -1
            XCTAssertEqual(Double(sign * sound.left[peak]), 0.1 * l, accuracy: 0.001)
            XCTAssertEqual(Double(sign * sound.right[peak]), 0.1 * r, accuracy: 0.001)
        }
    }

    func testPinkNoiseFallsThreeDecibelsPerOctaveAndWhiteDoesNot() {
        for (isPink, slope) in [(true, 0.0), (false, 3.01)] {     // of the level per octave band
            let sound = play(SignalSource(core: NoiseCore(isPink: isPink, seed: 5), settings: .init(level: -20)), seconds: 60).left
            let bands = octaveLevels(sound)
            let mean = bands.reduce(0, +) / Double(bands.count), middle = Double(bands.count - 1) / 2
            let measured = bands.enumerated().reduce(0) { $0 + (Double($1.offset) - middle) * ($1.element - mean) }
                / bands.indices.reduce(0) { $0 + pow(Double($1) - middle, 2) }
            XCTAssertEqual(measured, slope, accuracy: 0.1)
            for (index, band) in bands.enumerated() {
                XCTAssertEqual(band - mean, slope * (Double(index) - middle), accuracy: 0.5, "octave \(index)")
            }
        }
    }

    /// Levels of the octaves from 47 Hz to 12 kHz.
    private func octaveLevels(_ sound: [Float]) -> [Double] {
        let log2Size = 13, size = 1 << log2Size
        guard let setup = vDSP_create_fftsetup(vDSP_Length(log2Size), FFTRadix(kFFTRadix2)) else { return [] }
        defer { vDSP_destroy_fftsetup(setup) }
        var window = [Float](repeating: 0, count: size), power = [Double](repeating: 0, count: size / 2)
        vDSP_hann_window(&window, vDSP_Length(size), Int32(vDSP_HANN_NORM))
        for start in stride(from: 0, to: sound.count - size, by: size) {
            var real = vDSP.multiply(sound[start..<start + size], window), imaginary = [Float](repeating: 0, count: size)
            real.withUnsafeMutableBufferPointer { r in
                imaginary.withUnsafeMutableBufferPointer { i in
                    var split = DSPSplitComplex(realp: r.baseAddress!, imagp: i.baseAddress!)
                    vDSP_fft_zip(setup, &split, 1, vDSP_Length(log2Size), FFTDirection(FFT_FORWARD))
                }
            }
            for bin in 0..<size / 2 { power[bin] += Double(real[bin] * real[bin] + imaginary[bin] * imaginary[bin]) }
        }
        return (0..<8).map { octave in 10 * log10(power[(8 << octave)..<(16 << octave)].reduce(0, +)) }
    }

    func testAliasesStayBelowTheFloorOfThePhone() {
        // 7 partials of 2.5 kHz fit below 20 kHz; anything between them would be a mirror image.
        let sound = play(SignalSource(core: ToneCore(shape: .saw), settings: .init(frequency: 2_500, level: -20)), seconds: 1.2).left
        let part = sound.suffix(48_000)
        func level(at hz: Double) -> Double {
            var re = 0.0, im = 0.0
            for (i, x) in part.enumerated() {
                let window = 0.5 - 0.5 * cos(2 * .pi * Double(i) / 48_000)
                re += Double(x) * window * cos(2 * .pi * hz * Double(i) / rate)
                im += Double(x) * window * sin(2 * .pi * hz * Double(i) / rate)
            }
            return 20 * log10(max(hypot(re, im) / 12_000, 1e-9))
        }
        // The first partial of a saw with the power of a sine is 2.2 dB below that sine.
        XCTAssertEqual(level(at: 2_500), -22, accuracy: 0.4)
        for hz in stride(from: 500.0, to: 20_000, by: 500) where hz.truncatingRemainder(dividingBy: 2_500) != 0 {
            XCTAssertLessThan(level(at: hz), -90, "\(hz) Hz")
        }
    }

    /// The power of `part` around one frequency, in dB of a full-scale sine.
    private func level(at hz: Double, in part: ArraySlice<Float>, rate: Double) -> Double {
        var re = 0.0, im = 0.0
        for (i, x) in part.enumerated() {
            let window = 0.5 - 0.5 * cos(2 * .pi * Double(i) / Double(part.count))
            re += Double(x) * window * cos(2 * .pi * hz * Double(i) / rate)
            im += Double(x) * window * sin(2 * .pi * hz * Double(i) / rate)
        }
        return 20 * log10(max(hypot(re, im) / Double(part.count) * 4, 1e-9))
    }

    /// At 32 kHz nothing above 14 720 Hz may be played: 20 kHz would sound as 12 kHz.
    func testASlowOutputPlaysNoWrongTones() {
        for shape in WaveShape.allCases {
            let high = play(SignalSource(core: ToneCore(shape: shape), settings: .init(frequency: 20_000)), seconds: 0.5, rate: 32_000).left
            XCTAssertEqual(high.map(abs).max(), 0, "\(shape)")
        }
        let saw = play(SignalSource(core: ToneCore(shape: .saw), settings: .init(frequency: 2_500, level: -20)), seconds: 1.5, rate: 32_000).left.suffix(32_000)
        XCTAssertEqual(level(at: 2_500, in: saw, rate: 32_000), -22, accuracy: 0.5)
        for hz in stride(from: 500.0, to: 16_000, by: 500) where hz.truncatingRemainder(dividingBy: 2_500) != 0 {
            XCTAssertLessThan(level(at: hz, in: saw, rate: 32_000), -90, "\(hz) Hz")
        }
        // 20 kHz still plays where it fits.
        for rate in [44_100.0, 48_000] {
            let sound = play(SignalSource(core: ToneCore(shape: .sine), settings: .init(frequency: 20_000, level: -20)), seconds: 0.5, rate: rate).left
            XCTAssertEqual(level(sound.suffix(9_600)), -20, accuracy: 0.05)
        }
    }

    func testAGlideOutOfTheBandFadesAndComesBack() {
        let source = SignalSource(core: ToneCore(shape: .sine), settings: .init(frequency: 1_000, level: -20))
        let sound = play(source, seconds: 3, rate: 32_000) { block in
            if block == 66 { source.set(.init(frequency: 20_000, level: -20)) }
            if block == 133 { source.set(.init(frequency: 1_000, level: -20)) }
        }.left
        XCTAssertEqual(sound[60_000..<63_000].map(abs).max(), 0)
        XCTAssertEqual(level(sound.suffix(9_600)), -20, accuracy: 0.05)
        // A click is a jump between two samples that no tone below the top of the band makes.
        let bend = zip(sound, zip(sound.dropFirst(), sound.dropFirst(2))).map { abs($0 - 2 * $1.0 + $1.1) }.max() ?? 1
        XCTAssertLessThan(Double(bend), 0.1 * 4 * pow(sin(.pi * 0.46), 2) * 1.05)
    }

    func testASweepEndsWhereASlowOutputEnds() {
        let place = LiveBox(0.0)
        let sweep = SweepCore(from: 20, to: 20_000, duration: 4, repeats: false, current: place)
        let sound = play(SignalSource(core: sweep, settings: .init()), seconds: 10, rate: 32_000).left
        XCTAssertEqual(place.value, 14_720, accuracy: 0.1)
        XCTAssertEqual(Double(sound.count) / 32_000, 4 * log(736) / log(1_000), accuracy: 0.03)
        XCTAssertEqual(Double(sound.last ?? 1), 0, accuracy: 1e-3)
    }

    func testASweepAboveASlowOutputDoesNotRunInSilence() {
        let sweep = SweepCore(from: 15_000, to: 20_000, duration: 4, repeats: true, current: LiveBox(0))
        var out = [Float](repeating: 0, count: 512)
        XCTAssertFalse(sweep.fill(&out, frames: 512, sampleRate: 32_000, frequency: 0))
    }

    func testSweepRunsFromTheFirstToTheLastFrequencyAndEnds() {
        let place = LiveBox(0.0)
        let source = SignalSource(core: SweepCore(from: 100, to: 1_600, duration: 4, repeats: false, current: place), settings: .init())
        var places: [Double] = []
        let sound = play(source, seconds: 10) { _ in places.append(place.value) }.left
        XCTAssertEqual(Double(sound.count) / rate, 4, accuracy: 0.02)
        XCTAssertEqual(place.value, 1_600, accuracy: 0.01)
        XCTAssertEqual(places[200], 400, accuracy: 1)
        // Zero crossings around the ends, after the fade.
        func frequency(_ from: Double, _ to: Double) -> Double {
            let part = sound[Int(from * rate)..<Int(to * rate)]
            let rising = zip(part.indices, zip(part, part.dropFirst())).filter { $0.1.0 < 0 && $0.1.1 >= 0 }.map { $0.0 }
            return Double(rising.count - 1) * rate / Double((rising.last ?? 1) - (rising.first ?? 0))
        }
        XCTAssertEqual(frequency(0.02, 0.1), 100 * pow(16, 0.06 / 4), accuracy: 2)
        XCTAssertEqual(frequency(3.9, 3.98), 1_600 * pow(16, -0.06 / 4), accuracy: 10)
        XCTAssertLessThan(steepest(sound), 0.1 * 2 * .pi * 1_600 / rate * 1.02)
    }

    func testRepeatedSweepGoesOn() {
        let source = SignalSource(core: SweepCore(from: 100, to: 1_600, duration: 1, repeats: true, current: LiveBox(0)), settings: .init())
        let sound = play(source, seconds: 5).left
        XCTAssertEqual(Double(sound.count) / rate, 5, accuracy: 0.02)
        XCTAssertLessThan(steepest(sound), 0.1 * 2 * .pi * 1_600 / rate * 1.02)
        XCTAssertGreaterThan(level(sound.suffix(9_600)), -25)
    }
}

@MainActor
final class GeneratorModelTests: XCTestCase {
    private func makeModel() throws -> (GeneratorModel, UserDefaults) {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "GeneratorTests"))
        defaults.removePersistentDomain(forName: "GeneratorTests")
        return (GeneratorModel(hub: AudioHub(), defaults: defaults), defaults)
    }

    func testChoicesAreKeptButTheLevelIsNot() throws {
        let (model, defaults) = try makeModel()
        XCTAssertEqual(model.level, -20)
        model.level = -3
        model.kind = .pink
        XCTAssertEqual(model.level, -12, "noise has higher peaks")
        model.setFrequency(82.44)
        model.setSweep(low: 300)
        model.setSweep(high: 200)
        let again = GeneratorModel(hub: AudioHub(), defaults: defaults)
        XCTAssertEqual(again.kind, .pink)
        XCTAssertEqual(again.frequency, 82.4)
        XCTAssertEqual(again.level, -20)
        XCTAssertGreaterThan(again.sweepHigh, again.sweepLow)
    }

    func testTypedNumbers() {
        XCTAssertEqual(GeneratorModel.parse("440"), 440)
        XCTAssertEqual(GeneratorModel.parse(" 82,4 "), 82.4)
        XCTAssertEqual(GeneratorModel.parse("1.5k"), 1_500)
        XCTAssertEqual(GeneratorModel.parse("٨٢٫٤"), 82.4)
        XCTAssertEqual(GeneratorModel.parse("۴۴۰"), 440)
        XCTAssertEqual(GeneratorModel.parse("४४०"), 440)
        XCTAssertNil(GeneratorModel.parse("abc"))
        XCTAssertNil(GeneratorModel.parse(""))
        XCTAssertNil(GeneratorModel.parse("-5"))
        XCTAssertEqual(GeneratorModel.rounded(5), 20)
        XCTAssertEqual(GeneratorModel.rounded(99_999), 20_000)
    }

    func testTheSpokenNoteFollowsTheConcertPitch() {
        let l10n = L10n(code: "en")
        XCTAssertTrue(FrequencyText.spoken(415, l10n, a4: 415).hasSuffix("A4"))
        XCTAssertFalse(FrequencyText.spoken(415, l10n, a4: 440).hasSuffix("A4"))
    }

    /// Another tab takes the speaker: the generator must not claim that it still plays.
    func testTheButtonFollowsTheSound() async throws {
        let (model, _) = try makeModel()
        model.toggle()
        XCTAssertTrue(model.isOn)
        model.kind = .white
        try await Task.sleep(nanoseconds: 200_000_000)
        XCTAssertTrue(model.isOn, "a change of the signal goes on playing")
        model.hub.play(SignalSource(core: ToneCore(shape: .sine), settings: .init(level: -200)))
        try await Task.sleep(nanoseconds: 200_000_000)
        XCTAssertFalse(model.isOn)
        model.toggle()
        model.stop()
        XCTAssertFalse(model.isOn)
    }
}
