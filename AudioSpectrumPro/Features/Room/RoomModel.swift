//  RoomModel.swift
//  AudioSpectrumPro

import AVFoundation
import Combine
import SwiftUI

@MainActor
final class RoomModel: ObservableObject {
    enum Stage: Equatable { case ready, measuring, result(RoomMeasurement), failed(RoomFailure, RoomMeasurement.Method) }
    struct Progress: Equatable {
        var step: RoomStep = .silence
        /// Nil while it depends on the person.
        var secondsLeft: Int?
    }
    /// Why a measurement ended before its time.
    enum Interruption { case leftTab, sound, route }

    let hub: AudioHub
    let store: RoomStore
    let trace = LiveBox(LevelTrace())

    @Published private(set) var stage: Stage = .ready
    @Published private(set) var progress = Progress()
    @Published private(set) var interruption: Interruption?
    /// Volume of the phone, 0...1.
    @Published private(set) var volume = 1.0
    @Published private(set) var isLoud = false
    /// A saved room that is being looked at; what was measured last waits underneath.
    @Published var opened: SavedRoom?
    /// The last result is still only on the screen.
    @Published private(set) var isSaveFailed = false
    /// The room that was to be deleted is still there.
    @Published var isDeleteFailed = false

    static let enoughVolume = 0.8
    /// Background noise in dBFS above which a phone can hardly measure.
    private static let loud: Float = -45

    private let loop = AnalysisLoop("room")
    /// Changes with every start and stop, so that a late answer from another thread is recognised.
    private var run = 0
    private var method = RoomMeasurement.Method.sweep
    private var isVisible = false
    private var subscriptions: Set<AnyCancellable> = []

    init(hub: AudioHub, store: RoomStore? = nil) {
        self.hub = hub
        self.store = store ?? RoomStore()
        // The hub sets its phase again whenever it builds the engine anew, and every rebuild tears a hole into a recording.
        hub.$phase.dropFirst().sink { [weak self] _ in self?.interrupt(.sound) }.store(in: &subscriptions)
        hub.$route.dropFirst().sink { [weak self] _ in self?.interrupt(.route) }.store(in: &subscriptions)
        if !DemoSignal.requested {
            AVAudioSession.sharedInstance().publisher(for: \.outputVolume).receive(on: DispatchQueue.main)
                .sink { [weak self] in self?.volume = Double($0) }.store(in: &subscriptions)
        }
    }

    // MARK: - Visible or not

    func appear() {
        isVisible = true
        if stage != .measuring { watchBackground() }
        if DemoSignal.requested { openDemoState() }
    }

    func disappear() {
        interrupt(.leftTab)
        isVisible = false
        loop.stop()
    }

    // MARK: - Measuring

    /// The tone for the speaker in use. A wired one reaches an octave lower than the one in the phone.
    var sweep: ExponentialSweep {
        ExponentialSweep(low: hub.route.isBuiltInSpeaker ? 100 : 50, high: min(16_000, 0.45 * hub.sampleRate))
    }

    func measure(_ method: RoomMeasurement.Method) {
        guard stage != .measuring, !hub.isPlaying else { return }
        Haptics.isMuted = true
        run += 1
        self.method = method
        opened = nil
        interruption = nil
        isSaveFailed = false
        stage = .measuring
        progress = Progress()
        trace.value = LevelTrace()

        let rate = hub.sampleRate, sweep = sweep
        // VoiceOver says where the focus went after the tap; the sweep waits until it has finished.
        let silence = UIAccessibility.isVoiceOverRunning ? 4.0 : 1.0
        let take: RoomTake = method == .sweep ? SweepTake(sweep: sweep, rate: rate, silence: silence) : ClapTake(rate: rate)
        if DemoSignal.requested {
            Task { [run] in
                let source = await DemoRoom.make(method, sweep: sweep, silence: silence, rate: rate)
                if run == self.run { record(take, from: source, sweep: nil) }
            }
        } else {
            record(take, from: RingReader(hub.ring, rate: rate), sweep: method == .sweep ? sweep : nil)
        }
    }

    func cancel() {
        guard stage == .measuring else { return }
        end()
        stage = .ready
    }

