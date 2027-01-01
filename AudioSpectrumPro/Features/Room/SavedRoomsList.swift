//  SavedRoomsList.swift
//  AudioSpectrumPro

import SwiftUI

/// All saved rooms: a tap opens one, a swipe deletes it.
struct SavedRoomsList: View {
    @EnvironmentObject private var model: RoomModel
    @EnvironmentObject private var store: RoomStore
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let open: (SavedRoom) -> Void

    var body: some View {
        if store.rooms.isEmpty {
            Text(l10n.room.savedEmpty).font(.body).foregroundStyle(palette.secondary)
                .padding(Space.edge)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        } else {
            List {
                ForEach(store.rooms) { room in
                    Button { open(room) } label: { row(room) }
                        .listRowBackground(room == model.opened ? palette.raised : palette.surface)
                }
                .onDelete { places in places.map { store.rooms[$0] }.forEach(model.delete) }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .alert(l10n.room.deleteFailed, isPresented: $model.isDeleteFailed) { Button(l10n.app.done) {} }
        }
    }

    private func row(_ room: SavedRoom) -> some View {
        HStack(spacing: Space.m) {
            VStack(alignment: .leading, spacing: 2) {
                Text(room.name).font(.body.weight(.medium)).foregroundStyle(palette.ink)
                Text(l10n.fmt.date(room.measurement.date)).font(.footnote).foregroundStyle(palette.secondary)
            }
            Spacer(minLength: 0)
            Readout(value: l10n.fmt.number(room.measurement.seconds ?? .nan, digits: 2), unit: l10n.app.unitSeconds, size: 28)
                .fixedSize()
        }
        .frame(minHeight: 44)
        .accessibilityElement(children: .combine)
    }
}
