//  RoomResultView.swift
//  AudioSpectrumPro

import SwiftUI

/// A measured room: the time, what it is good for, the bands. `room` is set when it was saved.
struct RoomResultView: View {
    @EnvironmentObject private var model: RoomModel
    @EnvironmentObject private var store: RoomStore
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.verticalSizeClass) private var verticalSize
    let measurement: RoomMeasurement
    let room: SavedRoom?
    @Binding var compared: SavedRoom?

    @State private var isNaming = false
    @State private var name = ""
    @State private var isDecayOpen = DemoSignal.state == "saved"
    @State private var decayHz = 1_000.0
    @State private var isTargetOpen = false

    var body: some View {
        ScrollView {
            Group {
                if verticalSize == .compact {
                    HStack(alignment: .top, spacing: Space.xl) { RoomSummary(measurement: measurement, room: room); details }
                } else {
                    VStack(alignment: .leading, spacing: Space.xl) { RoomSummary(measurement: measurement, room: room); details }
                        .frame(maxWidth: 640)
                }
            }
            .padding(Space.edge)
            .frame(maxWidth: .infinity)
        }
        .safeAreaInset(edge: .bottom) { buttons }
        .alert(l10n.room.saveTitle, isPresented: $isNaming) {
            TextField(l10n.room.roomName, text: $name)
            Button(l10n.app.cancel, role: .cancel) {}
            Button(l10n.room.save) {
                let typed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                model.save(measurement, name: typed.isEmpty ? suggestedName : typed)
            }
        }
        .sheet(isPresented: $isTargetOpen) { RoomTargetView(measured: measurement.seconds).inSheet() }
        .onAppear {
            if DemoSignal.state == "target" { isTargetOpen = true }
            if DemoSignal.state == "saved" { compared = store.rooms.first { $0.id != room?.id } }
        }
    }

    // MARK: - Below the number

    private var details: some View {
        VStack(alignment: .leading, spacing: Space.l) {
            VStack(alignment: .leading, spacing: Space.m) {
                Text(l10n.room.perBand).font(.headline).foregroundStyle(palette.ink)
                if let compared { ComparisonLegend(name: room?.name ?? l10n.room.thisRoom, other: compared.name) }
                BandBars(measurement: measurement, other: compared?.measurement,
                         names: compared.map { (own: room?.name ?? l10n.room.thisRoom, other: $0.name) })
            }
            BandNotes(measurement: measurement)
            choices
            decay
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var choices: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Space.s) { compareMenu; targetButton }
            VStack(alignment: .leading, spacing: Space.s) { compareMenu; targetButton }
        }
    }

    @ViewBuilder private var compareMenu: some View {
        let others = store.rooms.filter { $0.id != room?.id }
        if !others.isEmpty {
            Menu {
                Picker(l10n.room.compare, selection: $compared) {
                    Text(l10n.room.compareNone).tag(SavedRoom?.none)
                    // Names can be equal, dates tell them apart.
                    ForEach(others) { Text(verbatim: "\($0.name) · \(l10n.fmt.date($0.measurement.date))").tag(SavedRoom?.some($0)) }
                }
            } label: {
                Label(l10n.room.compare, systemImage: "chart.bar.xaxis")
            }
            .buttonStyle(.quiet(isOn: compared != nil))
        }
    }

    private var targetButton: some View {
        Button { isTargetOpen = true } label: { Label(l10n.room.target, systemImage: "ruler") }.buttonStyle(.quiet)
    }

    @ViewBuilder private var decay: some View {
        let bands = measurement.bands.filter { $0.seconds != nil }
        if let band = bands.first(where: { $0.hz == decayHz }) ?? bands.first {
            DisclosureGroup(isExpanded: $isDecayOpen) {
                VStack(alignment: .leading, spacing: Space.m) {
                    Segments(l10n.room.decay, selection: $decayHz, choices: bands.map(\.hz)) { l10n.fmt.axis($0) }
                    .instrument()
                    DecayChart(band: band).frame(height: 200)
                    HStack(alignment: .top, spacing: Space.m) {
                        ValueTile(title: l10n.room.decayFrom, value: band.basis?.rawValue ?? Fmt.none)
                        ValueTile(title: l10n.room.decayRange, value: l10n.fmt.number(band.range), unit: l10n.app.unitDB)
                        ValueTile(title: l10n.room.decayBend, value: l10n.fmt.number(band.bend, digits: 1), unit: "‰")
                    }
                }
                .padding(.top, Space.m)
            } label: {
                Text(l10n.room.decay).font(.headline).foregroundStyle(palette.ink).frame(minHeight: 44)
            }
            .disclosureGroupStyle(PaletteDisclosure())
        }
    }

    // MARK: - Buttons

    private var suggestedName: String { store.freeName { l10n.room.suggestedName($0) } }

    @ViewBuilder private var mainButton: some View {
        if room == nil {
            Button(l10n.room.save) { name = suggestedName; isNaming = true }.buttonStyle(.primary)
        } else {
            Button(l10n.room.measureAgain) { model.reset() }.buttonStyle(.primary)
        }
    }

    @ViewBuilder private var quietButton: some View {
        if room == nil {
            Button(l10n.room.measureAgain) { model.reset() }.buttonStyle(.quiet)
        } else {
            Button(l10n.room.close) { model.opened = nil }.buttonStyle(.quiet)
        }
    }

    private var buttons: some View {
        VStack(alignment: .leading, spacing: Space.s) {
            if model.isSaveFailed && room == nil { Notice(text: l10n.room.saveFailed, tone: .bad) }
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Space.s) { quietButton.fixedSize(); mainButton }
                VStack(spacing: Space.s) { mainButton; quietButton }
            }
        }
        .padding(.horizontal, Space.edge)
        .padding(.vertical, Space.s)
        .frame(maxWidth: 640 + 2 * Space.edge)
        .frame(maxWidth: .infinity)
        .background(palette.background)
    }
}

