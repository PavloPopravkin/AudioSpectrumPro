//
//  AudioSpectrumProUITests.swift
//  AudioSpectrumProUITests
//
//  Created by Dmitry Popravkin on 11.04.2026.
//

import XCTest

final class AudioSpectrumProUITests: XCTestCase {

    override func setUpWithError() throws {
        // Put setup code here. This method is called before the invocation of each test method in the class.

        // In UI tests it is usually best to stop immediately when a failure occurs.
        continueAfterFailure = false

        // In UI tests it’s important to set the initial state - such as interface orientation - required for your tests before they run. The setUp method is a good place to do this.
    }

    override func tearDownWithError() throws {
        // Put teardown code here. This method is called after the invocation of each test method in the class.
    }

    func testSweepContinuesAcrossTabsAndCanBeStoppedFromRT60() {
        let app = XCUIApplication()
        app.launchArguments = ["-analytics_opt_out", "YES"]
        app.launch()
        app.buttons["mode.generator"].tap()
        app.buttons["signal.sweep"].tap()
        let duration = app.sliders["generator.duration"]
        duration.adjust(toNormalizedSliderPosition: 0.8)
        let chosen = duration.normalizedSliderPosition
        XCTAssertGreaterThan(chosen, 0.5)
        let toggle = app.buttons["generator.toggle"]
        let playLabel = toggle.label
        toggle.tap()
        XCTAssertNotEqual(toggle.label, playLabel)
        app.buttons["mode.rt60"].tap()
        let stop = app.buttons["generator.stop"]
        XCTAssertTrue(stop.waitForExistence(timeout: 3))
        stop.tap()
        let removed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: stop)
        wait(for: [removed], timeout: 3)
        app.buttons["mode.generator"].tap()
        XCTAssertTrue(duration.waitForExistence(timeout: 3))
        XCTAssertEqual(duration.normalizedSliderPosition, chosen, accuracy: 0.01)
        XCTAssertEqual(toggle.label, playLabel)
    }

    func testModeTabsGrowWithDynamicType() {
        let app = XCUIApplication()
        func tabHeight(_ category: String) -> CGFloat {
            app.launchArguments = ["-analytics_opt_out", "YES", "-UIPreferredContentSizeCategoryName", category]
            app.launch()
            let tab = app.buttons["mode.spectrum"]
            XCTAssertTrue(tab.waitForExistence(timeout: 3))
            return tab.frame.height
        }

        let standard = tabHeight("UICTContentSizeCategoryL")
        app.terminate()
        let enlarged = tabHeight("UICTContentSizeCategoryAccessibilityXXXL")
        XCTAssertGreaterThan(enlarged, standard)
    }

    func testExample() throws {
        // UI tests must launch the application that they test.
        let app = XCUIApplication()
        app.launch()

        // Use XCTAssert and related functions to verify your tests produce the correct results.
    }

    func testLaunchPerformance() throws {
        if #available(macOS 10.15, iOS 13.0, tvOS 13.0, watchOS 7.0, *) {
            // This measures how long it takes to launch your application.
            measure(metrics: [XCTApplicationLaunchMetric()]) {
                XCUIApplication().launch()
            }
        }
    }
}
