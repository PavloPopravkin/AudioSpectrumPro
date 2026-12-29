//  PitchDetector.swift
//  AudioSpectrumPro

import Accelerate
import Foundation

/// What one window of sound contains.
struct PitchFrame: Equatable {
    /// RMS, dB relative to a full-scale square wave.
    var level: Double
    /// The first partial in Hz, or nil: silence, noise, a chord.
    var frequency: Double?
}

/// Finds the pitch of one string in two steps.
///
/// 1. YIN (de Cheveigné and Kawahara, 2002) gives the period from the waveform, so a strong overtone or a missing
///    fundamental does not matter. It is good to a few cents.
/// 2. The partials at that period are measured by how far their phase turns between two windows. That is good to a
///    hundredth of a cent, shows a mistaken octave (empty odd partials) and, through the stretched overtones of a stiff
///    string, gives the frequency of the first partial even when the phone hardly hears it.
final class PitchDetector {
    /// Newest samples `detect` needs.
    let frameLength: Int

    private static let highest = 4_400.0
    /// Deepest dip that still counts as a period. Noise stays above 0.5.
    private static let clearest: Float = 0.2

    private let sampleRate: Double
    private let shortestLag: Int
    private let longestLag: Int
    private let yinWindow: Int
    private var sound: [Float]
    private var correlation: [Float]
    private var dips: [Float]

    /// `lowest`: the lowest pitch to expect in Hz. The higher it is, the shorter the window and the quicker the answer.
    init(sampleRate: Double, lowest: Double = 27) {
        let rate = max(sampleRate, 8_000)
        self.sampleRate = rate
        shortestLag = max(2, Int(rate / Self.highest))
        longestLag = Int(rate / max(lowest, 20)) + 2
        yinWindow = longestLag * 3 / 2
        let measured = Self.windows(for: rate / Double(longestLag), rate: rate)
        frameLength = max(yinWindow + longestLag, measured.length + measured.hop) + 2
        sound = [Float](repeating: 0, count: frameLength)
        correlation = [Float](repeating: 0, count: longestLag + 1)
        dips = [Float](repeating: 1, count: longestLag + 1)
    }

    func detect(_ samples: [Float]) -> PitchFrame {
        guard samples.count >= frameLength else { return PitchFrame(level: -120, frequency: nil) }
        let count = vDSP_Length(frameLength)
        samples.withUnsafeBufferPointer { all in
            guard let start = all.baseAddress?.advanced(by: all.count - frameLength) else { return }
            var mean: Float = 0
            vDSP_meanv(start, 1, &mean, count)
            var offset = -mean
            vDSP_vsadd(start, 1, &offset, &sound, 1, count)
        }
        var power: Float = 0
        vDSP_measqv(sound, 1, &power, count)
        let level = 10 * log10(max(Double(power), 1e-12))
        guard level > -100, let period = period() else { return PitchFrame(level: level, frequency: nil) }
        return PitchFrame(level: level, frequency: refine(sampleRate / period))
    }

    // MARK: - Period

    /// The shortest lag, in samples, after which the waveform repeats.
    private func period() -> Double? {
        let start = frameLength - yinWindow - longestLag
        sound.withUnsafeBufferPointer { buffer in
            guard let x = buffer.baseAddress?.advanced(by: start) else { return }
            vDSP_conv(x, 1, x, 1, &correlation, 1, vDSP_Length(longestLag + 1), vDSP_Length(yinWindow))
            let still = Double(correlation[0])
            var moved = still, sum = 0.0
            dips[0] = 1
            for lag in 1...longestLag {
                let entering = Double(x[lag + yinWindow - 1]), leaving = Double(x[lag - 1])
                moved += entering * entering - leaving * leaving
                let difference = max(still + moved - 2 * Double(correlation[lag]), 0)
                sum += difference
                dips[lag] = sum > 0 ? Float(difference * Double(lag) / sum) : 1
            }
        }
        var candidates: [(lag: Double, depth: Float)] = []
        for lag in shortestLag..<longestLag where dips[lag] < Self.clearest * 2
            && dips[lag] <= dips[lag - 1] && dips[lag] < dips[lag + 1] {
            let before = dips[lag - 1], here = dips[lag], after = dips[lag + 1]
            let bend = before - 2 * here + after
            let shift = bend > 0 ? 0.5 * (before - after) / bend : 0
            candidates.append((Double(lag) + Double(shift), max(here - 0.25 * (before - after) * shift, 0)))
        }
        guard let deepest = candidates.map(\.depth).min(), deepest < Self.clearest else { return nil }
        // Every multiple of the period repeats as well: take the first that is as good as the best.
        return candidates.first { $0.depth <= deepest + 0.01 }?.lag
    }

