//  LevelStrip.swift
//  AudioSpectrumPro

import SwiftUI

/// The sound of a measurement as a row of bars. During a sweep time is frequency, so the row is also a frequency
/// axis and takes its colours; what comes after it is the room alone and stays neutral.
struct LevelStrip: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    let trace: LiveBox<LevelTrace>
    let method: RoomMeasurement.Method
    let isRunning: Bool

    private static let bar: CGFloat = 4
    private static let pitch: CGFloat = 7
    /// Level above the quiet room that fills the height, dB.
    private static let span: Float = 55
    private static let labels: CGFloat = 26
    private static let sweep = ExponentialSweep()
    private static let total = sweep.duration + SweepTake.tail

    var body: some View {
        TimelineView(.animation(paused: !isRunning)) { _ in
            // Read here and not inside the drawing: a canvas is drawn again only when something it was given has changed.
            let trace = trace.value
            Canvas { context, size in
                if method == .sweep {
                    drawSweep(trace, in: &context, size: size)
                } else {
                    drawClap(trace, in: &context, size: size)
                }
            }
        }
        .instrument()
        .accessibilityHidden(true)
    }

    // MARK: - Sweep

    private func drawSweep(_ trace: LevelTrace, in context: inout GraphicsContext, size: CGSize) {
        let sweep = Self.sweep, now = isRunning ? trace.sweepTime : nil
        let count = max(1, Int(size.width / Self.pitch)), slot = Self.total / Double(count)
        let middle = size.height / 2
        for index in 0..<count {
            let start = Double(index) * slot
            let isTone = start < sweep.duration
            let color = isTone ? palette.hue(sweep.frequency(at: start)) : palette.secondary
            let height = now.map { start < $0 ? self.height(trace, from: start, to: start + slot, in: size) : Self.bar } ?? Self.bar
            let isPast = now.map { start < $0 } ?? false
            fill(x: CGFloat(index) * Self.pitch, middle: middle, height: height, color.opacity(isPast ? 1 : 0.4), in: &context)
        }
        let width = CGFloat(count) * Self.pitch
        if let now, now < sweep.duration {
            let hz = sweep.frequency(at: now)
            let label = context.resolve(Text(l10n.fmt.hz(hz)).font(.footnote.weight(.semibold).monospacedDigit()).foregroundColor(palette.hue(hz)))
            let half = label.measure(in: size).width / 2
            context.draw(label, at: CGPoint(x: min(max(CGFloat(now / Self.total) * width, half), size.width - half), y: Self.labels / 2))
        } else if now == nil {
            var free: CGFloat = 0
            for hz in [125.0, 500, 2_000, 8_000] {
                let label = context.resolve(Text(l10n.band(hz)).font(.caption).foregroundColor(palette.secondary))
                let x = CGFloat(sweep.time(of: hz) / Self.total) * width
                guard x >= free else { continue }       // large letters leave room for fewer names
                context.draw(label, at: CGPoint(x: x, y: middle + 14), anchor: .topLeading)
                free = x + label.measure(in: size).width + Space.s
            }
        }
    }

    private func height(_ trace: LevelTrace, from start: Double, to end: Double, in size: CGSize) -> CGFloat {
        let first = min(Int(start / LevelMeter.block), trace.levels.count), last = min(Int(end / LevelMeter.block), trace.levels.count)
        return height(trace.levels[first..<max(first, last)].max(), above: trace.background, in: size)
    }

    // MARK: - Clap

    /// The last seconds run from right to left; two dashed lines show how loud a clap has to be.
    private func drawClap(_ trace: LevelTrace, in context: inout GraphicsContext, size: CGSize) {
        let blocks = 8, middle = size.height / 2
        let end = trace.dropped + trace.levels.count
        let newest = end / blocks
        let shift = CGFloat(end % blocks) / CGFloat(blocks) * Self.pitch
        for step in 0..<Int(size.width / Self.pitch) + 1 {
            let group = newest - step
            let first = max(group * blocks - trace.dropped, 0), last = min((group + 1) * blocks - trace.dropped, trace.levels.count)
            let level = first < last ? trace.levels[first..<last].max() : nil
            fill(x: size.width - Self.bar - CGFloat(step) * Self.pitch - shift + Self.pitch, middle: middle,
                 height: height(level, above: trace.background, in: size),
                 level == nil ? palette.tertiary.opacity(0.4) : palette.ink, in: &context)
        }
        let reach = CGFloat(ClapTake.rise / Self.span) * (size.height - 2 * Self.labels) / 2
        for y in [middle - reach, middle + reach] {
            let line = Path { $0.move(to: CGPoint(x: 0, y: y)); $0.addLine(to: CGPoint(x: size.width, y: y)) }
            context.stroke(line, with: .color(palette.secondary), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
        }
        context.draw(Text(l10n.room.loudEnough).font(.caption).foregroundColor(palette.secondary),
                     at: CGPoint(x: 0, y: middle - reach - 4), anchor: .bottomLeading)
    }

    // MARK: - Bars

    private func height(_ level: Float?, above background: Float, in size: CGSize) -> CGFloat {
        guard let level else { return Self.bar }
        let share = CGFloat(min(max((level - background) / Self.span, 0), 1))
        return max(Self.bar, share * (size.height - 2 * Self.labels))
    }

    private func fill(x: CGFloat, middle: CGFloat, height: CGFloat, _ color: Color, in context: inout GraphicsContext) {
        let rect = CGRect(x: x, y: middle - height / 2, width: Self.bar, height: height)
        context.fill(Path(roundedRect: rect, cornerRadius: Self.bar / 2), with: .color(color))
    }
}
