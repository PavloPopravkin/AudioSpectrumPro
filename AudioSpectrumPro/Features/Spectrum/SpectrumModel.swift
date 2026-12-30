//  SpectrumModel.swift
//  AudioSpectrumPro

import SwiftUI

enum SpectrumMode: String, CaseIterable, Identifiable {
    case spectrum, bars, scope
    var id: String { rawValue }
}

/// A curve that was kept to compare the live one with.
struct SpectrumReference {
    var line: [Float]
    var bands: [Float]
}

/// The numbers of the large readout.
struct SpectrumReading: Equatable {
    var hz: Double
    var level: Double
    /// Against the reference.
    var difference: Double?
    var isCursor: Bool
}

/// Values that change several times a second. They are apart from the model, so that menus and buttons stay untouched.
@MainActor
final class SpectrumReadings: ObservableObject {
    @Published fileprivate(set) var summary = SpectrumSummary()
    /// The same once a second, for VoiceOver.
    @Published fileprivate(set) var spoken = SpectrumSummary()
    fileprivate var spokenAt = Date.distantPast
}

@MainActor
final class SpectrumModel: ObservableObject {
    let hub: AudioHub
    let readings = SpectrumReadings()
    let frame = LiveBox(SpectrumFrame())

    @Published var mode: SpectrumMode {
        didSet {
            guard mode != oldValue else { return }
            if !DemoSignal.requested { UserDefaults.standard.set(mode.rawValue, forKey: "spectrum_mode") }
            Analytics.shared.event("spectrum_mode", ["mode": mode.rawValue])
        }
    }
    @Published private(set) var isFrozen = false
    @Published private(set) var reference: SpectrumReference?
    /// Hz. Stays where it was put until it is removed.
    @Published var cursor: Double?
    @Published var isAdviceOpen = false

    @AppStorage("spectrum_slow") var isSlow = false { didSet { pushOptions() } }
    @AppStorage("spectrum_hold") var holdsPeaks = false { didSet { pushOptions() } }
    @AppStorage("spectrum_tilt") var isTilted = false { didSet { pushOptions() } }
    /// dB
    @AppStorage("spectrum_gain") var gain = 0.0 { didSet { pushOptions() } }
    @AppStorage("spectrum_range") var range = SpectrumRange.automatic
    /// Seconds per screen, 0 = automatic.
    @AppStorage("spectrum_scope_time") var scopeTime = 0.0 { didSet { pushOptions() } }
    /// Enlargement of the wave, 0 = automatic.
    @AppStorage("spectrum_scope_height") var scopeHeight = 0.0

    private let options = LiveBox(SpectrumOptions())
    private let loop = AnalysisLoop("spectrum")
    private var engine: SpectrumEngine?

    init(hub: AudioHub) {
        self.hub = hub
        let stored = DemoSignal.requested ? DemoSignal.state : UserDefaults.standard.string(forKey: "spectrum_mode")
        mode = stored.flatMap(SpectrumMode.init) ?? .spectrum
        pushOptions()
    }

    // MARK: - Analysis

    func start() {
        let engine = SpectrumEngine(ring: hub.ring, sampleRate: hub.sampleRate, options: options, frame: frame) { [weak self] summary in
            Task { @MainActor in self?.receive(summary) }
        }
        self.engine = engine
        loop.start(every: 1.0 / 60) { engine.tick() }
        #if DEBUG
        showDemoState()
        #endif
    }

    func stop() {
        loop.stop()
        engine = nil
    }

    private func receive(_ summary: SpectrumSummary, isLast: Bool = false) {
        guard !isFrozen || isLast else { return }
        var summary = summary
        // The app's own test tone is steady too, but nothing howls.
        if hub.isPlaying { summary.feedback = nil }
        if summary != readings.summary { readings.summary = summary }
        if Date().timeIntervalSince(readings.spokenAt) > 1 || isLast {
            readings.spoken = summary
            readings.spokenAt = Date()
        }
    }

