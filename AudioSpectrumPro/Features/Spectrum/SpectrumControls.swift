//  SpectrumControls.swift
//  AudioSpectrumPro

import SwiftUI

struct SpectrumModePicker: View {
    @Environment(\.l10n) private var l10n
    @ObservedObject var model: SpectrumModel

    var body: some View {
        Picker(l10n.spectrum.mode, selection: $model.mode) {
            ForEach(SpectrumMode.allCases) { Text($0.title(l10n)).tag($0) }
        }
    }
}

extension SpectrumMode {
    func title(_ l10n: L10n) -> String {
        switch self {
        case .spectrum: return l10n.spectrum.modeSpectrum
        case .bars:     return l10n.spectrum.modeBars
        case .scope:    return l10n.spectrum.modeScope
        }
    }

    var symbol: String {
        switch self {
        case .spectrum: return "waveform.path.ecg"
        case .bars:     return "chart.bar.fill"
        case .scope:    return "waveform.path"
        }
    }
}

/// Freeze, hold, compare and the settings of the chart, in reach of the thumb.
struct SpectrumControls: View {
    @Environment(\.l10n) private var l10n
    @ObservedObject var model: SpectrumModel
    /// Symbols without words, for the full-screen chart.
    var isCompact = false

    var body: some View {
        if isCompact {
            HStack(spacing: Space.s) {
                buttons.labelStyle(.iconOnly)
                options
            }
        } else {
            ViewThatFits(in: .horizontal) {
                row(.titleAndIcon)
                row(.titleOnly)
                row(CaptionedLabelStyle())
            }
        }
    }

    private func row(_ style: some LabelStyle) -> some View {
        HStack(spacing: Space.s) {
            EqualWidths(spacing: Space.s) { buttons.labelStyle(style) }
            options
        }
        .accessibilityShowsLargeContentViewer()
    }

    @ViewBuilder private var options: some View {
        if model.mode != .scope { OptionsMenu(model: model) }
    }

    /// The buttons share the row evenly under the chart and are as small as possible on top of it.
    private var width: CGFloat? { isCompact ? nil : .infinity }

    @ViewBuilder private var buttons: some View {
        Button { Haptics.press(); model.toggleFreeze() } label: {
            Label(model.isFrozen ? l10n.spectrum.resume : l10n.spectrum.freeze, systemImage: model.isFrozen ? "play.fill" : "pause.fill")
                .frame(maxWidth: width)
        }
        .buttonStyle(.quiet(isOn: model.isFrozen))
        if model.mode == .scope {
            ScopeMenus(model: model, width: width)
        } else {
            Button { model.holdsPeaks.toggle() } label: { Label(l10n.spectrum.hold, systemImage: "arrow.up.to.line").frame(maxWidth: width) }
                .buttonStyle(.quiet(isOn: model.holdsPeaks, isMarked: true))
            Button { model.toggleCompare() } label: { Label(l10n.spectrum.compare, systemImage: "square.on.square").frame(maxWidth: width) }
                .buttonStyle(.quiet(isOn: model.reference != nil, isMarked: true))
        }
    }
}

/// A row of equal widths that asks for enough room for its widest member, so that `ViewThatFits` never picks a row with a cut word.
private struct EqualWidths: Layout {
    let spacing: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let ideal = subviews.map { $0.sizeThatFits(.unspecified) }
        let widest = ideal.map(\.width).max() ?? 0, count = CGFloat(subviews.count)
        return CGSize(width: proposal.width ?? widest * count + spacing * max(count - 1, 0), height: ideal.map(\.height).max() ?? 0)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard !subviews.isEmpty else { return }
        let share = (bounds.width + spacing) / CGFloat(subviews.count)
        for (index, view) in subviews.enumerated() {
            view.place(at: CGPoint(x: bounds.minX + share * CGFloat(index), y: bounds.midY), anchor: .leading,
                       proposal: ProposedViewSize(width: share - spacing, height: bounds.height))
        }
    }
}

