//  SpectrumScreen.swift
//  AudioSpectrumPro

import SwiftUI

struct SpectrumScreen: View {
    @EnvironmentObject private var model: SpectrumModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.verticalSizeClass) private var verticalSize
    @Environment(\.dynamicTypeSize) private var typeSize

    /// A column of advice fits beside a chart that is still large.
    private static let wide: CGFloat = 760

    private var isFullScreen: Bool { verticalSize == .compact }

    var body: some View {
        GeometryReader { geometry in
            if isFullScreen {
                fullScreen
            } else if geometry.size.width >= Self.wide {
                wide(sideWidth: min(geometry.size.width * 0.32, 380))
            } else if typeSize.isAccessibilitySize {
                ScrollView { tall(chartHeight: max(geometry.size.height * 0.45, 260)) }
            } else {
                tall(chartHeight: nil)
            }
        }
        .toolbar { toolbar }
        .toolbar(isFullScreen ? .hidden : .automatic, for: .navigationBar)
        .whileListening(start: model.start, stop: model.stop)
        .sheet(isPresented: $model.isAdviceOpen) { AdviceSheet(model: model).inSheet() }
    }

    // MARK: - Layouts

    private var modes: some View {
        Segments(l10n.spectrum.mode, selection: $model.mode, choices: SpectrumMode.allCases) { $0.title(l10n) }
    }

    private func tall(chartHeight: CGFloat?) -> some View {
        VStack(spacing: Space.m) {
            modes.padding(.horizontal, Space.edge)
            SpectrumReadout(model: model, readings: model.readings).padding(.horizontal, Space.edge)
            SpectrumChart(model: model, readings: model.readings).frame(height: chartHeight)
            AdviceStrip(model: model, readings: model.readings)
            SpectrumControls(model: model).padding(.horizontal, Space.edge)
        }
        .padding(.vertical, Space.s)
    }

    private func wide(sideWidth: CGFloat) -> some View {
        HStack(spacing: 0) {
            VStack(spacing: Space.m) {
                HStack(spacing: Space.l) {
                    modes.frame(maxWidth: 420)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, Space.edge)
                SpectrumReadout(model: model, readings: model.readings).padding(.horizontal, Space.edge)
                SpectrumChart(model: model, readings: model.readings)
                SpectrumControls(model: model).padding(.horizontal, Space.edge)
            }
            .padding(.vertical, Space.m)
            SpectrumSide(model: model, readings: model.readings).frame(width: sideWidth)
        }
    }

    private var fullScreen: some View {
        SpectrumChart(model: model, readings: model.readings, topInset: 60)
            .overlay(alignment: .top) {
                HStack(spacing: Space.m) {
                    SpectrumReadout(model: model, readings: model.readings, isCompact: true).allowsHitTesting(model.cursor != nil)
                    Spacer(minLength: 0)
                    FullScreenFeedback(model: model, readings: model.readings)
                    StopGeneratorButton()
                    SpectrumControls(model: model, isCompact: true)
                    Menu {
                        SpectrumModePicker(model: model).pickerStyle(.inline)
                    } label: {
                        Label(l10n.spectrum.mode, systemImage: model.mode.symbol).labelStyle(.iconOnly)
                    }
                    .menuStyle(.button)
                    .buttonStyle(.quiet)
                }
                .padding(.horizontal, Space.m)
                .padding(.top, Space.s)
            }
            .persistentSystemOverlays(.hidden)
    }

    // MARK: - Toolbar

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        ToolbarItemGroup(placement: .navigationBarTrailing) {
            HelpButton(title: l10n.spectrum.title, topics: [
                ("hand.point.up.left", l10n.spectrum.helpTouchTitle, l10n.spectrum.helpTouchText),
                ("pause", l10n.spectrum.helpFreezeTitle, l10n.spectrum.helpFreezeText),
                ("ruler", l10n.spectrum.helpLevelTitle, l10n.spectrum.helpLevelText),
                ("line.diagonal", l10n.spectrum.helpTiltTitle, l10n.spectrum.helpTiltText),
                ("ear", l10n.spectrum.helpAdviceTitle, l10n.spectrum.helpAdviceText),
                ("waveform.path", l10n.spectrum.helpScopeTitle, l10n.spectrum.helpScopeText)
            ])
            ShareButton(title: model.mode.title(l10n), screen: "spectrum", extras: { [peakText] }) { picture }
        }
        .flat()
    }

    private var picture: some View {
        let summary = model.readings.summary
        var content = model.plot(summary)
        content.labels = summary.peaks
        return VStack(alignment: .leading, spacing: Space.m) {
            SpectrumPlot(content: content).frame(height: 340)
            if model.mode == .spectrum { PeakTable(peaks: summary.peaks, gain: model.gain) }
        }
        .environmentObject(settings)
    }

    private var peakText: String {
        model.readings.summary.peaks.map { peak in
            let note = Pitch(frequency: peak.hz, a4: settings.a4)?.label ?? ""
            return "\(l10n.fmt.hz(peak.hz))  \(note)  \(l10n.fmt.db(peak.level + model.gain))"
        }.joined(separator: "\n")
    }
}

/// Advice and peaks beside a wide chart.
private struct SpectrumSide: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @ObservedObject var model: SpectrumModel
    @ObservedObject var readings: SpectrumReadings

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.l) {
                Text(l10n.spectrum.peaks).font(.title3.weight(.semibold)).foregroundStyle(palette.ink)
                VStack(spacing: 0) { PeakTable(peaks: readings.summary.peaks, gain: model.gain, choose: model.show) }
                    // Room for all five, so that the advice under it stays where it is.
                    .frame(minHeight: CGFloat(PeakFinder.limit) * 44, alignment: .top)
                Text(l10n.spectrum.advice).font(.title3.weight(.semibold)).foregroundStyle(palette.ink)
                AdviceDetails(readings: readings, choose: model.show)
            }
            .padding(Space.edge)
        }
        .background(palette.surface.ignoresSafeArea())
    }
}

/// The full-screen chart hides the bar that has this button.
private struct StopGeneratorButton: View {
    @EnvironmentObject private var generator: GeneratorModel
    @Environment(\.l10n) private var l10n

    var body: some View {
        if generator.isOn {
            Button { generator.stop() } label: { Image(systemName: "speaker.wave.2.fill") }
                .buttonStyle(.quiet)
                .accessibilityLabel(l10n.app.stopGenerator)
        }
    }
}

private struct FullScreenFeedback: View {
    @ObservedObject var model: SpectrumModel
    @ObservedObject var readings: SpectrumReadings

    var body: some View {
        if let hz = readings.summary.feedback { FeedbackChip(hz: hz) { model.show(hz) } }
    }
}
