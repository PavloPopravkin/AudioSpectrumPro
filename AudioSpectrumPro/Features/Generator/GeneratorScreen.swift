//  GeneratorScreen.swift
//  AudioSpectrumPro

import SwiftUI

struct GeneratorScreen: View {
    @EnvironmentObject private var model: GeneratorModel
    @EnvironmentObject private var hub: AudioHub
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        GeometryReader { space in
            let isWide = space.size.width > space.size.height && space.size.width > 600
            VStack(spacing: 0) {
                page(isWide: isWide)
                if !isWide {
                    // How loud it is and how to stop it: always under the thumb, whatever else has to scroll.
                    VStack(spacing: Space.m) {
                        if !typeSize.isAccessibilitySize { level }
                        playButton
                    }
                    .frame(maxWidth: 720)
                    .padding(.horizontal, Space.edge)
                    .padding(.vertical, Space.m)
                }
            }
            .frame(maxWidth: .infinity)
        }
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                HelpButton(title: l10n.generator.title, topics: [
                    ("speaker.wave.2", l10n.generator.helpLevelTitle, l10n.generator.helpLevelText),
                    ("arrow.up.right", l10n.generator.helpSweepTitle, l10n.generator.helpSweepText),
                    ("chart.bar", l10n.generator.helpNoiseTitle, l10n.generator.helpNoiseText),
                    ("hifispeaker.2", l10n.generator.helpOutputTitle, l10n.generator.helpOutputText),
                    ("square.on.square", l10n.generator.helpTabsTitle, l10n.generator.helpTabsText),
                ])
            }
            .flat()
        }
    }

    /// Fills the space above the button and scrolls when the text is larger than that.
    private func page(isWide: Bool) -> some View {
        GeometryReader { space in
            ScrollView {
                Group {
                    if isWide {
                        HStack(alignment: .top, spacing: Space.xl) {
                            VStack(spacing: Space.l) { kindPicker; signal(isTight: false) }.frame(maxWidth: 620)
                            VStack(spacing: Space.l) { sound(hasLevel: true); playButton }.frame(maxWidth: 380)
                        }
                    } else {
                        // Anything smaller than the largest iPhones: closer together, so that nothing hides under the edge.
                        let isTight = space.size.height < 560
                        VStack(spacing: isTight ? Space.m : Space.l) {
                            kindPicker
                            Spacer(minLength: 0)
                            signal(isTight: isTight)
                            Spacer(minLength: 0)
                            sound(hasLevel: typeSize.isAccessibilitySize)
                        }
                        .frame(maxWidth: 720)
                    }
                }
                .padding(.horizontal, Space.edge)
                .padding(.vertical, Space.m)
                .frame(maxWidth: .infinity, minHeight: space.size.height)
            }
        }
    }

    private var kindPicker: some View {
        Segments(l10n.generator.title, selection: $model.kind, choices: [.tone, .sweep, .pink, .white]) { kind in
            switch kind {
            case .tone:  return l10n.generator.kindTone
            case .sweep: return l10n.generator.kindSweep
            case .pink:  return l10n.generator.kindPink
            case .white: return l10n.generator.kindWhite
            }
        }
    }

    @ViewBuilder private func signal(isTight: Bool) -> some View {
        switch model.kind {
        case .tone:  ToneControls(isTight: isTight)
        case .sweep: SweepControls(isTight: isTight)
        case .pink:  noise(l10n.generator.pinkTitle, l10n.generator.pinkText)
        case .white: noise(l10n.generator.whiteTitle, l10n.generator.whiteText)
        }
    }

    private func noise(_ title: String, _ text: String) -> some View {
        VStack(alignment: .leading, spacing: Space.m) {
            NoisePicture(isPink: model.kind == .pink, isOn: model.isOn).padding(.bottom, Space.s)
            Text(title).font(.title2.weight(.semibold)).foregroundStyle(palette.ink)
            Text(text).font(.body).foregroundStyle(palette.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - How it sounds

    private var level: some View {
        VStack(spacing: Space.xs) {
            HStack {
                Text(l10n.generator.level).foregroundStyle(palette.secondary)
                Spacer()
                Readout(value: l10n.fmt.number(model.level), unit: l10n.app.unitDB, size: 28)
            }
            .accessibilityHidden(true)
            Fader(title: l10n.generator.level, spoken: l10n.fmt.db(model.level, digits: 0),
                  value: Binding(get: { model.level }, set: { model.level = $0.rounded() }), range: GeneratorModel.quietest...model.loudest)
        }
    }

    private func sound(hasLevel: Bool) -> some View {
        VStack(spacing: Space.m) {
            if isTooLowForThePhone { Notice(text: l10n.generator.phoneSpeakerNote) }
            if hasLevel { level }
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Space.s) { choices }
                VStack(alignment: .leading, spacing: Space.s) { choices }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    @ViewBuilder private var choices: some View {
        if model.kind == .tone {
            Menu {
                Picker(l10n.generator.shape, selection: $model.shape) {
                    ForEach(WaveShape.allCases) { Text(name(of: $0)).tag($0) }
                }
            } label: {
                HStack(spacing: Space.s) {
                    WavePicture(shape: model.shape).stroke(palette.accent, style: StrokeStyle(lineWidth: 2, lineJoin: .round))
                        .frame(width: 34, height: 14).accessibilityHidden(true)
                    Text(name(of: model.shape))
                }
            }
            .buttonStyle(.quiet)
            .accessibilityLabel(l10n.generator.shape)
            .accessibilityValue(name(of: model.shape))
        }
        Menu {
            Picker(l10n.generator.output, selection: $model.output) {
                ForEach(SignalOutput.allCases) { Text(name(of: $0)).tag($0) }
            }
        } label: {
            Label("\(l10n.generator.output): \(name(of: model.output))", systemImage: "hifispeaker.2")
        }
        .buttonStyle(.quiet)
        .accessibilityLabel(l10n.generator.output)
        .accessibilityValue(name(of: model.output))
    }

    private func name(of shape: WaveShape) -> String {
        switch shape {
        case .sine:     return l10n.generator.shapeSine
        case .square:   return l10n.generator.shapeSquare
        case .triangle: return l10n.generator.shapeTriangle
        case .saw:      return l10n.generator.shapeSaw
        }
    }

    private func name(of output: SignalOutput) -> String {
        switch output {
        case .both:     return l10n.generator.outputBoth
        case .left:     return l10n.generator.outputLeft
        case .right:    return l10n.generator.outputRight
        case .opposite: return l10n.generator.outputOpposite
        }
    }

    private var isTooLowForThePhone: Bool {
        model.isOn && model.kind == .tone && model.shape == .sine && model.frequency < 200 && hub.route.isBuiltInSpeaker
    }

    private var playButton: some View {
        Button { Haptics.press(); model.toggle() } label: {
            Label(model.isOn ? l10n.generator.stop : l10n.generator.play, systemImage: model.isOn ? "stop.fill" : "play.fill")
        }
        .buttonStyle(.primary)
    }
}

// MARK: - Tone

private struct ToneControls: View {
    @EnvironmentObject private var model: GeneratorModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var isTyping = false
    let isTight: Bool

    private static let quick: [Double] = [31.5, 63, 100, 125, 250, 440, 500, 1_000, 2_000, 4_000, 8_000, 10_000, 16_000]

    var body: some View {
        VStack(spacing: isTight ? Space.m : Space.l) {
            VStack(spacing: 0) {
                Button { isTyping = true } label: {
                    Readout(value: FrequencyText.number(model.frequency, l10n), unit: l10n.app.unitHz, size: isTight ? 80 : 96,
                            color: palette.hue(model.frequency))
                }
                .buttonStyle(.plain)
                .accessibilityHint(l10n.generator.editHint)
                Text(note).font(.title3.monospacedDigit()).foregroundStyle(palette.secondary).instrument()
            }
            FrequencyWheel(frequency: model.frequency, set: model.setFrequency)
            steps
            quickValues
        }
        .frequencyEntry(isPresented: $isTyping, current: model.frequency, set: model.setFrequency)
    }

    private var note: String {
        guard let pitch = Pitch(frequency: model.frequency, a4: settings.a4) else { return " " }
        let cents = pitch.cents.rounded()
        return cents == 0 ? pitch.label : "\(pitch.label)  \(l10n.fmt.signed(cents, digits: 0)) ¢"
    }

    private var steps: some View {
        let count = typeSize.isAccessibilitySize ? 2 : 4
        return LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.s), count: count), spacing: Space.s) {
            step(l10n.generator.thirdDown, l10n.generator.thirdDownSpoken) { $0 * pow(2, -1.0 / 3) }
            step("\u{200E}−1 \(l10n.app.unitHz)") { $0 - 1 }
            step("\u{200E}+1 \(l10n.app.unitHz)") { $0 + 1 }
            step(l10n.generator.thirdUp, l10n.generator.thirdUpSpoken) { $0 * pow(2, 1.0 / 3) }
        }
        .instrument()
    }

    private func step(_ title: String, _ spoken: String? = nil, change: @escaping (Double) -> Double) -> some View {
        Button { Haptics.tick(); model.setFrequency(change(model.frequency)) } label: {
            Text(title).monospacedDigit().frame(maxWidth: .infinity)
        }
        .buttonStyle(.quiet)
        .repeatsWhileHeld()
        .accessibilityLabel(spoken ?? title)
    }

    private var quickValues: some View {
        ScrollViewReader { scroll in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Space.s) {
                    ForEach(Self.quick, id: \.self) { hz in
                        Button { Haptics.tick(); model.setFrequency(hz) } label: { Text(hz == 31.5 ? l10n.fmt.number(hz, digits: 1) : l10n.fmt.axis(hz)).monospacedDigit() }
                            .buttonStyle(.quiet(isOn: model.frequency == hz))
                            .accessibilityLabel(l10n.fmt.hz(hz))
                    }
                }
                .padding(.horizontal, Space.edge)
            }
            .padding(.horizontal, -Space.edge)
            .onAppear {
                let nearest = Self.quick.min { abs(log($0 / model.frequency)) < abs(log($1 / model.frequency)) }
                if let nearest { scroll.scrollTo(nearest, anchor: .center) }
            }
        }
        .instrument()
    }
}

