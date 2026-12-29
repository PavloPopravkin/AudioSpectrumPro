//  SignalCore.swift
//  AudioSpectrumPro
//
//  What the generator can play. Every core gives the same power as a full-scale sine (RMS 1/√2), so that one level in dB
//  means the same for all of them. `fill` runs on the audio thread.

import Accelerate
import Foundation

protocol SignalCore: AnyObject {
    /// `frequency` is where the tone should be by now. Returns false once there is nothing more to play.
    func fill(_ out: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double, frequency: Double) -> Bool
}

/// The highest frequency an output can play, a little under half of its rate. Anything above would come back as a lower,
/// wrong tone. It is above 20 kHz except on a slow output, for example a headset during a call.
enum OutputBand {
    static func top(_ sampleRate: Double) -> Double { 0.46 * sampleRate }
}

/// A periodic wave whose frequency glides. A tone above the band of the output is silent.
final class ToneCore: SignalCore {
    private let table: WaveTable?
    private var phase = 0.0          // 0..<1
    private var logFrequency: Double?
    private var fade = Fade()

    init(shape: WaveShape) { table = shape == .sine ? nil : WaveTable(shape: shape) }

    func fill(_ out: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double, frequency: Double) -> Bool {
        let goal = log(frequency)
        let glide = 1 - exp(-1 / (0.02 * sampleRate)), top = OutputBand.top(sampleRate)
        var current = logFrequency ?? goal
        for i in 0..<frames {
            current += glide * (goal - current)
            let wanted = exp(current)
            // A glide that leaves the band stays at its end while it fades.
            let hz = min(wanted, top)
            let gain = fade.next(isOpen: wanted <= top, sampleRate: sampleRate)
            out[i] = Float(gain * (table?.value(at: phase, frequency: hz, top: top) ?? sin(2 * .pi * phase)))
            phase += hz / sampleRate
            if phase >= 1 { phase -= 1 }
        }
        // Land exactly on the goal, so that a steady tone has exactly the frequency on the screen.
        logFrequency = abs(goal - current) < 1e-9 ? goal : current
        return true
    }
}

/// A sine that rises through the octaves at a constant pace and ends early where the band of the output ends.
final class SweepCore: SignalCore {
    /// Silence between two passes, so that the ear hears where it starts again.
    static let pause = 0.3

    private let low: Double, high: Double, duration: Double, repeats: Bool
    private let current: LiveBox<Double>
    private var time = 0.0

    /// The frequency of this moment is written into `current`.
    init(from low: Double, to high: Double, duration: Double, repeats: Bool, current: LiveBox<Double>) {
        self.low = low
        self.high = high
        self.duration = duration
        self.repeats = repeats
        self.current = current
    }

    func fill(_ out: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double, frequency: Double) -> Bool {
        let pace = log(high / low) / duration
        let end = min(duration, max(log(OutputBand.top(sampleRate) / low) / pace, 0))
        // Nothing to repeat when the whole sweep lies above the band of the output.
        if end <= 0 || (time >= end && !repeats) { return false }
        for i in 0..<frames {
            if time < end {
                // Phase in closed form: no error adds up over a long sweep.
                let phase = low / pace * (exp(pace * time) - 1)
                let edge = min(1, min(time, end - time) / Fade.duration)
                out[i] = Float(sin(2 * .pi * phase.truncatingRemainder(dividingBy: 1)) * (0.5 - 0.5 * cos(.pi * edge)))
            } else {
                out[i] = 0
            }
            time += 1 / sampleRate
            if repeats && time >= end + Self.pause { time -= end + Self.pause }
        }
        current.value = low * exp(pace * min(time, end))
        return true
    }
}

/// White or pink noise that never repeats.
final class NoiseCore: SignalCore {
    private let isPink: Bool
    private var state: UInt64
    private var filter = PinkFilter()
    private let gain: Double

    init(isPink: Bool, seed: UInt64 = .random(in: 1 ... .max)) {
        self.isPink = isPink
        state = seed
        // Uniform noise between -1 and 1 has the power 1/3.
        gain = sqrt(0.5) / (sqrt(1.0 / 3) * (isPink ? PinkFilter.gain : 1))
    }

    func fill(_ out: UnsafeMutablePointer<Float>, frames: Int, sampleRate: Double, frequency: Double) -> Bool {
        for i in 0..<frames {
            state ^= state << 13
            state ^= state >> 7
            state ^= state << 17
            let white = Double(Int64(bitPattern: state)) / Double(Int64.max)
            out[i] = Float(gain * (isPink ? filter.next(white) : white))
        }
        return true
    }
}

