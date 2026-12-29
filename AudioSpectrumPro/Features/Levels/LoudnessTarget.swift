//  LoudnessTarget.swift
//  AudioSpectrumPro

import Foundation

/// Integrated loudness that a place of publication asks for.
enum LoudnessTarget: Int, CaseIterable, Identifiable {
    case streaming = -14
    case podcast = -16
    case europe = -23
    case america = -24

    /// Encoders overshoot, so every service asks to stay under this, dBTP.
    static let peakLimit = -1.0

    var id: Int { rawValue }
    var lufs: Double { Double(rawValue) }

    func name(_ l10n: L10n) -> String {
        switch self {
        case .streaming: return l10n.levels.targetStreaming
        case .podcast:   return l10n.levels.targetPodcast
        case .europe:    return l10n.levels.targetEurope
        case .america:   return l10n.levels.targetAmerica
        }
    }

    /// Positive = louder than the target. Rounded to what is shown, so that words and numbers agree.
    func distance(from loudness: Double) -> Double { ((loudness - lufs) * 10).rounded() / 10 }

    /// What playing at this target does to a finished file.
    enum Adjustment: Equatable {
        case none
        case down(Double)
        case up(Double)
        /// There is room for this much only: then the peaks are at the limit.
        case upToPeak(Double)
        /// Too quiet, and the peaks are at the limit already.
        case noRoom
    }

    func adjustment(integrated: Double, truePeak: Double) -> Adjustment {
        let gain = -distance(from: integrated)
        if gain == 0 { return .none }
        if gain < 0 { return .down(-gain) }
        let room = ((Self.peakLimit - truePeak) * 10).rounded(.down) / 10
        if room >= gain { return .up(gain) }
        return room > 0 ? .upToPeak(room) : .noRoom
    }
}
