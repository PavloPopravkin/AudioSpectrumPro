//
//  AudioSpectrumProTests.swift
//  AudioSpectrumProTests
//
//  Created by Dmitry Popravkin on 11.04.2026.
//

import XCTest

@testable import AudioSpectrumPro

final class AudioSpectrumProTests: XCTestCase {

    func testTuningLabelsFollowAppLanguage() {
        let guitar = TunerInstrument.guitar.tunings
        let bass = TunerInstrument.bass.tunings
        for language in Language.allCases {
            let strings = L10n.make(for: language)
            XCTAssertEqual(
                guitar.map { $0.displayName(l10n: strings) },
                [strings.tuningStandard, "Drop D", "Open G", "DADGAD"])
            XCTAssertEqual(
                bass.map { $0.displayName(l10n: strings) },
                [strings.tuningFourString, strings.tuningFiveString])
            XCTAssertNotEqual(strings.tuningFourString, strings.tuningFiveString)
        }
        XCTAssertEqual(guitar.first?.displayName(l10n: .russian), "Стандартный")
        XCTAssertEqual(bass.map { $0.displayName(l10n: .russian) }, ["4 струны", "5 струн"])
        XCTAssertEqual(bass.map { $0.displayName(l10n: .english) }, ["4-String", "5-String"])
    }

    func testChartValuesFollowAppLanguage() {
        for language in Language.allCases {
            let strings = L10n.make(for: language)
            XCTAssertEqual(strings.spectrumValue([]), strings.noPeaks)
            XCTAssertEqual(strings.historyValue([]), strings.noChartData)
            XCTAssertEqual(strings.waveformValue([]), strings.noChartData)
            let range = strings.chartRange("LOW", "HIGH")
            XCTAssertTrue(range.contains("LOW") && range.contains("HIGH"))
        }
        XCTAssertEqual(L10n.russian.spectrumValue([]), "Нет пиков")
        XCTAssertEqual(L10n.ukrainian.historyValue([]), "Немає даних")
    }

    func testQuietWaveformPreservesBothSidesOfZero() {
        let low: Float = -0.0021
        let high: Float = 0.0034
        XCTAssertEqual(
            L10n.russian.waveformValue([high, 0, low]),
            "от \(low.formatted()) до \(high.formatted())")
        XCTAssertEqual(L10n.english.waveformValue([-0.0, 0]), L10n.english.waveformValue([0, 0]))
    }

    func testChartValuesDescribeMeasurements() {
        let strings = L10n.english
        let peak = FrequencyPeak(frequency: 440, magnitude: -12, prominence: 20)
        let second = FrequencyPeak(frequency: 880, magnitude: -8, prominence: 10)
        let level = Float(-12).formatted(.number.precision(.fractionLength(1)))
        XCTAssertEqual(strings.spectrumValue([peak, second]), "Peak \(peak.frequencyLabel), \(level) dB")

        let low = Float(-25).formatted(.number.precision(.fractionLength(1)))
        XCTAssertEqual(strings.historyValue([-12, -25, -18]), "from \(low) to \(level) LUFS")
        XCTAssertEqual(strings.historyValue([-12, -12]), "\(level) LUFS")

        let half = Float(0.5).formatted(.number.precision(.fractionLength(2)))
        let zero = Float(0).formatted(.number.precision(.fractionLength(2)))
        XCTAssertEqual(strings.waveformValue([0.5, 0, 0.1]), "from \(zero) to \(half)")
        XCTAssertEqual(strings.decayValue(t20: 0.5), "from −5 dB to −25 dB, \(half) s")
    }
}
