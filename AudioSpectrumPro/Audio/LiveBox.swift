//  LiveBox.swift
//  AudioSpectrumPro

import Foundation
import os

/// A value that changes many times a second. An analysis thread writes it, a `Canvas` inside
/// `TimelineView(.animation)` reads it. It is not observable on purpose: publishing 60 times a second would
/// rebuild the whole screen instead of one drawing.
final class LiveBox<Value>: @unchecked Sendable {
    private let lock: OSAllocatedUnfairLock<Value>

    init(_ value: Value) { lock = OSAllocatedUnfairLock(uncheckedState: value) }

    var value: Value {
        get { lock.withLockUnchecked { $0 } }
        set { lock.withLockUnchecked { $0 = newValue } }
    }

    func update(_ body: (inout Value) -> Void) { lock.withLockUnchecked { body(&$0) } }
}

/// Repeats work on its own background queue. A beat that comes while the previous one is still running is skipped.
final class AnalysisLoop {
    private let queue: DispatchQueue
    private var timer: DispatchSourceTimer?

    init(_ name: String, qos: DispatchQoS = .userInteractive) {
        queue = DispatchQueue(label: "croscor.audiospectrum.\(name)", qos: qos)
    }

    deinit { timer?.cancel() }

    var isRunning: Bool { timer != nil }

    func start(every interval: TimeInterval, _ body: @escaping () -> Void) {
        stop()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: interval, leeway: .milliseconds(1))
        timer.setEventHandler(handler: body)
        timer.resume()
        self.timer = timer
    }

    func stop() {
        timer?.cancel()
        timer = nil
    }

    /// Runs `body` on the loop's queue, between two beats: the safe place to change what the loop reads.
    func perform(_ body: @escaping () -> Void) { queue.async(execute: body) }
}
