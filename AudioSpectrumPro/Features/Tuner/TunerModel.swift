//  TunerModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class TunerModel: ObservableObject {
    static let gates = -70.0 ... -20.0
    static let capos = 0...9

    let hub: AudioHub

    /// Eight times a second at most, at once when the note or the verdict changes.
    @Published private(set) var reading: TunerFrame?
    /// Positions of the strings that are in tune.
    @Published private(set) var tuned: Set<Int> = []
    /// The note chosen by a tap.
    @Published private(set) var locked: Int?
    /// The note that sounds from the phone.
    @Published private(set) var playing: Int?

    // Keys of version 1.
    @Published private(set) var instrument: TunerInstrument { didSet { store(instrument.rawValue, "tuner_instrument") } }
    @Published private(set) var tuningIndex: Int { didSet { store(tuningIndex, "tuner_tuning_index") } }
    @Published var capo: Int { didSet { store(capo, "tuner_capo"); changed() } }
    @Published var gate: Double { didSet { store(gate, "tuner_noise_gate"); analyzer.gate = gate } }

    /// The newest frame for the needle.
    let live = LiveBox<TunerFrame?>(nil)

    private let defaults: UserDefaults
    private let analyzer: TunerAnalyzer
    private var a4 = 440.0
    private var shownAt = Date.distantPast
    private var hasPraised = false
    private var tone: StringTone?
    private var toneEnd: Task<Void, Never>?

    init(hub: AudioHub, defaults: UserDefaults = .standard) {
        self.hub = hub
        self.defaults = defaults
        let fallback: TunerInstrument = DemoSignal.name == "guitar" ? .guitar : .chromatic
        instrument = TunerInstrument(rawValue: defaults.string(forKey: "tuner_instrument") ?? "") ?? fallback
        tuningIndex = defaults.integer(forKey: "tuner_tuning_index")
        capo = min(max(defaults.integer(forKey: "tuner_capo"), Self.capos.lowerBound), Self.capos.upperBound)
        let gate = defaults.object(forKey: "tuner_noise_gate") as? Double ?? -60
        self.gate = min(max(gate, Self.gates.lowerBound), Self.gates.upperBound)
        analyzer = TunerAnalyzer(ring: hub.ring)
        analyzer.gate = self.gate
        analyzer.onFrame = { [weak self] frame, tuned in
            Task { @MainActor in self?.show(frame, tuned) }
        }
        changed()
    }

    // MARK: - Choices

    /// nil in the chromatic mode.
    var tuning: Tuning? {
        let tunings = instrument.tunings
        return tunings.isEmpty ? nil : tunings[min(max(tuningIndex, 0), tunings.count - 1)]
    }

    /// The notes of the strings as they sound.
    var strings: [Int] {
        let raised = instrument.takesCapo ? capo : 0
        return tuning?.strings.map { $0 + raised } ?? []
    }

    var usesFlats: Bool { tuning?.usesFlats ?? false }

    func choose(_ new: TunerInstrument) {
        guard new != instrument else { return }
        instrument = new
        tuningIndex = 0
        Analytics.shared.event("tuner_instrument", ["instrument": new.rawValue])
        changed()
    }

    func chooseTuning(_ index: Int) {
        guard index != tuningIndex else { return }
        tuningIndex = index
        changed()
    }

    func setA4(_ hz: Double) {
        guard hz != a4 else { return }
        a4 = hz
        changed()
    }

    /// Everything that was measured belongs to other notes now.
    private func changed() {
        release()
        tuned = []
        hasPraised = false
        analyzer.set(strings: strings, a4: a4)
    }

    // MARK: - Listening

    func start() { analyzer.start(sampleRate: hub.sampleRate) }

    func stop() {
        analyzer.stop()
        silence()
        live.value = nil
        reading = nil
    }

    private func show(_ frame: TunerFrame?, _ tuned: Set<Int>) {
        guard analyzer.isRunning else { return }
        live.value = frame
        let isNew = frame?.target != reading?.target || frame?.isInTune != reading?.isInTune || frame?.isClose != reading?.isClose
            || frame?.isHeld != reading?.isHeld
        if frame?.isInTune == true && reading?.isInTune != true { Haptics.success() }
        if tuned != self.tuned { self.tuned = tuned }
        if isNew || Date().timeIntervalSince(shownAt) > 0.125 {
            shownAt = Date()
            if frame != reading { reading = frame }
        }
        if isAllTuned && !hasPraised {
            hasPraised = true
            ReviewPrompt.goodMoment()
        }
    }

    var isAllTuned: Bool { !strings.isEmpty && tuned.count == Set(strings).count }

    // MARK: - Reference tone

    /// First tap: the note sounds and the tuner waits for it. Second tap: back to the nearest string.
    func tap(_ note: Int) {
        guard note != locked else { release(); return }
        Haptics.press()
        locked = note
        analyzer.lock(note)
        play(note)
    }

    func release() {
        guard locked != nil else { return }
        locked = nil
        analyzer.lock(nil)
        silence()
    }

    private func play(_ note: Int) {
        Analytics.shared.event("tuner_tone")
        let tone = StringTone(frequency: Pitch.frequency(midi: note, a4: a4))
        self.tone = tone
        playing = note
        // The microphone hears the phone itself: nothing is judged until the tone is over.
        analyzer.isDeaf = true
        hub.play(tone)
        toneEnd?.cancel()
        toneEnd = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64((StringTone.duration + 0.1) * 1e9))
            guard !Task.isCancelled else { return }
            self?.silence()
        }
    }

    /// Ends only its own tone: the generator may be playing for another purpose.
    private func silence() {
        guard let tone else { return }
        toneEnd?.cancel()
        tone.finish()
        self.tone = nil
        playing = nil
        analyzer.isDeaf = false
    }

    private func store(_ value: Any, _ key: String) {
        if !DemoSignal.requested { defaults.set(value, forKey: key) }
    }
}

