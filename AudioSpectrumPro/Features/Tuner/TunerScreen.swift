//  TunerScreen.swift
//  AudioSpectrumPro

import SwiftUI

struct TunerScreen: View {
    @EnvironmentObject private var model: TunerModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var isSetupOpen = DemoSignal.state == "strings"

    var body: some View {
        GeometryReader { space in
            let isWide = space.size.width > space.size.height && space.size.width > 600
            ScrollView {
                Group {
                    if isWide {
                        HStack(alignment: .center, spacing: Space.xl) {
                            TunerReadout(isShort: space.size.height < 340 && !typeSize.isAccessibilitySize).frame(maxWidth: 560)
                            controls.frame(maxWidth: 420)
                        }
                    } else {
                        let isShort = space.size.height < 540 && !typeSize.isAccessibilitySize
                        VStack(spacing: isShort ? Space.s : Space.l) {
                            setupButton
                            Spacer(minLength: 0)
                            TunerReadout(isShort: isShort)
                            Spacer(minLength: 0)
                            notes
                        }
                        .frame(maxWidth: 720)
                    }
                }
                .padding(.horizontal, Space.edge)
                .padding(.vertical, Space.m)
                .frame(maxWidth: .infinity, minHeight: space.size.height)
            }
            .scrollBounceBehaviorIfNeeded()
        }
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                HelpButton(title: l10n.tuner.title, topics: [
                    ("guitars", l10n.tuner.helpStringsTitle, l10n.tuner.helpStringsText),
                    ("dial.medium", l10n.tuner.helpCentsTitle, l10n.tuner.helpCentsText),
                    ("waveform", l10n.tuner.helpSoundTitle, l10n.tuner.helpSoundText),
                ])
            }
            .flat()
        }
        .sheet(isPresented: $isSetupOpen) { TunerSetup() }
        .onAppear { model.setA4(settings.a4) }
        .onChange(of: settings.a4) { model.setA4($0) }
        .whileListening(start: model.start, stop: model.stop)
    }

    private var controls: some View {
        VStack(spacing: Space.l) {
            setupButton
            notes
        }
    }

    private var setupButton: some View {
        Button { isSetupOpen = true } label: {
            HStack(spacing: Space.s) {
                Text(setupTitle)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 1)
                    .multilineTextAlignment(.center)
                Image(systemName: "chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(palette.accent)
            }
        }
        .buttonStyle(.quiet)
        .accessibilityHint(l10n.tuner.setup)
    }

    private var setupTitle: String {
        var parts = [model.instrument.title(l10n)]
        if let tuning = model.tuning, model.instrument.tunings.count > 1 { parts.append(tuning.name.title(l10n)) }
        if model.instrument.takesCapo && model.capo > 0 { parts.append("\(l10n.tuner.capo) \(l10n.fmt.number(Double(model.capo)))") }
        if settings.a4 != 440 { parts.append("A4 \(l10n.fmt.number(settings.a4))") }
        return parts.joined(separator: " · ")
    }

    @ViewBuilder private var notes: some View {
        if model.strings.isEmpty { NoteKeyboard() } else { StringButtons() }
    }
}

private extension View {
    /// A screen that fits should not move under the finger.
    @ViewBuilder func scrollBounceBehaviorIfNeeded() -> some View {
        if #available(iOS 16.4, *) { scrollBounceBehavior(.basedOnSize) } else { self }
    }
}

/// The dial, the note under it and the verdict in words.
private struct TunerReadout: View {
    @EnvironmentObject private var model: TunerModel
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var width: CGFloat = 353
    /// On a small phone the strings matter more than the size of the note; on its side a phone has no room for a large one.
    var isShort = false

    /// A larger screen is read from further away.
    private var scale: CGFloat { isShort ? 0.75 : max(1, width / 420) }

