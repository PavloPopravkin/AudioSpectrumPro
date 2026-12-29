//  AdviceViews.swift
//  AudioSpectrumPro

import SwiftUI

extension SoundRegion {
    func name(_ l10n: L10n) -> String {
        let texts = l10n.spectrum
        switch self {
        case .rumble:    return texts.regionRumble
        case .boom:      return texts.regionBoom
        case .mud:       return texts.regionMud
        case .box:       return texts.regionBox
        case .nose:      return texts.regionNose
        case .harsh:     return texts.regionHarsh
        case .sibilance: return texts.regionSibilance
        case .hiss:      return texts.regionHiss
        }
    }

    func text(_ l10n: L10n) -> String {
        let texts = l10n.spectrum
        switch self {
        case .rumble:    return texts.textRumble
        case .boom:      return texts.textBoom
        case .mud:       return texts.textMud
        case .box:       return texts.textBox
        case .nose:      return texts.textNose
        case .harsh:     return texts.textHarsh
        case .sibilance: return texts.textSibilance
        case .hiss:      return texts.textHiss
        }
    }
}

/// One line of chips under the chart. It keeps its height, so nothing moves when advice comes or goes.
struct AdviceStrip: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @ObservedObject var model: SpectrumModel
    @ObservedObject var readings: SpectrumReadings

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: Space.s) {
                Button { model.openAdvice() } label: { Label(l10n.spectrum.advice, systemImage: "ear") }.buttonStyle(.quiet)
                if let hz = readings.summary.feedback { FeedbackChip(hz: hz) { model.show(hz) } }
                ForEach(readings.summary.advice) { AdviceChip(advice: $0, isChosen: model.cursor == $0.hz, action: model.show) }
                if readings.summary.advice.isEmpty && readings.summary.feedback == nil {
                    Text(l10n.spectrum.adviceNone).font(.subheadline).foregroundStyle(palette.secondary).padding(.leading, Space.xs)
                }
            }
            .padding(.horizontal, Space.edge)
            .animation(.easeOut(duration: 0.2), value: readings.summary.advice.map(\.id))
        }
    }
}

struct FeedbackChip: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let hz: Double
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label { Text(l10n.spectrum.feedback(l10n.fmt.hz(hz))).monospacedDigit() } icon: {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(palette.warning)
            }
        }
        .buttonStyle(.quiet)
        .transition(.opacity)
    }
}

private struct AdviceChip: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let advice: Advice
    let isChosen: Bool
    let action: (Double) -> Void

    var body: some View {
        Button { action(advice.hz) } label: {
            HStack(spacing: 6) {
                Circle().fill(palette.hue(advice.hz)).frame(width: 9, height: 9)
                Text(l10n.fmt.hz(advice.hz)).monospacedDigit()
                Text(advice.region.name(l10n)).foregroundStyle(palette.secondary)
            }
        }
        .buttonStyle(.quiet(isOn: isChosen))
        .transition(.opacity)
    }
}

/// The full list with explanations: in a sheet, and beside the chart where there is room.
struct AdviceDetails: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @ObservedObject var readings: SpectrumReadings
    let choose: (Double) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Space.l) {
            if let hz = readings.summary.feedback { Notice(text: l10n.spectrum.feedbackText(l10n.fmt.hz(hz)), tone: .warning) }
            if readings.summary.advice.isEmpty {
                VStack(alignment: .leading, spacing: Space.xs) {
                    Text(l10n.spectrum.adviceNone).font(.headline).foregroundStyle(palette.ink)
                    Text(l10n.spectrum.adviceNoneText).font(.subheadline).foregroundStyle(palette.secondary)
                }
            }
            ForEach(readings.summary.advice) { advice in
                Button { choose(advice.hz) } label: { AdviceRow(advice: advice) }.buttonStyle(.plain)
            }
            Notice(text: l10n.spectrum.adviceNote)
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

private struct AdviceRow: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let advice: Advice

    var body: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            let parts = l10n.fmt.hzParts(advice.hz)
            HStack(alignment: .firstTextBaseline, spacing: Space.s) {
                Readout(value: parts.value, unit: parts.unit, size: 28, color: palette.hue(advice.hz))
                Spacer(minLength: 0)
                Text(l10n.spectrum.adviceExcess(l10n.fmt.db(advice.excess, digits: 0))).font(.footnote).foregroundStyle(palette.secondary)
                    .multilineTextAlignment(.trailing)
            }
            Text(l10n.spectrum.adviceTry(l10n.fmt.db(-advice.cut), l10n.fmt.hz(advice.hz), l10n.fmt.number(advice.q, digits: 1)))
                .font(.headline).foregroundStyle(palette.ink).monospacedDigit()
            Text(advice.region.text(l10n)).font(.subheadline).foregroundStyle(palette.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

struct AdviceSheet: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @ObservedObject var model: SpectrumModel

    var body: some View {
        NavigationStack {
            ScrollView {
                AdviceDetails(readings: model.readings) { hz in
                    model.show(hz)
                    model.isAdviceOpen = false
                }
                .padding(Space.edge)
                .frame(maxWidth: 640)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background)
            .navigationTitle(l10n.spectrum.advice)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(l10n.app.done) { model.isAdviceOpen = false } } }
        }
        .presentationDetents([.medium, .large])
    }
}

/// The strongest tones as a table, strongest first.
struct PeakTable: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let peaks: [SpectrumPeak]
    let gain: Double
    var choose: ((Double) -> Void)?

    var body: some View {
        if peaks.isEmpty {
            Text(l10n.spectrum.peaksNone).font(.subheadline).foregroundStyle(palette.secondary)
        }
        // Rows are counted and not named by frequency, which changes a little all the time.
        ForEach(peaks.indices, id: \.self) { index in
            let peak = peaks[index]
            Button { choose?(peak.hz) } label: {
                HStack(spacing: Space.s) {
                    Circle().fill(palette.hue(peak.hz)).frame(width: 9, height: 9)
                    Text(l10n.fmt.hz(peak.hz)).fontWeight(.semibold).foregroundStyle(palette.ink)
                    Text(verbatim: Pitch(frequency: peak.hz, a4: settings.a4)?.label ?? "").foregroundStyle(palette.secondary)
                    Spacer(minLength: 0)
                    Text(l10n.fmt.db(peak.level + gain, digits: 0)).foregroundStyle(palette.ink)
                }
                .font(.body.monospacedDigit())
                .frame(minHeight: choose == nil ? 26 : 44)
                .contentShape(Rectangle())
                .accessibilityElement(children: .combine)
            }
            .buttonStyle(.plain)
            .allowsHitTesting(choose != nil)
        }
    }
}
