//  RoomTarget.swift
//  AudioSpectrumPro

import Foundation

/// What a reverberation time is good for when nothing else is known about the room.
enum RoomCharacter: CaseIterable {
    case studio, speech, stage, music, concert, boomy

    init(seconds: Double) {
        switch seconds {
        case ..<0.3: self = .studio
        case ..<0.6: self = .speech
        case ..<1.0: self = .stage
        case ..<1.6: self = .music
        case ..<2.5: self = .concert
        default:     self = .boomy
        }
    }
}

/// The time a room of a given size should have. DIN 18041:2016, groups A1 to A3; ITU-R BS.1116-3 for listening rooms.
enum RoomUse: String, CaseIterable, Identifiable {
    case speech, lessons, music, listening
    var id: String { rawValue }

    /// Cubic metres for which the rule is made.
    var volumes: ClosedRange<Double> {
        switch self {
        case .speech:    return 50...5_000
        case .lessons:   return 30...5_000
        case .music:     return 30...1_000
        case .listening: return 30...300
        }
    }

    func seconds(volume: Double) -> Double {
        switch self {
        case .speech:    return 0.37 * log10(volume) - 0.14
        case .lessons:   return 0.32 * log10(volume) - 0.17
        case .music:     return 0.45 * log10(volume) + 0.07
        case .listening: return 0.25 * cbrt(volume / 100)
        }
    }

    /// DIN allows 20 % in the middle bands, ITU-R 0.05 s.
    func range(volume: Double) -> ClosedRange<Double> {
        let seconds = seconds(volume: volume)
        let margin = self == .listening ? 0.05 : 0.2 * seconds
        return seconds - margin...seconds + margin
    }
}

enum Sabine {
    /// Square metres of fully absorbing surface that bring a room from one time to another: A = 0.163·V/T.
    static func absorption(volume: Double, from now: Double, to goal: Double) -> Double {
        0.163 * volume * (1 / goal - 1 / now)
    }
}
