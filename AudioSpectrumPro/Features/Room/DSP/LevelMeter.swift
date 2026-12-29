//  LevelMeter.swift
//  AudioSpectrumPro

import Foundation

/// Level of the sound every 10 ms in dBFS, without the rumble below 200 Hz that a room is always full of.
struct LevelMeter {
    static let block = 0.01
    static let silence: Float = -120

    let blockLength: Int
    private let keep: Double
    private var lowEnd = 0.0
    private var sum = 0.0
    private var count = 0

    init(rate: Double) {
        blockLength = max(1, Int(rate * Self.block))
        keep = 1 - exp(-2 * .pi * 200 / rate)
    }

    /// Levels of the blocks that `samples` complete.
    mutating func feed(_ samples: [Float]) -> [Float] {
        var levels: [Float] = []
        for sample in samples {
            lowEnd += keep * (Double(sample) - lowEnd)
            let rest = Double(sample) - lowEnd
            sum += rest * rest
            count += 1
            if count == blockLength {
                levels.append(max(Self.silence, Float(10 * log10(sum / Double(count) + 1e-12))))
                sum = 0
                count = 0
            }
        }
        return levels
    }
}
