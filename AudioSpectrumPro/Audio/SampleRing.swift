//  SampleRing.swift
//  AudioSpectrumPro

import os

/// The last seconds of microphone sound at the hardware rate. Everything reads the first channel; the second one is
/// kept beside it for the loudness of a stereo mixer on a USB interface.
///
/// One writer (the audio thread) and any number of readers. The lock is held only for a memcpy of a few
/// microseconds and donates priority, so the audio thread never waits long and never loses a sample. Memory for the
/// readers is taken before the lock.
final class SampleRing: @unchecked Sendable {
    let capacity: Int
    private let mask: Int
    private let storage: UnsafeMutablePointer<Float>
    /// The second channel. Old sound while the input has only one: ask `AudioHub.channels` first.
    private let side: UnsafeMutablePointer<Float>
    /// Samples written since launch. It only grows, so a reader keeps its own place as a plain number.
    private let head = OSAllocatedUnfairLock(initialState: 0)

    /// `capacity` must be a power of two.
    init(capacity: Int) {
        precondition(capacity > 0 && capacity & (capacity - 1) == 0)
        self.capacity = capacity
        mask = capacity - 1
        storage = .allocate(capacity: capacity)
        storage.initialize(repeating: 0, count: capacity)
        side = .allocate(capacity: capacity)
        side.initialize(repeating: 0, count: capacity)
    }

    deinit { storage.deallocate(); side.deallocate() }

    /// Position after the newest sample.
    var end: Int { head.withLock { $0 } }

    func write(_ source: UnsafePointer<Float>, second: UnsafePointer<Float>? = nil, count: Int) {
        guard count > 0, count <= capacity else { return }
        head.withLockUnchecked { head in
            let start = head & mask
            let first = min(count, capacity - start)
            storage.advanced(by: start).update(from: source, count: first)
            if first < count { storage.update(from: source.advanced(by: first), count: count - first) }
            if let second {
                side.advanced(by: start).update(from: second, count: first)
                if first < count { side.update(from: second.advanced(by: first), count: count - first) }
            }
            head += count
        }
    }

    /// Turns everything heard so far into silence, when the next sound comes at another rate: read together, the old part
    /// would have the wrong pitch. Positions stay as they are.
    func hush() {
        head.withLockUnchecked { _ in
            storage.update(repeating: 0, count: capacity)
            side.update(repeating: 0, count: capacity)
        }
    }

    /// Copies the newest `destination.count` samples, oldest first. Before enough sound has arrived the front is
    /// silence. Returns the position after the newest copied sample.
    @discardableResult
    func latest(into destination: inout [Float]) -> Int {
        destination.withUnsafeMutableBufferPointer { out in
            head.withLockUnchecked { head in
                let count = min(out.count, capacity)
                copy(storage, from: head - count, count: count, to: out.baseAddress!)
                return head
            }
        }
    }

    /// Hands over every sample written since `position` and moves `position` forward. A reader that fell behind by
    /// more than the ring holds loses the oldest part; `lost` says how many samples.
    func read(from position: inout Int, into destination: inout [Float], limit: Int = 1 << 16) -> Int {
        var none: [Float] = []
        return read(from: &position, into: &destination, second: &none, isStereo: false, limit: limit)
    }

    /// The same for both channels.
    func read(from position: inout Int, into destination: inout [Float], second: inout [Float], limit: Int = 1 << 16) -> Int {
        read(from: &position, into: &destination, second: &second, isStereo: true, limit: limit)
    }

    private func read(from position: inout Int, into destination: inout [Float], second: inout [Float],
                      isStereo: Bool, limit: Int) -> Int {
        // The writer only adds, so what is there now is still there, or replaced by as much, a moment later.
        let count = min(max(end - position, 0), limit, capacity)
        if destination.count != count { destination = [Float](repeating: 0, count: count) }
        if isStereo && second.count != count { second = [Float](repeating: 0, count: count) }
        guard count > 0 else { return 0 }
        let wanted = position
        let (start, lost) = destination.withUnsafeMutableBufferPointer { first in
            second.withUnsafeMutableBufferPointer { other in
                head.withLockUnchecked { head in
                    let oldest = max(0, head - capacity)
                    let start = max(wanted, oldest)
                    copy(storage, from: start, count: count, to: first.baseAddress!)
                    if isStereo { copy(side, from: start, count: count, to: other.baseAddress!) }
                    return (start, max(0, oldest - wanted))
                }
            }
        }
        position = start + count
        return lost
    }

    private func copy(_ storage: UnsafeMutablePointer<Float>, from position: Int, count: Int, to out: UnsafeMutablePointer<Float>) {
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
