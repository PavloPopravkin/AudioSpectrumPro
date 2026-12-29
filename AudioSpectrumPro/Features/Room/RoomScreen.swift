//  RoomScreen.swift
//  AudioSpectrumPro

import SwiftUI

struct RoomScreen: View {
    @EnvironmentObject private var model: RoomModel
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.horizontalSizeClass) private var horizontalSize
    @State private var isListOpen = false
    @State private var compared: SavedRoom?

    private var hasColumn: Bool { horizontalSize == .regular }

    var body: some View {
        HStack(spacing: 0) {
            content.frame(maxWidth: .infinity, maxHeight: .infinity)
            if hasColumn {
                VStack(alignment: .leading, spacing: 0) {
                    Text(l10n.room.savedRooms).font(.headline).foregroundStyle(palette.ink)
                        .padding(.horizontal, Space.edge).padding(.top, Space.edge)
                    SavedRoomsList { model.opened = $0 }
                }
                .frame(width: 320)
                .disabled(model.stage == .measuring)
            }
        }
        .environmentObject(model.store)
        .toolbar { tools }
        .sheet(isPresented: $isListOpen) { list }
        .onChange(of: model.opened) { _ in compared = nil }
        .whileListening(start: model.appear, stop: model.disappear)
        .onAppear { if DemoSignal.state == "history" && !hasColumn { isListOpen = true } }
    }

    @ViewBuilder private var content: some View {
        if let room = model.opened {
            RoomResultView(measurement: room.measurement, room: room, compared: $compared).id(room.id)
        } else {
            switch model.stage {
            case .ready, .measuring:
                MicrophoneGate { RoomMeasureView() }
            case .result(let measurement):
                RoomResultView(measurement: measurement, room: nil, compared: $compared)
            case .failed(let reason, let method):
                Message(symbol: "waveform.slash", title: l10n.room.failedTitle, text: text(reason, method),
                        action: (l10n.app.tryAgain, model.reset))
            }
        }
    }

    private func text(_ reason: RoomFailure, _ method: RoomMeasurement.Method) -> String {
        switch reason {
        case .notHeard:            return l10n.room.failedNotHeard
        case .tooQuiet(let band):  return l10n.reason(band) + "\n\n" + l10n.room.advice(method)
        case .notStraight:         return l10n.room.failedNotStraight
        }
    }

    private var list: some View {
        NavigationStack {
            SavedRoomsList { model.opened = $0; isListOpen = false }
                .background(palette.background)
                .navigationTitle(l10n.room.savedRooms)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(l10n.app.done) { isListOpen = false } } }
        }
        .environmentObject(model.store)
        .presentationDetents([.medium, .large])
        .inSheet()
    }

    // MARK: - Tools

    private var shown: RoomMeasurement? {
        if let opened = model.opened { return opened.measurement }
        if case .result(let measurement) = model.stage { return measurement }
        return nil
    }

    @ToolbarContentBuilder private var tools: some ToolbarContent {
        ToolbarItemGroup(placement: .navigationBarTrailing) {
            if let shown {
                ShareButton(title: "RT60", date: shown.date, screen: "room", extras: { [table(shown)].compactMap { $0 } }) {
                    RoomPicture(measurement: shown, room: model.opened, compared: compared)
                }
            }
            if !hasColumn && model.stage != .measuring {
                Button { isListOpen = true } label: { Image(systemName: "list.bullet") }
                    .accessibilityLabel(l10n.room.savedRooms)
            }
            HelpButton(title: l10n.room.title, topics: [
                ("timer", l10n.room.helpRt60Title, l10n.room.helpRt60),
                ("hand.raised", l10n.room.helpGoodTitle, l10n.room.helpGood),
                ("waveform", l10n.room.helpHowTitle, l10n.room.helpHow),
                ("chart.bar", l10n.room.helpBandsTitle, l10n.room.helpBands),
                ("text.quote", l10n.room.helpSentenceTitle, l10n.room.helpSentence),
                ("info.circle", l10n.room.helpLimitsTitle, l10n.room.helpLimits),
            ])
        }
    }

    private func table(_ measurement: RoomMeasurement) -> URL? {
        RoomTable.file(measurement, name: model.opened?.name ?? l10n.room.title)
    }
}
