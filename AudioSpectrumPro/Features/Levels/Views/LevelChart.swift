//  LevelChart.swift
//  AudioSpectrumPro

import SwiftUI

/// A level over time: one line, a soft band around it where the extremes are known, few grid lines with their values.
struct LevelChart: View {
    struct Point {
        var line: Double
        var band: ClosedRange<Double>?
    }

    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    /// Oldest first, nil = nothing was measured.
    let points: [Point?]
    /// Places from edge to edge. Fewer points stand at the right end, where new ones come in. Nil = as many as points.
    var places: Int?
    let scale: ClosedRange<Double>
    let step: Double
    var target: Double?

    let leading: String
    let trailing: String
    /// Room for the values of the grid lines, so that the curve never runs through them.
    @ScaledMetric(relativeTo: .caption2) private var gutter: CGFloat = 28

    var body: some View {
        VStack(spacing: Space.xs) {
            Canvas { context, size in draw(in: context, size: size) }
                .frame(minHeight: 110, maxHeight: 800)
            HStack {
                Text(leading)
                Spacer()
                Text(trailing)
            }
            .font(.caption)
            .foregroundStyle(palette.secondary)
            .padding(.leading, gutter)
        }
        .instrument()
    }

    private func draw(in context: GraphicsContext, size: CGSize) {
        // Half a line of text above and below, for the values of the outer grid lines.
        let margin = gutter / 4
        let height = size.height - margin
        let width = size.width - gutter
        func y(_ level: Double) -> CGFloat {
            let share = (level - scale.lowerBound) / (scale.upperBound - scale.lowerBound)
            return margin + (height - margin) * (1 - min(max(share, 0), 1))
        }
        for level in stride(from: scale.lowerBound, through: scale.upperBound, by: step) {
            context.fill(Path(CGRect(x: gutter, y: y(level), width: width, height: 1)), with: .color(palette.grid))
            context.draw(Text(l10n.fmt.number(level)).font(.caption2.monospacedDigit()).foregroundColor(palette.tertiary),
                         at: CGPoint(x: gutter - 6, y: y(level)), anchor: .trailing)
        }

        let count = max(places ?? points.count, 2)
        let first = count - points.count
        func x(_ index: Int) -> CGFloat { gutter + CGFloat(first + index) / CGFloat(count - 1) * width }
        for run in runs {
            var line = Path(), area = Path()
            line.addLines(run.map { CGPoint(x: x($0.index), y: y($0.point.line)) })
            let top = run.map { CGPoint(x: x($0.index), y: y($0.point.band?.upperBound ?? $0.point.line)) }
            let bottom = run.reversed().map { CGPoint(x: x($0.index), y: $0.point.band.map { y($0.lowerBound) } ?? height) }
            area.addLines(top + bottom)
            area.closeSubpath()
            context.fill(area, with: .color(palette.ink.opacity(0.14)))
            context.stroke(line, with: .color(palette.ink), style: StrokeStyle(lineWidth: 1.75, lineCap: .round, lineJoin: .round))
        }

        if let target {
            var line = Path()
            line.move(to: CGPoint(x: gutter, y: y(target)))
            line.addLine(to: CGPoint(x: size.width, y: y(target)))
            context.stroke(line, with: .color(palette.secondary), style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
            context.draw(Text(l10n.fmt.number(target)).font(.caption2.weight(.semibold).monospacedDigit()).foregroundColor(palette.ink),
                         at: CGPoint(x: size.width, y: y(target) - 2), anchor: .bottomTrailing)
        }
    }

    /// Stretches without a hole.
    private var runs: [[(index: Int, point: Point)]] {
        var runs: [[(index: Int, point: Point)]] = [[]]
        for (index, point) in points.enumerated() {
            if let point { runs[runs.count - 1].append((index, point)) } else if runs.last?.isEmpty == false { runs.append([]) }
        }
        return runs.filter { !$0.isEmpty }
    }
}
