//  RoomTargetView.swift
//  AudioSpectrumPro

import SwiftUI

/// Which reverberation time a room of this size should have, and how far the measured one is from it.
struct RoomTargetView: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dismiss) private var dismiss
    let measured: Double?

    // Metres, whatever unit is shown.
    @AppStorage("room_length") private var length = 12.0
    @AppStorage("room_width") private var width = 8.0
    @AppStorage("room_height") private var height = 3.5
    @AppStorage("room_use") private var use = RoomUse.speech
    @FocusState private var isTyping: Bool

    private let usesFeet = Locale.current.measurementSystem == .us
    private var volume: Double { length * width * height }
    private var metresPerUnit: Double { usesFeet ? 0.3048 : 1 }
    private var unit: String { usesFeet ? l10n.room.unitFoot : l10n.room.unitMetre }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.l) {
                    Picker(l10n.room.targetUse, selection: $use) {
                        ForEach(RoomUse.allCases) { Text(title($0)).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: Space.m) { fields }
                        VStack(spacing: Space.m) { fields }
                    }
                    if use.volumes.contains(volume) { answer } else { outside }
                    Text(l10n.room.targetSource).font(.footnote).foregroundStyle(palette.secondary)
                }
                .padding(Space.edge)
                .frame(maxWidth: 640)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background)
            .navigationTitle(l10n.room.target)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(l10n.app.done) { dismiss() } } }
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) { Spacer(); Button(l10n.app.done) { isTyping = false } }
            }
        }
        .presentationDetents([.medium, .large])
    }

    @ViewBuilder private var fields: some View {
        field(l10n.room.length, $length)
        field(l10n.room.width, $width)
        field(l10n.room.height, $height)
    }

    private func field(_ title: String, _ metres: Binding<Double>) -> some View {
        let shown = Binding { metres.wrappedValue / metresPerUnit } set: { metres.wrappedValue = max(0, $0 * metresPerUnit) }
        return VStack(alignment: .leading, spacing: Space.xs) {
            Text(title).font(.footnote).foregroundStyle(palette.secondary)
            HStack(spacing: Space.xs) {
                // In the format of the phone and not of the app: its number keys have only that decimal sign.
                TextField(title, value: shown, format: .number.precision(.fractionLength(0...1)).grouping(.never))
                    .keyboardType(.decimalPad)
                    .focused($isTyping)
                    .font(.body.monospacedDigit())
                    .foregroundStyle(palette.ink)
                Text(unit).font(.body).foregroundStyle(palette.secondary)
            }
            .padding(.horizontal, Space.m)
            .frame(minWidth: 90, minHeight: 44)
            .background(palette.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private var answer: some View {
        let range = use.range(volume: volume)
        return VStack(alignment: .leading, spacing: Space.s) {
            VStack(alignment: .leading, spacing: 0) {
                Text(l10n.room.targetTime).font(.footnote).foregroundStyle(palette.secondary)
                Readout(value: l10n.fmt.number(use.seconds(volume: volume), digits: 2), unit: l10n.app.unitSeconds, size: 44)
            }
            Text(l10n.room.targetRange(l10n.fmt.seconds(range.lowerBound), l10n.fmt.seconds(range.upperBound)))
                .font(.subheadline).foregroundStyle(palette.secondary)
            if let measured {
                Text(verdict(measured, range)).font(.body).foregroundStyle(palette.ink).padding(.top, Space.xs)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func verdict(_ measured: Double, _ range: ClosedRange<Double>) -> String {
        if range.contains(measured) { return l10n.room.targetHit(l10n.fmt.seconds(measured)) }
        guard measured > range.upperBound else { return l10n.room.targetShort(l10n.fmt.seconds(measured)) }
        let area = Sabine.absorption(volume: volume, from: measured, to: use.seconds(volume: volume)) / (metresPerUnit * metresPerUnit)
        return l10n.room.targetLong(l10n.fmt.seconds(measured), "\(l10n.fmt.number(area)) \(unit)²")
    }

    private var outside: some View {
        func text(_ volume: Double) -> String { "\(l10n.fmt.number(volume / pow(metresPerUnit, 3))) \(unit)³" }
        return Notice(text: l10n.room.targetOutside(text(use.volumes.lowerBound), text(use.volumes.upperBound)))
    }

    private func title(_ use: RoomUse) -> String {
        switch use {
        case .speech:    return l10n.room.useSpeech
        case .lessons:   return l10n.room.useLessons
        case .music:     return l10n.room.useMusic
        case .listening: return l10n.room.useListening
        }
    }
}
