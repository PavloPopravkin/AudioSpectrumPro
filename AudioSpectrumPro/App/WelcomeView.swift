//  WelcomeView.swift
//  AudioSpectrumPro

import SwiftUI

/// The first screen: shows what the app does and explains the question about the microphone before the system asks it.
struct WelcomeView: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let start: () -> Void

    var body: some View {
        GeometryReader { space in
            ScrollView {
                VStack(spacing: 0) {
                    SoundHills()
                        .frame(height: max(180, space.size.height * 0.42))
                        .accessibilityHidden(true)
                    VStack(spacing: Space.m) {
                        Text(l10n.app.micAskTitle)
                            .font(.largeTitle.weight(.bold))
                            .foregroundStyle(palette.ink)
                        Text(l10n.app.micAskText)
                            .font(.body)
                            .foregroundStyle(palette.secondary)
                        Button(l10n.app.continueButton, action: start)
                            .buttonStyle(.primary)
                            .padding(.top, Space.l)
                    }
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: 420)
                    .padding(Space.xl)
                }
                .frame(maxWidth: .infinity, minHeight: space.size.height)
            }
        }
    }
}

/// The picture of the app icon, breathing like quiet music.
private struct SoundHills: View {
    @Environment(\.palette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Centre, width and height of a hill, and how often it swells.
    private static let hills: [(x: Double, width: Double, height: Double, speed: Double)] = [
        (0.215, 0.092, 0.30, 1.9), (0.50, 0.098, 0.70, 1.3), (0.775, 0.085, 0.40, 2.3)
    ]

    var body: some View {
        TimelineView(.animation(paused: reduceMotion)) { timeline in
            let time = reduceMotion ? 0 : timeline.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                var path = Path()
                path.move(to: CGPoint(x: 0, y: size.height))
                for x in stride(from: 0, through: size.width, by: 2) {
                    let level = Self.level(x / size.width, time)
                    path.addLine(to: CGPoint(x: x, y: size.height * (1 - level)))
                }
                path.addLine(to: CGPoint(x: size.width, y: size.height))
                path.closeSubpath()
                context.fill(path, with: .linearGradient(palette.spectrum, startPoint: .zero, endPoint: CGPoint(x: size.width, y: 0)))
            }
        }
        .instrument()
    }

    private static func level(_ x: Double, _ time: Double) -> Double {
        hills.reduce(0.10) { sum, hill in
            let swell = 1 + 0.16 * sin(time * hill.speed) + 0.07 * sin(time * hill.speed * 2.7 + hill.x * 9)
            return sum + hill.height * swell * exp(-pow((x - hill.x) / hill.width, 2))
        }
    }
}
