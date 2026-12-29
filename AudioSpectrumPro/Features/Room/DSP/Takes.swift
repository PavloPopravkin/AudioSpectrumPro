//  Takes.swift
//  AudioSpectrumPro

import Foundation

/// What a measurement is doing right now.
enum RoomStep: Equatable { case silence, sweep, armed, fade, computing }

/// One recording of a room. It is given the microphone sound piece by piece and knows when it has enough.
protocol RoomTake {
    var step: RoomStep { get }
    /// Seconds until the end, nil while that depends on the person.
    var remaining: Double? { get }
    var isComplete: Bool { get }
    var trace: LevelTrace { get }
    mutating func feed(_ samples: [Float])
    func analyse() -> Result<RoomMeasurement, RoomFailure>
}

/// The picture of a take: levels every 10 ms.
struct LevelTrace: Equatable {
    var levels: [Float] = []
    /// How many older levels were let go.
    var dropped = 0
    /// Level of the quiet room.
    var background: Float = LevelMeter.silence
    /// Seconds since the sweep began; the first level belongs to that moment. Nil = levels simply run through.
    var sweepTime: Double?
}

/// Silence, the sweep, the room fading. The time is counted in recorded samples, on the clock of the speaker.
struct SweepTake: RoomTake {
    static let tail = 3.0
    /// Longest way from the speaker to the recording that is allowed for.
    private static let delay = 0.3

    let sweep: ExponentialSweep
    let rate: Double
    private let silence: Double
    private(set) var trace = LevelTrace()
    private var recording: [Float] = []
    private var meter: LevelMeter
    private var quietLevels: [Float] = []

    /// `silence` is the time before the sweep, in which the noise of the room is measured.
    init(sweep: ExponentialSweep, rate: Double, silence: Double) {
        self.sweep = sweep
        self.rate = rate
        self.silence = silence
        meter = LevelMeter(rate: rate)
        recording.reserveCapacity(Int((silence + sweep.duration + Self.tail + 1) * rate))
    }

    private var time: Double { Double(recording.count) / rate - silence }
    private var length: Double { sweep.duration + Self.delay + Self.tail }

    /// The sweep has to start now.
    var isSilenceOver: Bool { time >= 0 }
    var step: RoomStep { time < 0 ? .silence : time < sweep.duration ? .sweep : .fade }
    var remaining: Double? { max(0, length - time) }
    var isComplete: Bool { time >= length }

    mutating func feed(_ samples: [Float]) {
        let wasSilent = !isSilenceOver
        recording += samples
        let levels = meter.feed(samples)
        if wasSilent {
            quietLevels += levels
            trace.background = quietLevels.suffix(50).sorted().middle ?? LevelMeter.silence
        } else {
            trace.levels += levels
        }
        if isSilenceOver { trace.sweepTime = time }
    }

    func analyse() -> Result<RoomMeasurement, RoomFailure> {
        RoomAnalysis.sweep(recording, sweep: sweep, rate: rate)
    }
}

/// Waits for a clap, a balloon or the end of a loud noise, then records how it dies away.
struct ClapTake: RoomTake {
    /// How far a clap has to stand above the quiet room, dB.
    static let rise: Float = 25
    static let tail = 4.0
    /// The finger that started the measurement must not count as a clap.
    private static let settling = 0.5
    /// A steady noise may go on this long before it is switched off.
    private static let longestNoise = 15.0
    /// Below its loudest moment by this much the sound counts as fading.
    private static let fading: Float = 6

    let rate: Double
    private(set) var trace = LevelTrace()
    private var recording: [Float] = []
    private var levels: [Float] = []
    private var meter: LevelMeter
    private var ignored: Int
    /// Indexes into `levels`.
    private var caught: Int?
    private var decayStart = 0
    private var loudest = LevelMeter.silence

    init(rate: Double) {
        self.rate = rate
        meter = LevelMeter(rate: rate)
        ignored = Int(Self.settling / LevelMeter.block)
    }

    private var fadeTime: Double { Double(levels.count - decayStart) * LevelMeter.block }

    var step: RoomStep {
        if caught != nil { return .fade }
        return ignored > 0 || levels.count < 50 ? .silence : .armed
    }
    var remaining: Double? { caught == nil ? nil : max(0, Self.tail - fadeTime) }
    var isComplete: Bool {
        guard let caught else { return false }
        return fadeTime >= Self.tail || Double(levels.count - caught) * LevelMeter.block > Self.longestNoise + Self.tail
    }

    mutating func feed(_ samples: [Float]) {
        let new = meter.feed(samples)
        trace.levels += new
        let old = max(0, trace.levels.count - 600)
        trace.levels.removeFirst(old)
        trace.dropped += old
        guard ignored == 0 else {
            ignored = max(0, ignored - new.count)
            if ignored == 0 { meter = LevelMeter(rate: rate) }
            return
        }
        recording += samples
        for level in new { judge(level) }
        if caught == nil { forget() }
    }

    private mutating func judge(_ level: Float) {
        levels.append(level)
        if caught == nil {
            guard step == .armed, level >= trace.background + Self.rise else {
                trace.background = levels.suffix(100).sorted().middle ?? LevelMeter.silence
                return
            }
            caught = levels.count - 1
        }
        loudest = max(loudest, level)
        if level >= loudest - Self.fading { decayStart = levels.count - 1 }
    }

    /// While nothing happens only the last second is kept.
    private mutating func forget() {
        let old = levels.count - 100
        guard old > 100 else { return }
        levels.removeFirst(old)
        recording.removeFirst(old * meter.blockLength)
    }

    func analyse() -> Result<RoomMeasurement, RoomFailure> {
        RoomAnalysis.clap(recording, decayStart: decayStart * meter.blockLength, rate: rate)
    }
}

private extension Array where Element == Float {
    var middle: Float? { isEmpty ? nil : self[count / 2] }
}
