//  Biquad.swift
//  AudioSpectrumPro

import Foundation

/// Second-order filters one after another. State and coefficients are `Double`: the poles of the low sections sit so
/// close to 1 that `Float` would shift the curve below 100 Hz.
struct BiquadCascade {
    /// `y = b0·x + b1·x₁ + b2·x₂ − a1·y₁ − a2·y₂`
    struct Section {
        var b0, b1, b2, a1, a2: Double
        fileprivate var z1 = 0.0
        fileprivate var z2 = 0.0

        init(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double) {
            (self.b0, self.b1, self.b2, self.a1, self.a2) = (b0, b1, b2, a1, a2)
        }
    }

    private(set) var sections: [Section]

    init(_ sections: [Section]) { self.sections = sections }

    mutating func process(_ buffer: inout [Double]) {
        buffer.withUnsafeMutableBufferPointer { samples in
            for index in sections.indices {
                var section = sections[index]
                for i in 0..<samples.count {
                    let x = samples[i]
                    let y = section.b0 * x + section.z1
                    section.z1 = section.b1 * x - section.a1 * y + section.z2
                    section.z2 = section.b2 * x - section.a2 * y
                    samples[i] = y
                }
                sections[index] = section
            }
        }
    }

    /// Forgets the sound so far.
    mutating func clear() {
        for index in sections.indices { (sections[index].z1, sections[index].z2) = (0, 0) }
    }

    /// Gain at a frequency, 1 = unchanged.
    func gain(at hz: Double, sampleRate: Double) -> Double {
        let w = 2 * .pi * hz / sampleRate
        return sections.reduce(1) { gain, s in
            func magnitude(_ c0: Double, _ c1: Double, _ c2: Double) -> Double {
                hypot(c0 + c1 * cos(w) + c2 * cos(2 * w), c1 * sin(w) + c2 * sin(2 * w))
            }
            return gain * magnitude(s.b0, s.b1, s.b2) / magnitude(1, s.a1, s.a2)
        }
    }
}
