//  DemoRoom.swift
//  AudioSpectrumPro

import Foundation

/// A made-up hall for the simulator and store screenshots. Its sound goes through the same analysis as a real one.
enum DemoRoom {
    private static let hall: [(hz: Double, seconds: Double)] =
        [(125, 1.5), (250, 1.38), (500, 1.2), (1_000, 1.08), (2_000, 1.0), (4_000, 0.84), (8_000, 0.6)]
    private static let studio: [(hz: Double, seconds: Double)] =
        [(125, 0.5), (250, 0.42), (500, 0.34), (1_000, 0.3), (2_000, 0.29), (4_000, 0.27), (8_000, 0.24)]
    private static let church: [(hz: Double, seconds: Double)] =
        [(125, 3.1), (250, 2.9), (500, 2.7), (1_000, 2.4), (2_000, 2.0), (4_000, 1.5), (8_000, 0.9)]

    /// Plays a recording faster than it would come from a microphone.
    private final class Player: SoundSource {
        private let sound: [Float]
        private let rate: Double
        private let speed: Double
        private var position = 0
        private var start: Date?

        init(_ sound: [Float], rate: Double, speed: Double) { self.sound = sound; self.rate = rate; self.speed = speed }

        func next() -> [Float]? {
            let start = start ?? Date()
            self.start = start
            let end = min(sound.count, Int(Date().timeIntervalSince(start) * speed * rate))
            guard end > position else { return position < sound.count ? [] : nil }
            defer { position = end }
            return Array(sound[position..<end])
        }
    }

    static func make(_ method: RoomMeasurement.Method, sweep: ExponentialSweep, silence: Double, rate: Double) async -> SoundSource {
        await Task.detached {
            let room = SyntheticRoom(times: hall, rate: rate)
            let sound = method == .sweep ? room.recording(of: sweep, silence: silence, noise: -72) : room.clap(after: 4, noise: -85)
            return Player(sound, rate: rate, speed: method == .sweep ? 2.5 : 1)
        }.value
    }

    static func stage(_ state: String) async -> RoomModel.Stage {
        let noise = state == "rough" ? -47.0 : state == "failed" ? -24 : -72
        switch await measure(hall, noise: noise) {
        case .success(let measurement): return .result(measurement)
        case .failure(let reason): return .failed(reason, .sweep)
        }
    }

    static func rooms() async -> [SavedRoom] {
        var rooms: [SavedRoom] = []
        for (name, times, age) in [("Control room", studio, 9.2), ("St. Mary's", church, 2.1), ("Main hall", hall, 0)] {
            if case .success(var measurement) = await measure(times, noise: -72) {
                measurement.date -= age * 86_400
                rooms.append(SavedRoom(name: name, measurement: measurement))
            }
        }
        return rooms
    }

    private static func measure(_ times: [(hz: Double, seconds: Double)], noise: Double) async -> Result<RoomMeasurement, RoomFailure> {
        await Task.detached {
            let sweep = ExponentialSweep()
            return RoomAnalysis.sweep(SyntheticRoom(times: times).recording(of: sweep, noise: noise), sweep: sweep, rate: 48_000)
        }.value
    }
}
