//  OctaveBand.swift
//  AudioSpectrumPro

import Accelerate

/// One octave around a centre frequency, 48 dB per octave on both sides: a softer filter lets a long decay
/// next door leak into a short one.
struct OctaveBand {
    let hz: Double
    var low: Double { hz / 2.0.squareRoot() }
    var high: Double { hz * 2.0.squareRoot() }

    /// Q of the four sections of an 8th-order Butterworth filter.
    private static let q = [0.5098, 0.6013, 0.9000, 2.5629]

    /// Filters backwards in time, so that the ringing of the filter falls before a decay and not into it.
    func filterReversed(_ samples: ArraySlice<Float>, rate: Double) -> [Double] {
        let sections = Self.q.flatMap { highPass(low, q: $0, rate: rate) + lowPass(high, q: $0, rate: rate) }
        guard var filter = vDSP.Biquad(coefficients: sections, channelCount: 1,
                                       sectionCount: vDSP_Length(2 * Self.q.count), ofType: Double.self) else { return [] }
        return filter.apply(input: samples.reversed().map(Double.init)).reversed()
    }

    // Bilinear transform with the corner frequency kept in place; order b0 b1 b2 a1 a2.

    private func highPass(_ corner: Double, q: Double, rate: Double) -> [Double] {
        let w = 2 * .pi * corner / rate, alpha = sin(w) / (2 * q), a0 = 1 + alpha
        let b = (1 + cos(w)) / 2
        return [b, -2 * b, b, -2 * cos(w), 1 - alpha].map { $0 / a0 }
    }

    private func lowPass(_ corner: Double, q: Double, rate: Double) -> [Double] {
        let w = 2 * .pi * corner / rate, alpha = sin(w) / (2 * q), a0 = 1 + alpha
        let b = (1 - cos(w)) / 2
        return [b, 2 * b, b, -2 * cos(w), 1 - alpha].map { $0 / a0 }
    }
}
