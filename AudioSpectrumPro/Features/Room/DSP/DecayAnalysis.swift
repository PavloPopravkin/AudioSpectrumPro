//  DecayAnalysis.swift
//  AudioSpectrumPro

import Accelerate

/// How long the sound of one octave band rings, and how far that number can be trusted.
struct BandDecay: Codable, Equatable, Identifiable {
    /// Which part of the decay the time comes from: 30, 20 or 10 dB, always stated for 60 dB.
    enum Basis: String, Codable {
        case t30 = "T30", t20 = "T20", t10 = "T10"
        /// The line is drawn from -5 dB down to here.
        var bottom: Double { self == .t30 ? -35 : self == .t20 ? -25 : -15 }
    }
    enum Flaw: String, Codable { case tooQuiet, notStraight }

    let hz: Double
    /// Reverberation time in seconds, nil if there is no honest number.
    var seconds: Double?
    var basis: Basis?
    var flaw: Flaw?
    /// How far the sound stands above the noise, dB.
    let range: Double
    /// Distance from a straight line, 1000·(1 − r²).
    var bend = 0.0
    /// Level of the decay in dB, every `step` seconds, and the noise under it.
    var curve: [Float] = []
    var step = 0.0

    var id: Double { hz }
    /// Standard deviation of `seconds` for one position in the room, ISO 3382-2 for the integrated impulse response.
    /// The standard has none for T10; it is taken twice that of T20.
    var deviation: Double? {
        guard let seconds, let basis else { return nil }
        let factor = basis == .t30 ? 0.59 : basis == .t20 ? 0.96 : 1.92
        return factor * (seconds / (0.71 * hz)).squareRoot()
    }
    var isRough: Bool { basis == .t10 || bend > DecayAnalysis.straight }
}

/// Reverberation time from a decaying band signal: Lundeby's truncation, Schroeder's backward integration, a straight
/// line through the result. ISO 3382-2 asks for 35 dB above noise for T20 and 45 dB for T30.
enum DecayAnalysis {
    static let rangeT30 = 45.0, rangeT20 = 35.0, rangeT10 = 25.0
    /// Up to this bend a decay counts as straight; above `crooked` it gives no number at all.
    static let straight = 10.0
    private static let crooked = 50.0
    /// Resolution of the integrated decay: about a millisecond, in whole samples.
    private static func block(at rate: Double) -> Int { max(1, Int(0.001 * rate)) }

    /// `signal` begins with the decay and ends well inside the noise.
    static func measure(_ signal: [Double], hz: Double, rate: Double) -> BandDecay {
        let power = vDSP.square(signal)
        let noise = vDSP.mean(power.suffix(max(1, power.count / 10)))
        let first = blocks(of: power, length: Int(0.03 * rate))
        guard noise > 0, let loudest = first.max(), loudest > 0 else { return BandDecay(hz: hz, flaw: .tooQuiet, range: 0) }
        let range = max(0, 10 * log10(loudest / noise))
        var result = BandDecay(hz: hz, range: range)
        guard range >= rangeT10 else { result.flaw = .tooQuiet; return result }
        guard let end = truncation(of: power, noise: noise, rate: rate) else { result.flaw = .notStraight; return result }

        let decay = integrate(power, until: end, rate: rate), step = Double(block(at: rate)) / rate
        result.curve = stride(from: 0, to: decay.count, by: max(1, decay.count / 120)).map { Float((decay[$0] * 10).rounded() / 10) }
        result.step = Double(max(1, decay.count / 120)) * step

        let basis: BandDecay.Basis = range >= rangeT30 ? .t30 : range >= rangeT20 ? .t20 : .t10
        guard let from = decay.firstIndex(where: { $0 <= -5 }), let to = decay.firstIndex(where: { $0 <= basis.bottom }),
              let line = Line(through: decay[from..<to], spacing: step), line.slope < 0, line.bend <= crooked
        else { result.flaw = .notStraight; return result }
        result.basis = basis
        result.seconds = -60 / line.slope
        result.bend = line.bend
        return result
    }

