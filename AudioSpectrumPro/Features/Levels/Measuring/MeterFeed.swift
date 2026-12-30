//  MeterFeed.swift
//  AudioSpectrumPro

import Foundation

/// A meter that has to hear every sample.
protocol StreamMeter: AnyObject {
    associatedtype Reading
    init(sampleRate: Double)
    init(sampleRate: Double, channels: Int)
    func process(_ samples: [Float])
    /// One array of equal length per channel.
    func process(_ channels: [[Float]])
    /// Sound is missing here: what comes next does not continue what came before.
    func interrupt()
    func reset()
    var reading: Reading { get }
}

/// A meter that knows nothing of channels hears the first one.
extension StreamMeter {
    init(sampleRate: Double, channels: Int) { self.init(sampleRate: sampleRate) }
    func process(_ channels: [[Float]]) { if let first = channels.first { process(first) } }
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
    private var meterChannels = 1
    private var position = 0
    private var buffer: [Float] = []
    private var second: [Float] = []
    private var beats = 0
    private var lastBeat = Date.distantPast

    init(_ name: String, hub: AudioHub, memory: TimeInterval = .infinity, deliver: @escaping @MainActor (Meter.Reading) -> Void) {
        self.hub = hub
        self.memory = memory
        self.deliver = deliver
        loop = AnalysisLoop(name)
    }

    func start() {
        let rate = hub.sampleRate, channels = hub.channels.value
        loop.perform { [weak self] in self?.prepare(sampleRate: rate, channels: channels) }
        loop.start(every: 0.05) { [weak self] in self?.beat() }
    }

    func stop() { loop.stop() }

    func reset() {
        loop.perform { [weak self] in
            guard let self, let meter = self.meter else { return }
            // What was heard up to now belongs to the old measurement, also the part that still waits in the ring.
            self.hear(with: meter)
            meter.reset()
            self.publish()
        }
    }

    /// Another microphone: a new meter, so that nothing of the old sound gets into the new measurement.
    func renew() {
        loop.perform { [weak self] in
            guard let self, self.meter != nil else { return }
            self.meter = Meter(sampleRate: self.meterRate, channels: self.meterChannels)
            self.position = self.hub.ring.end
            self.publish()
        }
    }

    private func prepare(sampleRate: Double, channels: Int) {
        if let meter, meterRate == sampleRate, meterChannels == channels, Date().timeIntervalSince(lastBeat) < memory {
            meter.interrupt()
        } else {
            let meter = Meter(sampleRate: sampleRate, channels: channels)
            self.meter = meter
            meterRate = sampleRate
            meterChannels = channels
            #if DEBUG
            if DemoSignal.requested { rehearse(meter) }
            #endif
        }
        position = hub.ring.end
    }

    private func beat() {
        guard let meter else { return }
        lastBeat = Date()
        hear(with: meter)
        beats += 1
        if beats % 3 == 0 { publish() }
    }

    private func hear(with meter: Meter) {
        if hub.ring.read(from: &position, into: &buffer, second: &second) > 0 { meter.interrupt() }
        meter.process(meterChannels == 2 ? [buffer, second] : [buffer])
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
