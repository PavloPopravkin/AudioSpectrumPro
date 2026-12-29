//  Fade.swift
//  AudioSpectrumPro

import Foundation

/// A raised-cosine fade of 25 ms: sound that starts or ends through it does not click.
struct Fade {
    static let duration = 0.025
    private var place = 0.0

    var isClosed: Bool { place <= 0 }

    /// The gain for the next sample.
    mutating func next(isOpen: Bool, sampleRate: Double) -> Double {
        let step = 1 / (Self.duration * sampleRate)
        place = isOpen ? min(place + step, 1) : max(place - step, 0)
        return place >= 1 ? 1 : 0.5 - 0.5 * cos(.pi * place)
    }
}
