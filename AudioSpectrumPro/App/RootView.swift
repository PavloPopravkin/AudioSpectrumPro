//  RootView.swift
//  AudioSpectrumPro

import SwiftUI

struct RootView: View {
    @EnvironmentObject private var settings: AppSettings
    @EnvironmentObject private var hub: AudioHub
    @Environment(\.colorScheme) private var systemScheme
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("last_section") private var section: AppSection = .spectrum
    @State private var hasListened = false

    private var palette: Palette { .resolve(settings.theme, systemScheme) }

    var body: some View {
        TabView(selection: $section) {
            ForEach(AppSection.allCases) { section in
                NavigationStack { SectionHost(section: section) }
                    .tabItem { Label(section.title(settings.l10n), systemImage: section.symbol) }
                    .tag(section)
            }
        }
        .tint(palette.accent)
        .environment(\.palette, palette)
        .environment(\.l10n, settings.l10n)
        .environment(\.locale, Locale(identifier: settings.l10n.code))
        .environment(\.layoutDirection, settings.l10n.layoutDirection)
        .preferredColorScheme(settings.theme.colorScheme)
        .onChange(of: section) { listen(in: $0); Analytics.shared.screen($0.route) }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active: listen(in: section)
            case .background: hub.stopListening()
            default: break
            }
        }
        .onChange(of: hub.phase) { phase in
            UIApplication.shared.isIdleTimerDisabled = phase == .listening
            if phase == .denied { Analytics.shared.event("microphone_denied") }
            if phase == .listening && !hasListened {
                hasListened = true
                Analytics.shared.event("analysis_start", ["mode": section.rawValue])
            }
        }
        .task { Analytics.shared.screen(section.route); await DemoSignal.turnIfAsked() }
    }

    /// A tab starts measuring by itself once the microphone is allowed: half of all visits are shorter than a minute.
    private func listen(in section: AppSection) {
        guard section.needsMicrophone, !AudioHub.isPermissionUndetermined, DemoSignal.state != "welcome" else { return }
        Task { await hub.startListening() }
    }
}

/// Puts a screen into its navigation bar.
private struct SectionHost: View {
    @EnvironmentObject private var generator: GeneratorModel
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @State private var isSettingsOpen = DemoSignal.state == "settings"
    let section: AppSection

    var body: some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(section.title(l10n))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button { isSettingsOpen = true } label: { Image(systemName: "gearshape") }
                        .accessibilityLabel(l10n.app.settings)
                }
                ToolbarItem(placement: .navigationBarLeading) {
                    if generator.isOn && section != .generator {
                        Button { generator.stop() } label: { Image(systemName: "speaker.wave.2.fill") }
                            .accessibilityLabel(l10n.app.stopGenerator)
                    }
                }
            }
            .sheet(isPresented: $isSettingsOpen) { SettingsView() }
    }

    @ViewBuilder private var content: some View {
        switch section {
        case .spectrum:  MicrophoneGate { SpectrumScreen() }
        case .levels:    LevelsScreen()      // has a part that works without the microphone
        case .room:      MicrophoneGate { RoomScreen() }
        case .tuner:     MicrophoneGate { TunerScreen() }
        case .generator: GeneratorScreen()
        }
    }
}
