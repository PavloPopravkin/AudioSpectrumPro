//  RoomCharts.swift
//  AudioSpectrumPro

import SwiftUI

/// Reverberation time of every octave band, in the colours of the frequencies. A second room stands paler beside it.
struct BandBars: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    @Environment(\.dynamicTypeSize) private var typeSize
    let measurement: RoomMeasurement
    var other: RoomMeasurement?
    /// For VoiceOver, which cannot tell the rooms apart by colour.
    var names: (own: String, other: String)?

    private struct Row: Identifiable {
        let hz: Double
        let band: BandDecay?
        let other: BandDecay?
        var id: Double { hz }
    }

    private var rows: [Row] {
        let all = Set(measurement.bands.map(\.hz)).union(other?.bands.map(\.hz) ?? []).sorted()
        return all.map { hz in
            Row(hz: hz, band: measurement.bands.first { $0.hz == hz }, other: other?.bands.first { $0.hz == hz })
        }
    }

    private var longest: Double {
        max(0.3, (measurement.bands + (other?.bands ?? [])).compactMap(\.seconds).max() ?? 1)
    }

    var body: some View {
        Group {
            if typeSize.isAccessibilitySize { lines } else { columns.frame(height: 190) }
        }
        .instrument()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l10n.room.perBand)
        .accessibilityValue(spokenRooms)
    }

    private var spokenRooms: String {
        guard let other, let names else { return spoken(measurement) }
        return "\(names.own): \(spoken(measurement)). \(names.other): \(spoken(other))"
    }

    private func spoken(_ measurement: RoomMeasurement) -> String {
        measurement.bands.map { band in
            band.seconds.map { l10n.room.bandValue(l10n.band(band.hz), l10n.fmt.seconds($0)) } ?? l10n.room.bandNone(l10n.band(band.hz))
        }.joined(separator: ", ")
    }

    private var columns: some View {
        HStack(alignment: .bottom, spacing: Space.s) {
            ForEach(rows) { row in
                VStack(spacing: 6) {
                    GeometryReader { space in
                        HStack(alignment: .bottom, spacing: 3) {
                            column(row.band, height: space.size.height, isOther: false)
                            if other != nil { column(row.other, height: space.size.height, isOther: true) }
                        }
                        .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                    VStack(spacing: 0) {
                        value(row.band).foregroundStyle(palette.ink)
                        if other != nil { value(row.other).foregroundStyle(palette.secondary) }
                        Text(l10n.fmt.axis(row.hz)).font(.footnote).foregroundStyle(palette.secondary).padding(.top, 2)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }

    private func column(_ band: BandDecay?, height: CGFloat, isOther: Bool) -> some View {
        let share = CGFloat((band?.seconds ?? 0) / longest)
        return Rectangle()
            .fill(band?.seconds == nil ? palette.raised : palette.hue(band?.hz ?? 0).opacity(isOther ? 0.4 : 1))
            .frame(height: max(4, share * height))
    }

    /// Rows with room for large letters.
    private var lines: some View {
        VStack(alignment: .leading, spacing: Space.m) {
            ForEach(rows) { row in
                VStack(alignment: .leading, spacing: Space.xs) {
                    HStack(spacing: Space.m) {
                        Text(l10n.band(row.hz)).font(.body).foregroundStyle(palette.secondary)
                        Spacer(minLength: 0)
                        value(row.band, font: .body).foregroundStyle(palette.ink)
                        if other != nil { value(row.other, font: .body).foregroundStyle(palette.secondary) }
                    }
                    line(row.band, hz: row.hz, isOther: false)
                    if other != nil { line(row.other, hz: row.hz, isOther: true) }
                }
            }
        }
    }

    private func line(_ band: BandDecay?, hz: Double, isOther: Bool) -> some View {
        GeometryReader { space in
            Rectangle().fill(band?.seconds == nil ? palette.raised : palette.hue(hz).opacity(isOther ? 0.4 : 1))
                .frame(width: max(8, space.size.width * CGFloat((band?.seconds ?? 0) / longest)))
        }
        .frame(height: 8)
    }

    private func value(_ band: BandDecay?, font: Font = .subheadline) -> some View {
        let number = band?.seconds.map { l10n.fmt.number($0, digits: 2) } ?? Fmt.none
        return Text(verbatim: (band?.seconds != nil && band?.isRough == true ? "≈" : "") + number)
            .font(font.weight(.semibold).monospacedDigit())
    }
}

/// The falling level of one band with the straight line that gave the time, down to the noise.
struct DecayChart: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    let band: BandDecay

    private var length: Double { max(0.1, Double(band.curve.count) * band.step) }
    private static let bottom = -60.0

    var body: some View {
        Canvas { context, size in
            let axis: CGFloat = 34, foot: CGFloat = 20
            let plot = CGRect(x: axis, y: 6, width: size.width - axis, height: size.height - foot - 6)
            func point(_ time: Double, _ level: Double) -> CGPoint {
                CGPoint(x: plot.minX + plot.width * time / length, y: plot.minY + plot.height * max(level, Self.bottom) / Self.bottom)
            }
            func text(_ string: String) -> Text { Text(string).font(.caption).foregroundColor(palette.tertiary) }

            for level in stride(from: 0.0, through: Self.bottom, by: -20) {
                let y = point(0, level).y
                context.stroke(Path { $0.move(to: CGPoint(x: plot.minX, y: y)); $0.addLine(to: CGPoint(x: plot.maxX, y: y)) }, with: .color(palette.grid))
                context.draw(text(l10n.fmt.number(level)), at: CGPoint(x: axis - 6, y: y), anchor: .trailing)
            }
            let every = length > 4 ? 1 : length > 1.6 ? 0.5 : length > 0.6 ? 0.2 : 0.1
            for time in stride(from: every, to: length, by: every) where point(time, 0).x < plot.maxX - 14 {
                context.draw(text(l10n.fmt.number(time, digits: 1)), at: CGPoint(x: point(time, 0).x, y: size.height), anchor: .bottom)
            }
            context.draw(text(l10n.app.unitSeconds), at: CGPoint(x: plot.maxX, y: size.height), anchor: .bottomTrailing)

            context.clip(to: Path(plot.insetBy(dx: 0, dy: -2)))
            let curve = Path { path in
                for (index, level) in band.curve.enumerated() {
                    let place = point(Double(index) * band.step, Double(level))
                    index == 0 ? path.move(to: place) : path.addLine(to: place)
                }
            }
            context.stroke(curve, with: .color(palette.hue(band.hz)), style: StrokeStyle(lineWidth: 2.5, lineJoin: .round))
            if let seconds = band.seconds, let basis = band.basis, let start = band.curve.firstIndex(where: { $0 <= -5 }) {
                // Through the point at -5 dB, over the part that was read.
                let from = Double(start) * band.step, fall = 60 / seconds
                let line = Path { path in
                    path.move(to: point(from, -5))
                    path.addLine(to: point(from + (-5 - basis.bottom) / fall, basis.bottom))
                }
                context.stroke(line, with: .color(palette.ink), style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
            }
        }
        .instrument()
        .accessibilityElement()
        .accessibilityLabel(l10n.room.decay)
        .accessibilityValue(band.seconds.map { l10n.room.decayValue(l10n.band(band.hz), l10n.fmt.seconds($0)) } ?? l10n.room.bandNone(l10n.band(band.hz)))
    }
}