    // MARK: - Partials

    private struct Partial {
        let number: Int
        let frequency: Double
        let power: Double
    }

    /// Whole periods, so that a Hann window has its zeros on the other partials.
    private static func windows(for frequency: Double, rate: Double) -> (length: Int, hop: Int) {
        let periods = max(4, (0.05 * frequency).rounded())
        let step = max(2, (0.025 * frequency).rounded())
        return (Int((periods * rate / frequency).rounded()), Int((step * rate / frequency).rounded()))
    }

    private func refine(_ coarse: Double) -> Double? {
        var frequency = coarse
        // YIN can only be wrong by a whole factor when the partials between are missing: then the sound is higher.
        for factor in [2, 3, 2] where frequency * Double(factor) < Self.highest {
            let found = partials(of: frequency, atLeast: factor + 1)
            let all = found.reduce(0) { $0 + $1.power }
            let between = found.filter { $0.number % factor != 0 }.reduce(0) { $0 + $1.power }
            if between < 0.004 * all { frequency *= Double(factor) }
        }
        for _ in 0..<2 {
            guard let better = firstPartial(from: partials(of: frequency, atLeast: 1), near: frequency) else { return nil }
            frequency = better
        }
        return frequency
    }

    /// Fits `f(n) = n · f · √(1 + B·n²)`, the partials of a stiff string, and returns the first one.
    private func firstPartial(from partials: [Partial], near frequency: Double) -> Double? {
        let strongest = partials.map(\.power).max() ?? 0
        let good = partials.filter {
            $0.power > strongest * 3e-5 && abs($0.frequency / (Double($0.number) * frequency) - 1) < 0.02
        }
        guard !good.isEmpty else { return nil }
        var weight = 0.0, meanX = 0.0, meanY = 0.0
        for partial in good {
            let n2 = Double(partial.number * partial.number)
            weight += n2 * partial.power
            meanX += n2 * partial.power * n2
            meanY += n2 * partial.power * partial.frequency * partial.frequency / n2
        }
        meanX /= weight
        meanY /= weight
        guard good.count > 2 else { return sqrt(meanY) }
        var spread = 0.0, slope = 0.0
        for partial in good {
            let n2 = Double(partial.number * partial.number), w = n2 * partial.power
            spread += w * (n2 - meanX) * (n2 - meanX)
            slope += w * (n2 - meanX) * (partial.frequency * partial.frequency / n2 - meanY)
        }
        // Real strings have B up to about 0.001; anything else is a disturbance.
        let bend = min(max(slope / max(spread, .leastNormalMagnitude), 0), 0.001 * meanY)
        return sqrt(meanY + bend * (1 - meanX))
    }

    private func partials(of frequency: Double, atLeast: Int) -> [Partial] {
        let (length, hop) = Self.windows(for: frequency, rate: sampleRate)
        guard length + hop <= frameLength else { return [] }
        let first = frameLength - length - hop
        var window = [Float](repeating: 0, count: length)
        vDSP_hann_window(&window, vDSP_Length(length), Int32(vDSP_HANN_DENORM))
        // High notes have few partials that matter, and their stretch would leave the window.
        let count = max(atLeast, min(8, 1 + Int(1_200 / frequency)))
        return (1...count).compactMap { number in
            let guess = Double(number) * frequency
            guard guess < 0.45 * sampleRate else { return nil }
            let turn = 2 * .pi * guess / sampleRate
            let wave = Self.wave(turn: turn, window: window)
            let a = project(wave, from: first), b = project(wave, from: first + hop)
            let turned = atan2(b.im * a.re - b.re * a.im, b.re * a.re + b.im * a.im)
            let error = remainder(turned - turn * Double(hop), 2 * .pi)
            let scale = Double(length * length)
            return Partial(number: number,
                           frequency: guess + error * sampleRate / (2 * .pi * Double(hop)),
                           power: (a.re * a.re + a.im * a.im + b.re * b.re + b.im * b.im) / scale)
        }
    }

    /// A windowed cosine and sine of the given angle per sample.
    private static func wave(turn: Double, window: [Float]) -> (cos: [Float], sin: [Float]) {
        let angles = vDSP.ramp(withInitialValue: Float(0), increment: Float(turn), count: window.count)
        return (vDSP.multiply(vForce.cos(angles), window), vDSP.multiply(vForce.sin(angles), window))
    }

    private func project(_ wave: (cos: [Float], sin: [Float]), from start: Int) -> (re: Double, im: Double) {
        let part = sound[start..<start + wave.cos.count]
        return (Double(vDSP.dot(part, wave.cos)), -Double(vDSP.dot(part, wave.sin)))
    }
}
