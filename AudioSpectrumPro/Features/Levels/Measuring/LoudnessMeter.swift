//  LoudnessMeter.swift
//  AudioSpectrumPro

import Accelerate
import Foundation

/// Loudness of a programme by ITU-R BS.1770 and EBU R 128. A value is nil until there is enough sound for it.
struct LoudnessReading {
    /// Last 400 ms, LUFS.
    var momentary: Double?
    /// Last 3 s, LUFS.
    var shortTerm: Double?
    var loudestShortTerm: Double?
    /// Whole measurement with both gates, LUFS.
    var integrated: Double?
    /// Loudness range by EBU Tech 3342, LU.
    var range: Double?
    /// Highest level between the samples, dBTP.
    var truePeak: Double?
    /// Measured time in seconds.
    var elapsed = 0.0
    /// Short-term loudness from the beginning to now.
    var timeline = LoudnessTimeline()
}

/// Loudness meter for one or two channels. Memory does not grow: the gates work on histograms, the timeline gets coarser.
final class LoudnessMeter: StreamMeter {
    /// Everything is measured in steps of 100 ms, as EBU Tech 3341 asks for.
    private static let step = 0.1
    private static let momentarySteps = 4
    private static let shortTermSteps = 30

    private let stepSamples: Int
    private var filters: [BiquadCascade]
    private var peaks: [TruePeakMeter]
    private var filtered: [[Double]]

    private var stepEnergy = 0.0
    private var stepFill = 0
    /// Energy of the last 3 seconds, one number per step.
    private var window: [Double] = []
    private var steps = 0
    private var momentaryBlocks = LoudnessHistogram()
    private var shortTermBlocks = LoudnessHistogram()
    private var loudestShortTerm = 0.0
    private var timeline = LoudnessTimeline()

    convenience init(sampleRate: Double) { self.init(sampleRate: sampleRate, channels: 1) }

    init(sampleRate: Double, channels: Int) {
        stepSamples = max(Int((sampleRate * Self.step).rounded()), 1)
        filters = Array(repeating: Self.kWeighting(sampleRate: sampleRate), count: channels)
        peaks = Array(repeating: TruePeakMeter(), count: channels)
        filtered = Array(repeating: [], count: channels)
    }

    func process(_ samples: [Float]) { process([samples]) }

    /// One array of equal length per channel.
    func process(_ channels: [[Float]]) {
        guard channels.count == filters.count, let count = channels.first?.count, count > 0 else { return }
        for (index, samples) in channels.enumerated() {
            peaks[index].process(samples)
            filtered[index] = vDSP.floatToDouble(samples)
            filters[index].process(&filtered[index])
        }
        var start = 0
        while start < count {
            let end = min(start + stepSamples - stepFill, count)
            for channel in filtered { stepEnergy += vDSP.sumOfSquares(channel[start..<end]) }
            stepFill += end - start
            start = end
            if stepFill == stepSamples { closeStep() }
        }
    }

    private func closeStep() {
        window.append(stepEnergy / Double(stepSamples))
        if window.count > Self.shortTermSteps { window.removeFirst() }
        stepEnergy = 0
        stepFill = 0
        steps += 1
        if let energy = mean(last: Self.momentarySteps) { momentaryBlocks.add(energy) }
        let shortTerm = mean(last: Self.shortTermSteps)
        if let shortTerm {
            shortTermBlocks.add(shortTerm)
            loudestShortTerm = max(loudestShortTerm, shortTerm)
        }
        timeline.append(shortTerm.map(Self.lufs))
    }

    private func mean(last count: Int) -> Double? {
        guard window.count >= count else { return nil }
        return window.suffix(count).reduce(0, +) / Double(count)
    }

    /// The end of a file. Only the true peak looks ahead; loudness and time stay as they are.
    func finish() { for index in peaks.indices { peaks[index].finish() } }

    /// A block must not join the sound before a pause with the sound after it.
    func interrupt() {
        window.removeAll()
        stepEnergy = 0
        stepFill = 0
        for index in filters.indices {
            filters[index].clear()
            peaks[index].interrupt()
        }
    }

    func reset() {
        interrupt()
        steps = 0
        momentaryBlocks = LoudnessHistogram()
        shortTermBlocks = LoudnessHistogram()
        loudestShortTerm = 0
        timeline = LoudnessTimeline()
        for index in peaks.indices { peaks[index].reset() }
    }

    var reading: LoudnessReading {
        let peak = peaks.map(\.peak).max() ?? 0
        return LoudnessReading(
            momentary: mean(last: Self.momentarySteps).map(Self.lufs),
            shortTerm: mean(last: Self.shortTermSteps).map(Self.lufs),
            loudestShortTerm: loudestShortTerm > 0 ? Self.lufs(loudestShortTerm) : nil,
            integrated: momentaryBlocks.mean(relativeGate: -10),
            range: shortTermBlocks.range(relativeGate: -20),
            truePeak: peak > 0 ? 20 * log10(Double(peak)) : nil,
            elapsed: Double(steps) * Self.step,
            timeline: timeline)
    }

    static func lufs(_ energy: Double) -> Double { -0.691 + 10 * log10(max(energy, 1e-12)) }

    /// The K curve of BS.1770: a shelf for the acoustic effect of the head, then a high pass. The standard lists
    /// coefficients for 48 kHz only; these analog values give the same curve at every rate.
    static func kWeighting(sampleRate: Double) -> BiquadCascade {
        func section(f0: Double, q: Double, _ b: (_ k: Double) -> (Double, Double, Double)) -> BiquadCascade.Section {
            let k = tan(.pi * f0 / sampleRate)
            let a0 = 1 + k / q + k * k
            let (b0, b1, b2) = b(k)
            return .init(b0: b0 / a0, b1: b1 / a0, b2: b2 / a0, a1: 2 * (k * k - 1) / a0, a2: (1 - k / q + k * k) / a0)
        }
        let shelfQ = 0.7071752369554196
        let high = pow(10, 3.999843853973347 / 20)
        let band = pow(high, 0.4996667741545416)
        let shelf = section(f0: 1681.9744509555319, q: shelfQ) { k in
            (high + band * k / shelfQ + k * k, 2 * (k * k - high), high - band * k / shelfQ + k * k)
        }
        var highPass = section(f0: 38.13547087602444, q: 0.5003270373238773) { _ in (1, -2, 1) }
        // The standard keeps the numerator of the high pass at exactly 1, −2, 1.
        (highPass.b0, highPass.b1, highPass.b2) = (1, -2, 1)
        return BiquadCascade([shelf, highPass])
    }
}