/// A symbol over a small word, for languages whose words do not fit side by side: nobody has to guess what a symbol means.
private struct CaptionedLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        VStack(spacing: 2) {
            configuration.icon.font(.footnote.weight(.semibold))
            configuration.title.font(.caption2.weight(.medium)).lineLimit(1).minimumScaleFactor(0.7)
                .dynamicTypeSize(...DynamicTypeSize.xLarge)       // like the words of a tab bar
        }
        .padding(.vertical, 5)
        // The words need the room that the style of the button keeps free at its ends.
        .padding(.horizontal, -8)
    }
}

private struct OptionsMenu: View {
    @Environment(\.l10n) private var l10n
    @ObservedObject var model: SpectrumModel

    var body: some View {
        Menu {
            Picker(l10n.spectrum.averaging, selection: $model.isSlow) {
                Text(l10n.spectrum.averagingFast(l10n.fmt.seconds(0.125, digits: 3))).tag(false)
                Text(l10n.spectrum.averagingSlow(l10n.fmt.seconds(1, digits: 0))).tag(true)
            }
            if model.mode == .spectrum {
                Picker(l10n.spectrum.tilt, selection: $model.isTilted) {
                    Text(l10n.spectrum.tiltNone).tag(false)
                    Text(l10n.spectrum.tiltPerOctave(l10n.fmt.db(3, digits: 0))).tag(true)
                }
            }
            Picker(l10n.spectrum.sensitivity, selection: $model.gain) {
                ForEach([24.0, 18, 12, 6, 0, -6, -12], id: \.self) {
                    Text(verbatim: "\(l10n.fmt.signed($0, digits: 0)) \(l10n.app.unitDB)").tag($0)
                }
            }
            Picker(l10n.spectrum.range, selection: $model.range) {
                ForEach(SpectrumRange.allCases, id: \.self) { range in
                    Text(range.fixed.map {
                        l10n.spectrum.rangeFromTo(l10n.fmt.number($0.lowerBound), l10n.fmt.db($0.upperBound, digits: 0))
                    } ?? l10n.spectrum.automatic).tag(range)
                }
            }
        } label: {
            Label(l10n.spectrum.options, systemImage: "slider.horizontal.3").labelStyle(.iconOnly)
        }
        .pickerStyle(.menu)
        .menuStyle(.button)
        .buttonStyle(.quiet)
    }
}

private struct ScopeMenus: View {
    @Environment(\.l10n) private var l10n
    @ObservedObject var model: SpectrumModel
    let width: CGFloat?

    var body: some View {
        Menu {
            Picker(l10n.spectrum.scopeTime, selection: $model.scopeTime) {
                Text(l10n.spectrum.automatic).tag(0.0)
                ForEach(ScopeTime.choices, id: \.self) { Text(time($0)).tag($0) }
            }
            .pickerStyle(.inline)
        } label: {
            Label(model.scopeTime > 0 ? time(model.scopeTime) : l10n.spectrum.automatic, systemImage: "arrow.left.and.right")
                .frame(maxWidth: width)
        }
        .accessibilityLabel(l10n.spectrum.scopeTime)
        .menuStyle(.button)
        .buttonStyle(.quiet(isOn: model.scopeTime > 0))
        Menu {
            Picker(l10n.spectrum.scopeHeight, selection: $model.scopeHeight) {
                Text(l10n.spectrum.automatic).tag(0.0)
                ForEach([1.0, 2, 5, 10, 20, 50, 100], id: \.self) { Text(verbatim: "× \(l10n.fmt.number($0))").tag($0) }
            }
            .pickerStyle(.inline)
        } label: {
            Label(model.scopeHeight > 0 ? "× \(l10n.fmt.number(model.scopeHeight))" : l10n.spectrum.automatic, systemImage: "arrow.up.and.down")
                .frame(maxWidth: width)
        }
        .accessibilityLabel(l10n.spectrum.scopeHeight)
        .menuStyle(.button)
        .buttonStyle(.quiet(isOn: model.scopeHeight > 0))
    }

    private func time(_ seconds: Double) -> String { "\(l10n.fmt.number(seconds * 1_000)) \(l10n.spectrum.unitMs)" }
}