    /// Where the decay sinks into the noise, and how steeply it gets there.
    private struct End { var time: Double; var slope: Double; var noise: Double }

    /// Lundeby et al., Acustica 81 (1995): line through the late decay and level of the noise behind it, in turns.
    private static func truncation(of power: [Double], noise firstNoise: Double, rate: Double) -> End? {
        let tail = power.count - power.count / 10
        var noise = firstNoise
        guard var line = lateLine(power, block: Int(0.03 * rate), noise: noise, above: .infinity, rate: rate) else { return nil }
        var time = line.time(at: 10 * log10(noise))
        for _ in 0..<6 {
            // Five blocks for every 10 dB of decay.
            let block = min(max(Int(2 / -line.slope * rate), block(at: rate)), power.count / 20)
            let start = min(max(Int((time - 10 / line.slope) * rate), 0), tail)
            noise = vDSP.mean(power[start...])
            guard noise > 0, let next = lateLine(power, block: block, noise: noise, above: 30, rate: rate) else { break }
            line = next
            let moved = abs(next.time(at: 10 * log10(noise)) - time)
            time = next.time(at: 10 * log10(noise))
            if moved < 0.01 { break }
        }
        guard time > 0 else { return nil }
        return End(time: min(time, Double(power.count) / rate), slope: line.slope, noise: noise)
    }

    /// Straight line through the part of the decay that lies between `above` and 10 dB over the noise.
    private static func lateLine(_ power: [Double], block: Int, noise: Double, above: Double, rate: Double) -> Line? {
        let levels = blocks(of: power, length: block).map { 10 * log10(max($0 / noise, 1e-30)) }
        guard let top = levels.indices.max(by: { levels[$0] < levels[$1] }) else { return nil }
        let from = levels[top...].firstIndex { $0 < above } ?? top
        let to = levels[top...].firstIndex { $0 < 10 } ?? levels.endIndex
        let part = levels[from..<min(max(to, from + 3), levels.endIndex)]
        guard var line = Line(through: part, spacing: Double(block) / rate), line.slope < 0 else { return nil }
        line.offset += 10 * log10(noise) - line.slope * (Double(from) + 0.5) * Double(block) / rate
        return line
    }

    /// Energy still to come at every moment, in dB of the energy at the start. The noise is taken out, and what lies
    /// behind the end is replaced by the rest of an even decay.
    private static func integrate(_ power: [Double], until end: End, rate: Double) -> [Double] {
        let block = block(at: rate)
        let count = max(1, min(Int(end.time * rate), power.count) / block)
        var rest = end.noise * rate * 10 / (log(10) * -end.slope)
        var energy = [Double](repeating: 0, count: count)
        for index in energy.indices.reversed() {
            let start = index * block
            rest += vDSP.sum(power[start..<start + block]) - end.noise * Double(block)
            energy[index] = rest
        }
        guard let all = energy.first, all > 0 else { return [] }
        return energy.map { 10 * log10(max($0 / all, 1e-12)) }
    }

    private static func blocks(of power: [Double], length: Int) -> [Double] {
        let length = max(1, length)
        return (0..<power.count / length).map { vDSP.mean(power[$0 * length..<($0 + 1) * length]) }
    }
}

/// Least-squares line.
private struct Line {
    var slope: Double
    var offset: Double
    /// 1000·(1 − r²)
    let bend: Double

    init?(through values: ArraySlice<Double>, spacing: Double) {
        guard values.count > 2 else { return nil }
        let y = Array(values), x = vDSP.ramp(withInitialValue: 0, increment: spacing, count: y.count)
        let meanX = vDSP.mean(x), meanY = vDSP.mean(y)
        let dx = vDSP.add(-meanX, x), dy = vDSP.add(-meanY, y)
        let xx = vDSP.sumOfSquares(dx), yy = vDSP.sumOfSquares(dy), xy = vDSP.dot(dx, dy)
        guard xx > 0, yy > 0 else { return nil }
        slope = xy / xx
        offset = meanY - slope * meanX
        bend = 1000 * (1 - xy * xy / (xx * yy))
    }

    func time(at level: Double) -> Double { (level - offset) / slope }
}
