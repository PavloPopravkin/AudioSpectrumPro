//  SampleRing.swift
//  AudioSpectrumPro

import os

/// The last seconds of microphone sound, mono, at the hardware rate.
///
/// One writer (the audio thread) and any number of readers. The lock is held only for a memcpy of a few
/// microseconds and donates priority, so the audio thread never waits long and never loses a sample.
final class SampleRing: @unchecked Sendable {
    let capacity: Int
    private let mask: Int
    private let storage: UnsafeMutablePointer<Float>
    /// Samples written since launch. It only grows, so a reader keeps its own place as a plain number.
    private let head = OSAllocatedUnfairLock(initialState: 0)

    /// `capacity` must be a power of two.
    init(capacity: Int) {
        precondition(capacity > 0 && capacity & (capacity - 1) == 0)
        self.capacity = capacity
        mask = capacity - 1
        storage = .allocate(capacity: capacity)
        storage.initialize(repeating: 0, count: capacity)
    }

    deinit { storage.deallocate() }

    /// Position after the newest sample.
    var end: Int { head.withLock { $0 } }

    func write(_ source: UnsafePointer<Float>, count: Int) {
        guard count > 0, count <= capacity else { return }
        head.withLockUnchecked { head in
            let start = head & mask
            let first = min(count, capacity - start)
            storage.advanced(by: start).update(from: source, count: first)
            if first < count { storage.update(from: source.advanced(by: first), count: count - first) }
            head += count
        }
    }

    /// Copies the newest `destination.count` samples, oldest first. Before enough sound has arrived the front is
    /// silence. Returns the position after the newest copied sample.
    @discardableResult
    func latest(into destination: inout [Float]) -> Int {
        destination.withUnsafeMutableBufferPointer { out in
            head.withLockUnchecked { head in
                let count = min(out.count, capacity)
                copy(from: head - count, count: count, to: out.baseAddress!)
                return head
            }
        }
    }

    /// Hands over every sample written since `position` and moves `position` forward. A reader that fell behind by
    /// more than the ring holds loses the oldest part; `lost` says how many samples.
    func read(from position: inout Int, into destination: inout [Float], limit: Int = 1 << 16) -> Int {
        let lost: Int
        (position, destination, lost) = head.withLockUnchecked { head in
            let oldest = max(0, head - capacity)
            let start = min(max(position, oldest), head)
            let count = min(head - start, limit)
            let chunk = [Float](unsafeUninitializedCapacity: count) { buffer, initialized in
                if count > 0 { copy(from: start, count: count, to: buffer.baseAddress!) }
                initialized = count
            }
            return (start + count, chunk, max(0, oldest - position))
        }
        return lost
    }

    private func copy(from position: Int, count: Int, to out: UnsafeMutablePointer<Float>) {
        var position = position, out = out, count = count
        if position < 0 {
            let silent = min(-position, count)
            out.update(repeating: 0, count: silent)
            position += silent; out += silent; count -= silent
        }
        guard count > 0 else { return }
        let start = position & mask
        let first = min(count, capacity - start)
        out.update(from: storage.advanced(by: start), count: first)
        if first < count { out.advanced(by: first).update(from: storage, count: count - first) }
    }
}
