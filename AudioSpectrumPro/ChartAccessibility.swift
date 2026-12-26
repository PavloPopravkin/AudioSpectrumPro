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
        chartExtrema(samples, unit: "") { amplitude in
            // Preserve quiet signals without reading extra digits at normal levels.
            if amplitude != 0 && abs(amplitude) < 0.01 {
                return amplitude.formatted(.number.precision(.significantDigits(2)))
            }
            let value: Float = amplitude == 0 ? 0 : amplitude
            return value.formatted(.number.precision(.fractionLength(2)))
        }
    }

    func historyValue(_ history: [Float]) -> String {
        chartExtrema(history, unit: " LUFS") { level in
            level.formatted(.number.precision(.fractionLength(1)))
        }
    }

    private func chartExtrema(_ values: [Float], unit: String, format: (Float) -> String) -> String {
        guard let low = values.min(), let high = values.max() else { return noChartData }
        let minimum = format(low)
        let maximum = format(high)
        return (minimum == maximum ? minimum : chartRange(minimum, maximum)) + unit
    }

    func decayValue(t20: Float) -> String {
        let duration = t20.formatted(.number.precision(.fractionLength(2)))
        return "\(chartRange("−5 dB", "−25 dB")), \(duration) s"
    }
}
