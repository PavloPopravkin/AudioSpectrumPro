//  AppSection.swift
//  AudioSpectrumPro

import SwiftUI

/// The five tabs.
enum AppSection: String, CaseIterable, Identifiable {
    case spectrum, levels, room, tuner, generator

    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .spectrum:  return "waveform.path.ecg"
        case .levels:    return "gauge.with.dots.needle.bottom.50percent"
        case .room:      return "building.columns"
        case .tuner:     return "tuningfork"
        case .generator: return "waveform"
        }
    }

    func title(_ l10n: L10n) -> String {
        switch self {
        case .spectrum:  return l10n.app.tabSpectrum
        case .levels:    return l10n.app.tabLevels
        case .room:      return l10n.app.tabRoom
        case .tuner:     return l10n.app.tabTuner
        case .generator: return l10n.app.tabGenerator
        }
    }

    /// The generator works without a microphone, so opening it must not ask for one.
    var needsMicrophone: Bool { self != .generator }

    /// Route names in the usage statistics, the same as in version 1 so that the two can be compared.
    var route: String {
        switch self {
        case .levels: return "/loudness"
        case .room:   return "/rt60"
        default:      return "/\(rawValue)"
        }
    }
}
