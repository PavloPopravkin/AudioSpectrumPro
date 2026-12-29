//  SyntheticRoom.swift
//  AudioSpectrumPro

import Accelerate

/// A room made of decaying noise, for the simulator and the tests: its reverberation times are known exactly.
struct SyntheticRoom {
    /// Reverberation time for every octave band.
    let times: [(hz: Double, seconds: Double)]
    let rate: Double
    /// Level of the direct sound against the whole room, dB: the speaker sits beside the microphone.
    var direct = 16.0
    var seed: UInt64 = 1

    init(times: [(hz: Double, seconds: Double)], rate: Double = 48_000) {
        self.times = times
        self.rate = rate
    }

    init(seconds: Double, rate: Double = 48_000) {
        self.init(times: [125, 250, 500, 1_000, 2_000, 4_000, 8_000].map { ($0, seconds) }, rate: rate)
    }

    /// What the microphone hears of a sweep. `noise` is its RMS level in dBFS.
    func recording(of sweep: ExponentialSweep, silence: Double = 0.7, delay: Double = 0.05, noise: Double) -> [Float] {
        var random = Noise(seed: seed)
        let count = Int((silence + delay + sweep.duration + SweepTake.tail + 0.5) * rate)
        var room = vDSP.multiply(0.03, response(&random))
        room[0] = 0.03 * Float(pow(10, direct / 20))
        let heard = Self.convolve(sweep.samples(rate: rate), room)
        var recording = random.samples(count, level: noise)
        let start = Int((silence + delay) * rate)
        for i in 0..<min(heard.count, count - start) { recording[start + i] += heard[i] }
        return recording
    }

    /// Quiet, then a clap, or a noise of `noiseLength` seconds that is switched off.
    func clap(after quiet: Double = 2, noiseLength: Double = 0, noise: Double) -> [Float] {
        var random = Noise(seed: seed)
        let room = response(&random)
        let source = noiseLength > 0 ? random.samples(Int(noiseLength * rate), level: -35) : [1]
        let heard = vDSP.multiply(0.5, Self.convolve(source, room))
        var recording = random.samples(Int((quiet + noiseLength + ClapTake.tail + 1) * rate), level: noise)
        let start = Int(quiet * rate)
        for i in 0..<min(heard.count, recording.count - start) { recording[start + i] += heard[i] }
        return recording
    }

    /// Unit energy.
    private func response(_ random: inout Noise) -> [Float] {
        let length = Int(1.5 * (times.map(\.seconds).max() ?? 1) * rate)
        var sum = [Double](repeating: 0, count: length)
        for (hz, seconds) in times {
            let band = OctaveBand(hz: hz).filterReversed(random.samples(length, level: 0)[...], rate: rate)
            let fall = log(1_000) / (seconds * rate)
            for i in 0..<length { sum[i] += band[i] * exp(-fall * Double(i)) }
        }
        let scale = 1 / vDSP.sumOfSquares(sum).squareRoot()
        return sum.map { Float($0 * scale) }
    }

    private static func convolve(_ a: [Float], _ b: [Float]) -> [Float] {
        guard let fft = LargeFFT(holding: a.count + b.count) else { return [] }
        let x = fft.forward(a), y = fft.forward(b)
        var product = LargeFFT.Spectrum(re: x.re, im: x.im)
        for k in 1..<fft.bins {
            product.re[k] = x.re[k] * y.re[k] - x.im[k] * y.im[k]
            product.im[k] = x.re[k] * y.im[k] + x.im[k] * y.re[k]
        }
        product.re[0] = x.re[0] * y.re[0]
        product.im[0] = x.im[0] * y.im[0]
        return Array(fft.inverse(product).prefix(a.count + b.count))
    }

    /// White noise that is the same on every run.
    private struct Noise {
        private var state: UInt64
        init(seed: UInt64) { state = seed &* 0x9E37_79B9_7F4A_7C15 | 1 }

        mutating func samples(_ count: Int, level: Double) -> [Float] {
            // Even distribution between -1 and 1 has an RMS of 1/√3.
            let scale = Float(pow(10, level / 20) * 3.0.squareRoot())
            return (0..<count).map { _ in
                state ^= state << 13; state ^= state >> 7; state ^= state << 17
                return scale * Float(Int64(bitPattern: state)) / Float(Int64.max)
            }
        }
    }
}
