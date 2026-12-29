//  LoudnessView.swift
//  AudioSpectrumPro

import SwiftUI

struct LoudnessView: View {
    @ObservedObject var session: LoudnessSession
    @EnvironmentObject private var hub: AudioHub
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @AppStorage("levels_target") private var target: LoudnessTarget = .streaming

    private var reading: LoudnessReading { session.reading }
    private var isPeakHigh: Bool { (reading.truePeak ?? -.infinity) > LoudnessTarget.peakLimit }

    var body: some View {
        MeterLayout {
            IntegratedReadout(loudness: reading.integrated,
                              remark: reading.integrated.map { l10n.distance(target.distance(from: $0)) } ?? l10n.levels.tooQuiet) {
                if !typeSize.isAccessibilitySize { TargetMenu(target: $target) }
            }
            if typeSize.isAccessibilitySize { TargetMenu(target: $target) }
            VStack(spacing: Space.m) {
                LoudnessBar(title: l10n.levels.momentary, loudness: reading.momentary, target: target.lufs)
                LoudnessBar(title: l10n.levels.shortTerm, loudness: reading.shortTerm, target: target.lufs)
            }
            .padding(.top, Space.s)
            .opacity(session.isPaused ? 0.5 : 1)
            if isPeakHigh {
                Notice(text: l10n.levels.peakTooHigh, tone: .warning)
            } else if hub.route.isBuiltInMicrophone {
                Notice(text: l10n.levels.microphoneLoudness)
            }
        } details: {
            ValueGrid(items: [
                .init(title: l10n.levels.range, value: text(reading.range), unit: l10n.levels.unitLU),
                .init(title: l10n.levels.truePeak, value: text(reading.truePeak), unit: l10n.levels.unitDBTP,
                      color: isPeakHigh ? palette.warning : nil),
                .init(title: session.isPaused ? l10n.levels.paused : l10n.levels.time, value: l10n.clock(reading.elapsed))
            ])
            LoudnessChart(timeline: reading.timeline, scale: -60...0, target: target.lufs,
                          leading: l10n.levels.start, trailing: l10n.levels.now)
        } controls: {
            LoudnessControls(isPaused: session.isPaused, togglePause: session.togglePause, startOver: session.startOver)
        }
        .whileListening(start: session.start, stop: session.stop)
    }

    private func text(_ value: Double?) -> String { value.map { l10n.fmt.number($0, digits: 1) } ?? Fmt.none }
}

/// The large number of a programme or a file.
struct IntegratedReadout<Accessory: View>: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.meterRoom) private var room
    @Environment(\.dynamicTypeSize) private var typeSize
    let loudness: Double?
    /// What the number means. Below it, on a phone beside it: that line of height goes to the chart.
    var remark: String?
    /// Stands beside the title, where it never meets the number.
    @ViewBuilder let accessory: Accessory

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: Space.s) {
                Text(l10n.levels.integrated).font(.subheadline).foregroundStyle(palette.secondary).accessibilityHidden(true)
                Spacer(minLength: 0)
                accessory
            }
            let layout = room == .large || typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: Space.m)) : AnyLayout(HStackLayout(spacing: Space.l))
            layout {
                MeterNumber(value: number, unit: l10n.levels.unitLUFS, size: \.programme)
                    .layoutPriority(1)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(l10n.levels.integrated)
                    .accessibilityValue("\(number) \(l10n.levels.unitLUFS)")
                    .accessibilityAddTraits(.updatesFrequently)
                if let remark {
                    Text(remark)
                        .font((room == .large ? Font.title2 : .title3).weight(.medium))
                        .foregroundStyle(palette.ink)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    private var number: String { loudness.map { l10n.fmt.number($0, digits: 1) } ?? Fmt.none }
}

extension IntegratedReadout where Accessory == EmptyView {
    init(loudness: Double?) { self.init(loudness: loudness, remark: nil) { EmptyView() } }
}

/// A moving meter from −60 to 0 LUFS with a mark at the target.
private struct LoudnessBar: View {
    private static let scale = -60.0...0.0
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let title: String
    let loudness: Double?
    let target: Double

    var body: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.subheadline).foregroundStyle(palette.secondary)
                Spacer()
                MeterNumber(value: loudness.map { l10n.fmt.number($0, digits: 1) } ?? Fmt.none, size: \.bar)
            }
            GeometryReader { bar in
                ZStack(alignment: .leading) {
                    Rectangle().fill(palette.raised)
                    Rectangle().fill(palette.ink)
                        .frame(width: bar.size.width * share(loudness ?? Self.scale.lowerBound))
                        // As long as the pause between two readings: the bar never stops on the way.
                        .animation(.linear(duration: 0.15), value: loudness)
                }
                .overlay(alignment: .leading) {
                    Rectangle().fill(palette.ink)
                        .frame(width: 4, height: bar.size.height + 12)
                        .padding(2)
                        .background(palette.background)
                        .offset(x: bar.size.width * share(target) - 4)
                }
            }
            .frame(height: 14)
            .padding(.vertical, 6)
            .instrument()
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }

    private func share(_ loudness: Double) -> Double {
        min(max((loudness - Self.scale.lowerBound) / (Self.scale.upperBound - Self.scale.lowerBound), 0), 1)
    }
}

struct LoudnessChart: View {
    @Environment(\.l10n) private var l10n
    let timeline: LoudnessTimeline
    let scale: ClosedRange<Double>
    var target: Double?
    let leading: String
    let trailing: String

    var body: some View {
        LevelChart(points: timeline.points.map { $0.map { .init(line: $0) } }, scale: scale,
                   step: scale.lowerBound < -40 ? 20 : 10, target: target, leading: leading, trailing: trailing)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(l10n.levels.loudnessChart)
            .accessibilityValue(timeline.points.compactMap { $0 }.max()
                .map { "\(l10n.levels.loudestShortTerm) \(l10n.fmt.number($0, digits: 1)) \(l10n.levels.unitLUFS)" } ?? "")
    }
}

private struct TargetMenu: View {
    @Environment(\.l10n) private var l10n
    @Binding var target: LoudnessTarget

    var body: some View {
        Menu {
            Picker(l10n.levels.target, selection: $target) {
                ForEach(LoudnessTarget.allCases) { Text(label($0)).tag($0) }
            }
        } label: {
            Label(label(target), systemImage: "target")
        }
        .buttonStyle(.quiet)
        .accessibilityLabel("\(l10n.levels.target): \(label(target))")
    }

    private func label(_ target: LoudnessTarget) -> String {
        "\(target.name(l10n)) \(l10n.fmt.number(target.lufs)) \(l10n.levels.unitLUFS)"
    }
}

private struct LoudnessControls: View {
    @Environment(\.l10n) private var l10n
    let isPaused: Bool
    let togglePause: () -> Void
    let startOver: () -> Void

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Space.m) { buttons }
            VStack(alignment: .leading, spacing: Space.m) { buttons }
        }
    }

    @ViewBuilder private var buttons: some View {
        Button(action: togglePause) {
            Label(isPaused ? l10n.levels.resume : l10n.levels.pause, systemImage: isPaused ? "play.fill" : "pause.fill")
        }
        .buttonStyle(.quiet(isOn: isPaused))
        Button(action: startOver) { Label(l10n.levels.startOver, systemImage: "arrow.counterclockwise") }.buttonStyle(.quiet)
    }
}
