//  SweepRange.swift
//  AudioSpectrumPro

import SwiftUI

/// The whole audible band with two handles for the ends of the sweep and a line where it is now.
struct SweepRange: View {
    @EnvironmentObject private var model: GeneratorModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n

    private static let height: CGFloat = 64
    private static let touch: CGFloat = 44

    var body: some View {
        GeometryReader { space in
            let width = space.size.width - Self.touch
            let low = FrequencyScale.position(model.sweepLow) * width, high = FrequencyScale.position(model.sweepHigh) * width
            ZStack(alignment: .topLeading) {
                band.opacity(0.22)
                band.mask(alignment: .leading) {
                    Rectangle().frame(width: max(high - low, 0)).offset(x: Self.touch / 2 + low)
                }
                if model.isOn { runner(width) }
                handle(at: low, width: width, label: l10n.generator.sweepFrom, value: model.sweepLow) { model.setSweep(low: $0) }
                handle(at: high, width: width, label: l10n.generator.sweepTo, value: model.sweepHigh) { model.setSweep(high: $0) }
                Canvas { context, size in
                    for hz in [20.0, 100, 1_000, 10_000] {
                        context.draw(Text(l10n.fmt.axis(hz)).font(.footnote.monospacedDigit()).foregroundColor(palette.tertiary),
                                     at: CGPoint(x: Self.touch / 2 + FrequencyScale.position(hz) * width, y: Self.height + 14))
                    }
                }
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
            .coordinateSpace(name: "range")
        }
        .frame(height: Self.height + 26)
        .instrument()
    }

    private var band: some View {
        Rectangle().fill(LinearGradient(gradient: palette.spectrum, startPoint: .leading, endPoint: .trailing))
            .frame(height: 16)
            .padding(.horizontal, Self.touch / 2)
            .frame(height: Self.height)
            .accessibilityHidden(true)
    }

    private func runner(_ width: CGFloat) -> some View {
        TimelineView(.animation) { _ in
            Rectangle().fill(palette.ink).frame(width: 3, height: 44)
                .offset(x: Self.touch / 2 - 2 + FrequencyScale.position(model.sweepPlace.value) * width, y: (Self.height - 44) / 2)
        }
        .accessibilityHidden(true)
    }

    private func handle(at x: CGFloat, width: CGFloat, label: String, value: Double, set: @escaping (Double) -> Void) -> some View {
        // Like the cap of a fader, set apart from the band by a gap in the colour of the background.
        RoundedRectangle(cornerRadius: Space.inner).fill(palette.accent)
            .frame(width: 12, height: 36)
            .padding(.horizontal, 3)
            .background(palette.background)
            .frame(width: Self.touch, height: Self.height)
            .contentShape(Rectangle())
            .offset(x: x)
            .gesture(DragGesture(minimumDistance: 1, coordinateSpace: .named("range"))
                .onChanged { set(FrequencyScale.hz(($0.location.x - Self.touch / 2) / width)) }
                .onEnded { _ in model.sweepChanged() })
            .accessibilityElement()
            .accessibilityLabel(label)
            .accessibilityValue(FrequencyText.spoken(value, l10n, a4: settings.a4))
            .accessibilityAdjustableAction { direction in
                set(value * pow(2, direction == .increment ? 1.0 / 3 : -1.0 / 3))
                model.sweepChanged()
            }
    }
}
