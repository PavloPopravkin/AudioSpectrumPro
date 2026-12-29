//  SpectrumAnalyzer.swift
//  AudioSpectrumPro

import Accelerate

/// The averaged power of both transforms. Always power, never decibels: an average of decibels reads too low.
struct AveragedPower {
    private(set) var long: [Float]
    private(set) var short: [Float]
    private let time: Double
    private var heard = 0.0

    /// `time` is the exponential time constant in seconds.
    init(time: Double, longBins: Int, shortBins: Int) {
        self.time = time
        long = [Float](repeating: 0, count: longBins)
        short = [Float](repeating: 0, count: shortBins)
    }

    /// `elapsed` is the sound time since the last call. A fresh average is a plain mean until it is `time` old,
    /// so the first pictures are right instead of rising from zero.
    mutating func add(long newLong: [Float], short newShort: [Float], elapsed: Double) {
        let isAfterPause = elapsed > 1       // then the past no longer belongs to the picture
        let elapsed = isAfterPause ? 0.02 : elapsed
        heard = isAfterPause ? elapsed : heard + elapsed
        let share = Float(max(1 - exp(-elapsed / time), min(elapsed / heard, 1)))
        Self.move(&long, towards: newLong, by: share)
        Self.move(&short, towards: newShort, by: share)
    }

    private static func move(_ average: inout [Float], towards new: [Float], by share: Float) {
        var share = share
        average.withUnsafeMutableBufferPointer { average in
            guard let out = average.baseAddress else { return }
            vDSP_vintb(out, 1, new, 1, &share, out, 1, vDSP_Length(average.count))
        }
    }
}

/// Turns the newest sound into averaged spectra.
///
/// Two transforms run side by side: a long one that separates bass notes and a short one that follows fast changes above.
final class SpectrumAnalyzer {
    static let longSize = 16_384
    static let shortSize = 4_096
    /// Below this the long transform is used, above it the short one.
    static let split = 250.0
    /// The curve goes over from one transform to the other between these two.
    static let blend = 125.0...500.0

    let sampleRate: Double
    let longStep: Double
    let shortStep: Double
    private let long = PowerSpectrum(size: SpectrumAnalyzer.longSize)
    private let short = PowerSpectrum(size: SpectrumAnalyzer.shortSize)
    /// 0.125 s, "Fast" on a sound level meter.
    private(set) var fast: AveragedPower
    /// 1 s, "Slow".
    private(set) var slow: AveragedPower

    /// Power per bin of the newest short transform, not averaged.
    var newest: [Float] { short.power }

    init(sampleRate: Double) {
        self.sampleRate = sampleRate
        longStep = sampleRate / Double(Self.longSize)
        shortStep = sampleRate / Double(Self.shortSize)
        let longBins = Int(Self.blend.upperBound / longStep) + 4
        fast = AveragedPower(time: 0.125, longBins: longBins, shortBins: Self.shortSize / 2)
        slow = AveragedPower(time: 1, longBins: longBins, shortBins: Self.shortSize / 2)
    }

    /// `samples` holds at least `longSize` samples, the newest last; `fresh` of them were not there last time.
    func process(_ samples: [Float], fresh: Int) {
        guard samples.count >= Self.longSize else { return }
        samples.withUnsafeBufferPointer { buffer in
            guard let start = buffer.baseAddress else { return }
            long.process(start + (buffer.count - Self.longSize))
            short.process(start + (buffer.count - Self.shortSize))
        }
        let elapsed = Double(fresh) / sampleRate
        fast.add(long: long.power, short: short.power, elapsed: elapsed)
        slow.add(long: long.power, short: short.power, elapsed: elapsed)
    }
}
