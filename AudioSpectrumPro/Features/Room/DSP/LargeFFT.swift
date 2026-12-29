//  LargeFFT.swift
//  AudioSpectrumPro

import Accelerate

/// One real FFT over a whole recording. `forward` gives the plain sum over the samples, `inverse` undoes it.
final class LargeFFT {
    /// Packed the way vDSP does it: `re[0]` is 0 Hz, `im[0]` is half the sample rate.
    struct Spectrum {
        var re: [Float]
        var im: [Float]

        mutating func withSplit<T>(_ body: (inout DSPSplitComplex) -> T) -> T? {
            re.withUnsafeMutableBufferPointer { re in
                im.withUnsafeMutableBufferPointer { im in
                    guard let re = re.baseAddress, let im = im.baseAddress else { return nil }
                    var split = DSPSplitComplex(realp: re, imagp: im)
                    return body(&split)
                }
            }
        }
    }

    let size: Int
    var bins: Int { size / 2 }
    private let log2n: vDSP_Length
    private let setup: FFTSetup

    /// The next power of two that holds `count` samples.
    init?(holding count: Int) {
        log2n = vDSP_Length(max(4, Int.bitWidth - max(count - 1, 1).leadingZeroBitCount))
        size = 1 << Int(log2n)
        guard let setup = vDSP_create_fftsetup(log2n, FFTRadix(kFFTRadix2)) else { return nil }
        self.setup = setup
    }

    deinit { vDSP_destroy_fftsetup(setup) }

    /// Shorter input is followed by silence.
    func forward(_ samples: [Float]) -> Spectrum {
        let padded = samples.prefix(size) + [Float](repeating: 0, count: max(0, size - samples.count))
        var spectrum = Spectrum(re: [Float](repeating: 0, count: bins), im: [Float](repeating: 0, count: bins))
        spectrum.withSplit { split in
            Array(padded).withUnsafeBytes { raw in
                guard let pairs = raw.bindMemory(to: DSPComplex.self).baseAddress else { return }
                vDSP_ctoz(pairs, 2, &split, 1, vDSP_Length(bins))
            }
            vDSP_fft_zrip(setup, &split, 1, log2n, FFTDirection(FFT_FORWARD))
        }
        // The packed transform is twice the plain sum.
        vDSP.multiply(0.5, spectrum.re, result: &spectrum.re)
        vDSP.multiply(0.5, spectrum.im, result: &spectrum.im)
        return spectrum
    }

    func inverse(_ spectrum: Spectrum) -> [Float] {
        var spectrum = spectrum
        var samples = [Float](repeating: 0, count: size)
        spectrum.withSplit { split in
            vDSP_fft_zrip(setup, &split, 1, log2n, FFTDirection(FFT_INVERSE))
            samples.withUnsafeMutableBytes { raw in
                guard let pairs = raw.bindMemory(to: DSPComplex.self).baseAddress else { return }
                vDSP_ztoc(&split, 1, pairs, 2, vDSP_Length(bins))
            }
        }
        vDSP.multiply(1 / Float(size), samples, result: &samples)
        return samples
    }
}