    private func pushOptions() {
        options.value = SpectrumOptions(isSlow: isSlow, holdsPeaks: holdsPeaks, isFrozen: isFrozen, gain: gain, isTilted: isTilted,
                                        scopeSpan: scopeTime > 0 ? scopeTime : nil)
    }

    // MARK: - Actions

    func toggleFreeze() {
        isFrozen.toggle()
        pushOptions()
        guard isFrozen else { return }
        Analytics.shared.event("spectrum_freeze")
        // The last beat may still be running: ask for the words that belong to the picture that stays.
        guard let engine else { return }
        loop.perform { [weak self] in
            engine.summarizeNow { summary in Task { @MainActor in self?.receive(summary, isLast: true) } }
        }
    }

    func toggleCompare() {
        guard reference == nil else { reference = nil; return }
        let frame = frame.value
        // Before the first picture there is only silence to keep.
        guard frame.began != nil else { return }
        reference = SpectrumReference(line: isFrozen ? frame.line : frame.average, bands: isFrozen ? frame.bands : frame.bandAverage)
        Analytics.shared.event("spectrum_compare")
    }

    func openAdvice() {
        isAdviceOpen = true
        Analytics.shared.event("spectrum_advice")
    }

    /// Puts the cursor on a frequency chosen from a list.
    func show(_ hz: Double) {
        if mode == .scope { mode = .spectrum }
        cursor = hz
    }

    // MARK: - Reading

    /// The cursor, or the strongest tone when there is none.
    func reading(_ summary: SpectrumSummary) -> SpectrumReading? {
        let frame = frame.value
        guard frame.began != nil else { return nil }
        switch mode {
        case .spectrum:
            guard let hz = cursor ?? summary.strongest?.hz else { return nil }
            let level = SpectrumFrame.level(of: frame.line, at: hz)
            return SpectrumReading(hz: hz, level: level + gain,
                                   difference: reference.map { level - SpectrumFrame.level(of: $0.line, at: hz) }, isCursor: cursor != nil)
        case .bars:
            guard let band = cursor.map(ThirdOctave.index) ?? summary.loudestBand else { return nil }
            let level = Double(frame.bands[band])
            return SpectrumReading(hz: ThirdOctave.nominal(band), level: level + gain,
                                   difference: reference.map { level - Double($0.bands[band]) }, isCursor: cursor != nil)
        case .scope:
            guard let tone = summary.tone else { return nil }
            return SpectrumReading(hz: tone, level: 20 * log10(Double(max(frame.wave.peak, 1e-6))), difference: nil, isCursor: false)
        }
    }

    /// What the chart shows now. `growth` is 0 at the baseline and 1 for the finished picture.
    func plot(_ summary: SpectrumSummary, growth: Double = 1) -> SpectrumPlot.Content {
        let frame = frame.value
        let top: Double, span: Double
        if let fixed = range.fixed {
            top = fixed.upperBound
            span = fixed.upperBound - fixed.lowerBound
        } else {
            top = mode == .bars ? frame.bandTop : frame.lineTop
            span = SpectrumRange.automaticSpan(mode)
        }
        return SpectrumPlot.Content(mode: mode, frame: frame, top: top, span: span, gain: gain, isTilted: isTilted && mode == .spectrum,
                                    waveTop: scopeHeight > 0 ? 1 / scopeHeight : frame.waveTop,
                                    showsHold: holdsPeaks, reference: reference, cursor: cursor,
                                    labels: isFrozen ? summary.peaks : [], strongest: summary.strongest?.hz, tone: summary.tone,
                                    growth: growth)
    }

    // MARK: - Pictures without taps

    #if DEBUG
    private var hasShownDemoState = false

    private func showDemoState() {
        guard let state = DemoSignal.state, !hasShownDemoState else { return }
        hasShownDemoState = true
        Task {
            try? await Task.sleep(nanoseconds: 1_300_000_000)
            switch state {
            case "frozen": cursor = 162; toggleFreeze()
            case "compare": cursor = 162; toggleCompare()
            case "advice": try? await Task.sleep(nanoseconds: 700_000_000); openAdvice()
            default: break
            }
        }
    }
    #endif
}
