//  SoundLevelMeter.swift
//  AudioSpectrumPro

import Accelerate
import Foundation

/// What the sound level meter knows at one moment. Levels are in dBFS (mean square, a full-scale sine is −3);
/// the calibration turns them into decibels of sound pressure where they are shown.
struct LevelReading {
    /// Current, highest and lowest level of one time weighting.
    struct Trace {
        var now: Double
        var max: Double
        var min: Double
    }

    /// Half a second of the past.
    struct Slot {
        var average: Double
        var fast: ClosedRange<Double>
        var slow: ClosedRange<Double>

        func span(_ speed: TimeWeighting) -> ClosedRange<Double> { speed == .fast ? fast : slow }
    }

    struct Channel {
        var fast: Trace
        var slow: Trace
        /// Equivalent continuous level, Leq.
        var average: Double
        /// Oldest first; nil where the measurement was interrupted.
        var history: [Slot?]

        func trace(_ speed: TimeWeighting) -> Trace { speed == .fast ? fast : slow }

        /// The average of the last five seconds, for a comparison with another meter. Sound from before a pause does not
        /// count: the other meter shows what sounds now.
        var recentAverage: Double {
            let start = history.lastIndex { $0 == nil }.map { $0 + 1 } ?? 0
            let recent = history[start...].suffix(10).compactMap { $0?.average }
            guard !recent.isEmpty else { return slow.now }
            return 10 * log10(recent.reduce(0) { $0 + pow(10, $1 / 10) } / Double(recent.count))
        }
    }

    /// Empty during the first half second.
    var channels: [Weighting: Channel] = [:]
    /// Measured time in seconds.
    var elapsed = 0.0
    /// The microphone reached its limit within the last two seconds.
    var isClipping = false
}

/// Sound level by IEC 61672-1 with every weighting measured at once, so that changing A to C or Fast to Slow shows the
/// other view of the same measurement instead of starting a new one.
final class SoundLevelMeter: StreamMeter {
    /// The microphone and the filters need this long before the numbers mean something.
    static let settlingTime = 0.5
    static let slotDuration = 0.5
    /// Three minutes.
    static let slotCount = 360
    private static let clippingPeak = Float(pow(10, -1.0 / 20))

    private var channels: [Weighting: WeightedLevel]
    private let sampleRate: Double
    private var sinceClipping = Double.infinity
    private var samples: [Double] = []

    init(sampleRate: Double) {
        self.sampleRate = sampleRate
        channels = Dictionary(uniqueKeysWithValues: Weighting.allCases.map {
            ($0, WeightedLevel(weighting: $0, sampleRate: sampleRate))
        })
    }

    func process(_ input: [Float]) {
        guard !input.isEmpty else { return }
        sinceClipping = vDSP.maximumMagnitude(input) > Self.clippingPeak ? 0 : sinceClipping + Double(input.count) / sampleRate
        samples = vDSP.floatToDouble(input)
        for weighting in Weighting.allCases { channels[weighting]?.process(samples) }
    }

    func interrupt() { for weighting in Weighting.allCases { channels[weighting]?.interrupt() } }

    func reset() {
        for weighting in Weighting.allCases { channels[weighting]?.reset() }
        sinceClipping = .infinity
    }

    var reading: LevelReading {
        LevelReading(channels: channels.compactMapValues(\.reading),
                     elapsed: channels[.z]?.elapsed ?? 0,
                     isClipping: sinceClipping < 2)
    }
}

/// The level behind one frequency weighting.
private struct WeightedLevel {
    /// Exponential averaging of the squared signal, with its extremes.
    private struct Ballistic {
        let alpha: Double
        var value = 0.0
        var max = 0.0
        var min = Double.infinity
        var slotMax = 0.0
        var slotMin = Double.infinity

        init(tau: Double, sampleRate: Double) { alpha = 1 - exp(-1 / (sampleRate * tau)) }

        mutating func add(_ square: Double) {
            value += alpha * (square - value)
            if value > slotMax { slotMax = value }
            if value < slotMin { slotMin = value }
        }

