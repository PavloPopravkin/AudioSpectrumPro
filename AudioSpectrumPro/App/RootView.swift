//  RootView.swift
//  AudioSpectrumPro

import SwiftUI

struct RootView: View {
    @EnvironmentObject private var settings: AppSettings
    @EnvironmentObject private var hub: AudioHub
    @Environment(\.colorScheme) private var systemScheme
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("last_section") private var section: AppSection = .spectrum
    @AppStorage("levels_mode") private var levelsMode: LevelsMode = .level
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
        .onChange(of: section) { listen(in: $0, levelsMode); Analytics.shared.screen($0.route) }
        .onChange(of: levelsMode) { listen(in: section, $0) }
        .task(id: Self.needsMicrophone(section, levelsMode)) { await restMicrophone() }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active: listen(in: section, levelsMode)
            case .background: hub.stopListening()
            default: break
            }
        }
        .onChange(of: hub.phase) { phase in
            keepAwake()
            if phase == .denied { Analytics.shared.event("microphone_denied") }
            if phase == .listening && !hasListened {
                hasListened = true
                Analytics.shared.event("analysis_start", ["mode": section.rawValue])
            }
        }
        .onChange(of: hub.isPlaying) { _ in keepAwake() }
        .task { Analytics.shared.screen(section.route); await DemoSignal.turnIfAsked() }
    }

    /// A phone that locks itself stops listening and falls silent.
    private func keepAwake() { UIApplication.shared.isIdleTimerDisabled = hub.phase == .listening || hub.isPlaying }

    /// A tab starts measuring by itself once the microphone is allowed: half of all visits are shorter than a minute.
    private func listen(in section: AppSection, _ mode: LevelsMode) {
        guard Self.needsMicrophone(section, mode), !AudioHub.isPermissionUndetermined, DemoSignal.state != "welcome" else { return }
        Task { await hub.startListening() }
    }

    /// Neither the generator nor the loudness of a file listens: opening them must not ask for the microphone.
    private static func needsMicrophone(_ section: AppSection, _ mode: LevelsMode) -> Bool {
        section != .generator && !(section == .levels && mode == .file)
    }

    /// Lets go of the microphone where nothing uses it. Not at once, so that a short look into another tab does not restart
    /// the engine, and not while something plays, because that would cut the sound.
    private func restMicrophone() async {
        guard !Self.needsMicrophone(section, levelsMode) else { return }
        repeat {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if Task.isCancelled { return }
        } while hub.isPlaying
        hub.stopListening()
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
        case .room:      RoomScreen()        // saved rooms can be read without it
        case .tuner:     MicrophoneGate { TunerScreen() }
        case .generator: GeneratorScreen()
        }
    }
}
