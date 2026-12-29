//  TruePeakMeter.swift
//  AudioSpectrumPro

import Accelerate
import Foundation

/// The highest point of the waveform between the samples, by 4× oversampling (BS.1770, annex 2).
/// A converter or an encoder rebuilds these points, so they can clip although no sample does.
struct TruePeakMeter {
    private static let taps = 16
    /// Interpolators for the points a quarter, a half and three quarters of the way to the next sample.
    private static let phases: [[Float]] = [0.25, 0.5, 0.75].map(interpolator)

    /// 1 = full scale.
    private(set) var peak: Float = 0
    private var tail = [Float](repeating: 0, count: TruePeakMeter.taps - 1)

    mutating func process(_ samples: [Float]) {
        guard !samples.isEmpty else { return }
        let padded = tail + samples
        peak = max(peak, vDSP.maximumMagnitude(samples))
        // Fewer than new samples only after an interruption, until the interpolator is full again.
        let count = max(padded.count - Self.taps + 1, 0)
        var between = [Float](repeating: 0, count: count)
        for phase in Self.phases where count > 0 {
            // vDSP_conv slides the kernel without turning it round; the three phases mirror each other, so the set is the same.
            vDSP_conv(padded, 1, phase, 1, &between, 1, vDSP_Length(count), vDSP_Length(Self.taps))
            peak = max(peak, vDSP.maximumMagnitude(between))
        }
        tail = Array(padded.suffix(Self.taps - 1))
    }

    /// The sound is over: silence behind it brings out the points between the last samples.
    mutating func finish() { process([Float](repeating: 0, count: Self.taps / 2)) }

    /// The next samples do not continue the last ones. Neither these nor silence may stand before them: the jump would
    /// make a peak that was never there.
    mutating func interrupt() { tail = [] }

    mutating func reset() {
        interrupt()
        peak = 0
    }

    /// A sinc under a Kaiser window (β = 4): flat within 0.15 dB up to 0.42 of the sample rate.
    private static func interpolator(_ fraction: Double) -> [Float] {
        func bessel(_ x: Double) -> Double {
            var term = 1.0, sum = 1.0
            for k in 1...20 { term *= (x / 2 / Double(k)) * (x / 2 / Double(k)); sum += term }
            return sum
        }
        let half = Double(taps) / 2
        let kernel = (0..<taps).map { index -> Double in
            let t = Double(index) - (half - 1) - fraction
            let window = bessel(4 * sqrt(max(0, 1 - (t / half) * (t / half)))) / bessel(4)
            return sin(.pi * t) / (.pi * t) * window
        }
        let sum = kernel.reduce(0, +)
        return kernel.map { Float($0 / sum) }
    }
}
