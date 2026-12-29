//  SpectrumPeaks.swift
//  AudioSpectrumPro

import Foundation

struct SpectrumPeak: Equatable, Identifiable {
    var hz: Double
    /// dBFS, without tilt and sensitivity.
    var level: Double
    var id: Double { hz }
}

/// Finds the tones that stand out of a narrowband curve.
enum PeakFinder {
    /// A peak is a tone when it rises this far over the mean of the octave around it. Averaged noise stays under it.
    static let excess: Float = 11
    /// In the slow average noise is calmer, so a lower tone can be told from it.
    static let calmExcess: Float = 7.5
    static let limit = 5
    /// Two peaks closer than a sixth of an octave are one for the eye.
    static let distance = 1.0 / 6
    /// The axis with a hair to spare: the measured top of a tone of exactly 20 Hz lies at 19.96.
    private static let range = FrequencyScale.low * 0.995...FrequencyScale.high * 1.0005

    /// Strongest first.
    static func find(in line: SpectrumLine, excess: Float = excess, quietest: Float = -100) -> [SpectrumPeak] {
        let around = means(of: line.values)
        var found: [SpectrumPeak] = []
        for index in line.points.indices where line.points[index] > quietest && line.isSummit(index) {
            let top = line.summit(at: index)
            guard range.contains(top.hz) else { continue }
            let column = min(max(Int((FrequencyScale.position(top.hz) * Double(around.count - 1)).rounded()), 0), around.count - 1)
            if top.level - around[column] >= excess { found.append(SpectrumPeak(hz: top.hz, level: Double(top.level))) }
        }
        var kept: [SpectrumPeak] = []
        for peak in found.sorted(by: { $0.level > $1.level }) where kept.count < limit {
            if !kept.contains(where: { abs(log2($0.hz / peak.hz)) < distance }) { kept.append(peak) }
        }
        return kept
    }

    /// Mean over half an octave to each side.
    private static func means(of values: [Float]) -> [Float] {
        let reach = Int(Double(values.count) / log2(FrequencyScale.high / FrequencyScale.low) / 2)
        var sums: [Float] = [0]
        sums.reserveCapacity(values.count + 1)
        for value in values { sums.append((sums.last ?? 0) + value) }
        return values.indices.map { index in
            let low = max(index - reach, 0), high = min(index + reach + 1, values.count)
            return (sums[high] - sums[low]) / Float(high - low)
        }
    }
}

/// Keeps the main readout on one tone while another one is only a little stronger.
struct SteadyPeak {
    private static let lead = 2.0
    private(set) var current: SpectrumPeak?

    mutating func update(_ peaks: [SpectrumPeak]) {
        guard let strongest = peaks.first else { current = nil; return }
        if let last = current, let same = peaks.first(where: { abs(log2($0.hz / last.hz)) < 1.0 / 24 }),
           strongest.level - same.level < Self.lead {
            current = same
        } else {
            current = strongest
        }
    }
}
