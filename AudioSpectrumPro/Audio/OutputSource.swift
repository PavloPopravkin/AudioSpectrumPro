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
    }

    private let state = OSAllocatedUnfairLock(uncheckedState: State())
    private let scratch = UnsafeMutablePointer<Float>.allocate(capacity: 2 * OutputSlot.maxFrames)
    static let maxFrames = 8192

    deinit { scratch.deallocate() }

    var isActive: Bool { state.withLockUnchecked { $0.current != nil || $0.leaving != nil } }

    func put(_ source: OutputSource?) {
        state.withLockUnchecked { state in
            guard state.current !== source else { return }
            state.current?.finish()
            if state.current != nil { state.leaving = state.current }
            state.current = source
        }
    }

    /// For an engine that stands still: nobody would play the fade.
    func clear() {
        put(nil)
        state.withLockUnchecked { $0.leaving = nil }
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
                    state.leaving = nil
                }
            }
            return audible
        }
    }
}
