//  Weighting.swift
//  AudioSpectrumPro

import Foundation

/// Frequency weighting of IEC 61672-1: how much each frequency counts in the level.
enum Weighting: String, CaseIterable, Identifiable {
    /// Like the ear at moderate levels.
    case a = "A"
    /// Nearly flat, for loud sound and bass.
    case c = "C"
    /// No weighting.
    case z = "Z"

    var id: String { rawValue }

    /// Pole frequencies of the analog curves in the standard.
    private static let poles = (f1: 20.598997, f2: 107.65265, f3: 737.86223, f4: 12_194.217)

    /// The curve as digital filters for any sample rate, 0 dB at 1 kHz.
    ///
    /// The low poles go through the bilinear transform. The double pole at 12.2 kHz would lose 6 dB at 16 kHz that way,
    /// so it is mapped directly (matched z) and a double zero at −0.11 bends the top to within 0.3 dB up to 16 kHz.
    func filter(sampleRate: Double) -> BiquadCascade {
        guard self != .z else { return BiquadCascade([]) }

        func highPass(_ fa: Double, _ fb: Double) -> BiquadCascade.Section {
            func pole(_ f: Double) -> Double { (1 - .pi * f / sampleRate) / (1 + .pi * f / sampleRate) }
            return .init(b0: 1, b1: -2, b2: 1, a1: -(pole(fa) + pole(fb)), a2: pole(fa) * pole(fb))
        }
        let high = exp(-2 * .pi * Self.poles.f4 / sampleRate)
        var top = BiquadCascade.Section(b0: 1, b1: 0.22, b2: 0.0121, a1: -2 * high, a2: high * high)
        var low = [highPass(Self.poles.f1, Self.poles.f1)]
        if self == .a { low.append(highPass(Self.poles.f2, Self.poles.f3)) }

        let scale = 1 / BiquadCascade(low + [top]).gain(at: 1_000, sampleRate: sampleRate)
        top.b0 *= scale; top.b1 *= scale; top.b2 *= scale
        return BiquadCascade(low + [top])
    }
}

/// Time weighting of IEC 61672-1: how quickly the level follows the sound.
enum TimeWeighting: String, CaseIterable, Identifiable {
    case fast, slow

    var id: String { rawValue }
    /// Time constant in seconds.
    var tau: Double { self == .fast ? 0.125 : 1 }
}
