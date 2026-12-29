//  MicrophoneGate.swift
//  AudioSpectrumPro

import SwiftUI

/// Stands in for a screen while there is no sound to work with: asks for the microphone or says what is wrong with it.
struct MicrophoneGate<Screen: View>: View {
    @EnvironmentObject private var hub: AudioHub
    @Environment(\.l10n) private var l10n
    @ViewBuilder let screen: Screen

    /// Whether the screen itself is shown.
    static func isOpen(_ phase: AudioHub.Phase) -> Bool {
        switch phase {
        case .denied, .failed: return false
        case .idle: return !asksFirst
        default: return true
        }
    }

    private static var asksFirst: Bool { AudioHub.isPermissionUndetermined || DemoSignal.state == "welcome" }

    var body: some View {
        Group {
            switch hub.phase {
            case .denied:
                Message(symbol: "mic.slash", title: l10n.app.micDeniedTitle, text: l10n.app.micDeniedText,
                        action: (l10n.app.openSettings, {
                            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                        }))
            case .failed:
                Message(symbol: "exclamationmark.triangle", title: l10n.app.micFailedTitle, text: l10n.app.micFailedText,
                        action: (l10n.app.tryAgain, { Task { await hub.startListening() } }))
            case .idle where Self.asksFirst:
                WelcomeView { Task { await hub.startListening() } }
            default:
                screen
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
