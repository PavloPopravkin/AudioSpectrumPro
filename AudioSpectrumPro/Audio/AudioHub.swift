//  AudioHub.swift
//  AudioSpectrumPro

import AVFoundation
import UIKit

/// What the phone listens with and plays through right now.
struct AudioRoute: Equatable {
    var input = ""
    /// Tells two microphones of the same name apart.
    var inputID = ""
    var output = ""
    var isBuiltInMicrophone = true
    var isBuiltInSpeaker = true
    /// Bluetooth and AirPlay add a codec, a delay and another clock: no good for measuring a room.
    var isWirelessOutput = false
}

/// Owns the only audio session and the only engine of the app: microphone in, generator and sweep out.
///
/// Screens never touch AVFoundation. They ask the hub to listen, read samples from `ring` on their own
/// `AnalysisLoop`, and give it an `OutputSource` to play. Listening and playing work at the same time on one clock.
@MainActor
final class AudioHub: ObservableObject {
    enum Phase: Equatable {
        case idle          // not listening
        case starting
        case listening
        case denied        // no permission for the microphone
        case interrupted   // a call, Siri, an alarm: comes back by itself
        case failed
    }

    @Published private(set) var phase: Phase = .idle
    @Published private(set) var route = AudioRoute()
    @Published private(set) var isPlaying = false
    /// Grows with every new start of the microphone. The clock and the number of channels may be others after it.
    @Published private(set) var capture = 0

    /// About 21 seconds at 48 kHz.
    nonisolated let ring = SampleRing(capacity: 1 << 20)
    nonisolated let rate = LiveBox<Double>(48_000)
    nonisolated var sampleRate: Double { rate.value }
    /// 1, or 2 when a stereo interface is connected.
    nonisolated let channels = LiveBox<Int>(1)

    private var engine = AVAudioEngine()
    private let slot = OutputSlot()
    private var wantsMicrophone = false
    private var observers: [NSObjectProtocol] = []
    private var restart: Task<Void, Never>?
    private var playback: Task<Void, Never>?
    private var watchdog: Task<Void, Never>?
    /// The simulator and UI tests have no microphone: `-demo` feeds a synthetic signal instead.
    private let demo = DemoSignal.requested

    init() { observe() }

    // MARK: - Listening

    static var isPermissionUndetermined: Bool {
        if DemoSignal.requested { return false }
        if #available(iOS 17, *) { return AVAudioApplication.shared.recordPermission == .undetermined }
        return AVAudioSession.sharedInstance().recordPermission == .undetermined
    }

    /// Shows the system question the first time it is called.
    func startListening() async {
        wantsMicrophone = true
        guard phase != .listening, phase != .starting else { return }
        phase = .starting
        if !demo {
            guard await Self.askPermission() else {
                wantsMicrophone = false
                phase = .denied
                return
            }
        }
        guard wantsMicrophone else { return }
        rebuild()
    }

    func stopListening() {
        guard wantsMicrophone || phase != .idle else { return }
        wantsMicrophone = false
        rebuild()
    }

    private static func askPermission() async -> Bool {
        if #available(iOS 17, *) { return await AVAudioApplication.requestRecordPermission() }
        return await withCheckedContinuation { answer in
            AVAudioSession.sharedInstance().requestRecordPermission { answer.resume(returning: $0) }
        }
    }

    // MARK: - Playing

