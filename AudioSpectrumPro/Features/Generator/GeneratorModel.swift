//  GeneratorModel.swift
//  AudioSpectrumPro

import Combine
import SwiftUI

enum SignalKind: String, CaseIterable, Identifiable {
    case tone, sweep, pink, white
    var id: String { rawValue }
}

@MainActor
final class GeneratorModel: ObservableObject {
    static let range = 20.0...20_000.0
    static let quietest = -60.0
    /// The ends of a sweep stay at least a third of an octave apart.
    private static let narrowest = pow(2, 1.0 / 3)

    let hub: AudioHub
    /// The generator goes on while other tabs are open; the shell shows a button that stops it.
    @Published private(set) var isOn = false

    @Published var kind: SignalKind { didSet { store(kind.rawValue, "kind"); limitLevel(); if kind != oldValue { restart() } } }
    @Published var shape: WaveShape { didSet { store(shape.rawValue, "shape"); limitLevel(); if kind == .tone && shape != oldValue { restart() } } }
    @Published var output: SignalOutput { didSet { store(output.rawValue, "output"); update() } }
    @Published private(set) var frequency: Double { didSet { store(frequency, "frequency"); update() } }
    /// dB relative to a full-scale sine. Not kept between launches: a loud start hurts ears and speakers.
    @Published var level = -20.0 { didSet { update() } }
    @Published private(set) var sweepLow: Double { didSet { store(sweepLow, "sweep_low") } }
    @Published private(set) var sweepHigh: Double { didSet { store(sweepHigh, "sweep_high") } }
    @Published private(set) var sweepDuration: Double { didSet { store(sweepDuration, "sweep_duration") } }
    @Published var sweepRepeats: Bool { didSet { store(sweepRepeats, "sweep_repeats"); if kind == .sweep { restart() } } }
    /// Where the sweep is at this moment.
    let sweepPlace: LiveBox<Double>

    private let defaults: UserDefaults
    private var source: SignalSource?
    private var watching: Set<AnyCancellable> = []

    init(hub: AudioHub, defaults: UserDefaults = .standard) {
        self.hub = hub
        self.defaults = defaults
        func number(_ key: String, _ standard: Double) -> Double { defaults.object(forKey: "generator_" + key) as? Double ?? standard }
        func text(_ key: String) -> String { defaults.string(forKey: "generator_" + key) ?? "" }
        kind = SignalKind(rawValue: text("kind")) ?? .tone
        shape = WaveShape(rawValue: text("shape")) ?? .sine
        output = SignalOutput(rawValue: text("output")) ?? .both
        frequency = Self.rounded(number("frequency", 1_000))
        let low = Self.rounded(number("sweep_low", 20)), high = Self.rounded(number("sweep_high", 20_000))
        sweepLow = min(low, high / Self.narrowest)
        sweepHigh = high
        sweepDuration = min(max(number("sweep_duration", 10), 1), 60)
        sweepRepeats = defaults.object(forKey: "generator_sweep_repeats") as? Bool ?? true
        sweepPlace = LiveBox(low)
        // A sweep that has come to its end, and an engine that could not start.
        hub.$isPlaying.dropFirst().filter { !$0 }.sink { [weak self] _ in self?.ended() }.store(in: &watching)
        hub.$phase.filter { $0 == .failed }.sink { [weak self] _ in self?.stop() }.store(in: &watching)
        prepareDemo()
    }

    // MARK: - Playing

    func toggle() { isOn ? stop() : start() }

    func stop() {
        guard isOn else { return }
        ended()
        hub.stopPlaying()
    }

    private func start() {
        Analytics.shared.event("generator_play", ["type": kind.rawValue])
        play()
    }

    private func play() {
        let token = UUID()
        playing = token
        let source = SignalSource(core: makeCore(), settings: settings) { [weak self] in
            // Another tab plays something, a call comes in, the engine fails: the sound is gone, so the button says so.
            Task { @MainActor in if self?.playing == token { self?.ended() } }
        }
        self.source = source
        isOn = true
        hub.play(source)
    }

    /// Tells a source that was just replaced from the one that is heard.
    private var playing: UUID?

    private func ended() {
        playing = nil
        source = nil
        if isOn { isOn = false }
    }

    private func restart() { if source != nil { play() } }
    private func update() { source?.set(settings) }

    private var settings: SignalSource.Settings { .init(frequency: frequency, level: level, output: output) }

    private func makeCore() -> SignalCore {
        switch kind {
        case .tone:  return ToneCore(shape: shape)
        case .sweep: return SweepCore(from: sweepLow, to: sweepHigh, duration: sweepDuration, repeats: sweepRepeats,
                                      current: sweepPlace)
        case .pink:  return NoiseCore(isPink: true)
        case .white: return NoiseCore(isPink: false)
        }
    }

    // MARK: - Choices

    /// The highest level at which the peaks of the signal are not cut off.
    var loudest: Double {
        switch kind {
        case .tone:         return shape.loudest
        case .sweep:        return 0
        case .pink, .white: return -12
        }
    }

    private func limitLevel() { if level > loudest { level = loudest } }

    func setFrequency(_ hz: Double) {
        let new = Self.rounded(hz)
        if new != frequency { frequency = new }
    }

    func setSweep(low: Double) { sweepLow = Self.rounded(min(low, sweepHigh / Self.narrowest)) }
    func setSweep(high: Double) { sweepHigh = Self.rounded(max(high, sweepLow * Self.narrowest)) }
    func setSweep(duration: Double) { sweepDuration = duration }
    /// The range or the time has a new value for good: a running sweep begins again with it.
    func sweepChanged() { if kind == .sweep { restart() } }

    /// 0.1 Hz below 100 Hz, 1 Hz above: what the screen shows is what is played.
    static func rounded(_ hz: Double) -> Double {
        let hz = min(max(hz.isFinite ? hz : 1_000, range.lowerBound), range.upperBound)
        return hz < 100 ? (hz * 10).rounded() / 10 : hz.rounded()
    }

    /// "1000", "82,4" or "1.5k" as typed.
    static func parse(_ text: String) -> Double? {
        var text = text.lowercased().filter { !$0.isWhitespace }.replacingOccurrences(of: ",", with: ".")
        let isKilo = text.hasSuffix("k")
        if isKilo { text.removeLast() }
        guard let value = Double(text), value.isFinite, value > 0 else { return nil }
        return value * (isKilo ? 1_000 : 1)
    }

    private func store(_ value: Any, _ key: String) {
        if !DemoSignal.requested { defaults.set(value, forKey: "generator_" + key) }
    }

    // MARK: - Pictures

    /// `-demo_state playing` and `sweep` look as if they played; nothing is heard.
    private func prepareDemo() {
        switch DemoSignal.state {
        case "playing":
            isOn = true
        case "sweep":
            kind = .sweep
            sweepPlace.value = 640
            isOn = true
        default:
            break
        }
    }
}
