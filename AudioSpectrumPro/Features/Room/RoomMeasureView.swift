//  RoomMeasureView.swift
//  AudioSpectrumPro

import SwiftUI

/// Before and during a measurement. Both are one view, so that the row of dots stays where it is and starts to move.
struct RoomMeasureView: View {
    @EnvironmentObject private var model: RoomModel
    @EnvironmentObject private var hub: AudioHub
    @EnvironmentObject private var generator: GeneratorModel
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.verticalSizeClass) private var verticalSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// The way of the running or the last measurement.
    @State private var method = RoomMeasurement.Method.sweep

    private var isMeasuring: Bool { model.stage == .measuring }

    var body: some View {
        ViewThatFits(in: .vertical) {
            layout()
            layout(isTight: true)
            ScrollView { layout(isTight: true) }
        }
        .animation(reduceMotion ? nil : .easeOut(duration: 0.25), value: isMeasuring)
        .onAppear { if DemoSignal.state == "clap" { method = .clap } }
    }

    /// `isTight`: on a small phone both ways to measure stay in sight.
    @ViewBuilder private func layout(isTight: Bool = false) -> some View {
        if verticalSize == .compact {
            HStack(alignment: .top, spacing: Space.xl) {
                VStack(alignment: .leading, spacing: Space.m) { header; notes; Spacer(minLength: 0); buttons }
                strip.frame(maxHeight: .infinity)
            }
            .padding(.horizontal, Space.edge)
            .padding(.vertical, Space.m)
        } else {
            VStack(alignment: .leading, spacing: isTight ? Space.m : Space.l) {
                header.frame(minHeight: isTight ? 140 : 170, alignment: .topLeading)
                Spacer(minLength: 0)
                strip.frame(minHeight: isTight ? 80 : 140, maxHeight: 280)
                Spacer(minLength: 0)
                notes
                buttons
            }
            .padding(Space.edge)
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
    }

    private var strip: some View {
        LevelStrip(trace: model.trace, method: isMeasuring ? method : .sweep, sweep: model.sweep, isRunning: isMeasuring)
    }

    // MARK: - Texts

    @ViewBuilder private var header: some View {
        if isMeasuring {
            VStack(alignment: .leading, spacing: Space.s) {
                if let seconds = model.progress.secondsLeft {
                    Readout(value: l10n.fmt.number(Double(seconds)), unit: l10n.app.unitSeconds, size: 96)
                        .accessibilityLabel(l10n.room.secondsLeft(seconds))
                }
                Text(stepText).font(.title2.weight(.semibold)).foregroundStyle(palette.ink)
                if model.progress.step == .armed {
                    Text(l10n.room.armedNote).font(.body).foregroundStyle(palette.secondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .transition(.opacity)
        } else {
            VStack(alignment: .leading, spacing: Space.s) {
                Text(l10n.room.readyTitle).font(.title.weight(.semibold)).foregroundStyle(palette.ink)
                Text(hub.route.isBuiltInSpeaker || hub.route.isWirelessOutput ? l10n.room.readyText : l10n.room.readyTextOutput(hub.route.output))
                    .font(.body).foregroundStyle(palette.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .transition(.opacity)
        }
    }

    private var stepText: String {
        switch model.progress.step {
        case .silence:   return l10n.room.stepSilence
        case .sweep:     return l10n.room.stepSweep
        case .armed:     return l10n.room.stepArmed
        case .fade:      return l10n.room.stepFade
        case .computing: return l10n.room.stepComputing
        }
    }

    /// Only what is not ready.
    @ViewBuilder private var notes: some View {
        if !isMeasuring {
            VStack(alignment: .leading, spacing: Space.m) {
                switch model.interruption {
                case .leftTab: Notice(text: l10n.room.stoppedLeftTab)
                case .sound:   Notice(text: l10n.room.stoppedSound, tone: .warning)
                case .route:   Notice(text: l10n.room.stoppedRoute, tone: .warning)
                case nil:      EmptyView()
                }
                if hub.isPlaying {
                    HStack(spacing: Space.m) {
                        Notice(text: l10n.room.generatorOn, tone: .warning)
                        Button(l10n.room.stop) { generator.stop() }.buttonStyle(.quiet)
                    }
                }
                if hub.route.isWirelessOutput {
                    Notice(text: l10n.room.wireless(hub.route.output), tone: .warning)
                } else if model.volume < RoomModel.enoughVolume {
                    Notice(text: l10n.room.volumeLow(l10n.fmt.percent(model.volume)), tone: .warning)
                }
                if model.isLoud && !hub.isPlaying { Notice(text: l10n.room.loudHere, tone: .warning) }
            }
        }
    }

    // MARK: - Buttons

    @ViewBuilder private var buttons: some View {
        if isMeasuring {
            Button { model.cancel() } label: { Text(l10n.app.cancel).frame(maxWidth: .infinity, minHeight: 34) }
                .buttonStyle(.quiet)
        } else {
            VStack(spacing: Space.s) {
                Button(l10n.room.measure) { start(.sweep) }
                    .buttonStyle(.primary)
                    .disabled(hub.isPlaying || hub.route.isWirelessOutput)
                Button { start(.clap) } label: { Text(l10n.room.useClap).frame(maxWidth: .infinity) }
                    .buttonStyle(.quiet)
                    .disabled(hub.isPlaying)
            }
        }
    }

    private func start(_ method: RoomMeasurement.Method) {
        self.method = method
        model.measure(method)
    }
}
