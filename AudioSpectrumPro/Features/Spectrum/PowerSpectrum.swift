//  PowerSpectrum.swift
//  AudioSpectrumPro

import Accelerate

/// A Hann-windowed FFT that gives power per bin, scaled so that a full-scale sine reads 1 whatever the size.
final class PowerSpectrum {
    /// Equivalent noise bandwidth of the Hann window, in bins: a sine spreads this much power over its bins.
    static let noiseBandwidth: Float = 1.5

    let size: Int
    /// Bin `k` is centred on `k * rate / size`. Bin 0 is always empty.
    private(set) var power: [Float]

    private let log2n: vDSP_Length
    private let setup: FFTSetup?
    private var window: [Float]
    private var windowed: [Float]
    private var real: [Float]
    private var imaginary: [Float]
    private var scale: Float

    /// `size` must be a power of two.
    init(size: Int) {
        precondition(size > 2 && size & (size - 1) == 0)
        self.size = size
        log2n = vDSP_Length(size.trailingZeroBitCount)
        setup = vDSP_create_fftsetup(log2n, FFTRadix(kFFTRadix2))
        window = [Float](repeating: 0, count: size)
        vDSP_hann_window(&window, vDSP_Length(size), Int32(vDSP_HANN_DENORM))
        windowed = [Float](repeating: 0, count: size)
        real = [Float](repeating: 0, count: size / 2)
        imaginary = real
        power = real
        // vDSP's real transform is twice the mathematical one, so a sine of amplitude A gives |Z| = A * sum(window).
        let sum = vDSP.sum(window)
        scale = 1 / (sum * sum)
    }

    deinit { if let setup { vDSP_destroy_fftsetup(setup) } }

    /// Reads `size` samples.
    func process(_ samples: UnsafePointer<Float>) {
        guard let setup else { return }
        let half = vDSP_Length(size / 2)
        vDSP_vmul(samples, 1, window, 1, &windowed, 1, vDSP_Length(size))
        real.withUnsafeMutableBufferPointer { real in
            imaginary.withUnsafeMutableBufferPointer { imaginary in
                guard let r = real.baseAddress, let i = imaginary.baseAddress else { return }
                var split = DSPSplitComplex(realp: r, imagp: i)
                windowed.withUnsafeBytes { bytes in
                    guard let pairs = bytes.bindMemory(to: DSPComplex.self).baseAddress else { return }
                    vDSP_ctoz(pairs, 2, &split, 1, half)
                }
                vDSP_fft_zrip(setup, &split, 1, log2n, FFTDirection(kFFTDirection_Forward))
                // The first pair holds DC and Nyquist packed together; neither is a sound.
                r[0] = 0
                i[0] = 0
                power.withUnsafeMutableBufferPointer { power in
                    guard let out = power.baseAddress else { return }
                    vDSP_zvmags(&split, 1, out, 1, half)
                    vDSP_vsmul(out, 1, &scale, out, 1, half)
                }
            }
        }
    }
}

enum Decibel {
    static let silence: Float = -130

    /// Power to dB, never below `silence`.
    static func convert(_ power: [Float], into levels: inout [Float]) {
        var floor: Float = 1e-13, reference: Float = 1
        let count = vDSP_Length(min(power.count, levels.count))
        levels.withUnsafeMutableBufferPointer { levels in
            guard let out = levels.baseAddress else { return }
            vDSP_vthr(power, 1, &floor, out, 1, count)
            vDSP_vdbcon(out, 1, &reference, out, 1, count, 0)
        }
    }

    static func level(power: Float) -> Float { 10 * log10(max(power, 1e-13)) }
}
