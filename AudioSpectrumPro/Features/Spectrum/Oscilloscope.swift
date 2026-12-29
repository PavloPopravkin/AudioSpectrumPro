//  Oscilloscope.swift
//  AudioSpectrumPro

import Accelerate

/// Cuts a piece out of the newest sound that starts at the same place of the wave every time, so that it stands still.
final class Oscilloscope {
    /// A drawn wave has at most this many points; longer pieces keep the lowest and highest sample of each column.
    static let points = 1_282
    /// At 0.98 of full scale the converter has nothing left.
    static let clipping: Float = 0.98

    struct Wave {
        var values = [Float](repeating: 0, count: Oscilloscope.points)
        var count = 0
        /// Place of the first point and distance between points, as shares of the width.
        var start = 0.0
        var step = 0.0
        /// Seconds from edge to edge.
        var span = 0.02
        var peak: Float = 0
    }

    private(set) var wave = Wave()

    /// How far back a starting point may lie.
    private static let search = 4_096
    private static let maxCandidates = 48
    private static let probes = 96

    private var candidates = [Double](repeating: 0, count: Oscilloscope.maxCandidates)
    private var memory = [Float](repeating: 0, count: Oscilloscope.probes)
    private var memorySpan = 0

    /// `samples` holds the newest sound, longer than `span` and the search together.
    func capture(_ samples: [Float], span: Double, sampleRate: Double) {
        let length = Int(span * sampleRate)
        guard length > 1, samples.count > length + 4 else { return }
        if length != memorySpan { memorySpan = length; memory.withUnsafeMutableBufferPointer { $0.update(repeating: 0) } }
        let newest = samples.count - length - 3
        let start = trigger(samples, from: max(newest - Self.search, 1), to: newest, length: length) ?? Double(newest)
        remember(samples, start, length)
        draw(samples, start, length)
        wave.span = span
    }

    /// The rising zero crossing after which the sound looks most like the last picture. A crossing counts only when the
    /// wave was clearly below zero before it (hysteresis), so noise around zero does not trigger.
    private func trigger(_ samples: [Float], from first: Int, to last: Int, length: Int) -> Double? {
        guard first < last else { return nil }
        var low: Float = 0
        for index in first..<last { low = min(low, samples[index]) }
        let threshold = low * 0.3
        guard threshold < -1e-6 else { return nil }
        var isArmed = false
        var count = 0
        for index in first..<last {
            if samples[index] < threshold { isArmed = true }
            guard isArmed, samples[index] >= 0 else { continue }
            isArmed = false
            let before = samples[index - 1], after = samples[index]
            // The exact place between two samples: whole samples would make a short time base tremble.
            candidates[count % Self.maxCandidates] = Double(index - 1) + Double(before / (before - after))
            count += 1
        }
        guard count > 0 else { return nil }
        var best = candidates[(count - 1) % Self.maxCandidates], bestError = Float.infinity
        for offset in 1...min(count, Self.maxCandidates) {
            let candidate = candidates[(count - offset) % Self.maxCandidates]
            var error: Float = 0
            for probe in 0..<Self.probes { error += abs(sample(samples, candidate, probe, length) - memory[probe]) }
            // A later one of two equal pictures wins: it is the newer sound.
            if error < bestError * 0.98 { bestError = error; best = candidate }
        }
        return best
    }

    private func sample(_ samples: [Float], _ start: Double, _ probe: Int, _ length: Int) -> Float {
        let place = start + Double(probe * length) / Double(Self.probes)
        let index = Int(place)
        let part = Float(place - Double(index))
        return samples[index] + part * (samples[index + 1] - samples[index])
    }

    private func remember(_ samples: [Float], _ start: Double, _ length: Int) {
        for probe in 0..<Self.probes { memory[probe] = sample(samples, start, probe, length) }
    }

    private func draw(_ samples: [Float], _ start: Double, _ length: Int) {
        let first = Int(start)
        wave.peak = 0
        for index in first..<first + length { wave.peak = max(wave.peak, abs(samples[index])) }
        if length + 2 <= Self.points {
            wave.count = length + 2
            wave.start = (Double(first) - start) / Double(length)
            wave.step = 1 / Double(length)
            for index in 0..<wave.count { wave.values[index] = samples[first + index] }
            return
        }
        let columns = Self.points / 2
        wave.count = columns * 2
        wave.start = 0
        wave.step = 1 / Double(wave.count - 1)
        for column in 0..<columns {
            let from = first + column * length / columns, to = first + (column + 1) * length / columns
            var low = from, high = from
            for index in from..<to {
                if samples[index] < samples[low] { low = index }
                if samples[index] > samples[high] { high = index }
            }
            wave.values[2 * column] = samples[min(low, high)]
            wave.values[2 * column + 1] = samples[max(low, high)]
        }
    }
}

/// Measures the period of a wave by comparing it with itself (normalised square difference, McLeod and Wyvill 2005).
final class PeriodFinder {
    static let samples = 4_096
    private static let lags = 2_048
    /// 1 = every period is the same. Below this there is no steady tone.
    private static let clarity: Float = 0.75

    private var correlation = [Float](repeating: 0, count: PeriodFinder.lags)

    /// Reads the newest `samples` of the sound. Nil when it does not repeat.
    func frequency(of sound: [Float], sampleRate: Double) -> Double? {
        guard sound.count >= Self.samples else { return nil }
        let window = Self.samples - Self.lags
        return sound.withUnsafeBufferPointer { buffer -> Double? in
            guard let start = buffer.baseAddress.map({ $0 + (buffer.count - Self.samples) }) else { return nil }
            vDSP_conv(start, 1, start, 1, &correlation, 1, vDSP_Length(Self.lags), vDSP_Length(window))
            var energy = correlation[0]
            let own = energy
            guard own > 1e-7 * Float(window) else { return nil }
            for lag in 0..<Self.lags {
                correlation[lag] *= 2 / max(own + energy, .leastNormalMagnitude)
                energy += start[lag + window] * start[lag + window] - start[lag] * start[lag]
            }
            return bestLag().map { sampleRate / $0 }
        }
    }

    private func bestLag() -> Double? {
        guard var lag = correlation.firstIndex(where: { $0 < 0 }) else { return nil }
        let from = lag
        var best: Float = 0
        for index in from..<Self.lags { best = max(best, correlation[index]) }
        guard best >= Self.clarity else { return nil }
        // The first top that is nearly as good as the best one: later ones are whole multiples of the period.
        while lag < Self.lags - 1 {
            let a = correlation[lag - 1], b = correlation[lag], c = correlation[lag + 1]
            if b >= 0.92 * best, b > a, b >= c { return Double(lag) + Double(0.5 * (a - c) / (a - 2 * b + c)) }
            lag += 1
        }
        return nil
    }
}
