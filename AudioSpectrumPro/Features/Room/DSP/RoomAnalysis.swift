//  RoomAnalysis.swift
//  AudioSpectrumPro

import Accelerate

/// One finished measurement of a room.
struct RoomMeasurement: Codable, Equatable {
    enum Method: String, Codable { case sweep, clap }

    let method: Method
    var date: Date
    let bands: [BandDecay]
    /// The microphone was driven into its limit.
    let isOverloaded: Bool

    /// The usual single number: the average of 500 Hz and 1 kHz.
    private var middle: [BandDecay] { bands.filter { [500, 1_000].contains($0.hz) } }
    var seconds: Double? {
        let times = middle.compactMap(\.seconds)
        return times.isEmpty ? nil : vDSP.mean(times)
    }

    /// Standard deviation of `seconds`: another place in the room gives a time about this far away.
    var deviation: Double? {
        let parts = middle.compactMap(\.deviation)
        return parts.isEmpty ? nil : vDSP.sumOfSquares(parts).squareRoot() / Double(parts.count)
    }

    var isReliable: Bool { !isOverloaded && middle.count == 2 && middle.allSatisfy { $0.seconds != nil && !$0.isRough } }

    /// How many times longer the low notes ring than the middle.
    var bassRatio: Double? {
        guard let low = bands.first(where: { $0.hz == 250 })?.seconds, let seconds else { return nil }
        return low / seconds
    }
}

enum RoomFailure: Error, Equatable {
    /// The sweep is not in the recording.
    case notHeard
    case tooQuiet(BandDecay)
    case notStraight
}

enum RoomAnalysis {
    private static let bands: [Double] = [125, 250, 500, 1_000, 2_000, 4_000, 8_000]
    /// The direct sound beside the microphone is much louder than the room and says nothing about it.
    private static let directSound = 0.01

    static func sweep(_ recording: [Float], sweep: ExponentialSweep, rate: Double) -> Result<RoomMeasurement, RoomFailure> {
        guard let response = ImpulseResponse(recording: recording, sweep: sweep, rate: rate) else { return .failure(.notHeard) }
        let decays = bands.map(OctaveBand.init).filter { $0.low >= sweep.low && $0.high <= sweep.high }.compactMap { band in
            // High notes are played last, so their response is known for a shorter time than that of low ones.
            let end = response.samples.count - Int(sweep.time(of: 2 * band.hz) * rate)
            return decay(of: response.samples, from: response.onset, to: end, band: band, rate: rate)
        }
        return judge(decays, method: .sweep, recording: recording)
    }

    static func clap(_ recording: [Float], decayStart: Int, rate: Double) -> Result<RoomMeasurement, RoomFailure> {
        let decays = bands.map(OctaveBand.init).filter { $0.high <= 0.45 * rate }.compactMap {
            decay(of: recording, from: decayStart, to: recording.count, band: $0, rate: rate)
        }
        return judge(decays, method: .clap, recording: recording)
    }

    private static func decay(of samples: [Float], from start: Int, to end: Int, band: OctaveBand, rate: Double) -> BandDecay? {
        let end = min(end, samples.count), skipped = Int(directSound * rate)
        // Half a second is the least that can hold a decay and the noise after it.
        guard end - start - skipped > Int(0.5 * rate) else { return nil }
        let filtered = band.filterReversed(samples[start..<end], rate: rate)
        return DecayAnalysis.measure(Array(filtered.dropFirst(skipped)), hz: band.hz, rate: rate)
    }

    private static func judge(_ decays: [BandDecay], method: RoomMeasurement.Method, recording: [Float]) -> Result<RoomMeasurement, RoomFailure> {
        // Hardly any source reaches 125 Hz: the band is a bonus and its absence no failure.
        let bands = decays.filter { $0.hz > 125 || $0.seconds != nil }
        let measurement = RoomMeasurement(method: method, date: Date(), bands: bands,
                                          isOverloaded: vDSP.maximumMagnitude(recording) > 0.89)
        if measurement.seconds != nil { return .success(measurement) }
        let middle = bands.first { $0.hz == 1_000 } ?? bands.first { $0.hz == 500 }
        guard let middle, middle.flaw == .tooQuiet else { return .failure(.notStraight) }
        return .failure(.tooQuiet(middle))
    }
}
