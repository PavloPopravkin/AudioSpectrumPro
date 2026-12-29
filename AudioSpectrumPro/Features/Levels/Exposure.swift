//  Exposure.swift
//  AudioSpectrumPro

import Foundation

/// How long a day a level is safe by the NIOSH recommendation: 85 dBA for 8 hours, half the time for every 3 dB more.
enum Exposure {
    /// Below this the time is longer than a day.
    static let concern = 80.0
    static let limit = 85.0

    static func safeTime(at dBA: Double) -> TimeInterval { 8 * 3_600 / pow(2, (dBA - limit) / 3) }

    /// Rounded down to a time people say: hours, half hours, five minutes, minutes, ten seconds, seconds.
    static func spoken(_ time: TimeInterval) -> TimeInterval {
        let step: Double
        switch time {
        case 7_200...: step = 3_600
        case 3_600...: step = 1_800
        case 600...:   step = 300
        case 60...:    step = 60
        case 10...:    step = 10
        default:       step = 1
        }
        return min(max((time / step + 1e-9).rounded(.down) * step, 1), 24 * 3_600)
    }
}

/// A familiar place that is about as loud. Levels are A-weighted.
enum Surroundings: CaseIterable {
    case bedroom, library, office, conversation, restaurant, street, mower, concert, siren

    /// Upper end in dBA.
    private var ceiling: Double {
        switch self {
        case .bedroom:      return 35
        case .library:      return 45
        case .office:       return 55
        case .conversation: return 65
        case .restaurant:   return 75
        case .street:       return 85
        case .mower:        return 95
        case .concert:      return 108
        case .siren:        return .infinity
        }
    }

    init(dBA: Double) { self = Self.allCases.first { dBA < $0.ceiling } ?? .siren }

    func text(_ l10n: L10n) -> String {
        switch self {
        case .bedroom:      return l10n.levels.likeBedroom
        case .library:      return l10n.levels.likeLibrary
        case .office:       return l10n.levels.likeOffice
        case .conversation: return l10n.levels.likeConversation
        case .restaurant:   return l10n.levels.likeRestaurant
        case .street:       return l10n.levels.likeStreet
        case .mower:        return l10n.levels.likeMower
        case .concert:      return l10n.levels.likeConcert
        case .siren:        return l10n.levels.likeSiren
        }
    }
}

/// Follows a level in whole decibels and ignores small movements, so that words chosen by it do not jump back and forth.
/// It rises sooner than it falls: a safe time must not be based on a level that has already been passed.
struct SteadyLevel {
    private(set) var value: Double?

    mutating func follow(_ level: Double) {
        if let value, (value - 1.5...value + 0.5).contains(level) { return }
        value = level.rounded()
    }

    mutating func forget() { value = nil }
}