    private func interrupt(_ reason: Interruption) {
        guard stage == .measuring else { return }
        cancel()
        interruption = reason
    }

    /// Back to the start; a result that was not saved goes away.
    func reset() {
        opened = nil
        interruption = nil
        if stage != .measuring { stage = .ready }
    }

    private func end() {
        run += 1
        loop.stop()
        hub.stopPlaying()
        Haptics.isMuted = false
        if isVisible { watchBackground() }
    }

    /// Reads the microphone into `take` until it has enough. `sweep` is played as soon as the silence is over.
    private func record(_ take: RoomTake, from source: SoundSource, sweep: ExponentialSweep?) {
        var take = take, waiting = sweep, last: Progress?
        let run = run, trace = trace
        loop.start(every: 1 / 60) { [weak self] in
            guard !take.isComplete else { return }
            guard let samples = source.next() else {
                Task { @MainActor in if self?.run == run { self?.interrupt(.sound) } }
                return
            }
            take.feed(samples)
            trace.value = take.trace
            if let sweep = waiting, take.step != .silence {
                waiting = nil
                Task { @MainActor in if self?.run == run { self?.hub.play(SweepSource(sweep)) } }
            }
            let now = Progress(step: take.isComplete ? .computing : take.step, secondsLeft: take.remaining.map { Int($0.rounded(.up)) })
            if last != now {
                last = now
                Task { @MainActor in if self?.run == run { self?.progress = now } }
            }
            if take.isComplete {
                let outcome = take.analyse()
                Task { @MainActor in if self?.run == run { self?.finish(outcome) } }
            }
        }
    }

    private func finish(_ outcome: Result<RoomMeasurement, RoomFailure>) {
        end()
        switch outcome {
        case .success(let measurement):
            stage = .result(measurement)
            Haptics.success()
            if measurement.isReliable { ReviewPrompt.goodMoment() }
            Analytics.shared.event("rt60_measure", ["method": method.rawValue, "result": measurement.isReliable ? "good" : "rough"])
        case .failure(let reason):
            stage = .failed(reason, method)
            Haptics.failure()
            Analytics.shared.event("rt60_measure", ["method": method.rawValue, "result": "failed"])
        }
    }

    // MARK: - Before measuring

    /// Tells while nothing is measured whether the room is quiet enough.
    private func watchBackground() {
        guard !DemoSignal.requested else { return }
        let ring = hub.ring, rate = hub.sampleRate
        loop.start(every: 0.5) { [weak self] in
            var samples = [Float](repeating: 0, count: Int(0.5 * rate)), meter = LevelMeter(rate: rate)
            ring.latest(into: &samples)
            let levels = meter.feed(samples).sorted()
            guard !levels.isEmpty else { return }
            let level = levels[levels.count / 2]
            Task { @MainActor in
                guard let self else { return }
                // 3 dB between on and off keep the line from flickering.
                let isLoud = level > (self.isLoud ? Self.loud - 3 : Self.loud)
                if isLoud != self.isLoud { self.isLoud = isLoud }
            }
        }
    }

    // MARK: - Saved rooms

    func save(_ measurement: RoomMeasurement, name: String) {
        let room = SavedRoom(name: name, measurement: measurement)
        isSaveFailed = !store.add(room)
        guard !isSaveFailed else { return Haptics.failure() }
        opened = room
        stage = .ready
        Haptics.success()
        Analytics.shared.event("rt60_save")
    }

    func delete(_ room: SavedRoom) {
        guard store.delete(room) else {
            isDeleteFailed = true
            return Haptics.failure()
        }
        if opened == room { opened = nil }
    }

    // MARK: - Demo

    private func openDemoState() {
        guard stage == .ready, opened == nil else { return }
        switch DemoSignal.state {
        case "measuring": measure(.sweep)
        case "clap": measure(.clap)
        case "result", "rough", "failed":
            Task { stage = await DemoRoom.stage(DemoSignal.state ?? "") }
        case "history", "saved", "target":
            Task {
                if store.rooms.isEmpty { for room in await DemoRoom.rooms() { store.add(room) } }
                if DemoSignal.state != "history" { opened = store.rooms.first }
            }
        default: break
        }
    }
}
