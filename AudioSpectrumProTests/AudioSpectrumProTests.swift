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
            XCTAssertEqual(guitar.map { $0.displayName(l10n: strings) },
                           [strings.tuningStandard, "Drop D", "Open G", "DADGAD"])
            XCTAssertEqual(bass.map { $0.displayName(l10n: strings) },
                           [strings.tuningFourString, strings.tuningFiveString])
            XCTAssertNotEqual(strings.tuningFourString, strings.tuningFiveString)
        }
        XCTAssertEqual(guitar.first?.displayName(l10n: .russian), "Стандартный")
        XCTAssertEqual(bass.map { $0.displayName(l10n: .russian) }, ["4 струны", "5 струн"])
        XCTAssertEqual(bass.map { $0.displayName(l10n: .english) }, ["4-String", "5-String"])
    }
}
