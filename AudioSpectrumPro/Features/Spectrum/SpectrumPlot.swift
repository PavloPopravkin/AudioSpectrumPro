//  SpectrumPlot.swift
//  AudioSpectrumPro

import SwiftUI

/// One still picture of the spectrum, the bars or the wave. The live chart draws it anew for every frame of the screen,
/// the shared picture once.
struct SpectrumPlot: View {
    struct Content {
        var mode: SpectrumMode
        var frame: SpectrumFrame
        /// Upper end of the levels and how many dB are under it.
        var top: Double
        var span: Double
        var gain: Double
        var isTilted: Bool
        /// Amplitude at the upper edge of the oscilloscope.
        var waveTop: Double
        var showsHold: Bool
        var reference: SpectrumReference?
        var cursor: Double?
        var labels: [SpectrumPeak]
        var strongest: Double?
        var tone: Double?
        var growth: Double
        /// Space at the top that controls lie over: the grid goes under it, the curve does not.
        var topInset: CGFloat = 0
    }

    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    @EnvironmentObject private var settings: AppSettings
    let content: Content

    var body: some View {
        Canvas { context, size in
            PlotDrawing(content: content, palette: palette, l10n: l10n, a4: settings.a4, size: size, context: context).draw()
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .instrument()
    }

    /// The frequency under a point of the chart.
    static func hz(at x: CGFloat, width: CGFloat, mode: SpectrumMode) -> Double {
        let place = Double(min(max(x / max(width, 1), 0), 1))
        return mode == .bars ? ThirdOctave.nominal(ThirdOctave.index(of: ThirdOctave.hz(place))) : FrequencyScale.hz(place)
    }
}

private struct PlotDrawing {
    let content: SpectrumPlot.Content
    let palette: Palette
    let l10n: L10n
    let a4: Double
    let size: CGSize
    let context: GraphicsContext
    /// Where curves are drawn. The axis is under it.
    private let area: CGRect

    init(content: SpectrumPlot.Content, palette: Palette, l10n: L10n, a4: Double, size: CGSize, context: GraphicsContext) {
        self.content = content
        self.palette = palette
        self.l10n = l10n
        self.a4 = a4
        self.size = size
        self.context = context
        let axis = context.resolve(Text(verbatim: "0").font(.caption2)).measure(in: size).height + Space.s
        area = CGRect(x: 0, y: content.topInset, width: size.width, height: max(size.height - axis - content.topInset, 1))
    }

    func draw() {
        switch content.mode {
        case .spectrum: drawFrequencyAxis(); drawLevelLines(); drawLine(); drawLevelNames(); drawMarks()
        case .bars:     drawFrequencyAxis(); drawLevelLines(); drawBars(); drawLevelNames()
        case .scope:    drawWave()
        }
    }

    // MARK: - Axes

    private func x(_ hz: Double) -> CGFloat {
        area.width * CGFloat(content.mode == .bars ? ThirdOctave.position(hz) : FrequencyScale.position(hz))
    }

    private func y(_ level: Double) -> CGFloat {
        let depth = (content.top - level) / content.span
        return area.maxY - area.height * CGFloat(min(max(1 - depth, 0), 1.02) * content.growth)
    }

    /// Height on the chart of a measured level at a frequency.
    private func y(_ level: Float, hz: Double) -> CGFloat {
        y(Double(level) + content.gain + (content.isTilted ? SpectrumRange.tilt(at: hz) : 0))
    }

    private func drawFrequencyAxis() {
        if content.mode == .spectrum {
            var lines = Path()
            for hz in FrequencyScale.lines where hz > FrequencyScale.low && hz < FrequencyScale.high {
                lines.move(to: CGPoint(x: x(hz), y: 0))
                lines.addLine(to: CGPoint(x: x(hz), y: area.maxY))
            }
            context.stroke(lines, with: .color(palette.grid.opacity(0.55)), lineWidth: 0.5)
        }
        // The round numbers first: when there is little room, the others give way.
        let order = [100, 1_000, 10_000] + FrequencyScale.labels.filter { ![100, 1_000, 10_000].contains($0) }
        var taken: [CGRect] = []
        for hz in order {
            let text = context.resolve(Text(l10n.fmt.axis(hz)).font(.caption2.monospacedDigit()).foregroundColor(palette.secondary))
            let measured = text.measure(in: size)
            let frame = CGRect(x: x(hz) - measured.width / 2, y: area.maxY + Space.s / 2, width: measured.width, height: measured.height)
            guard !taken.contains(where: { $0.insetBy(dx: -5, dy: 0).intersects(frame) }) else { continue }
            taken.append(frame)
            context.draw(text, in: frame)
        }
    }