/// The arrow of the system stays white in the stage theme, which is there to keep a dark stage dark.
private struct PaletteDisclosure: DisclosureGroupStyle {
    @Environment(\.palette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) { configuration.isExpanded.toggle() }
            } label: {
                HStack {
                    configuration.label
                    Spacer()
                    Image(systemName: "chevron.forward").font(.subheadline.weight(.semibold)).foregroundStyle(palette.secondary)
                        .rotationEffect(.degrees(configuration.isExpanded ? 90 : 0))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityRepresentation {
                DisclosureGroup(isExpanded: configuration.$isExpanded) {} label: { configuration.label }
            }
            if configuration.isExpanded { configuration.content }
        }
    }
}

/// The one number and what it means.
struct RoomSummary: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let measurement: RoomMeasurement
    let room: SavedRoom?

    var body: some View {
        VStack(alignment: .leading, spacing: Space.s) {
            if let room {
                VStack(alignment: .leading, spacing: 2) {
                    Text(room.name).font(.title2.weight(.semibold)).foregroundStyle(palette.ink)
                    Text(l10n.fmt.date(measurement.date)).font(.subheadline).foregroundStyle(palette.secondary)
                }
            }
            if let seconds = measurement.seconds {
                Readout(value: (measurement.isReliable ? "" : "≈") + l10n.fmt.number(seconds, digits: 2), unit: l10n.app.unitSeconds, size: 96)
                quality
                Text(sentence(RoomCharacter(seconds: seconds)))
                    .font(.title3).foregroundStyle(palette.ink).fixedSize(horizontal: false, vertical: true).padding(.top, Space.xs)
            }
            if let ratio = measurement.bassRatio, ratio >= 1.4 {
                Text(l10n.room.bassHeavy(l10n.fmt.number(ratio, digits: 1))).font(.body).foregroundStyle(palette.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var quality: some View {
        let tolerance = l10n.fmt.seconds(max(0.01, measurement.deviation ?? 0))
        return Label {
            Text(measurement.isReliable ? l10n.room.reliable(tolerance) : l10n.room.rough(tolerance)).foregroundStyle(palette.secondary)
        } icon: {
            Image(systemName: measurement.isReliable ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                .foregroundStyle(measurement.isReliable ? palette.good : palette.warning)
        }
        .font(.subheadline.weight(.medium))
    }

    private func sentence(_ character: RoomCharacter) -> String {
        switch character {
        case .studio:  return l10n.room.goodStudio
        case .speech:  return l10n.room.goodSpeech
        case .stage:   return l10n.room.goodStage
        case .music:   return l10n.room.goodMusic
        case .concert: return l10n.room.goodConcert
        case .boomy:   return l10n.room.goodBoomy
        }
    }
}

/// Says in words which bars are missing or uncertain, and why.
struct BandNotes: View {
    @Environment(\.l10n) private var l10n
    let measurement: RoomMeasurement

    private var failed: [BandDecay] { measurement.bands.filter { $0.flaw != nil } }

    var body: some View {
        if measurement.isOverloaded || !failed.isEmpty || measurement.bands.contains(where: \.isRough) {
            VStack(alignment: .leading, spacing: Space.s) {
                if measurement.isOverloaded { Notice(text: l10n.room.overloaded, tone: .warning) }
                ForEach(failed) { Notice(text: l10n.reason($0), tone: .warning) }
                if failed.contains(where: { $0.flaw == .tooQuiet }) { Notice(text: l10n.room.advice(measurement.method)) }
                if measurement.bands.contains(where: \.isRough) { Notice(text: l10n.room.roughBands) }
            }
        }
    }
}

struct ComparisonLegend: View {
    @Environment(\.palette) private var palette
    let name: String
    let other: String

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            row(name, isOther: false)
            row(other, isOther: true)
        }
        .font(.footnote)
    }

    private func row(_ name: String, isOther: Bool) -> some View {
        HStack(spacing: Space.s) {
            Rectangle().fill(palette.ink.opacity(isOther ? 0.4 : 1)).frame(width: 12, height: 12)
            Text(name).foregroundStyle(isOther ? palette.secondary : palette.ink)
        }
    }
}

extension L10n {
    /// The name of an octave band: 500 Hz, 2 kHz.
    func band(_ hz: Double) -> String { hz < 1_000 ? fmt.hz(hz) : "\(fmt.number(hz / 1_000))\u{A0}\(app.unitKHz)" }

    func reason(_ band: BandDecay) -> String {
        let name = self.band(band.hz)
        guard band.flaw == .tooQuiet else { return room.bandNotStraight(name) }
        return room.bandTooQuiet(name, fmt.db(band.range, digits: 0), fmt.db(DecayAnalysis.rangeT10, digits: 0))
    }
}

extension RoomStrings {
    func advice(_ method: RoomMeasurement.Method) -> String { method == .sweep ? adviceSweep : adviceClap }
}

/// What goes into a shared picture.
struct RoomPicture: View {
    @Environment(\.l10n) private var l10n
    let measurement: RoomMeasurement
    let room: SavedRoom?
    let compared: SavedRoom?

    var body: some View {
        VStack(alignment: .leading, spacing: Space.l) {
            RoomSummary(measurement: measurement, room: room)
            if let compared { ComparisonLegend(name: room?.name ?? l10n.room.thisRoom, other: compared.name) }
            BandBars(measurement: measurement, other: compared?.measurement)
            BandNotes(measurement: measurement)
        }
    }
}
