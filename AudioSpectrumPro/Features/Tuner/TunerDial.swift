//  TunerDial.swift
//  AudioSpectrumPro

import SwiftUI

/// A wide arc from -50 to +50 cents with a needle. The space under the arc belongs to the note.
struct TunerDial: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    let live: LiveBox<TunerFrame?>
    @State private var motion = Motion()

    /// Half of the arc.
    private static let sweep = 54.0
    private static let range = 50.0
    private static let thickness: CGFloat = 16

    /// Changes on every frame of the drawing, so it is a plain object that no view watches.
    private final class Motion {
        var needle = Needle()
        var strength = Needle()
    }

    private static func radius(_ width: CGFloat) -> CGFloat { (width / 2 - 6) / sin(sweep * .pi / 180) }

    var body: some View {
        TimelineView(.animation) { timeline in
            Canvas { context, size in
                draw(in: &context, size: size, at: timeline.date.timeIntervalSinceReferenceDate)
            }
        }
        .instrument()
        .accessibilityHidden(true)
    }

    private func draw(in context: inout GraphicsContext, size: CGSize, at now: Double) {
        let frame = live.value
        // The needle goes a little past the end of the scale, as far as the pin of a real one.
        motion.needle.move(to: min(max(frame?.cents ?? 0, -Self.range - 3), Self.range + 3), at: now)
        motion.strength.move(to: frame == nil ? 0 : frame?.isHeld == true ? 0.4 : 1, at: now)
        let cents = motion.needle.position, strength = motion.strength.position

        let radius = Self.radius(size.width)
        let center = CGPoint(x: size.width / 2, y: radius + 2)
        func angle(_ cents: Double) -> Angle { .degrees(cents / Self.range * Self.sweep - 90) }
        func point(_ cents: Double, _ distance: CGFloat) -> CGPoint {
            let a = angle(cents).radians
            return CGPoint(x: center.x + distance * cos(a), y: center.y + distance * sin(a))
        }
        func arc(_ from: Double, _ to: Double) -> Path {
            Path { $0.addArc(center: center, radius: radius - Self.thickness / 2,
                             startAngle: angle(min(from, to)), endAngle: angle(max(from, to)), clockwise: false) }
        }

        let isInTune = frame?.isClose ?? false
        let color = isInTune ? palette.good : palette.warning
        let band = StrokeStyle(lineWidth: Self.thickness)
        context.stroke(arc(-Self.range, Self.range), with: .color(palette.raised), style: band)
        context.stroke(arc(-TuningJudge.inTune, TuningJudge.inTune), with: .color(palette.good.opacity(0.45)), style: band)
        // From the middle to the needle: how far there is to go, visible from across a stage.
        if isInTune {
            context.stroke(arc(-TuningJudge.inTune, TuningJudge.inTune), with: .color(color.opacity(strength)), style: band)
        } else if abs(cents) > TuningJudge.inTune {
            context.stroke(arc(cents < 0 ? -TuningJudge.inTune : TuningJudge.inTune, cents),
                           with: .color(color.opacity(strength)), style: band)
        }

        for mark in stride(from: -50, through: 50, by: 10) {
            let isLong = mark % 50 == 0
            let line = Path { path in
                path.move(to: point(Double(mark), radius - Self.thickness - 6))
                path.addLine(to: point(Double(mark), radius - Self.thickness - (isLong ? 20 : 13)))
            }
            context.stroke(line, with: .color(isLong ? palette.secondary : palette.tertiary),
                           style: StrokeStyle(lineWidth: isLong ? 2.5 : 1.5, lineCap: .round))
        }
        for mark in [-50, 50] {
            let label = Text(l10n.fmt.signed(Double(mark), digits: 0)).font(.system(size: 13).monospacedDigit()).foregroundColor(palette.tertiary)
            context.draw(label, at: point(Double(mark) * 0.93, radius - Self.thickness - 34))
        }

        let tip = point(cents, radius + 1), foot = radius * 0.6
        let side = angle(cents).radians + .pi / 2
        let base = point(cents, foot)
        let needle = Path { path in
            path.move(to: tip)
            path.addLine(to: CGPoint(x: base.x + 4 * cos(side), y: base.y + 4 * sin(side)))
            path.addArc(center: base, radius: 4, startAngle: .radians(side), endAngle: .radians(side + .pi), clockwise: false)
            path.closeSubpath()
        }
        // A cut in the colour of the background keeps the needle apart from the band.
        context.stroke(needle, with: .color(palette.background), style: StrokeStyle(lineWidth: 5, lineJoin: .round))
        context.fill(needle, with: .color((isInTune ? palette.good : palette.ink).opacity(0.35 + 0.65 * strength)))
    }
}
