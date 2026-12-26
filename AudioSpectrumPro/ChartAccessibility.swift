//  ChartAccessibility.swift
//  AudioSpectrumPro

import Foundation

extension L10n {
    func spectrumValue(_ peaks: [FrequencyPeak]) -> String {
        // PeakDetector returns peaks in descending prominence order.
        guard let peak = peaks.first else { return noPeaks }
        let level = peak.magnitude.formatted(.number.precision(.fractionLength(1)))
        return "\(loudnessPeak) \(peak.frequencyLabel), \(level) dB"
    }

    func waveformValue(_ samples: [Float]) -> String {
        chartExtrema(samples, digits: 2, unit: "")
    }

    func historyValue(_ history: [Float]) -> String {
        chartExtrema(history, digits: 1, unit: " LUFS")
    }

    private func chartExtrema(_ values: [Float], digits: Int, unit: String) -> String {
        guard let low = values.min(), let high = values.max() else { return noChartData }
        let format = FloatingPointFormatStyle<Float>.number.precision(.fractionLength(digits))
        let minimum = low.formatted(format)
        let maximum = high.formatted(format)
        return (minimum == maximum ? minimum : chartRange(minimum, maximum)) + unit
    }

    func decayValue(t20: Float) -> String {
        let duration = t20.formatted(.number.precision(.fractionLength(2)))
        return "\(chartRange("−5 dB", "−25 dB")), \(duration) s"
    }
}
