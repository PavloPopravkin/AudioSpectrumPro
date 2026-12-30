//  FrequencyWheel.swift
//  AudioSpectrumPro

import SwiftUI

/// A thumb wheel with the frequencies on its rim, in their colours. It turns under the finger, runs on when it is let go
/// and ticks at every mark it passes.
struct FrequencyWheel: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let frequency: Double
    let set: (Double) -> Void

    /// Points along the rim for the whole scale of ten octaves.
    private static let length: CGFloat = 1_150
    /// Where the finger or the momentum has the wheel; nil while it rests on `frequency`.
    @State private var place: Double?
    @State private var origin = 0.0
    @State private var spin: Task<Void, Never>?

    var body: some View {
        WheelFace(place: place ?? FrequencyScale.position(frequency), length: Self.length)
            .animation(place == nil && !reduceMotion ? .easeOut(duration: 0.25) : nil, value: frequency)
            .frame(height: 112)
            .contentShape(Rectangle())
            .gesture(drag)
            .instrument()
            .onChange(of: frequency) { new in
                // A button wins over the momentum. The tolerance is the rounding of the frequency.
                guard spin != nil, let place, abs(FrequencyScale.position(new) - place) > 0.004 else { return }
                spin?.cancel()
                settle()
            }
            .onDisappear { spin?.cancel(); settle() }
            .accessibilityElement()
            .accessibilityLabel(l10n.generator.frequency)
            .accessibilityValue(FrequencyText.spoken(frequency, l10n, a4: settings.a4))
            .accessibilityAdjustableAction { direction in
                set(frequency * pow(2, direction == .increment ? 1.0 / 3 : -1.0 / 3))
            }
    }

    private var drag: some Gesture {
        DragGesture(minimumDistance: 2)
            .onChanged { value in
                if spin != nil || place == nil {
                    spin?.cancel()
                    spin = nil
                    origin = (place ?? FrequencyScale.position(frequency)) + value.translation.width / Self.length
                }
                turn(to: origin - value.translation.width / Self.length)
            }
            .onEnded { value in
                let rest = -(value.predictedEndTranslation.width - value.translation.width) / Self.length
                abs(rest) > 0.01 && !reduceMotion ? run(by: rest) : settle()
            }
    }

    private func turn(to new: Double) {
        let new = min(max(new, 0), 1)
        let old = place ?? new
        place = new
        set(FrequencyScale.hz(new))
        let from = FrequencyScale.hz(min(old, new)), to = FrequencyScale.hz(max(old, new))
        if FrequencyScale.lines.contains(where: { $0 > from && $0 <= to }) { Haptics.tick() }
    }

    /// Slows down like a heavy wheel: a third of the way that is left every tenth of a second.
    private func run(by distance: Double) {
        let start = place ?? FrequencyScale.position(frequency), began = Date()
        spin = Task {
            while !Task.isCancelled {
                let part = 1 - exp(-Date().timeIntervalSince(began) / 0.28)
                turn(to: start + distance * part)
                if part > 0.995 { break }
                try? await Task.sleep(nanoseconds: 8_000_000)
            }
            if !Task.isCancelled { settle() }
        }
    }

    private func settle() {
        spin = nil
        place = nil
    }
}

/// The drawing. The rim is a cylinder seen from the front: marks draw together and fade towards the edges.
private struct WheelFace: View, Animatable {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    var place: Double
    let length: CGFloat

    var animatableData: Double {
        get { place }
        set { place = newValue }
    }

    private static let marks: [(hz: Double, isMajor: Bool)] = {
        var marks: [(hz: Double, isMajor: Bool)] = []
        for decade in [10.0, 100, 1_000, 10_000] {
            // Fine marks where there is room, fewer where the scale draws together.
            let steps = Array(stride(from: 10, to: 20, by: 1)) + Array(stride(from: 20, to: 50, by: 2)) + Array(stride(from: 50, to: 100, by: 5))
            for step in steps {
                let hz = decade * Double(step) / 10
                if (20...20_000).contains(hz) { marks.append((hz, step % 10 == 0)) }
            }
        }
        return marks
    }()
    private static let labels: [Double] = [20] + FrequencyScale.labels + [20_000]

    var body: some View {
        Canvas { context, size in
            let radius = size.width * 0.52
            let baseline = size.height - 30
            func project(_ hz: Double) -> (x: CGFloat, near: Double)? {
                let angle = (FrequencyScale.position(hz) - place) * length / radius
                guard abs(angle) < .pi / 2 else { return nil }
                return (size.width / 2 + radius * sin(angle), cos(angle))
            }
            for mark in Self.marks {
                guard let (x, near) = project(mark.hz) else { continue }
                let height = baseline * (mark.isMajor ? 0.78 : 0.42)
                let line = Path { $0.move(to: CGPoint(x: x, y: baseline)); $0.addLine(to: CGPoint(x: x, y: baseline - height)) }
                context.stroke(line, with: .color(palette.hue(mark.hz).opacity(pow(near, 1.3) * (mark.isMajor ? 1 : 0.6))),
                               style: StrokeStyle(lineWidth: (mark.isMajor ? 4 : 2) * max(0.35, near)))
            }
            for hz in Self.labels {
                guard let (x, near) = project(hz), near > 0.35 else { continue }
                context.draw(Text(l10n.fmt.axis(hz)).font(.system(size: 15, weight: .medium).monospacedDigit())
                    .foregroundColor(palette.secondary.opacity(near)), at: CGPoint(x: x, y: size.height - 11))
            }
            let index = Path { $0.move(to: CGPoint(x: size.width / 2, y: 0)); $0.addLine(to: CGPoint(x: size.width / 2, y: baseline + 4)) }
            context.stroke(index, with: .color(palette.background), style: StrokeStyle(lineWidth: 9))
            context.stroke(index, with: .color(palette.ink), style: StrokeStyle(lineWidth: 3))
        }
    }
}

enum FrequencyText {
    /// The generator shows every hertz it can be set to: "82.4", "1250", "12500".
    static func number(_ hz: Double, _ l10n: L10n) -> String { l10n.fmt.number(hz, digits: hz < 100 ? 1 : 0) }

    /// With the note, by the concert pitch of the person.
    static func spoken(_ hz: Double, _ l10n: L10n, a4: Double) -> String {
        "\(number(hz, l10n)) \(l10n.app.unitHz)" + (Pitch(frequency: hz, a4: a4).map { ", \($0.label)" } ?? "")
    }
}
