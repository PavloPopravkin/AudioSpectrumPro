//  CalibrationSheet.swift
//  AudioSpectrumPro

import SwiftUI

/// Compares the phone with another sound level meter: the person enters what the meter shows, the phone follows at once.
struct CalibrationSheet: View {
    @ObservedObject var session: LevelSession
    @ObservedObject var calibration: CalibrationStore
    @Environment(\.dismiss) private var dismiss
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @FocusState private var isTyping: Bool
    @ScaledMetric(relativeTo: .title) private var fieldSize: CGFloat = 40
    @State private var typed = ""
    /// What the typed value means for this microphone; nil until something sensible is typed.
    @State private var offset: Double?

    private var isTooFar: Bool { offset.map { !Calibration.offsets.contains($0) } ?? false }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.l) {
                    steps
                    Panel {
                        VStack(alignment: .leading, spacing: Space.l) {
                            live
                            entry
                            if isTooFar { Notice(text: l10n.levels.calibrateTooFar, tone: .warning) }
                        }
                    }
                    Button(l10n.levels.save, action: save).buttonStyle(.primary).disabled(offset == nil || isTooFar)
                    Notice(text: l10n.levels.calibrateNote)
                    if calibration.current != nil {
                        Button(l10n.levels.removeCalibration, role: .destructive) { calibration.remove(); dismiss() }
                            .foregroundStyle(palette.bad)
                            .frame(maxWidth: .infinity, minHeight: 44)
                    }
                }
                .padding(Space.edge)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(palette.background)
            .navigationTitle(l10n.levels.calibrateTitle)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(l10n.app.cancel) { dismiss() } }
                ToolbarItemGroup(placement: .keyboard) { Spacer(); Button(l10n.app.done) { isTyping = false } }
            }
        }
        .onChange(of: typed) { _ in compare() }
        // What was typed belongs to the microphone it was compared with.
        .onChange(of: calibration.input) { _ in typed = ""; offset = nil }
    }

    private var steps: some View {
        VStack(alignment: .leading, spacing: Space.m) {
            ForEach(Array([l10n.levels.calibrateStepPlace, l10n.levels.calibrateStepNoise, l10n.levels.calibrateStepSettings].enumerated()),
                    id: \.offset) { index, text in
                HStack(alignment: .firstTextBaseline, spacing: Space.m) {
                    Text(l10n.fmt.number(Double(index + 1))).font(.headline.monospacedDigit()).foregroundStyle(palette.ink)
                    Text(text).font(.body).foregroundStyle(palette.secondary).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    private var live: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(l10n.levels.phoneShows).font(.subheadline).foregroundStyle(palette.secondary)
            Readout(value: session.reading.channels[.a].map { l10n.fmt.number($0.slow.now + shownOffset, digits: 1) } ?? Fmt.none,
                    unit: "\(l10n.unit(.a)) \(l10n.levels.slow)", size: 44)
        }
    }

    private var shownOffset: Double { isTooFar ? calibration.offset : offset ?? calibration.offset }

    private var entry: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            Text(l10n.levels.meterShows).font(.subheadline).foregroundStyle(palette.secondary)
            HStack(spacing: Space.m) {
                TextField(l10n.levels.meterShows, text: $typed, prompt: Text(verbatim: Fmt.none).foregroundColor(palette.tertiary))
                    .keyboardType(.decimalPad)
                    .focused($isTyping)
                    .font(.system(size: min(fieldSize, 64), weight: .semibold).width(.compressed).monospacedDigit())
                    .foregroundStyle(palette.ink)
                    .padding(.horizontal, Space.m)
                    .frame(minHeight: 56)
                    .background(palette.raised, in: RoundedRectangle(cornerRadius: Space.m, style: .continuous))
                Stepper(l10n.levels.meterShows, onIncrement: { step(by: 0.1) }, onDecrement: { step(by: -0.1) }).labelsHidden()
            }
        }
    }

    /// From an empty field the steps begin at what the phone shows.
    private func step(by change: Double) {
        guard let start = MeterInput.parse(typed) ?? session.recentAverage.map({ $0 + calibration.offset }) else { return }
        typed = l10n.fmt.number(min(max(start + change, 0), 200), digits: 1)
    }

    private func compare() {
        guard let value = MeterInput.parse(typed), let average = session.recentAverage else { offset = nil; return }
        offset = value - average
    }

    private func save() {
        guard let offset else { return }
        calibration.save(offset: offset)
        Analytics.shared.event("levels_calibrate")
        dismiss()
    }
}
