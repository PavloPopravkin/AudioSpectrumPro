//  SteadyTop.swift
//  AudioSpectrumPro

import Foundation

/// The upper end of an automatic range. It makes room at once when the sound gets louder, and comes down only after the
/// sound has been much quieter for a while, so the picture does not pump with the music.
struct SteadyTop {
    /// Possible ends in dB, rising.
    let steps: [Double]
    /// Free space kept above the loudest value.
    let margin: Double
    private let wait = 4.0
    private let glide = 0.12

    private var goal: Double?
    private var loudest = -Double.infinity
    private var quietFor = 0.0
    /// Moves smoothly to the chosen step.
    private(set) var value: Double

    init(steps: [Double], margin: Double) {
        self.steps = steps
        self.margin = margin
        value = steps.last ?? 0
    }

    mutating func update(peak: Double, elapsed: Double) {
        guard let current = goal else {
            goal = step(over: peak)
            value = goal ?? value
            return
        }
        let wanted = step(over: peak)
        if wanted > current {
            goal = wanted
            restartWaiting()
        } else if let below = steps.last(where: { $0 < current }), peak + margin < below - margin {
            // Comes down only when the sound would fit under the next step with room to spare.
            loudest = max(loudest, peak)
            quietFor += elapsed
            if quietFor >= wait { goal = step(over: loudest); restartWaiting() }
        } else {
            restartWaiting()
        }
        value += (1 - exp(-elapsed / glide)) * ((goal ?? value) - value)
    }

    private mutating func restartWaiting() { loudest = -.infinity; quietFor = 0 }

    private func step(over peak: Double) -> Double { steps.first { $0 >= peak + margin } ?? steps.last ?? 0 }
}