// MARK: - Sweep

private struct SweepControls: View {
    @EnvironmentObject private var model: GeneratorModel
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @State private var isTypingLow = false
    @State private var isTypingHigh = false
    let isTight: Bool

    var body: some View {
        VStack(spacing: isTight ? Space.m : Space.l) {
            now
            SweepRange()
            HStack {
                end(l10n.generator.sweepFrom, model.sweepLow, .leading) { isTypingLow = true }
                end(l10n.generator.sweepTo, model.sweepHigh, .trailing) { isTypingHigh = true }
            }
            .instrument()
            VStack(spacing: Space.m) {
                HStack {
                    Text(l10n.generator.sweepTime).foregroundStyle(palette.secondary)
                    Spacer()
                    Text(l10n.fmt.seconds(model.sweepDuration, digits: 0)).monospacedDigit().foregroundStyle(palette.ink)
                }
                .accessibilityHidden(true)
                Fader(title: l10n.generator.sweepTime, spoken: l10n.fmt.seconds(model.sweepDuration, digits: 0),
                      value: Binding(get: { model.sweepDuration }, set: { model.setSweep(duration: $0.rounded()) }), range: 1...60,
                      ended: model.sweepChanged)
                Toggle(l10n.generator.sweepRepeat, isOn: $model.sweepRepeats).toggleStyle(.square).foregroundStyle(palette.ink)
            }
        }
        .frequencyEntry(isPresented: $isTypingLow, current: model.sweepLow) { model.setSweep(low: $0); model.sweepChanged() }
        .frequencyEntry(isPresented: $isTypingHigh, current: model.sweepHigh) { model.setSweep(high: $0); model.sweepChanged() }
    }

