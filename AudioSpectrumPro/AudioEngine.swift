
//  AudioEngine.swift
//  AudioSpectrumPro

import AVFoundation

final class AudioEngine {
    private let engine = AVAudioEngine()
    private var continuation: AsyncStream<[Float]>.Continuation?

    /// Stream of PCM sample buffers from the microphone.
    let sampleStream: AsyncStream<[Float]>

    init() {
        var capturedContinuation: AsyncStream<[Float]>.Continuation?
        // bufferSize(1): if the consumer (MainActor) falls behind, drop old samples
        // rather than letting the queue grow without bound and exhaust memory.
        sampleStream = AsyncStream([Float].self, bufferingPolicy: .bufferingNewest(1)) { continuation in
            capturedContinuation = continuation
        }
        self.continuation = capturedContinuation
    }

    /// Request microphone permission, configure the audio session, and start the engine.
    func start() async throws {
        let granted: Bool
        if #available(iOS 17.0, *) {
            granted = await AVAudioApplication.requestRecordPermission()
        } else {
            granted = await withCheckedContinuation { continuation in
                AVAudioSession.sharedInstance().requestRecordPermission { allowed in
                    continuation.resume(returning: allowed)
                }
            }
        }
        guard granted else {
            throw AudioEngineError.microphonePermissionDenied
        }

        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetooth])
        try session.setActive(true)

        let inputNode = engine.inputNode
        let format = inputNode.outputFormat(forBus: 0)
        // A dead audio stack (broken simulator audio, failed I/O unit init)
        // reports a 0 Hz / 0-channel format. Tapping or starting the engine in
        // that state raises an uncatchable ObjC exception ("invalid reuse after
        // initialization failure") — bail out with a catchable error instead.
        guard format.sampleRate > 0, format.channelCount > 0 else {
            throw AudioEngineError.audioInputUnavailable
        }
        let bufferSize: AVAudioFrameCount = 4096

        inputNode.installTap(onBus: 0, bufferSize: bufferSize, format: format) { [weak self] buffer, _ in
            guard let channelData = buffer.floatChannelData?[0] else { return }
            let count = Int(buffer.frameLength)
            let samples = Array(UnsafeBufferPointer(start: channelData, count: count))
            self?.continuation?.yield(samples)
        }

        try engine.start()
    }

    /// The actual hardware sample rate — available after `start()` returns.
    var sampleRate: Double {
        engine.inputNode.outputFormat(forBus: 0).sampleRate
    }

    func stop(keepSessionActive: Bool = false) {
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        continuation?.finish()
        // Deactivating the shared session would also stop the signal generator.
        if !keepSessionActive {
            try? AVAudioSession.sharedInstance().setActive(false)
        }
    }
}

enum AudioEngineError: LocalizedError {
    case microphonePermissionDenied
    case audioInputUnavailable

    var errorDescription: String? {
        switch self {
        // Fallback only — the UI maps this case to a localized L10n string.
        case .microphonePermissionDenied:
            return "Microphone access denied. Allow access in Settings → Privacy."
        case .audioInputUnavailable:
            return "Audio input is unavailable. Restart the app (or the Simulator) and try again."
        }
    }
}
