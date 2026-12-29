//  NoteButtons.swift
//  AudioSpectrumPro

import SwiftUI

/// The strings of the instrument. The one that is heard lights up in the colour of its frequency; a tap plays the note and
/// keeps the tuner on it.
struct StringButtons: View {
    @EnvironmentObject private var model: TunerModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let strings = model.strings
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.s), count: columns(strings.count)), spacing: Space.s) {
            ForEach(strings.indices, id: \.self) { button(strings[$0], $0) }
        }
        .instrument()
    }

    /// Large targets matter more than one row: six strings stand three by three, as the pegs of a guitar do.
    private func columns(_ count: Int) -> Int {
        if typeSize.isAccessibilitySize { return 2 }
        return count <= 5 ? count : (count + 1) / 2
    }

    private func button(_ note: Int, _ index: Int) -> some View {
        let isLit = model.playing == note || (model.playing == nil && model.reading?.target == note)
        let isLocked = model.locked == note, isTuned = model.tuned.contains(index)
        let number = Tuning.number(at: index, of: model.strings.count)
        return Button { model.tap(note) } label: {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(NoteName.letter(note, flats: model.usesFlats)).font(.system(.title, weight: .semibold).width(.condensed))
                Text(l10n.fmt.number(Double(NoteName.octave(note)))).font(.system(.callout, weight: .medium)).opacity(0.75)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity, minHeight: 64)
            .overlay(alignment: .topTrailing) {
                if isLocked || isTuned {
                    Image(systemName: isLocked ? "lock.fill" : "checkmark.circle.fill")
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(isLit ? palette.onAccent : isLocked ? palette.accent : palette.good)
                        .padding(Space.s)
                }
            }
            .foregroundStyle(isLit ? palette.onAccent : palette.ink)
            .background(isLit ? palette.hue(Pitch.frequency(midi: note, a4: settings.a4)) : palette.raised,
                        in: RoundedRectangle(cornerRadius: Space.corner, style: .continuous))
            .animation(.easeOut(duration: 0.18), value: isLit)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(l10n.tuner.stringLabel(number, NoteName.label(note, flats: model.usesFlats)))
        .accessibilityValue([isLocked ? l10n.tuner.locked : nil, isTuned ? l10n.tuner.inTune : nil].compactMap { $0 }.joined(separator: ", "))
        .accessibilityHint(l10n.tuner.stringHint)
        .accessibilityAddTraits(isLocked ? .isSelected : [])
    }
}

/// One octave of a piano for the chromatic mode. It follows the note that is heard.
struct NoteKeyboard: View {
    @EnvironmentObject private var model: TunerModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @State private var octave = 4

    private static let octaves = 1...7
    private static let white = [0, 2, 4, 5, 7, 9, 11]
    /// Semitone and the white key it stands behind.
    private static let black = [(1, 1), (3, 2), (6, 4), (8, 5), (10, 6)]

    var body: some View {
        VStack(spacing: Space.m) {
            HStack {
                step(-1, "chevron.left", l10n.tuner.octaveDown)
                Text(l10n.tuner.octave(octave)).font(.subheadline.monospacedDigit()).foregroundStyle(palette.secondary)
                    .frame(maxWidth: .infinity)
                step(1, "chevron.right", l10n.tuner.octaveUp)
            }
            GeometryReader { space in
                let gap: CGFloat = 4
                let width = (space.size.width + gap) / 7
                ZStack(alignment: .topLeading) {
                    HStack(spacing: gap) {
                        ForEach(Self.white, id: \.self) { key($0, isBlack: false) }
                    }
                    ForEach(Self.black, id: \.0) { semitone, position in
                        key(semitone, isBlack: true)
                            .frame(width: width * 0.68, height: space.size.height * 0.58)
                            .position(x: CGFloat(position) * width - gap / 2, y: space.size.height * 0.29)
                    }
                }
            }
            .frame(height: 150)
        }
        .instrument()
        .onChange(of: model.reading?.target) { note in
            guard let note, model.locked == nil else { return }
            octave = min(max(NoteName.octave(note), Self.octaves.lowerBound), Self.octaves.upperBound)
        }
    }

    private func step(_ change: Int, _ symbol: String, _ label: String) -> some View {
        Button { octave += change } label: { Image(systemName: symbol) }
            .buttonStyle(.quiet)
            .disabled(!Self.octaves.contains(octave + change))
            .accessibilityLabel(label)
    }

    private func key(_ semitone: Int, isBlack: Bool) -> some View {
        let note = (octave + 1) * 12 + semitone
        let isLit = model.playing == note || (model.playing == nil && model.reading?.target == note)
        let isLocked = model.locked == note
        let color = isLit ? palette.hue(Pitch.frequency(midi: note, a4: settings.a4)) : isBlack ? palette.background : palette.raised
        return Button { model.tap(note) } label: {
            RoundedRectangle(cornerRadius: isBlack ? 7 : 10, style: .continuous)
                .fill(color)
                .overlay(alignment: .bottom) {
                    VStack(spacing: Space.xs) {
                        if isLocked { Image(systemName: "lock.fill").font(.footnote.weight(.bold)) }
                        if !isBlack { Text(NoteName.letter(note)).font(.system(size: 17, weight: .semibold)) }
                    }
                    .foregroundStyle(isLit ? palette.onAccent : isLocked ? palette.accent : palette.secondary)
                    .padding(.bottom, Space.m)
                }
                .animation(.easeOut(duration: 0.18), value: isLit)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(NoteName.label(note))
        .accessibilityValue(isLocked ? l10n.tuner.locked : "")
        .accessibilityHint(l10n.tuner.stringHint)
    }
}
