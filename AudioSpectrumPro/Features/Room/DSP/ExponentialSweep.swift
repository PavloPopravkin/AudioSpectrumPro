//  ExponentialSweep.swift
//  AudioSpectrumPro

import Foundation

/// A sine that rises by the same number of octaves every second (Farina, AES 122).
///
/// It is a function of time and not a table, so the speaker and the analysis can each sample it at their own rate.
struct ExponentialSweep: Equatable {
    static let fadeIn = 0.1
    static let fadeOut = 0.01

    let low: Double
    let high: Double
    /// Seconds.
    let duration: Double
    /// Peak amplitude; -6 dBFS leaves the speaker amplifier some room.
    let amplitude: Double
    /// Time in which the frequency grows by the factor e.
    private let growth: Double

    init(low: Double = 100, high: Double = 16_000, duration: Double = 7, amplitude: Double = 0.501) {
        self.low = low
        self.high = high
        self.duration = duration
        self.amplitude = amplitude
        growth = duration / log(high / low)
    }

    func frequency(at time: Double) -> Double { low * exp(min(max(time, 0), duration) / growth) }

    func time(of hz: Double) -> Double { min(max(growth * log(hz / low), 0), duration) }

    func value(at time: Double) -> Double {
        guard time >= 0, time < duration else { return 0 }
        let phase = 2 * .pi * low * growth * (exp(time / growth) - 1)
        return amplitude * envelope(at: time) * sin(phase)
    }

    func samples(rate: Double) -> [Float] {
        (0..<Int(duration * rate)).map { Float(value(at: Double($0) / rate)) }
    }

    private func envelope(at time: Double) -> Double {
        if time < Self.fadeIn { return 0.5 - 0.5 * cos(.pi * time / Self.fadeIn) }
        let rest = duration - time
        return rest < Self.fadeOut ? 0.5 - 0.5 * cos(.pi * rest / Self.fadeOut) : 1
    }
}

/// Plays one sweep.
final class SweepSource: OutputSource, @unchecked Sendable {
    private static let stopFade = 0.02

    private let sweep: ExponentialSweep
    private let isFinishing = LiveBox(false)
    // Audio thread only.
    private var frame = 0
    private var gain = 1.0

    init(_ sweep: ExponentialSweep) { self.sweep = sweep }

    func finish() { isFinishing.value = true }

    func render(left: UnsafeMutablePointer<Float>, right: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double) -> Bool {
        guard Double(frame) / sampleRate < sweep.duration, gain > 0 else { return false }
        let fall = isFinishing.value ? 1 / (Self.stopFade * sampleRate) : 0
        for i in 0..<frames {
            gain = max(0, gain - fall)
            let sample = Float(gain * sweep.value(at: Double(frame + i) / sampleRate))
            left[i] = sample
            right[i] = sample
        }
        frame += frames
        return true
    }
}
