//  AppSettings.swift
//  AudioSpectrumPro

import SwiftUI

/// Choices that touch more than one screen. A screen keeps its own smaller choices in its own `@AppStorage`.
@MainActor
final class AppSettings: ObservableObject {
    // Both keys and their values are those of version 1, so an update keeps what the person chose.
    /// Empty = the language of the phone.
    @AppStorage("app_language") private var storedLanguage = ""
    @AppStorage("app_color_scheme") private var storedTheme = Theme.system.rawValue
    /// Concert pitch, shared by the tuner, note names on the spectrum and the generator.
    @AppStorage("tuner_reference_a4") private var storedA4 = 440.0

    @Published private(set) var l10n: L10n

    init() {
        l10n = L10n(code: "en")
        l10n = L10n(code: resolvedLanguage)
    }

    /// "" = follow the phone.
    var language: String {
        get { L10n.available.contains(storedLanguage) ? storedLanguage : "" }
        set { storedLanguage = newValue; l10n = L10n(code: resolvedLanguage) }
    }

    var theme: Theme {
        get { Theme(rawValue: storedTheme) ?? .system }
        set { objectWillChange.send(); storedTheme = newValue.rawValue }
    }

    var a4: Double {
        get { min(max(storedA4, 400), 480) }
        set { objectWillChange.send(); storedA4 = newValue }
    }

    private var resolvedLanguage: String {
        if !language.isEmpty { return language }
        let system = Bundle.main.preferredLocalizations.first ?? "en"
        return L10n.available.contains(system) ? system : "en"
    }
}
