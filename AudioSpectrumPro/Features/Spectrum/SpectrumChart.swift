//  SpectrumChart.swift
//  AudioSpectrumPro

import SwiftUI

/// The live chart: draws at the rate of the screen, follows the finger and speaks to VoiceOver.
struct SpectrumChart: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @ObservedObject var model: SpectrumModel
    @ObservedObject var readings: SpectrumReadings
    var topInset: CGFloat = 0

    /// The cursor was here when the finger came down; a tap on it takes it away.
    @State private var tapped: Double?
    @State private var isDragging = false

    /// How near a peak has to be to catch the cursor, and a tap to the cursor to remove it.
    private static let reach: CGFloat = 12

    var body: some View {
        GeometryReader { geometry in
            TimelineView(.animation(paused: model.isFrozen)) { time in
                SpectrumPlot(content: content(at: time.date))
            }
            .contentShape(Rectangle())
            .gesture(model.mode == .scope ? nil : drag(width: geometry.size.width))
        }
        .accessibilityElement()
        .accessibilityLabel(model.mode.title(l10n))
        .accessibilityValue(spoken)
        .modifier(Adjustable(isOn: model.mode != .scope) { step in
            let hz = model.cursor ?? readings.summary.strongest?.hz ?? 1_000
            model.cursor = ThirdOctave.nominal(ThirdOctave.index(of: hz) + (step == .increment ? 1 : -1))
        })
    }

    private func content(at date: Date) -> SpectrumPlot.Content {
        var content = model.plot(readings.summary, growth: growth(at: date))
        content.topInset = topInset
        return content
    }

    /// The first second: the picture rises from the baseline, fast first and then softly.
    private func growth(at date: Date) -> Double {
        guard !reduceMotion, !model.isFrozen, let began = model.frame.value.began else { return 1 }
        let way = min(max(date.timeIntervalSince(began) / 0.55, 0), 1)
        return 1 - pow(1 - way, 3)
    }

    private func drag(width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { touch in
                if !isDragging {
                    isDragging = true
                    tapped = model.cursor
                }
                move(to: touch.location.x, width: width)
            }
            .onEnded { touch in
                isDragging = false
                let isTap = abs(touch.translation.width) < 4 && abs(touch.translation.height) < 4
                if isTap, let tapped, abs(place(of: tapped, width: width) - touch.location.x) < Self.reach { model.cursor = nil }
            }
    }

    private func move(to x: CGFloat, width: CGFloat) {
        var hz = SpectrumPlot.hz(at: x, width: width, mode: model.mode)
        if model.mode == .spectrum {
            let near = readings.summary.peaks.min { abs(place(of: $0.hz, width: width) - x) < abs(place(of: $1.hz, width: width) - x) }
            if let near, abs(place(of: near.hz, width: width) - x) < Self.reach { hz = near.hz }
        }
        guard hz != model.cursor else { return }
        if let old = model.cursor, ThirdOctave.index(of: old) != ThirdOctave.index(of: hz) { Haptics.tick() }
        model.cursor = hz
    }

    private func place(of hz: Double, width: CGFloat) -> CGFloat {
        width * CGFloat(model.mode == .bars ? ThirdOctave.position(hz) : FrequencyScale.position(hz))
    }

    private var spoken: String {
        guard let reading = model.reading(readings.spoken) else { return l10n.spectrum.spokenNothing }
        let hz = l10n.fmt.hz(reading.hz), level = l10n.fmt.db(reading.level, digits: 0)
        let note = Pitch(frequency: reading.hz, a4: settings.a4)?.label ?? ""
        return reading.isCursor ? l10n.spectrum.spokenCursor(hz, note, level) : l10n.spectrum.spokenStrongest(hz, note, level)
    }
}

/// The wave of the scope has no cursor, so VoiceOver must not offer to move one.
private struct Adjustable: ViewModifier {
    let isOn: Bool
    let move: (AccessibilityAdjustmentDirection) -> Void

    func body(content: Content) -> some View {
        if isOn { content.accessibilityAdjustableAction(move) } else { content }
    }
}
