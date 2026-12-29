//  FeedbackDetector.swift
//  AudioSpectrumPro

import Foundation

/// Hears a loudspeaker begin to howl: one pure tone, much stronger than its harmonics and neighbours, that stands still
/// or grows evenly.
///
/// The three tests and their thresholds are those of van Waterschoot and Moonen, "Comparative evaluation of howling
/// detection criteria", JAES 58(11), 2010. Organs, flutes and synthesizers can pass them too, so the app only says "possible".
final class FeedbackDetector {
    /// Peak-to-harmonic power ratio.
    private static let harmonicRatio: Float = 23
    /// Peak-to-neighbour power ratio. Neighbours are 2 to 4 bins away: the next bin belongs to the tone itself.
    private static let neighbourRatio: Float = 8
    /// Interframe magnitude slope deviation.
    private static let slopeDeviation: Float = 0.5
    /// Frames the slope is judged over.
    private static let frames = 16
    /// Room noise below, too quiet to be a problem.
    private static let lowest = 80.0
    private static let quietest: Float = -55
    /// Frames that agree before the tone is reported, and seconds without it before it is let go.
    private static let confirmations = 3
    private static let patience = 1.0

    /// Sound time between two frames, as in the paper.
    static let hop = 2_048

    /// The suspected tone.
    private(set) var frequency: Double?

    private let step: Double
    private let hopTime: Double
    private let bins: Int
    /// dB of the last frames, one after another; `head` is the newest.
    private var history: [Float]
    private var head = 0
    private var filled = 0
    private var bin = 0
    private var hits = 0
    private var absent = 0.0

    init(sampleRate: Double) {
        step = sampleRate / Double(SpectrumAnalyzer.shortSize)
        hopTime = Double(Self.hop) / sampleRate
        bins = SpectrumAnalyzer.shortSize / 2
        history = [Float](repeating: Decibel.silence, count: bins * (Self.frames + 1))
    }

    /// `power` is one short transform, not averaged. Call it every `hop` samples.
    func add(_ power: [Float]) {
        head = (head + 1) % (Self.frames + 1)
        filled = min(filled + 1, Self.frames + 1)
        for index in 0..<bins { history[head * bins + index] = Decibel.level(power: power[index]) }

        absent += hopTime
        if let found = strongest().first(where: isHowling) {
            let isSame = abs(found - bin) <= 1
            if isSame || frequency == nil {
                hits = isSame ? hits + 1 : 1
                bin = found
                absent = 0
            }
            if hits >= Self.confirmations { frequency = refined(bin) }
        }
        if absent > Self.patience { frequency = nil; hits = 0 }
    }

    private func level(_ bin: Int, ago: Int = 0) -> Float {
        let row = (head - ago + Self.frames + 1) % (Self.frames + 1)
        return history[row * bins + bin]
    }

    /// The three strongest peaks of the newest frame.
    private func strongest() -> [Int] {
        var best = [Int]()
        for bin in max(Int(Self.lowest / step) + 1, 5)..<(bins - 5) {
            let here = level(bin)
            guard here > Self.quietest, here > level(bin - 1), here >= level(bin + 1) else { continue }
            let place = best.firstIndex { level($0) < here } ?? best.count
            if place < 3 { best.insert(bin, at: place); if best.count > 3 { best.removeLast() } }
        }
        return best
    }

    private func isHowling(_ bin: Int) -> Bool {
        filled > Self.frames && standsAlone(bin) && !hasPartials(bin) && abs(deviation(bin)) <= Self.slopeDeviation
    }

    private func standsAlone(_ bin: Int) -> Bool {
        let here = level(bin)
        return (2...4).allSatisfy { here - level(bin - $0) >= Self.neighbourRatio && here - level(bin + $0) >= Self.neighbourRatio }
    }

    /// Harmonics make it a voice or an instrument. So do tones below it that it could be a harmonic of; there only a clear
    /// tone counts, because the bass of any music is strong.
    private func hasPartials(_ bin: Int) -> Bool {
        let here = level(bin)
        let exact = refined(bin) / step
        for ratio in [2.0, 3.0] {
            let other = Int((exact * ratio).rounded())
            if other < bins - 1, here - max(level(other - 1), level(other), level(other + 1)) < Self.harmonicRatio { return true }
        }
        for ratio in [1.0 / 3, 0.5, 2.0 / 3, 0.75, 4.0 / 3, 1.5] {
            let place = Int((exact * ratio).rounded())
            guard place > 5, place < bins - 6, abs(place - bin) > 5 else { continue }
            let other = (place - 1...place + 1).max { level($0) < level($1) } ?? place
            if here - level(other) < Self.harmonicRatio && standsAlone(other) { return true }
        }
        return false
    }

    /// Zero for a level that stands still or changes evenly in dB.
    private func deviation(_ bin: Int) -> Float {
        func slope(_ span: Int) -> Float {
            let start = level(bin, ago: span)
            return (0..<span).reduce(Float(0)) { $0 + (level(bin, ago: $1) - start) / Float(span - $1) } / Float(span)
        }
        let whole = slope(Self.frames)
        return (1..<Self.frames).reduce(Float(0)) { $0 + whole - slope($1) } / Float(Self.frames - 1)
    }

    private func refined(_ bin: Int) -> Double {
        let a = level(bin - 1), b = level(bin), c = level(bin + 1)
        let bend = a - 2 * b + c
        return (Double(bin) + (bend < 0 ? Double(0.5 * (a - c) / bend) : 0)) * step
    }
}