/// The background half of the tuner: takes windows from the ring forty times a second and judges them.
final class TunerAnalyzer: @unchecked Sendable {
    var onFrame: (@Sendable (TunerFrame?, Set<Int>) -> Void)?
    var isRunning: Bool { loop.isRunning }

    private let ring: SampleRing
    private let loop = AnalysisLoop("tuner")
    // Everything below is used only on the queue of the loop.
    private var detector: PitchDetector?
    private var tracker = PitchTracker()
    private var judge = TuningJudge()
    private var window: [Float] = []
    private var rate = 48_000.0
    private var deafUntil = -Double.infinity
    private var last: TunerFrame?
    /// `-demo_state intune` shows the flat demo string as tuned.
    private let demoShift = DemoSignal.state == "intune" ? pow(2, 7.3 / 1200) : 1

    init(ring: SampleRing) { self.ring = ring }

    var gate = -60.0 { didSet { let gate = gate; loop.perform { [self] in tracker.gate = gate } } }

    /// Deaf while the phone plays the note itself, and until that sound has left the window.
    var isDeaf = false {
        didSet {
            let isDeaf = isDeaf
            loop.perform { [self] in
                deafUntil = isDeaf ? .infinity : Double(ring.end) / rate + 0.35
                tracker = PitchTracker(gate: tracker.gate)
                // `last` stays: the next beat has to report that there is no note any more.
            }
        }
    }

    func set(strings: [Int], a4: Double) {
        loop.perform { [self] in
            judge.strings = strings
            judge.a4 = a4
            judge.reset()
            tune()
        }
    }

    func lock(_ note: Int?) { loop.perform { [self] in judge.locked = note } }

    func start(sampleRate: Double) {
        loop.perform { [self] in
            rate = sampleRate
            tracker = PitchTracker(gate: tracker.gate)
            // Times are counted in samples: they mean nothing at another rate.
            deafUntil = -.infinity
            judge.startOver()
            tune()
        }
        loop.start(every: 0.025) { [self] in step() }
    }

    func stop() { loop.stop() }

    /// A window for the lowest string with a fourth of slack below it: a new string starts loose.
    private func tune() {
        let lowest = judge.strings.min().map { Pitch.frequency(midi: $0 - 5, a4: judge.a4) } ?? 27
        let detector = PitchDetector(sampleRate: rate, lowest: max(lowest, 27))
        self.detector = detector
        window = [Float](repeating: 0, count: detector.frameLength)
    }

    private func step() {
        guard let detector else { return }
        let time = Double(ring.latest(into: &window)) / rate
        guard time > deafUntil else { return publishNothing() }
        var frame = detector.detect(window)
        frame.frequency = frame.frequency.map { $0 * demoShift }
        guard let reading = tracker.add(frame, at: time) else { return publishNothing() }
        publish(judge.judge(reading, at: time))
    }

    /// The next sound starts afresh; strings that are done stay done.
    private func publishNothing() {
        judge.startOver()
        publish(nil)
    }

    private func publish(_ frame: TunerFrame?) {
        guard frame != nil || last != nil else { return }
        last = frame
        onFrame?(frame, judge.tuned)
    }
}
