//  SignalPictures.swift
//  AudioSpectrumPro

import SwiftUI

/// Two periods of the wave that is played.
struct WavePicture: Shape {
    let shape: WaveShape

    func path(in rect: CGRect) -> Path {
        Path { path in
            let steps = 160
            for step in 0...steps {
                let place = Double(step) / Double(steps)
                let value = shape.ideal(at: (place * 2).truncatingRemainder(dividingBy: 1))
                let point = CGPoint(x: rect.minX + rect.width * place, y: rect.midY - rect.height / 2 * value)
                step == 0 ? path.move(to: point) : path.addLine(to: point)
            }
        }
    }
}

/// How the energy of the noise lies over the frequencies, drawn like the line of the spectrum screen:
/// pink noise falls by 3 dB per octave, white noise is level.
struct NoisePicture: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    let isPink: Bool
    let isOn: Bool

    /// Height of the picture in dB: ten octaves of pink noise fall by 30.
    private static let range = 42.0

    var body: some View {
        Canvas { context, size in
            let floor = size.height - 24
            func y(_ place: Double) -> CGFloat { floor * (isPink ? (6 + 30 * place) / Self.range : 14 / Self.range) }
            let line = Path { $0.move(to: CGPoint(x: 0, y: y(0))); $0.addLine(to: CGPoint(x: size.width, y: y(1))) }
            var area = line
            area.addLine(to: CGPoint(x: size.width, y: floor))
            area.addLine(to: CGPoint(x: 0, y: floor))
            let colors = GraphicsContext.Shading.linearGradient(palette.spectrum, startPoint: .zero, endPoint: CGPoint(x: size.width, y: 0))
            var faded = context
            faded.opacity = isOn ? 0.45 : 0.16
            faded.fill(area, with: colors)
            context.stroke(line, with: colors, style: StrokeStyle(lineWidth: 3))
            for hz in [100.0, 1_000, 10_000] {
                context.draw(Text(l10n.fmt.axis(hz)).font(.footnote.monospacedDigit()).foregroundColor(palette.tertiary),
                             at: CGPoint(x: size.width * FrequencyScale.position(hz), y: size.height - 9))
            }
        }
        .frame(height: 170)
        .animation(.easeOut(duration: 0.2), value: isOn)
        .instrument()
        .accessibilityHidden(true)
    }
}