    var body: some View {
        VStack(spacing: Space.s) {
            ZStack(alignment: .top) {
                TunerDial(live: model.live)
                    .frame(height: width * 0.27 + 40)
                    .background(GeometryReader { space in
                        Color.clear.onAppear { width = space.size.width }.onChange(of: space.size.width) { width = $0 }
                    })
                note.padding(.top, width * 0.235)
            }
            verdict
            if typeSize.isAccessibilitySize {
                VStack(spacing: Space.s) { cents; frequency }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l10n.tuner.dial)
        .accessibilityValue(spoken)
        .accessibilityAddTraits(.updatesFrequently)
        .onChange(of: model.reading?.isInTune) { isInTune in
            if isInTune == true { UIAccessibility.post(notification: .announcement, argument: l10n.tuner.inTune) }
        }
    }

    /// The note between its two numbers, so that the eye finds everything in one place.
    private var note: some View {
        HStack(alignment: .lastTextBaseline, spacing: Space.s) {
            if !typeSize.isAccessibilitySize { cents.frame(maxWidth: .infinity, alignment: .leading) }
            Readout(value: target.map { NoteName.letter($0, flats: model.usesFlats) } ?? Fmt.none,
                    unit: target.map { l10n.fmt.number(Double(NoteName.octave($0))) },
                    size: 128 * scale, color: noteColor)
                .layoutPriority(1)
            if !typeSize.isAccessibilitySize { frequency.frame(maxWidth: .infinity, alignment: .trailing) }
        }
        .opacity(model.reading?.isHeld == true ? 0.55 : 1)
        .instrument()
    }

    private var cents: some View {
        Readout(value: model.reading.map { l10n.fmt.signed($0.cents, digits: 0) } ?? " ",
                unit: model.reading == nil ? nil : l10n.tuner.cents, size: 34 * scale)
    }

    private var frequency: some View {
        Readout(value: model.reading.map { l10n.fmt.number($0.frequency, digits: 1) } ?? " ",
                unit: model.reading == nil ? nil : l10n.app.unitHz, size: 34 * scale)
    }

    private var target: Int? { model.reading?.target ?? model.playing ?? model.locked }

    private var noteColor: Color {
        guard let reading = model.reading else { return palette.tertiary }
        return reading.isClose ? palette.good : palette.ink
    }

    private var verdict: some View {
        Label(verdictText, systemImage: verdictSymbol)
            .font(.system(.title, weight: .semibold))
            .foregroundStyle(verdictColor)
            .multilineTextAlignment(.center)
            .lineLimit(2)
            .minimumScaleFactor(0.6)
            .frame(minHeight: 44)
            .opacity(model.reading?.isHeld == true ? 0.55 : 1)
    }

    private var verdictText: String {
        if let reading = model.reading {
            if reading.isClose { return model.isAllTuned ? l10n.tuner.allInTune : l10n.tuner.inTune }
            return reading.cents < 0 ? l10n.tuner.flat : l10n.tuner.sharp
        }
        if let playing = model.playing { return l10n.tuner.listenTo(NoteName.label(playing, flats: model.usesFlats)) }
        if let locked = model.locked { return l10n.tuner.playString(NoteName.label(locked, flats: model.usesFlats)) }
        return l10n.tuner.playNote
    }

    /// The arrow shows where the pitch has to go.
    private var verdictSymbol: String {
        if let reading = model.reading {
            return reading.isClose ? "checkmark.circle.fill" : reading.cents < 0 ? "arrow.up" : "arrow.down"
        }
        return model.playing == nil ? "ear" : "speaker.wave.2.fill"
    }

    private var verdictColor: Color {
        guard let reading = model.reading else { return palette.secondary }
        return reading.isClose ? palette.good : palette.warning
    }

    private var spoken: String {
        guard let reading = model.reading else { return verdictText }
        let label = NoteName.label(reading.target, flats: model.usesFlats)
        return l10n.tuner.spokenReading(label, l10n.fmt.number(abs(reading.cents)), verdictText)
    }
}
