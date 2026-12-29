//  LevelsFormat.swift
//  AudioSpectrumPro

import Foundation

extension L10n {
    private var numberLocale: Locale { Locale(identifier: code + "@numbers=latn") }

    /// "dBA"
    func unit(_ weighting: Weighting) -> String { app.unitDB + weighting.rawValue }

    func name(_ speed: TimeWeighting) -> String { speed == .fast ? levels.fast : levels.slow }

    /// A running time: 2:34, 1:02:34.
    func clock(_ seconds: Double) -> String {
        let pattern: Duration.TimeFormatStyle.Pattern = seconds < 3_600 ? .minuteSecond : .hourMinuteSecond
        return Duration.seconds(seconds.rounded(.down)).formatted(.time(pattern: pattern).locale(numberLocale))
    }

    /// A time in words: "2 hours", "15 minutes".
    func spokenTime(_ seconds: Double) -> String {
        Duration.seconds(seconds).formatted(
            .units(allowed: [.hours, .minutes, .seconds], width: .wide, maximumUnitCount: 2).locale(numberLocale))
    }

    func day(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(date: .abbreviated, time: .omitted).locale(numberLocale))
    }

    /// "2.3 LU above the target"
    func distance(_ distance: Double) -> String {
        let size = "\(fmt.number(abs(distance), digits: 1)) \(levels.unitLU)"
        return distance == 0 ? levels.onTarget : distance > 0 ? levels.aboveTarget(size) : levels.belowTarget(size)
    }

    func text(_ adjustment: LoudnessTarget.Adjustment) -> String {
        switch adjustment {
        case .none:               return levels.unchanged
        case .down(let gain):     return levels.turnedDown(fmt.db(gain))
        case .up(let gain):       return levels.turnedUp(fmt.db(gain))
        case .upToPeak(let gain): return levels.turnedUpToPeak(fmt.db(gain))
        case .noRoom:             return levels.noRoomToTurnUp
        }
    }
}