    /// Where the lines of the levels lie, every 20 dB.
    private var levels: [(level: Double, height: CGFloat)] {
        let step = 20.0
        return stride(from: (content.top / step).rounded(.down) * step, to: content.top - content.span, by: -step).map {
            ($0, area.minY + area.height * CGFloat((content.top - $0) / content.span))
        }
    }

    private func drawLevelLines() {
        var lines = Path()
        for (_, height) in levels {
            lines.move(to: CGPoint(x: 0, y: height))
            lines.addLine(to: CGPoint(x: size.width, y: height))
        }
        context.stroke(lines, with: .color(palette.grid), lineWidth: 0.5)
    }

    /// On the right, where music is quiet, and over the curve, so that a loud sound does not hide them.
    private func drawLevelNames() {
        for (level, height) in levels where height > area.minY + 14 {
            let text = context.resolve(Text(l10n.fmt.db(level, digits: 0)).font(.caption2.monospacedDigit()).foregroundColor(palette.secondary))
            let measured = text.measure(in: size)
            let frame = CGRect(x: size.width - Space.s - measured.width, y: height - 3 - measured.height,
                               width: measured.width, height: measured.height)
            context.fill(Path(roundedRect: frame.insetBy(dx: -4, dy: -1), cornerRadius: 5), with: .color(palette.background.opacity(0.8)))
            context.draw(text, in: frame)
        }
    }

    // MARK: - Spectrum

    private var hues: GraphicsContext.Shading {
        .linearGradient(palette.spectrum, startPoint: .zero, endPoint: CGPoint(x: area.width, y: 0))
    }

    private func curve(_ values: [Float]) -> Path {
        let step = area.width / CGFloat(values.count - 1)
        return Path { path in
            for (column, level) in values.enumerated() {
                let hz = content.isTilted ? FrequencyScale.hz(Double(column) / Double(values.count - 1)) : 0
                let point = CGPoint(x: CGFloat(column) * step, y: y(level, hz: hz))
                if column == 0 { path.move(to: point) } else { path.addLine(to: point) }
            }
        }
    }

    private func drawLine() {
        let line = curve(content.frame.line)
        var body = line
        body.addLine(to: CGPoint(x: area.maxX, y: area.maxY))
        body.addLine(to: CGPoint(x: 0, y: area.maxY))
        body.closeSubpath()
        context.drawLayer { layer in
            layer.fill(body, with: hues)
            // Full colour where the sound is loud, almost none at the baseline: the height is what the eye should read.
            layer.blendMode = .destinationIn
            layer.fill(Path(area.insetBy(dx: 0, dy: -4)), with: .linearGradient(
                Gradient(colors: [.black.opacity(0.62), .black.opacity(0.07)]),
                startPoint: CGPoint(x: 0, y: area.minY + area.height * 0.1), endPoint: CGPoint(x: 0, y: area.maxY)))
        }
        if content.showsHold {
            var faint = context
            faint.opacity = 0.6
            faint.stroke(curve(content.frame.hold), with: hues, lineWidth: 1)
        }
        context.stroke(line, with: hues, style: StrokeStyle(lineWidth: 1.75, lineCap: .round, lineJoin: .round))
        if let reference = content.reference {
            context.stroke(curve(reference.line), with: .color(palette.ink.opacity(0.85)), style: StrokeStyle(lineWidth: 1, lineJoin: .round))
        }
    }

    private func drawMarks() {
        if let hz = content.cursor {
            drawCursor(hz)
        } else if content.labels.isEmpty, let hz = content.strongest {
            drawDot(at: point(hz, on: content.frame.line), hz: hz)
        }
        drawLabels()
    }

    private func point(_ hz: Double, on values: [Float]) -> CGPoint {
        CGPoint(x: x(hz), y: y(Float(SpectrumFrame.level(of: values, at: hz)), hz: hz))
    }