/// Paul Kellett's filter: -3 dB per octave within 0.05 dB above 10 Hz at 44.1 kHz.
struct PinkFilter {
    private var b = (0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

    mutating func next(_ white: Double) -> Double {
        b.0 = 0.99886 * b.0 + white * 0.0555179
        b.1 = 0.99332 * b.1 + white * 0.0750759
        b.2 = 0.96900 * b.2 + white * 0.1538520
        b.3 = 0.86650 * b.3 + white * 0.3104856
        b.4 = 0.55000 * b.4 + white * 0.5329522
        b.5 = -0.7616 * b.5 - white * 0.0168980
        let pink = b.0 + b.1 + b.2 + b.3 + b.4 + b.5 + b.6 + white * 0.5362
        b.6 = white * 0.115926
        return pink
    }

    /// How much louder (RMS) the noise leaves the filter: the energy of its impulse response.
    static let gain: Double = {
        var filter = PinkFilter()
        var energy = 0.0
        for i in 0..<20_000 { energy += pow(filter.next(i == 0 ? 1 : 0), 2) }
        return sqrt(energy)
    }()
}

enum WaveShape: String, CaseIterable, Identifiable {
    case sine, square, triangle, saw
    var id: String { rawValue }

    /// Level of the n-th partial of a wave with the power of a full-scale sine.
    fileprivate func partial(_ n: Int) -> Double {
        let odd = n % 2 == 1
        switch self {
        case .sine:     return n == 1 ? 1 : 0
        case .square:   return odd ? 4 / (.pi * Double(n)) * sqrt(0.5) : 0
        case .triangle: return odd ? (n % 4 == 1 ? 1 : -1) * 8 / pow(.pi * Double(n), 2) * sqrt(1.5) : 0
        case .saw:      return (odd ? 1 : -1) * 2 / (.pi * Double(n)) * sqrt(1.5)
        }
    }

    /// The highest level in dB at which the peaks, with the ripple of a limited band, stay within full scale.
    var loudest: Double {
        switch self {
        case .sine, .square: return 0
        case .triangle:      return -2
        case .saw:           return -4
        }
    }

    /// The ideal shape between -1 and 1 for a drawing; `phase` 0..<1.
    func ideal(at phase: Double) -> Double {
        switch self {
        case .sine:     return sin(2 * .pi * phase)
        case .square:   return phase < 0.5 ? 1 : -1
        case .triangle: return phase < 0.25 ? 4 * phase : phase < 0.75 ? 2 - 4 * phase : 4 * phase - 4
        case .saw:      return phase < 0.5 ? 2 * phase : 2 * phase - 2
        }
    }
}

/// A wave made of its partials below 20 kHz, or below the band of a slower output, four tables per octave: no aliasing at any frequency.
final class WaveTable {
    private static let log2Size = 13
    private static let size = 1 << log2Size
    private static let perOctave = 4.0
    /// Ten octaves and one table above the last of them.
    private static let tables = 42
    private static let lowest = 20.0
    private static let band = 20_000.0

    private let samples: [Float]

    init(shape: WaveShape) {
        var samples: [Float] = []
        samples.reserveCapacity(Self.tables * Self.size)
        let transform = vDSP.FFT(log2n: vDSP_Length(Self.log2Size), radix: .radix2, ofType: DSPSplitComplex.self)
        for table in 0..<Self.tables {
            // A table is used up to this frequency.
            let count = max(1, Int(Self.band / (Self.lowest * pow(2, Double(table) / Self.perOctave))))
            var real = [Float](repeating: 0, count: Self.size / 2), imaginary = real
            let partials = (1...count).map(shape.partial)
            // The partials above the band are missing; the rest makes up for their power.
            let gain = 1 / sqrt(partials.reduce(0) { $0 + $1 * $1 })
            for (index, partial) in partials.enumerated() { imaginary[index + 1] = Float(-0.5 * gain * partial) }
            samples += Self.synthesize(&real, &imaginary, transform)
        }
        self.samples = samples
    }

    private static func synthesize(_ real: inout [Float], _ imaginary: inout [Float],
                                   _ transform: vDSP.FFT<DSPSplitComplex>?) -> [Float] {
        var wave = [Float](repeating: 0, count: size)
        real.withUnsafeMutableBufferPointer { re in
            imaginary.withUnsafeMutableBufferPointer { im in
                guard let transform, let r = re.baseAddress, let i = im.baseAddress else { return }
                var split = DSPSplitComplex(realp: r, imagp: i)
                let input = split
                transform.inverse(input: input, output: &split)
                wave.withUnsafeMutableBytes { bytes in
                    guard let pairs = bytes.bindMemory(to: DSPComplex.self).baseAddress else { return }
                    vDSP_ztoc(&split, 1, pairs, 2, vDSP_Length(size / 2))
                }
            }
        }
        return wave
    }

    func value(at phase: Double, frequency: Double, top: Double) -> Double {
        // A lower band holds as few partials as a higher tone has below 20 kHz.
        let frequency = frequency * max(1, Self.band / top)
        let place = min(max(Self.perOctave * log2(frequency / Self.lowest), 0), Double(Self.tables - 2))
        // Both tables hold only partials that fit; the mix between them keeps a glide smooth.
        let table = Int(place.rounded(.up))
        let next = min(table + 1, Self.tables - 1)
        let mix = place + 1 - Double(table)
        return (1 - mix) * read(table, phase) + mix * read(next, phase)
    }

    private func read(_ table: Int, _ phase: Double) -> Double {
        let place = phase * Double(Self.size)
        let index = min(Int(place), Self.size - 1)
        let base = table * Self.size
        let a = Double(samples[base + index]), b = Double(samples[base + (index + 1) & (Self.size - 1)])
        return a + (b - a) * (place - Double(index))
    }
}
