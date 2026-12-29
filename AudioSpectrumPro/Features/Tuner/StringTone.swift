//  StringTone.swift
//  AudioSpectrumPro

import Foundation
import os

/// The note of a string to compare with by ear: a soft plucked tone that dies away.
final class StringTone: OutputSource, @unchecked Sendable {
    static let duration = 2.6
    private static let peak = 0.4

    private let frequency: Double
    private let partials: [(level: Double, decay: Double)]
    private let isFinishing = OSAllocatedUnfairLock(initialState: false)
    private var phase = 0.0
    private var time = 0.0
    private var fade = Fade()

    init(frequency: Double) {
        self.frequency = frequency
        // The phone speaker plays almost nothing below 200 Hz: a low string is heard through its overtones.
        let isLow = frequency < 200
        let levels = isLow ? [0.7, 1, 0.8, 0.6, 0.42, 0.3, 0.2, 0.14] : [1, 0.42, 0.2, 0.1, 0.05]
        let sum = levels.reduce(0, +)
        partials = levels.enumerated().map { (level: Self.peak * $1 / sum, decay: 0.9 + 0.5 * Double($0)) }
    }

    func finish() { isFinishing.withLock { $0 = true } }

    func render(left: UnsafeMutablePointer<Float>, right: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double) -> Bool {
        let isEnding = (isFinishing.withLockIfAvailable { $0 } ?? false) || time > Self.duration
        if isEnding && fade.isClosed { return false }
        let count = min(partials.count, Int(OutputBand.top(sampleRate) / frequency))
        for i in 0..<frames {
            var sample = 0.0
            for number in 0..<count {
                sample += partials[number].level * exp(-partials[number].decay * time) * sin(Double(number + 1) * phase)
            }
            sample *= fade.next(isOpen: !isEnding, sampleRate: sampleRate)
            left[i] = Float(sample)
            right[i] = Float(sample)
            phase += 2 * .pi * frequency / sampleRate
            if phase > 2 * .pi { phase -= 2 * .pi }
            time += 1 / sampleRate
        }
        return true
    }
}