    private func drawCursor(_ hz: Double) {
        let point = point(hz, on: content.frame.line)
        var line = Path()
        line.move(to: CGPoint(x: point.x, y: 0))
        line.addLine(to: CGPoint(x: point.x, y: area.maxY))
        context.stroke(line, with: .color(palette.ink.opacity(0.7)), lineWidth: 1)
        if let reference = content.reference {
            drawDot(at: self.point(hz, on: reference.line), color: palette.ink, radius: 3)
        }
        drawDot(at: point, hz: hz)
    }

    private func drawDot(at point: CGPoint, hz: Double) { drawDot(at: point, color: palette.hue(hz), radius: 5) }

    private func drawDot(at point: CGPoint, color: Color, radius: CGFloat) {
        let circle = CGRect(x: point.x - radius, y: point.y - radius, width: 2 * radius, height: 2 * radius)
        context.fill(Path(ellipseIn: circle.insetBy(dx: -2.5, dy: -2.5)), with: .color(palette.background))
        context.fill(Path(ellipseIn: circle), with: .color(color))
    }

    private func drawLabels() {
        guard !content.labels.isEmpty else { return }
        let texts = content.labels.map { peak -> GraphicsContext.ResolvedText in
            let note = Pitch(frequency: peak.hz, a4: a4)?.label ?? ""
            return context.resolve(Text(l10n.fmt.hz(peak.hz)).font(.footnote.weight(.semibold).monospacedDigit()).foregroundColor(palette.ink)
                                   + Text(verbatim: "\n" + note).font(.caption2).foregroundColor(palette.secondary))
        }
        let anchors = content.labels.map { point($0.hz, on: content.frame.line) }
        let bounds = CGRect(x: Space.s, y: 2, width: size.width - 2 * Space.s, height: area.maxY - 2)
        let frames = LabelPlacer.place(zip(anchors, texts).map { ($0, $1.measure(in: size)) }, in: bounds, beside: content.cursor.map(x))
        for (index, peak) in content.labels.enumerated() {
            if peak.hz != content.cursor { drawDot(at: anchors[index], color: palette.hue(peak.hz), radius: 3.5) }
            guard let frame = frames[index] else { continue }
            context.fill(Path(roundedRect: frame.insetBy(dx: -4, dy: -2), cornerRadius: 6), with: .color(palette.background.opacity(0.78)))
            context.draw(texts[index], in: frame)
        }
    }

    // MARK: - Bars

    private func drawBars() {
        let slot = area.width / CGFloat(ThirdOctave.count)
        let gap = max(slot * 0.16, 1)
        let chosen = content.cursor.map(ThirdOctave.index)
        for band in 0..<ThirdOctave.count {
            let hz = ThirdOctave.nominal(band), color = palette.hue(hz)
            let left = CGFloat(band) * slot + gap / 2, width = slot - gap
            let top = y(content.frame.bands[band], hz: hz)
            let isDim = chosen != nil && chosen != band
            let bar = CGRect(x: left, y: top, width: width, height: max(area.maxY - top, 0))
            context.fill(UnevenBar.path(bar, radius: min(width * 0.28, 5)), with: .color(color.opacity(isDim ? 0.4 : 0.92)))
            let mark = y(content.frame.bandMarks[band], hz: hz)
            if mark < area.maxY - 1 {
                context.fill(Path(CGRect(x: left, y: mark - 3, width: width, height: 2)), with: .color(color.opacity(isDim ? 0.5 : 1)))
            }
            if let reference = content.reference {
                let kept = y(reference.bands[band], hz: hz)
                context.fill(Path(CGRect(x: left - gap / 2, y: kept - 0.75, width: slot, height: 1.5)), with: .color(palette.ink))
            }
        }
    }

    // MARK: - Oscilloscope

