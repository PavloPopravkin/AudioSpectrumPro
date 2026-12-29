//  SpectrumLine.swift
//  AudioSpectrumPro

import Accelerate

/// One narrowband curve from 20 Hz to 20 kHz in dB, 0 dB = a full-scale sine.
///
/// A short transform collects four times as much noise per bin as a long one, 6 dB. A hard switch would draw a step, so
/// both are mixed over two octaves around 250 Hz. A tone has the same height in both and keeps it.
final class SpectrumLine {
    static let columns = 640

    /// Centre frequencies of `points`: bins of the long transform up to 500 Hz, of the short one above.
    let frequencies: [Double]
    private(set) var points: [Float]
    /// The curve on the logarithmic axis of `FrequencyScale`, one value per column.
    private(set) var values: [Float]

    private struct Column {
        /// Place of the centre between `points[index]` and the next one.
        let index: Int
        let fraction: Float
        /// Points that fall inside the column.
        let inside: Range<Int>
    }

    private struct Blend {
        let index: Int
        let fraction: Float
        let share: Float
    }

    private let columns: [Column]
    /// For every point of the long transform: where it lies in the short one and how much of that one it takes.
    private let blends: [Blend]
    private let firstShortBin: Int
    private var longLevels: [Float]
    private var shortLevels: [Float]
    private var summits: [Float]

    init(analyzer: SpectrumAnalyzer) {
        let longStep = analyzer.longStep, shortStep = analyzer.shortStep
        let blend = SpectrumAnalyzer.blend
        let longCount = Int(blend.upperBound / longStep)
        firstShortBin = Int((Double(longCount) * longStep / shortStep).rounded(.down)) + 1
        let lastShortBin = min(Int(FrequencyScale.high * 1.02 / shortStep), SpectrumAnalyzer.shortSize / 2 - 1)
        let frequencies = (1...longCount).map { Double($0) * longStep } + (firstShortBin...lastShortBin).map { Double($0) * shortStep }
        self.frequencies = frequencies

        blends = (1...longCount).map { bin in
            let hz = Double(bin) * longStep
            let place = hz / shortStep
            let way = min(max(log2(hz / blend.lowerBound) / log2(blend.upperBound / blend.lowerBound), 0), 1)
            return Blend(index: Int(place), fraction: Float(place - place.rounded(.down)), share: Float(way * way * (3 - 2 * way)))
        }

        let last = Double(Self.columns - 1)
        var next = 0
        columns = (0..<Self.columns).map { column in
            let low = FrequencyScale.hz((Double(column) - 0.5) / last), high = FrequencyScale.hz((Double(column) + 0.5) / last)
            let centre = FrequencyScale.hz(Double(column) / last)
            while next < frequencies.count && frequencies[next] < low { next += 1 }
            var end = next
            while end < frequencies.count && frequencies[end] < high { end += 1 }
            var index = next
            while index > 0 && (index >= frequencies.count || frequencies[index] > centre) { index -= 1 }
            index = min(index, frequencies.count - 2)
            let fraction = (centre - frequencies[index]) / (frequencies[index + 1] - frequencies[index])
            return Column(index: index, fraction: Float(min(max(fraction, 0), 1)), inside: next..<end)
        }

        points = [Float](repeating: Decibel.silence, count: frequencies.count)
        summits = points
        values = [Float](repeating: Decibel.silence, count: Self.columns)
        longLevels = [Float](repeating: Decibel.silence, count: analyzer.fast.long.count)
        shortLevels = [Float](repeating: Decibel.silence, count: analyzer.fast.short.count)
    }

    func update(from average: AveragedPower) {
        Decibel.convert(average.long, into: &longLevels)
        Decibel.convert(average.short, into: &shortLevels)
        join()
        raiseSummits()
        for (index, column) in columns.enumerated() {
            var level = Self.cubic(points, column.index, column.fraction)
            // The highest point in reach of the column, so that a tone never falls between two columns.
            for point in column.inside where summits[point] > level { level = summits[point] }
            values[index] = level
        }
    }

    /// The exact top of the curve at the local maximum `index`.
    func summit(at index: Int) -> (hz: Double, level: Float) {
        guard index > 0, index < points.count - 1 else { return (frequencies[index], points[index]) }
        let left = frequencies[index - 1] - frequencies[index], right = frequencies[index + 1] - frequencies[index]
        let a = Double(points[index - 1] - points[index]), b = Double(points[index + 1] - points[index])
        // Parabola y = p x^2 + q x through the point and both neighbours, which may be unequally far.
        let p = (a / left - b / right) / (left - right)
        let q = a / left - p * left
        guard p < 0 else { return (frequencies[index], points[index]) }
        let x = min(max(-q / (2 * p), left), right)
        return (frequencies[index] + x, points[index] + Float((p * x + q) * x))
    }

    func isSummit(_ index: Int) -> Bool {
        index > 0 && index < points.count - 1 && points[index] > points[index - 1] && points[index] >= points[index + 1]
    }

    private func join() {
        for (index, blend) in blends.enumerated() {
            let long = longLevels[index + 1]
            points[index] = blend.share == 0 ? long
                : long + blend.share * (Self.cubic(shortLevels, blend.index, blend.fraction) - long)
        }
        let start = blends.count
        for index in start..<points.count { points[index] = shortLevels[index - start + firstShortBin] }
    }

    /// A tone between two bins reads up to 1.4 dB low in both; the parabola through its top brings that back.
    private func raiseSummits() {
        for index in points.indices { summits[index] = isSummit(index) ? summit(at: index).level : points[index] }
    }

    /// Catmull-Rom between `index` and `index + 1`.
    private static func cubic(_ values: [Float], _ index: Int, _ t: Float) -> Float {
        let b = values[index], c = values[min(index + 1, values.count - 1)]
        let a = values[max(index - 1, 0)], d = values[min(index + 2, values.count - 1)]
        return b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)))
    }
}
