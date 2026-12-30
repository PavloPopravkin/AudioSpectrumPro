//  LevelsModel.swift
//  AudioSpectrumPro

import Combine
import SwiftUI

/// The three parts of the tab. Each keeps its measurement while another one is open.
@MainActor
final class LevelsModel: ObservableObject {
    let level: LevelSession
    let loudness: LoudnessSession
    let file: FileSession

    init(hub: AudioHub) {
        level = LevelSession(hub: hub)
        loudness = LoudnessSession(hub: hub)
        file = FileSession()
    }
}

/// Sound level from the microphone.
@MainActor
final class LevelSession: ObservableObject {
    @Published private(set) var reading = LevelReading()
    /// A-weighted level that ignores small movements; words are chosen by it. Nil until the first number.
    @Published private(set) var steadyLevel: Double?
    let calibration: CalibrationStore

    private var steady = SteadyLevel()
    private var route: AnyCancellable?
    private lazy var feed = MeterFeed<SoundLevelMeter>("level", hub: hub, memory: 300) { [weak self] in self?.show($0) }
    private let hub: AudioHub

    init(hub: AudioHub, calibration: CalibrationStore? = nil) {
        self.hub = hub
        self.calibration = calibration ?? CalibrationStore()
        // Another microphone hears differently: what was measured with the old one does not count any more.
        // The identifier is empty while nothing listens.
        route = hub.$route.filter { !$0.inputID.isEmpty }
            .map(CalibrationStore.key)
            .removeDuplicates()
            .sink { [weak self] input in
                self?.calibration.select(input: input)
                self?.steady.forget()
                self?.feed.renew()
            }
    }

    func start() { feed.start() }
    func stop() { feed.stop() }

    func startOver() {
        steady.forget()
        feed.reset()
    }

    /// A-weighted level averaged over the last five seconds, dBFS: what another meter is compared with.
    var recentAverage: Double? { reading.channels[.a]?.recentAverage }

    private func show(_ new: LevelReading) {
        reading = new
        guard let level = new.channels[.a]?.slow.now else { return }
        steady.follow(level + calibration.offset)
        if steadyLevel != steady.value { steadyLevel = steady.value }
    }
}

/// Loudness from the microphone or a connected mixer.
@MainActor
final class LoudnessSession: ObservableObject {
    @Published private(set) var reading = LoudnessReading()
    @Published private(set) var isPaused = false

    private lazy var feed = MeterFeed<LoudnessMeter>("loudness", hub: hub) { [weak self] in self?.reading = $0 }
    private let hub: AudioHub
    private var isOnScreen = false

    init(hub: AudioHub) { self.hub = hub }

    func start() {
        isOnScreen = true
        if !isPaused { feed.start() }
    }

    func stop() {
        isOnScreen = false
        feed.stop()
    }

    func togglePause() {
        isPaused.toggle()
        guard isOnScreen else { return }
        isPaused ? feed.stop() : feed.start()
    }

    func startOver() {
        feed.reset()
        if isPaused { togglePause() }
    }
}

/// Loudness of a chosen file.
@MainActor
final class FileSession: ObservableObject {
    enum State {
        case empty
        case measuring(name: String, progress: Double)
        case done(FileLoudness)
        case failed(FileLoudnessError)
    }

    @Published private(set) var state = State.empty
    private var work: Task<Void, Never>?

    init() {
        #if DEBUG
        if DemoSignal.state == "file" { state = .done(.example) }
        #endif
    }

    /// The answer of the file browser. A file can fail before it is here, for example when it is still in the cloud.
    func receive(_ choice: Result<URL, Error>) {
        switch choice {
        case .success(let url):
            open(url)
        case .failure(let error):
            guard (error as? CocoaError)?.code != .userCancelled else { return }
            work?.cancel()
            state = .failed(.unreadable)
        }
    }

    func open(_ url: URL) {
        work?.cancel()
        state = .measuring(name: url.lastPathComponent, progress: 0)
        work = Task { [weak self] in
            let measurement = Task.detached(priority: .userInitiated) {
                try await FileLoudness.measure(url) { share in
                    Task { @MainActor in self?.advance(to: share) }
                }
            }
            let result = await withTaskCancellationHandler { await measurement.result } onCancel: { measurement.cancel() }
            guard let self, !Task.isCancelled else { return }
            switch result {
            case .success(let file):
                self.state = .done(file)
                Analytics.shared.event("levels_file", ["result": "done"])
                ReviewPrompt.goodMoment()
            case .failure(let error):
                self.state = .failed(error as? FileLoudnessError ?? .unreadable)
                Analytics.shared.event("levels_file", ["result": "failed"])
            }
        }
    }

    func cancel() {
        work?.cancel()
        state = .empty
    }

    /// Reports can arrive late or out of order: progress only grows and never brings a finished state back.
    private func advance(to share: Double) {
        if case .measuring(let name, let progress) = state, share > progress { state = .measuring(name: name, progress: share) }
    }
}

#if DEBUG
private extension FileLoudness {
    /// A made-up song for pictures of the screen.
    static var example: FileLoudness {
        let choruses = [0.22...0.36, 0.52...0.66, 0.78...0.95]
        let points = (0..<430).map { index -> Double? in
            guard index > 6 else { return nil }
            let t = Double(index) / 430
            let lift = choruses.map { 1 / (1 + exp(-($0.upperBound - t) * 250)) / (1 + exp(-(t - $0.lowerBound) * 250)) }.reduce(0, +)
            return -13.4 + 3.8 * lift + 0.7 * sin(t * 61) + 0.5 * sin(t * 173) - max(t - 0.95, 0) * 260
        }
        return FileLoudness(name: "Morning light, final mix", duration: 214, sampleRate: 48_000, channels: 2,
                            integrated: -10.9, truePeak: -0.3, range: 5.2, loudestShortTerm: -8.6,
                            timeline: LoudnessTimeline(points: points))
    }
}
#endif
