//  Pitch.swift
//  AudioSpectrumPro

import Foundation

/// The nearest note of equal temperament and how far the sound is from it.
struct Pitch: Equatable {
    static let names = ["C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"]

    let frequency: Double
    let midi: Int
    /// -50...+50
    let cents: Double

    init?(frequency: Double, a4: Double = 440) {
        guard frequency > 0, a4 > 0, frequency.isFinite else { return nil }
        let exact = 69 + 12 * log2(frequency / a4)
        self.frequency = frequency
        midi = Int(exact.rounded())
        cents = (exact - exact.rounded()) * 100
    }

    var name: String { Self.names[((midi % 12) + 12) % 12] }
    /// Scientific: A4 = 440 Hz, middle C = C4.
    var octave: Int { Int((Double(midi) / 12).rounded(.down)) - 1 }
    var label: String { "\(name)\(octave)" }

    static func frequency(midi: Int, a4: Double = 440) -> Double { a4 * pow(2, Double(midi - 69) / 12) }
}

/// The audible band on a logarithmic axis: 20 Hz at 0, 20 kHz at 1. Every chart and dial uses this one.
enum FrequencyScale {
    static let low = 20.0
    static let high = 20_000.0
    private static let span = log(high / low)

    static func position(_ hz: Double) -> Double { log(max(hz, 1e-3) / low) / span }
    static func hz(_ position: Double) -> Double { low * exp(position * span) }

    static let labels: [Double] = [50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000]
    static let lines: [Double] = [20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400, 500, 600, 700, 800, 900,
                                  1_000, 2_000, 3_000, 4_000, 5_000, 6_000, 7_000, 8_000, 9_000, 10_000, 20_000]
}