    /// Plays `source` until it ends or `stopPlaying()`. A source that was playing fades out underneath.
    func play(_ source: OutputSource) {
        slot.put(source)
        isPlaying = true
        if !engine.isRunning { rebuild() }
        playback?.cancel()
        playback = Task { [weak self] in
            while let self, self.slot.isActive, !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 50_000_000)
            }
            guard let self, !Task.isCancelled else { return }
            self.isPlaying = false
            if !self.wantsMicrophone { self.rebuild() }
        }
    }

    func stopPlaying() { if engine.isRunning { slot.put(nil) } else { slot.clear() } }

    // MARK: - Engine

    /// Builds the engine again for what is wanted now. The only place that starts or stops sound.
    private func rebuild() {
        watchdog?.cancel()
        engine.stop()
        if demo { DemoSignal.shared.stop() }
        let session = AVAudioSession.sharedInstance()
        guard wantsMicrophone || slot.isActive else {
            phase = phase == .denied ? .denied : .idle
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            return
        }
        do {
            let microphone = wantsMicrophone && !demo
            if microphone {
                // .measurement switches the phone's own voice processing and automatic gain off.
                try session.setCategory(.playAndRecord, mode: .measurement,
                                        options: [.defaultToSpeaker, .allowBluetoothA2DP, .mixWithOthers])
            } else {
                try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            }
            try? session.setPreferredSampleRate(48_000)
            try? session.setPreferredIOBufferDuration(0.01)
            try session.setActive(true)

            engine = AVAudioEngine()
            let outputRate = engine.outputNode.outputFormat(forBus: 0).sampleRate
            guard let format = AVAudioFormat(standardFormatWithSampleRate: outputRate > 0 ? outputRate : 48_000, channels: 2)
            else { throw HubError.noFormat }
            let source = Self.makeSource(slot: slot, format: format)
            engine.attach(source)
            engine.connect(source, to: engine.mainMixerNode, format: format)

            if microphone {
                let input = engine.inputNode
                let inputFormat = input.outputFormat(forBus: 0)
                // A dead audio stack reports 0 Hz; connecting it would raise an exception Swift cannot catch.
                guard inputFormat.sampleRate > 0, inputFormat.channelCount > 0 else { throw HubError.noInput }
                if rate.value != inputFormat.sampleRate { ring.hush() }
                rate.value = inputFormat.sampleRate
                channels.value = min(Int(inputFormat.channelCount), 2)
                let sink = Self.makeSink(ring: ring)
                engine.attach(sink)
                engine.connect(input, to: sink, format: inputFormat)
            }
            engine.prepare()
            try engine.start()
            readRoute()
            if wantsMicrophone {
                if demo { DemoSignal.shared.start(into: ring, rate: rate.value) }
                capture += 1
                phase = .listening
                if microphone { watchForSilence() }
            } else if phase != .denied {
                phase = .idle
            }
        } catch {
            phase = wantsMicrophone ? .failed : phase
            slot.clear()
        }
    }

    private enum HubError: Error { case noInput, noFormat }

    /// Some devices give the sink node nothing. After a second without a sample the classic tap takes over.
    private func watchForSilence() {
        let before = ring.end
        watchdog = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            guard let self, !Task.isCancelled, self.phase == .listening, self.ring.end == before else { return }
            let input = self.engine.inputNode
            let format = input.outputFormat(forBus: 0)
            guard format.sampleRate > 0 else { self.phase = .failed; return }
            Self.installTap(on: input, format: format, ring: self.ring)
        }
    }

    // The blocks below run on audio threads, so they are made outside the main actor.

    nonisolated private static func makeSink(ring: SampleRing) -> AVAudioSinkNode {
        AVAudioSinkNode { _, frames, list in
            let buffers = UnsafeMutableAudioBufferListPointer(UnsafeMutablePointer(mutating: list))
            if let first = buffers.first?.mData {
                let second = buffers.count > 1 ? buffers[1].mData : nil
                ring.write(first.assumingMemoryBound(to: Float.self), second: second?.assumingMemoryBound(to: Float.self),
                           count: Int(frames))
            }
            return noErr
        }
    }

    nonisolated private static func installTap(on node: AVAudioNode, format: AVAudioFormat, ring: SampleRing) {
        node.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
            if let data = buffer.floatChannelData {
                ring.write(data[0], second: buffer.format.channelCount > 1 ? data[1] : nil, count: Int(buffer.frameLength))
            }
        }
    }

    nonisolated private static func makeSource(slot: OutputSlot, format: AVAudioFormat) -> AVAudioSourceNode {
        let rate = format.sampleRate
        return AVAudioSourceNode(format: format) { isSilence, _, frames, list in
            let buffers = UnsafeMutableAudioBufferListPointer(list)
            guard buffers.count >= 2, let left = buffers[0].mData, let right = buffers[1].mData else { return noErr }
            let audible = slot.render(left: left.assumingMemoryBound(to: Float.self),
                                      right: right.assumingMemoryBound(to: Float.self),
                                      frames: Int(frames), sampleRate: rate)
            isSilence.pointee = ObjCBool(!audible)
            return noErr
        }
    }

    // MARK: - System events

    private func observe() {
        func on(_ name: Notification.Name, _ body: @escaping @MainActor (AudioHub, Notification) -> Void) {
            observers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { [weak self] note in
                MainActor.assumeIsolated { if let self { body(self, note) } }
            })
        }
        on(.AVAudioEngineConfigurationChange) { hub, note in
            guard (note.object as? AVAudioEngine) === hub.engine else { return }
            hub.scheduleRestart()
        }
        on(AVAudioSession.mediaServicesWereResetNotification) { hub, _ in hub.scheduleRestart() }
        on(AVAudioSession.routeChangeNotification) { hub, note in
            // Headphones were pulled out: what played in them must not go on through the loudspeaker.
            let reason = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            let before = note.userInfo?[AVAudioSessionRouteChangePreviousRouteKey] as? AVAudioSessionRouteDescription
            if reason == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue,
               let lost = before?.outputs.filter({ $0.portType != .builtInSpeaker }).map(\.uid), !lost.isEmpty {
                // Only a microphone may have gone while the headphones stayed.
                let now = Set(AVAudioSession.sharedInstance().currentRoute.outputs.map(\.uid))
                if !now.isSuperset(of: lost) { hub.slot.clear() }
            }
            hub.readRoute()
        }
        on(AVAudioSession.interruptionNotification) { hub, note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt else { return }
            if raw == AVAudioSession.InterruptionType.began.rawValue {
                hub.slot.clear()
                if hub.wantsMicrophone { hub.phase = .interrupted }
            } else if hub.wantsMicrophone {
                hub.scheduleRestart()
            }
        }
    }

    /// Several notifications come at once when headphones are plugged in: one restart answers them all.
    private func scheduleRestart() {
        restart?.cancel()
        restart = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard let self, !Task.isCancelled else { return }
            self.rebuild()
        }
    }

    private func readRoute() {
        let current = AVAudioSession.sharedInstance().currentRoute
        let input = current.inputs.first, output = current.outputs.first
        let wireless: [AVAudioSession.Port] = [.bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .airPlay, .carAudio]
        let new = AudioRoute(input: input?.portName ?? "",
                             inputID: input?.uid ?? "",
                             output: output?.portName ?? "",
                             isBuiltInMicrophone: input.map { $0.portType == .builtInMic } ?? true,
                             isBuiltInSpeaker: output.map { $0.portType == .builtInSpeaker } ?? true,
                             isWirelessOutput: output.map { wireless.contains($0.portType) } ?? false)
        if new != route { route = new }
    }
}