    /// The frequency of this moment, ten times a second so that the digits can be read.
    private var now: some View {
        TimelineView(.periodic(from: .now, by: 0.1)) { _ in
            let hz = GeneratorModel.rounded(model.isOn ? model.sweepPlace.value : model.sweepLow)
            Readout(value: FrequencyText.number(hz, l10n), unit: l10n.app.unitHz, size: isTight ? 80 : 96, color: palette.hue(hz))
        }
        .accessibilityAddTraits(.updatesFrequently)
    }

    private func end(_ title: String, _ hz: Double, _ alignment: HorizontalAlignment, edit: @escaping () -> Void) -> some View {
        Button(action: edit) {
            VStack(alignment: alignment, spacing: 2) {
                Text(title).font(.footnote).foregroundStyle(palette.secondary)
                Readout(value: FrequencyText.number(hz, l10n), unit: l10n.app.unitHz, size: 28)
            }
            .frame(maxWidth: .infinity, minHeight: 44, alignment: Alignment(horizontal: alignment, vertical: .center))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint(l10n.generator.editHint)
    }
}

// MARK: - Entry with the keyboard

private struct FrequencyEntry: ViewModifier {
    @Environment(\.l10n) private var l10n
    @Binding var isPresented: Bool
    let current: Double
    let set: (Double) -> Void
    @State private var text = ""

    func body(content: Content) -> some View {
        content.alert(l10n.generator.enterFrequency, isPresented: $isPresented) {
            TextField(FrequencyText.number(current, l10n), text: $text).keyboardType(.decimalPad)
            Button(l10n.app.cancel, role: .cancel) { text = "" }
            Button(l10n.generator.set) {
                if let hz = GeneratorModel.parse(text) { set(hz) }
                text = ""
            }
        } message: {
            Text(l10n.generator.enterFrequencyNote)
        }
    }
}

private extension View {
    func frequencyEntry(isPresented: Binding<Bool>, current: Double, set: @escaping (Double) -> Void) -> some View {
        modifier(FrequencyEntry(isPresented: isPresented, current: current, set: set))
    }

    @ViewBuilder func repeatsWhileHeld() -> some View {
        if #available(iOS 17, *) { buttonRepeatBehavior(.enabled) } else { self }
    }
}
