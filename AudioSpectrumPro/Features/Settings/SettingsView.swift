//  SettingsView.swift
//  AudioSpectrumPro

import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dismiss) private var dismiss
    @AppStorage(Analytics.optOutKey) private var isOptedOut = false

    private static let site = URL(string: "https://audiospectrum.croscor.com")!
    private static let review = URL(string: "https://apps.apple.com/app/id6780856025?action=write-review")!

    var body: some View {
        NavigationStack {
            List {
                Group {
                    Section {
                        NavigationLink { LanguageList() } label: {
                            LabeledContent(l10n.app.language, value: settings.language.isEmpty ? l10n.app.languageSystem
                                                                                               : L10n.name(of: settings.language))
                        }
                        Picker(l10n.app.theme, selection: Binding(get: { settings.theme }, set: { settings.theme = $0 })) {
                            ForEach(Theme.allCases) { Text(name(of: $0)).tag($0) }
                        }
                    } footer: {
                        Text(l10n.app.themeStageNote)
                    }
                    Section {
                        Toggle(l10n.app.statistics, isOn: Binding(get: { !isOptedOut }, set: { isOptedOut = !$0 }))
                            .toggleStyle(.square)
                    } footer: {
                        Text(l10n.app.statisticsNote)
                    }
                    Section {
                        Link(l10n.app.rate, destination: Self.review)
                        ShareLink(item: Self.site) { Text(l10n.app.recommend) }
                        Link(l10n.app.support, destination: Self.site.appendingPathComponent("support"))
                        Link(l10n.app.privacyPolicy, destination: Self.site.appendingPathComponent("privacy"))
                    } footer: {
                        Text(verbatim: "Audio Spectrum Pro \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")")
                    }
                }
                .listRowBackground(palette.surface)
                .listSectionSeparator(.hidden)
            }
            .foregroundStyle(palette.ink)
            .listStyle(.grouped)
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .screenTitle(l10n.app.settings)
            .toolbar { DoneItem(title: l10n.app.done) { dismiss() } }
        }
        .inSheet()
    }

    private func name(of theme: Theme) -> String {
        switch theme {
        case .system: return l10n.app.themeSystem
        case .light:  return l10n.app.themeLight
        case .dark:   return l10n.app.themeDark
        case .stage:  return l10n.app.themeStage
        }
    }
}

private struct LanguageList: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @State private var search = ""

    var body: some View {
        List {
            if search.isEmpty { row("", l10n.app.languageSystem) }
            ForEach(L10n.available.filter(matches), id: \.self) { row($0, L10n.name(of: $0)) }
        }
        .listStyle(.grouped)
        .scrollContentBackground(.hidden)
        .background(palette.background.ignoresSafeArea())
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always))
        .screenTitle(l10n.app.language)
    }

    /// Finds a language by its own name and by its name in the current language.
    private func matches(_ code: String) -> Bool {
        search.isEmpty || L10n.name(of: code).localizedCaseInsensitiveContains(search)
            || (Locale(identifier: l10n.code).localizedString(forIdentifier: code) ?? "").localizedCaseInsensitiveContains(search)
    }

    private func row(_ code: String, _ name: String) -> some View {
        Button {
            guard settings.language != code else { return }
            settings.language = code
            Analytics.shared.event("language", ["code": code.isEmpty ? "system" : code])
        } label: {
            HStack {
                Text(name).foregroundStyle(palette.ink)
                Spacer()
                if settings.language == code { Image(systemName: "checkmark").foregroundStyle(palette.accent) }
            }
        }
        .accessibilityAddTraits(settings.language == code ? .isSelected : [])
        .listRowBackground(palette.surface)
    }
}
