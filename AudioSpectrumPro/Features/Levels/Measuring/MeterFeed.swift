//  MeterFeed.swift
//  AudioSpectrumPro

import Foundation

/// A meter that has to hear every sample.
protocol StreamMeter: AnyObject {
    associatedtype Reading
    init(sampleRate: Double)
    func process(_ samples: [Float])
    /// Sound is missing here: what comes next does not continue what came before.
    func interrupt()
    func reset()
    var reading: Reading { get }
}

/// Carries the microphone to a meter on a background queue and its reading to the main thread about 7 times a second:
/// quick enough to follow, slow enough to read.
final class MeterFeed<Meter: StreamMeter>: @unchecked Sendable {
    private let hub: AudioHub
    private let loop: AnalysisLoop
    private let deliver: @MainActor (Meter.Reading) -> Void
    /// A measurement left alone for longer than this starts over.
    private let memory: TimeInterval

    // Only touched on the queue of `loop`.
    private var meter: Meter?
    private var meterRate = 0.0
    private var position = 0
    private var buffer: [Float] = []
    private var beats = 0
    private var lastBeat = Date.distantPast

    init(_ name: String, hub: AudioHub, memory: TimeInterval = .infinity, deliver: @escaping @MainActor (Meter.Reading) -> Void) {
        self.hub = hub
        self.memory = memory
        self.deliver = deliver
        loop = AnalysisLoop(name)
    }

    func start() {
        let rate = hub.sampleRate
        loop.perform { [weak self] in self?.prepare(sampleRate: rate) }
        loop.start(every: 0.05) { [weak self] in self?.beat() }
    }

    func stop() { loop.stop() }

    func reset() {
        loop.perform { [weak self] in
            guard let self, let meter = self.meter else { return }
            meter.reset()
            self.publish()
        }
    }

    private func prepare(sampleRate: Double) {
        if let meter, meterRate == sampleRate, Date().timeIntervalSince(lastBeat) < memory {
            meter.interrupt()
        } else {
            let meter = Meter(sampleRate: sampleRate)
            self.meter = meter
            meterRate = sampleRate
            #if DEBUG
            if DemoSignal.requested { rehearse(meter) }
            #endif
        }
        position = hub.ring.end
    }

    private func beat() {
        guard let meter else { return }
        lastBeat = Date()
        if hub.ring.read(from: &position, into: &buffer) > 0 { meter.interrupt() }
        meter.process(buffer)
        beats += 1
        if beats % 3 == 0 { publish() }
    }

    private func publish() {
        guard let reading = meter?.reading else { return }
        DispatchQueue.main.async { [deliver] in MainActor.assumeIsolated { deliver(reading) } }
    }

    #if DEBUG
    /// Two and a half minutes of the made-up room in advance, so that a picture shows a chart with a past.
    private func rehearse(_ meter: Meter) {
        var room = [Float](repeating: 0, count: Int(meterRate * 2))
        hub.ring.latest(into: &room)
        for turn in 0..<75 {
            let gain = Float(0.55 + 0.35 * sin(Double(turn) * 0.23) + 0.10 * sin(Double(turn) * 1.7))
            meter.process(room.map { $0 * gain })
        }
    }
    #endif
}
