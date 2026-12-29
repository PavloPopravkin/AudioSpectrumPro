//  FrequencyBands.swift
//  AudioSpectrumPro

import Foundation

/// Sums the power between two frequencies. A bin that lies across an edge is split, so no power is lost or counted twice.
struct BandBank {
    private struct Band {
        let usesLong: Bool
        let first: Int
        let weights: [Float]
        let step: Double
    }

    private let bands: [Band]
    var count: Int { bands.count }

    init(edges: [ClosedRange<Double>], analyzer: SpectrumAnalyzer) {
        bands = edges.map { edge in
            let usesLong = (edge.lowerBound * edge.upperBound).squareRoot() < SpectrumAnalyzer.split * 0.95
            let step = usesLong ? analyzer.longStep : analyzer.shortStep
            let last = (usesLong ? analyzer.fast.long.count : analyzer.fast.short.count) - 1
            let first = min(max(Int((edge.lowerBound / step).rounded()), 1), last)
            let end = min(max(Int((edge.upperBound / step).rounded()), first), last)
            let weights = (first...end).map { bin -> Float in
                let low = max((Double(bin) - 0.5) * step, edge.lowerBound), high = min((Double(bin) + 0.5) * step, edge.upperBound)
                return Float(max(high - low, 0) / step)
            }
            return Band(usesLong: usesLong, first: first, weights: weights, step: step)
        }
    }

    /// 1 = the power of a full-scale sine, so a tone reads the same here and in the narrowband line.
    func power(_ index: Int, in average: AveragedPower) -> Float {
        let band = bands[index]
        let bins = band.usesLong ? average.long : average.short
        var sum: Float = 0
        for (offset, weight) in band.weights.enumerated() { sum += weight * bins[band.first + offset] }
        return sum / PowerSpectrum.noiseBandwidth
    }

    /// Where the power of a band is concentrated.
    func centre(_ index: Int, in average: AveragedPower) -> Double {
        let band = bands[index]
        let bins = band.usesLong ? average.long : average.short
        var sum = 0.0, moment = 0.0
        for (offset, weight) in band.weights.enumerated() {
            let power = Double(weight * bins[band.first + offset])
            sum += power
            moment += power * Double(band.first + offset)
        }
        return sum > 0 ? moment / sum * band.step : Double(band.first) * band.step
    }
}

/// The 31 third-octave bands from 20 Hz to 20 kHz with the base-10 edges of IEC 61260.
/// They are summed from an FFT and not made with filters, so no accuracy class is claimed.
enum ThirdOctave {
    static let count = 31
    private static let names: [Double] = [20, 25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1_000, 1_250,
                                          1_600, 2_000, 2_500, 3_150, 4_000, 5_000, 6_300, 8_000, 10_000, 12_500, 16_000, 20_000]

    /// The name printed on graphic equalizers: 31.5, 160, 6300.
    static func nominal(_ index: Int) -> Double { names[min(max(index, 0), count - 1)] }

    static func edges(_ index: Int) -> ClosedRange<Double> {
        let middle = Double(index - 17) / 10
        return 1_000 * pow(10, middle - 0.05)...1_000 * pow(10, middle + 0.05)
    }

    static func index(of hz: Double) -> Int {
        min(max(Int((10 * log10(max(hz, 1) / 1_000)).rounded()) + 17, 0), count - 1)
    }

    /// 0...1 along an axis on which every band is equally wide.
    static func position(_ hz: Double) -> Double { (10 * log10(max(hz, 1) / 1_000) + 17.5) / Double(count) }
    static func hz(_ position: Double) -> Double { 1_000 * pow(10, (position * Double(count) - 17.5) / 10) }
}
