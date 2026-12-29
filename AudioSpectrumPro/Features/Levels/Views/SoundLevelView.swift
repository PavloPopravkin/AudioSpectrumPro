//  SoundLevelView.swift
//  AudioSpectrumPro

import SwiftUI

struct SoundLevelView: View {
    @ObservedObject var session: LevelSession
    @ObservedObject var calibration: CalibrationStore
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @AppStorage("levels_weighting") private var weighting: Weighting = .a
    @AppStorage("levels_speed") private var speed: TimeWeighting = .fast
    @State private var isCalibrating = DemoSignal.state == "calibrate"

    private var channel: LevelReading.Channel? { session.reading.channels[weighting] }
    private var trace: LevelReading.Trace? { channel?.trace(speed) }

    var body: some View {
        MeterLayout {
            number
            Text(session.steadyLevel.map { Surroundings(dBA: $0).text(l10n) } ?? " ")
                .font(.title2.weight(.medium))
                .foregroundStyle(palette.ink)
            calibrationRow
            // Keeps its place, so that a remark does not push the chart.
            Group { if let remark { Notice(text: remark.text, tone: remark.tone) } }
                .frame(maxWidth: .infinity, minHeight: 36, alignment: .topLeading)
        } details: {
            ValueGrid(items: [
                .init(title: l10n.levels.minimum, value: text(trace?.min)),
                .init(title: l10n.levels.average, value: text(channel?.average)),
                .init(title: l10n.levels.maximum, value: text(trace?.max)),
                .init(title: l10n.levels.time, value: l10n.clock(session.reading.elapsed))
            ])
            chart
        } controls: {
            LevelControls(weighting: $weighting, speed: $speed, startOver: session.startOver)
        }
        .whileListening(start: session.start, stop: session.stop)
        .sheet(isPresented: $isCalibrating) { CalibrationSheet(session: session, calibration: calibration).inSheet() }
    }

    /// Larger than any other number in the app: it has to be read from two metres.
    private var number: some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.m) {
            // Nothing for the first half second: a dash of this size would flash like an error.
            Readout(value: trace == nil ? "00.0" : text(trace?.now), size: 156).opacity(trace == nil ? 0 : 1)
            VStack(alignment: .leading, spacing: 0) {
                Text(l10n.unit(weighting)).font(.title.weight(.semibold).width(.condensed)).foregroundStyle(palette.ink)
                Text(l10n.name(speed)).font(.title3).foregroundStyle(palette.secondary)
            }
            .lineLimit(1)
            .fixedSize()
        }
        .padding(.vertical, -Space.m)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l10n.levels.modeLevel)
        .accessibilityValue(trace.map { "\(l10n.fmt.number($0.now + calibration.offset)) \(l10n.unit(weighting)) \(l10n.name(speed))" } ?? "")
        .accessibilityAddTraits(.updatesFrequently)
    }

    private var calibrationRow: some View {
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: Space.s))
                                                  : AnyLayout(HStackLayout(spacing: Space.m))
        return layout {
            Label(calibration.current.map { l10n.levels.calibratedOn(l10n.day($0.date)) } ?? l10n.levels.estimate,
                  systemImage: calibration.current == nil ? "plusminus.circle" : "checkmark.circle")
                .font(.subheadline)
                .foregroundStyle(palette.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button(l10n.levels.calibrate) { isCalibrating = true }.buttonStyle(.quiet)
        }
    }

    private var remark: (text: String, tone: Notice.Tone)? {
        if session.reading.isClipping { return (l10n.levels.clipping, .bad) }
        guard let level = session.steadyLevel else { return nil }
        if level < 35 { return (l10n.levels.belowMicrophone, .info) }
        guard weighting == .a, level >= Exposure.concern else { return nil }
        let time = l10n.spokenTime(Exposure.spoken(Exposure.safeTime(at: level)))
        return (l10n.levels.safeTime(time), level >= 100 ? .bad : level >= Exposure.limit ? .warning : .info)
    }

    private var chart: some View {
        let offset = calibration.offset
        let points = (channel?.history ?? []).map { slot in
            slot.map { slot -> LevelChart.Point in
                let span = slot.span(speed)
                return .init(line: slot.average + offset, band: span.lowerBound + offset...span.upperBound + offset)
            }
        }
        let isLoud = points.contains { ($0?.band?.upperBound ?? 0) > 110 }
        return LevelChart(points: points, places: SoundLevelMeter.slotCount, scale: 30...(isLoud ? 130 : 110), step: 20,
                          leading: l10n.levels.lastMinutes(3), trailing: l10n.levels.now)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(l10n.levels.levelChart)
            .accessibilityValue(channel.map { "\(l10n.levels.average) \(l10n.fmt.number($0.average + offset)) \(l10n.unit(weighting))" } ?? "")
    }

    private func text(_ dBFS: Double?) -> String { dBFS.map { l10n.fmt.number($0 + calibration.offset, digits: 1) } ?? Fmt.none }
}

/// Apart from the numbers, so that seven updates a second do not touch the switches under a finger.
private struct LevelControls: View {
    @Environment(\.l10n) private var l10n
    @Binding var weighting: Weighting
    @Binding var speed: TimeWeighting
    let startOver: () -> Void

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Space.m) { switches; restart.labelStyle(.iconOnly) }
            VStack(alignment: .leading, spacing: Space.m) { switches; restart }
        }
    }

    @ViewBuilder private var switches: some View {
        Picker(l10n.levels.frequencyWeighting, selection: $weighting) {
            ForEach(Weighting.allCases) { Text(verbatim: $0.rawValue).tag($0) }
        }
        .pickerStyle(.segmented)
        .frame(minWidth: 120)
        Picker(l10n.levels.timeWeighting, selection: $speed) {
            ForEach(TimeWeighting.allCases) { Text(l10n.name($0)).tag($0) }
        }
        .pickerStyle(.segmented)
        .frame(minWidth: 130)
    }

    private var restart: some View {
        Button(action: startOver) { Label(l10n.levels.startOver, systemImage: "arrow.counterclockwise") }.buttonStyle(.quiet)
    }
}
