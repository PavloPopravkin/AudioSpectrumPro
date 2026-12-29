//  OutputSource.swift
//  AudioSpectrumPro

import Foundation
import os

/// Something that makes sound through `AudioHub.play(_:)`.
///
/// `render` runs on the audio thread: no allocation, no waiting, no actor hops.
protocol OutputSource: AnyObject {
    /// Fills both channels. Returns false once there is nothing more to play; the hub then lets the source go.
    func render(left: UnsafeMutablePointer<Float>, right: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double) -> Bool
    /// Asks for an ending without a click: fade out within ~30 ms, then return false from `render`.
    func finish()
}

/// The place on the audio thread where sources sit. The one that leaves fades out under the one that comes in.
final class OutputSlot: @unchecked Sendable {
    private struct State {
        var current: OutputSource?
        var leaving: OutputSource?
        /// Came to their end on the audio thread and wait here: memory is given back on another thread.
        var spent: (OutputSource?, OutputSource?) = (nil, nil)
    }

    private let state = OSAllocatedUnfairLock(uncheckedState: State())
    private let scratch = UnsafeMutablePointer<Float>.allocate(capacity: 2 * OutputSlot.maxFrames)
    static let maxFrames = 8192

    deinit { scratch.deallocate() }

    var isActive: Bool {
        let (isActive, spent) = state.withLockUnchecked { state in
            defer { state.spent = (nil, nil) }
            return (state.current != nil || state.leaving != nil, state.spent)
        }
        _ = spent
        return isActive
    }

    /// What is taken out leaves the lock before it is told to finish and before it is freed: the audio thread waits for this lock.
    func put(_ source: OutputSource?) {
        let (old, _) = state.withLockUnchecked { state -> (OutputSource?, OutputSource?) in
            guard state.current !== source else { return (nil, nil) }
            let old = state.current, dropped = old == nil ? nil : state.leaving
            if old != nil { state.leaving = old }
            state.current = source
            return (old, dropped)
        }
        old?.finish()
    }

    /// For an engine that stands still: nobody would play the fade.
    func clear() {
        put(nil)
        _ = state.withLockUnchecked { state -> OutputSource? in
            defer { state.leaving = nil }
            return state.leaving
        }
    }

    /// False = silence.
    func render(left: UnsafeMutablePointer<Float>, right: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double) -> Bool {
        left.update(repeating: 0, count: frames)
        right.update(repeating: 0, count: frames)
        guard frames <= Self.maxFrames else { return false }
        return state.withLockUnchecked { state in
            var audible = false
            if let source = state.current {
                if source.render(left: left, right: right, frames: frames, sampleRate: sampleRate) {
                    audible = true
                } else {
                    state.spent.0 = source
                    state.current = nil
                }
            }
            if let source = state.leaving {
                let l = scratch, r = scratch.advanced(by: Self.maxFrames)
                l.update(repeating: 0, count: frames)
                r.update(repeating: 0, count: frames)
                if source.render(left: l, right: r, frames: frames, sampleRate: sampleRate) {
                    for i in 0..<frames { left[i] += l[i]; right[i] += r[i] }
                    audible = true
                } else {
                    state.spent.1 = source
                    state.leaving = nil
                }
            }
            return audible
        }
    }
}
