//  SignalSource.swift
//  AudioSpectrumPro

import Foundation
import os

/// Which speakers play. Opposite = the right one upside down: if a pair then sounds fuller, one cable is swapped.
enum SignalOutput: String, CaseIterable, Identifiable {
    case both, left, right, opposite
    var id: String { rawValue }

    fileprivate var gains: (left: Double, right: Double) {
        switch self {
        case .both:     return (1, 1)
        case .left:     return (1, 0)
        case .right:    return (0, 1)
        case .opposite: return (1, -1)
        }
    }
}

/// Plays a core with a level, a side and a frequency that can change while it sounds, and without a click at either end.
final class SignalSource: OutputSource, @unchecked Sendable {
    struct Settings {
        var frequency = 1_000.0
        /// dB relative to a full-scale sine (AES17).
        var level = -20.0
        var output = SignalOutput.both
    }

    private struct Shared {
        var settings: Settings
        var isFinishing = false
    }

    private let shared: OSAllocatedUnfairLock<Shared>
    private let onFinish: @Sendable () -> Void
    private let core: SignalCore
    private let mono = UnsafeMutablePointer<Float>.allocate(capacity: OutputSlot.maxFrames)
    // Only the audio thread touches these.
    private var known: Shared
    private var gains: (left: Double, right: Double)?
    private var fade = Fade()

    /// `onFinish` is called when the hub or the model asks the source to end, but not when it ends by itself.
    init(core: SignalCore, settings: Settings, onFinish: @escaping @Sendable () -> Void = {}) {
        self.core = core
        self.onFinish = onFinish
        known = Shared(settings: settings)
        shared = OSAllocatedUnfairLock(initialState: known)
        mono.initialize(repeating: 0, count: OutputSlot.maxFrames)
    }

    deinit { mono.deallocate() }

    func set(_ settings: Settings) { shared.withLock { $0.settings = settings } }

    func finish() {
        shared.withLock { $0.isFinishing = true }
        onFinish()
    }

    func render(left: UnsafeMutablePointer<Float>, right: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double) -> Bool {
        // If the interface holds the lock right now, the news comes 10 ms later.
        if let news = shared.withLockIfAvailable({ $0 }) { known = news }
        if known.isFinishing && fade.isClosed { return false }
        guard frames <= OutputSlot.maxFrames,
              core.fill(mono, frames: frames, sampleRate: sampleRate, frequency: known.settings.frequency) else { return false }
        let amplitude = pow(10, known.settings.level / 20)
        let goal = known.settings.output.gains
        let goalLeft = amplitude * goal.left, goalRight = amplitude * goal.right
        var (gainLeft, gainRight) = gains ?? (goalLeft, goalRight)
        let glide = 1 - exp(-1 / (0.02 * sampleRate))
        for i in 0..<frames {
            gainLeft += glide * (goalLeft - gainLeft)
            gainRight += glide * (goalRight - gainRight)
            let sample = Double(mono[i]) * fade.next(isOpen: !known.isFinishing, sampleRate: sampleRate)
            left[i] = Float(min(max(sample * gainLeft, -1), 1))
            right[i] = Float(min(max(sample * gainRight, -1), 1))
        }
        gains = (gainLeft, gainRight)
        return true
    }
}
