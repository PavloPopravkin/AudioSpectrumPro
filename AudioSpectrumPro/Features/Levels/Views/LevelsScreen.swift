//  LevelsScreen.swift
//  AudioSpectrumPro

import SwiftUI

enum LevelsMode: String, CaseIterable, Identifiable {
    case level, loudness, file

    var id: String { rawValue }

    func title(_ l10n: L10n) -> String {
        switch self {
        case .level:    return l10n.levels.modeLevel
        case .loudness: return l10n.levels.modeLoudness
        case .file:     return l10n.levels.modeFile
        }
    }
}

struct LevelsScreen: View {
    @EnvironmentObject private var model: LevelsModel
    @Environment(\.l10n) private var l10n
    @Environment(\.verticalSizeClass) private var height
    @AppStorage("levels_mode") private var mode: LevelsMode = .level

    var body: some View {
        VStack(spacing: 0) {
            // A phone on its side has no height to give away: there the switch takes the place of the title.
            if height != .compact {
                modePicker.frame(maxWidth: 480).padding(.horizontal, Space.edge).padding(.vertical, Space.s)
            }
            switch mode {
            case .level:    MicrophoneGate { SoundLevelView(session: model.level, calibration: model.level.calibration) }
            case .loudness: MicrophoneGate { LoudnessView(session: model.loudness) }
            case .file:     FileView(session: model.file)
            }
        }
        .toolbar {
            if height == .compact { ToolbarItem(placement: .principal) { modePicker.frame(width: 360) } }
            ToolbarItem(placement: .navigationBarTrailing) { HelpButton(title: l10n.levels.helpTitle, topics: topics) }
        }
        .onChange(of: mode) { Analytics.shared.event("levels_mode", ["mode": $0.rawValue]) }
        .onAppear {
            guard let state = DemoSignal.state else { return }
            mode = LevelsMode(rawValue: state) ?? .level
        }
    }

    private var modePicker: some View {
        Picker(l10n.app.tabLevels, selection: $mode) {
            ForEach(LevelsMode.allCases) { Text($0.title(l10n)).tag($0) }
        }
        .pickerStyle(.segmented)
    }

    private var topics: [(symbol: String, title: String, text: String)] {
        let texts = l10n.levels
        let level = [("ear", texts.helpWeightingTitle, texts.helpWeightingText),
                     ("timer", texts.helpSpeedTitle, texts.helpSpeedText),
                     ("scope", texts.helpAccuracyTitle, texts.helpAccuracyText),
                     ("clock.badge.checkmark", texts.helpSafeTitle, texts.helpSafeText)]
        let loudness = [("waveform", texts.helpLoudnessTitle, texts.helpLoudnessText),
                        ("target", texts.helpTargetsTitle, texts.helpTargetsText),
                        ("arrow.up.to.line", texts.helpPeakTitle, texts.helpPeakText)]
        return (mode == .level ? level : loudness).map { (symbol: $0.0, title: $0.1, text: $0.2) }
    }
}