        mutating func closeSlot() -> ClosedRange<Double> {
            max = Swift.max(max, slotMax)
            min = Swift.min(min, slotMin)
            defer { slotMax = 0; slotMin = .infinity }
            return decibels(slotMin)...decibels(slotMax)
        }

        mutating func forget() { (max, min, slotMax, slotMin) = (0, .infinity, 0, .infinity) }

        var trace: LevelReading.Trace {
            .init(now: decibels(value), max: decibels(Swift.max(max, slotMax, value)), min: decibels(Swift.min(min, slotMin, value)))
        }
    }

    private var filter: BiquadCascade
    private var fast: Ballistic
    private var slow: Ballistic
    private let sampleRate: Double
    private let settlingSamples: Int
    private let slotSamples: Int

    private var settling: Int
    /// Energy of the second half of the settling time: the averages start from it instead of climbing from silence.
    private var seed = 0.0
    private var energy = 0.0
    private var count = 0
    private var slotEnergy = 0.0
    private var slotFill = 0
    private var history: [LevelReading.Slot?] = []

    init(weighting: Weighting, sampleRate: Double) {
        self.sampleRate = sampleRate
        filter = weighting.filter(sampleRate: sampleRate)
        fast = Ballistic(tau: TimeWeighting.fast.tau, sampleRate: sampleRate)
        slow = Ballistic(tau: TimeWeighting.slow.tau, sampleRate: sampleRate)
        settlingSamples = Int(sampleRate * SoundLevelMeter.settlingTime)
        slotSamples = Int(sampleRate * SoundLevelMeter.slotDuration)
        settling = settlingSamples
    }

    var elapsed: Double { Double(count) / sampleRate }

    mutating func process(_ input: [Double]) {
        var samples = input
        filter.process(&samples)
        for x in samples {
            let square = x * x
            if settling > 0 {
                settle(square)
                continue
            }
            fast.add(square)
            slow.add(square)
            slotEnergy += square
            slotFill += 1
            if slotFill == slotSamples { closeSlot() }
        }
    }

    private mutating func settle(_ square: Double) {
        let half = settlingSamples / 2
        settling -= 1
        if settling < half { seed += square }
        guard settling == 0 else { return }
        fast.value = seed / Double(half)
        slow.value = seed / Double(half)
        seed = 0
    }

    private mutating func closeSlot() {
        energy += slotEnergy
        count += slotFill
        append(.init(average: decibels(slotEnergy / Double(slotFill)), fast: fast.closeSlot(), slow: slow.closeSlot()))
        slotEnergy = 0
        slotFill = 0
    }

    private mutating func append(_ slot: LevelReading.Slot?) {
        history.append(slot)
        if history.count > SoundLevelMeter.slotCount { history.removeFirst(history.count - SoundLevelMeter.slotCount) }
    }

    mutating func interrupt() {
        settling = settlingSamples
        seed = 0
        // The unfinished half second counts in the average and the extremes; the history has only whole ones.
        if slotFill > 0 {
            energy += slotEnergy
            count += slotFill
            _ = fast.closeSlot()
            _ = slow.closeSlot()
        }
        slotEnergy = 0
        slotFill = 0
        if history.last.flatMap({ $0 }) != nil { append(nil) }
    }

    mutating func reset() {
        fast.forget()
        slow.forget()
        (energy, count, slotEnergy, slotFill) = (0, 0, 0, 0)
        history.removeAll()
    }

    var reading: LevelReading.Channel? {
        guard settling == 0 else { return nil }
        let total = count + slotFill
        let average = total > 0 ? decibels((energy + slotEnergy) / Double(total)) : slow.trace.now
        return .init(fast: fast.trace, slow: slow.trace, average: average, history: history)
    }
}

/// Mean square to dBFS. Digital silence stops at −120, far below any microphone.
private func decibels(_ meanSquare: Double) -> Double { 10 * log10(max(meanSquare, 1e-12)) }
