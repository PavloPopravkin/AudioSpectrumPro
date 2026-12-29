//  SoundSource.swift
//  AudioSpectrumPro

import Foundation

/// Where a take gets its sound from.
protocol SoundSource: AnyObject {
    /// What arrived since the last call; nil once the recording has a hole or stopped.
    func next() -> [Float]?
}

/// The microphone from now on, without a gap.
final class RingReader: SoundSource {
    private let ring: SampleRing
    private let rate: Double
    private var position: Int
    private var lastSound = Date()

    init(_ ring: SampleRing, rate: Double) {
        self.ring = ring
        self.rate = rate
        position = ring.end
    }

    func next() -> [Float]? {
        var samples: [Float] = []
        guard ring.read(from: &position, into: &samples) == 0 else { return nil }
        if samples.isEmpty { return Date().timeIntervalSince(lastSound) > 1.5 ? nil : [] }
        lastSound = Date()
        return samples
    }
}
