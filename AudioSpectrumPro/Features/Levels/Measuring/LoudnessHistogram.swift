//  LoudnessHistogram.swift
//  AudioSpectrumPro

import Foundation

/// Block loudness counted in steps of 0.01 LU above the absolute gate of −70 LUFS.
///
/// The gate of BS.1770 depends on the mean of the whole measurement, so every block has to be looked at again each time.
/// A list of blocks would grow for hours; this stays at one size. The energy is summed per step, so means are exact.
struct LoudnessHistogram {
    private static let absoluteGate = -70.0
    private static let resolution = 0.01
    /// Up to +10 LUFS.
    private static let size = 8_000

    private var counts = [Int](repeating: 0, count: LoudnessHistogram.size)
    private var energies = [Double](repeating: 0, count: LoudnessHistogram.size)
    private var total = 0
    private var totalEnergy = 0.0

    mutating func add(_ energy: Double) {
        let loudness = LoudnessMeter.lufs(energy)
        guard loudness > Self.absoluteGate else { return }
        let index = min(Self.index(of: loudness), Self.size - 1)
        counts[index] += 1
        energies[index] += energy
        total += 1
        totalEnergy += energy
    }

    /// Mean loudness of the blocks above the relative gate, LUFS.
    func mean(relativeGate: Double) -> Double? {
        guard let first = firstIndex(relativeGate: relativeGate) else { return nil }
        let count = counts[first...].reduce(0, +)
        guard count > 0 else { return nil }
        return LoudnessMeter.lufs(energies[first...].reduce(0, +) / Double(count))
    }

    /// Distance between the 10th and the 95th percentile of the blocks above the relative gate, LU.
    func range(relativeGate: Double) -> Double? {
        guard let first = firstIndex(relativeGate: relativeGate) else { return nil }
        let count = counts[first...].reduce(0, +)
        guard count > 0 else { return nil }
        func percentile(_ share: Double) -> Int {
            let rank = Int((Double(count - 1) * share).rounded())
            var seen = 0
            for index in first..<Self.size {
                seen += counts[index]
                if seen > rank { return index }
            }
            return Self.size - 1
        }
        return Double(percentile(0.95) - percentile(0.10)) * Self.resolution
    }

    private func firstIndex(relativeGate: Double) -> Int? {
        guard total > 0 else { return nil }
        let gate = LoudnessMeter.lufs(totalEnergy / Double(total)) + relativeGate
        return min(max(Self.index(of: gate), 0), Self.size - 1)
    }

    private static func index(of loudness: Double) -> Int { Int(((loudness - absoluteGate) / resolution).rounded(.down)) }
}

/// Loudness from the beginning to now in a bounded number of points: when it is full, neighbours are joined and every
/// point stands for twice the time. The louder one of the two stays, so the loudest moment never disappears.
struct LoudnessTimeline {
    private static let capacity = 600

    /// LUFS; nil where nothing could be measured. The last point may still be growing: a loud moment at the very end counts.
    var points: [Double?] { pendingCount > 0 ? whole + [pending] : whole }

    private var whole: [Double?] = []
    private var stride = 1
    private var pending: Double?
    private var pendingCount = 0

    init() {}

    init(points: [Double?]) { whole = points }

    mutating func append(_ loudness: Double?) {
        pending = Self.louder(pending, loudness)
        pendingCount += 1
        guard pendingCount == stride else { return }
        whole.append(pending)
        pending = nil
        pendingCount = 0
        if whole.count == Self.capacity {
            whole = Swift.stride(from: 0, to: whole.count, by: 2).map { Self.louder(whole[$0], whole[$0 + 1]) }
            stride *= 2
        }
    }

    private static func louder(_ a: Double?, _ b: Double?) -> Double? {
        guard let a, let b else { return a ?? b }
        return max(a, b)
    }
}
