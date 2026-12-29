//  SpectrumReadout.swift
//  AudioSpectrumPro

import SwiftUI

/// The answer of the screen: the frequency of the strongest tone or of the cursor, its note and its level.
struct SpectrumReadout: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @ObservedObject var model: SpectrumModel
    @ObservedObject var readings: SpectrumReadings
    /// One line for the full-screen chart.
    var isCompact = false

    var body: some View {
        let reading = model.reading(readings.summary)
        if isCompact {
            HStack(alignment: .firstTextBaseline, spacing: Space.m) {
                frequency(reading, size: 44)
                level(reading, size: 28)
                note(reading).font(.subheadline)
                removeButton
            }
        } else if typeSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: Space.xs) {
                HStack { frequency(reading, size: 96); Spacer(); removeButton }
                level(reading, size: 28)
                note(reading).font(.body)
                source(reading)
            }
        } else {
            HStack(alignment: .center, spacing: Space.m) {
                frequency(reading, size: 96)
                Spacer(minLength: 0)
                VStack(alignment: .trailing, spacing: 0) {
                    level(reading, size: 28)
                    note(reading).font(.callout)
                    source(reading)
                }
                removeButton
            }
        }
    }

    private func frequency(_ reading: SpectrumReading?, size: CGFloat) -> some View {
        let parts = reading.map { l10n.fmt.hzParts($0.hz) }
        return Readout(value: parts?.value ?? Fmt.none, unit: parts?.unit, size: size, color: reading.map { palette.hue($0.hz) } ?? palette.tertiary)
    }

    private func level(_ reading: SpectrumReading?, size: CGFloat) -> some View {
        // Moving tenths cannot be read; on a frozen picture they can.
        Readout(value: reading.map { l10n.fmt.number($0.level, digits: model.isFrozen ? 1 : 0) } ?? Fmt.none, unit: l10n.app.unitDB, size: size)
    }

    @ViewBuilder private func note(_ reading: SpectrumReading?) -> some View {
        if let difference = reading?.difference {
            Text(l10n.spectrum.toReference(l10n.fmt.signed(difference) + " " + l10n.app.unitDB)).foregroundStyle(palette.ink)
                .monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
        } else if let reading, model.mode != .bars, let pitch = Pitch(frequency: reading.hz, a4: settings.a4) {
            (Text(verbatim: pitch.label).fontWeight(.semibold).foregroundColor(palette.ink)
             + Text(verbatim: "  " + l10n.spectrum.cents(l10n.fmt.signed(pitch.cents, digits: 0))).foregroundColor(palette.secondary))
                .monospacedDigit().lineLimit(1)
        } else if let reading, model.mode == .bars {
            let edges = ThirdOctave.edges(ThirdOctave.index(of: reading.hz))
            Text(verbatim: "\(l10n.fmt.axis(edges.lowerBound.rounded2)) – \(l10n.fmt.axis(edges.upperBound.rounded2))")
                .foregroundStyle(palette.secondary).monospacedDigit().lineLimit(1)
        } else if model.mode == .scope {
            Text(l10n.spectrum.noTone).foregroundStyle(palette.secondary).lineLimit(1).minimumScaleFactor(0.7)
        }
    }

    @ViewBuilder private func source(_ reading: SpectrumReading?) -> some View {
        Group {
            if readings.summary.isClipping {
                Label(l10n.spectrum.clipping, systemImage: "exclamationmark.triangle.fill").foregroundStyle(palette.bad)
            } else if model.mode == .scope {
                if let reading {
                    Text(l10n.spectrum.period) + Text(verbatim: " \(l10n.fmt.number(1_000 / reading.hz, digits: 2)) \(l10n.spectrum.unitMs)")
                }
            } else if let reading {
                Text(reading.isCursor ? l10n.spectrum.cursor : l10n.spectrum.strongest)
            }
        }
        .font(.footnote)
        .foregroundStyle(palette.secondary)
        .monospacedDigit()
        .lineLimit(1)
        .minimumScaleFactor(0.7)
    }

    @ViewBuilder private var removeButton: some View {
        if model.cursor != nil && model.mode != .scope {
            Button { model.cursor = nil } label: {
                Image(systemName: "xmark").font(.footnote.weight(.semibold)).foregroundStyle(palette.secondary)
                    .frame(width: 32, height: 32)
                    .background(palette.raised, in: Circle())
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(l10n.spectrum.removeCursor)
        }
    }
}

private extension Double {
    /// Band edges in three digits are enough: 141 Hz, 1.12 kHz.
    var rounded2: Double { self < 1_000 ? rounded() : (self / 10).rounded() * 10 }
}
