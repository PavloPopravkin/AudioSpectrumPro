//  ImpulseResponse.swift
//  AudioSpectrumPro

import Accelerate

/// What the room answers to a click, computed from what it answered to a sweep.
struct ImpulseResponse {
    let samples: [Float]
    let rate: Double
    /// The direct sound.
    let onset: Int

    /// The direct sound must stand this many dB above the noise, otherwise no sweep was heard: noise alone peaks at 14.
    private static let audiblePeak: Float = 20

    /// `recording` holds the sweep at any delay. Nil if the sweep is not in it.
    init?(recording: [Float], sweep: ExponentialSweep, rate: Double) {
        let reference = sweep.samples(rate: rate)
        guard let fft = LargeFFT(holding: recording.count + reference.count) else { return nil }
        let answer = Self.divide(fft.forward(recording), by: fft.forward(reference), sweep: sweep, binWidth: rate / Double(fft.size))
        // Distortion of the speaker comes out before the direct sound and wraps to the end, which is cut off here.
        let samples = Array(fft.inverse(answer).prefix(recording.count))
        // Later than this the noise of the high notes is missing, because the recording ends.
        let complete = max(0, samples.count - reference.count)
        guard let onset = Self.onset(in: samples.prefix(complete), rate: rate) else { return nil }
        self.samples = samples
        self.rate = rate
        self.onset = onset
    }

    /// H = Y·X* / (|X|² + ε): ε is negligible inside the sweep and large outside, where a division would only raise noise.
    private static func divide(_ y: LargeFFT.Spectrum, by x: LargeFFT.Spectrum, sweep: ExponentialSweep, binWidth: Double) -> LargeFFT.Spectrum {
        var x = x, y = y
        let bins = x.re.count
        var power = [Float](repeating: 0, count: bins)
        var answer = LargeFFT.Spectrum(re: power, im: power)
        _ = x.withSplit { vDSP_zvmags(&$0, 1, &power, 1, vDSP_Length(bins)) }
        let strongest = Double(vDSP.maximum(power))
        let floor = (0..<bins).map { Float(strongest * regularisation(at: Double($0) * binWidth, sweep: sweep)) }
        vDSP.add(power, floor, result: &power)
        _ = x.withSplit { x in
            y.withSplit { y in
                answer.withSplit { vDSP_zvmul(&x, 1, &y, 1, &$0, 1, vDSP_Length(bins), -1) }
            }
        }
        vDSP.divide(answer.re, power, result: &answer.re)
        vDSP.divide(answer.im, power, result: &answer.im)
        // 0 Hz and half the rate share one packed bin and carry nothing.
        answer.re[0] = 0
        answer.im[0] = 0
        return answer
    }

    /// 1e-8 inside, 1e-2 outside. The change happens within the sixth of an octave before each end of the sweep:
    /// further out the sweep has no energy left and the noise there would be blown up.
    private static func regularisation(at hz: Double, sweep: ExponentialSweep) -> Double {
        guard hz > 0 else { return 1e-2 }
        let octavesOutside = max(log2(sweep.low / hz), log2(hz / sweep.high))
        let share = min(max(1 + 6 * octavesOutside, 0), 1)
        return pow(10, -8 + 6 * (0.5 - 0.5 * cos(.pi * share)))
    }

    /// The first sample within 20 dB of the strongest one, at most 100 ms before it.
    private static func onset(in samples: ArraySlice<Float>, rate: Double) -> Int? {
        guard !samples.isEmpty else { return nil }
        let magnitudes = vDSP.absolute(samples)
        let (peak, value) = vDSP.indexOfMaximum(magnitudes)
        // The median hardly notices the room; for noise it is 0.6745 of the RMS level.
        let sorted = stride(from: 0, to: magnitudes.count, by: 16).map { magnitudes[$0] }.sorted()
        let noise = sorted[sorted.count / 2] / 0.6745
        guard value > 0, 20 * log10(value / max(noise, .leastNormalMagnitude)) > audiblePeak else { return nil }
        let from = max(0, Int(peak) - Int(0.1 * rate))
        return (from...Int(peak)).first { magnitudes[$0] >= value / 10 }
    }
}