    private func drawWave() {
        let wave = content.frame.wave
        let middle = area.midY, half = area.height / 2 * 0.94
        func height(_ value: Double) -> CGFloat { middle - half * CGFloat(min(max(value / content.waveTop, -1.06), 1.06) * content.growth) }

        var lines = Path()
        for share in [-1.0, -0.5, 0.5, 1] {
            let y = height(share * content.waveTop)
            lines.move(to: CGPoint(x: 0, y: y))
            lines.addLine(to: CGPoint(x: size.width, y: y))
        }
        let divisions = 5
        for division in 0...divisions {
            let x = area.width * CGFloat(division) / CGFloat(divisions)
            if division > 0 && division < divisions {
                lines.move(to: CGPoint(x: x, y: 0))
                lines.addLine(to: CGPoint(x: x, y: area.maxY))
            }
            let time = l10n.fmt.number(wave.span * 1_000 * Double(division) / Double(divisions))
            let text = Text(division == divisions ? "\(time) \(l10n.spectrum.unitMs)" : time).font(.caption2.monospacedDigit())
                .foregroundColor(palette.secondary)
            let inset: CGFloat = division == 0 ? Space.s : division == divisions ? -Space.s : 0
            context.draw(text, at: CGPoint(x: x + inset, y: area.maxY + Space.s / 2),
                         anchor: division == 0 ? .topLeading : division == divisions ? .topTrailing : .top)
        }
        context.stroke(lines, with: .color(palette.grid), lineWidth: 0.5)
        var zero = Path()
        zero.move(to: CGPoint(x: 0, y: middle))
        zero.addLine(to: CGPoint(x: size.width, y: middle))
        context.stroke(zero, with: .color(palette.grid.opacity(2)), lineWidth: 1)
        for share in [-0.5, 0.5] {
            // Two digits that count: 0.25, 0.005.
            let value = share * content.waveTop
            let digits = max(Int((-log10(abs(value))).rounded(.up)) + 1, 1)
            context.draw(Text(l10n.fmt.number(value, digits: digits)).font(.caption2.monospacedDigit()).foregroundColor(palette.tertiary),
                         at: CGPoint(x: Space.s, y: height(value) - 1), anchor: .bottomLeading)
        }

        guard wave.count > 1 else { return }
        let line = Path { path in
            for index in 0..<wave.count {
                let point = CGPoint(x: area.width * CGFloat(wave.start + Double(index) * wave.step), y: height(Double(wave.values[index])))
                if index == 0 { path.move(to: point) } else { path.addLine(to: point) }
            }
        }
        let style = StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round)
        context.stroke(line, with: .color(content.tone.map(palette.hue) ?? palette.ink), style: style)
        guard wave.peak >= Oscilloscope.clipping else { return }
        // Everything that touched full scale, drawn once more over the wave.
        let limit = Double(Oscilloscope.clipping)
        var clipped = context
        clipped.clip(to: Path { path in
            path.addRect(CGRect(x: 0, y: 0, width: size.width, height: height(limit) + 2))
            path.addRect(CGRect(x: 0, y: height(-limit) - 2, width: size.width, height: size.height))
        })
        clipped.stroke(line, with: .color(palette.bad), style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
    }
}

private enum UnevenBar {
    /// A bar that is round at the top and stands flat on the baseline.
    static func path(_ rect: CGRect, radius: CGFloat) -> Path {
        let r = min(radius, rect.height)
        return Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
            path.addArc(tangent1End: CGPoint(x: rect.minX, y: rect.minY), tangent2End: CGPoint(x: rect.midX, y: rect.minY), radius: r)
            path.addArc(tangent1End: CGPoint(x: rect.maxX, y: rect.minY), tangent2End: CGPoint(x: rect.maxX, y: rect.maxY), radius: r)
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
            path.closeSubpath()
        }
    }
}

/// Finds room for the names of the peaks.
enum LabelPlacer {
    /// `labels` come in order of importance: a point on the curve and the size of its text. The answer has the same order;
    /// nil where no place is left. No label leaves `bounds`, covers another one, lies on a named point or on the upright
    /// line at `cursor`.
    static func place(_ labels: [(point: CGPoint, size: CGSize)], in bounds: CGRect, beside cursor: CGFloat? = nil) -> [CGRect?] {
        var taken: [CGRect] = []
        return labels.map { label in
            let side = label.size.width / 2 + 10
            for row in 0..<4 {
                for shift in [0, side, -side] {
                    let x = label.point.x - label.size.width / 2 + shift
                    let y = label.point.y - 12 - label.size.height - CGFloat(row) * (label.size.height * 0.6)
                    let frame = CGRect(x: min(max(x, bounds.minX), bounds.maxX - label.size.width), y: max(y, bounds.minY),
                                       width: label.size.width, height: label.size.height)
                    let zone = frame.insetBy(dx: -6, dy: -4)
                    if let cursor, frame.minX - 4 < cursor, cursor < frame.maxX + 4 { continue }
                    if bounds.contains(frame), !taken.contains(where: zone.intersects), !labels.contains(where: { zone.contains($0.point) }) {
                        taken.append(frame)
                        return frame
                    }
                }
            }
            return nil
        }
    }
}
