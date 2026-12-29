//  Advice.swift
//  AudioSpectrumPro

import Foundation

/// What a region of the spectrum usually sounds like when there is too much of it.
enum SoundRegion: CaseIterable {
    case rumble, boom, mud, box, nose, harsh, sibilance, hiss

    init(hz: Double) {
        switch hz {
        case ..<60:     self = .rumble
        case ..<200:    self = .boom
        case ..<400:    self = .mud
        case ..<800:    self = .box
        case ..<2_000:  self = .nose
        case ..<5_000:  self = .harsh
        case ..<9_000:  self = .sibilance
        default:        self = .hiss
        }
    }
}

/// A place that stands out of the smoothed spectrum.
struct Resonance: Equatable {
    var hz: Double
    /// dB over the surroundings.
    var excess: Double
    /// Width at half the excess, in octaves.
    var octaves: Double
}

struct Advice: Equatable, Identifiable {
    /// About half of the excess and never more than this: a phone shows where to listen, it does not mix.
    static let deepestCut = 6.0

    let id: Int
    var resonance: Resonance

    var hz: Double { resonance.hz }
    var excess: Double { resonance.excess }
    var region: SoundRegion { SoundRegion(hz: hz) }
    /// In dB, positive, in steps of half a dB.
    var cut: Double { min(resonance.excess / 2, Self.deepestCut).halves }
    /// Quality of an equalizer band of the same width.
    var q: Double {
        let ratio = pow(2, resonance.octaves)
        return ratio.squareRoot() / (ratio - 1)
    }
}

private extension Double {
    var halves: Double { (self * 2).rounded() / 2 }
}

/// Looks for resonances in the slow average.
///
/// The spectrum is taken in windows of 1/6 octave, every 1/24 octave from 40 Hz to 16 kHz, where pink noise is flat. The
/// surroundings are the median over 1 1/3 octaves: unlike a mean it is hardly lifted by the resonance itself. Whatever rises
/// 5.5 dB or more over it stands out.
struct ResonanceFinder {
    static let excess = 5.5
    /// Quieter than this is the noise of the microphone.
    private static let quietest: Float = -72
    private static let perOctave = 24
    private static let window = 1.0 / 6
    /// Half of the surroundings, in steps of the grid.
    private static let around = 16
    private static let lowest = 40.0
    private static let highest = 16_000.0

    private let bank: BandBank
    private var levels: [Float]
    private var excesses: [Float]
    private var sorted: [Float]

    init(analyzer: SpectrumAnalyzer) {
        let count = Int(log2(Self.highest / Self.lowest) * Double(Self.perOctave)) + 1
        let half = pow(2, Self.window / 2)
        bank = BandBank(edges: (0..<count).map { index in
            let hz = Self.lowest * pow(2, Double(index) / Double(Self.perOctave))
            return hz / half...hz * half
        }, analyzer: analyzer)
        levels = [Float](repeating: 0, count: count)
        excesses = levels
        sorted = [Float](repeating: 0, count: 2 * Self.around + 1)
    }

    /// Strongest first.
    mutating func find(in average: AveragedPower) -> [Resonance] {
        for index in levels.indices { levels[index] = Decibel.level(power: bank.power(index, in: average)) }
        for index in levels.indices { excesses[index] = levels[index] - surroundings(index) }

        var found: [Resonance] = []
        for index in excesses.indices where Double(excesses[index]) >= Self.excess && levels[index] > Self.quietest {
            let near = max(index - Self.perOctave / 6, 0)...min(index + Self.perOctave / 6, excesses.count - 1)
            guard near.allSatisfy({ $0 < index ? excesses[$0] < excesses[index] : excesses[$0] <= excesses[index] }) else { continue }
            found.append(Resonance(hz: bank.centre(index, in: average), excess: Double(excesses[index]), octaves: width(index)))
        }
        return found.sorted { $0.excess > $1.excess }
    }

    private mutating func surroundings(_ index: Int) -> Float {
        // At the ends of the range the window is moved inwards and keeps its width.
        let start = min(max(index - Self.around, 0), levels.count - sorted.count)
        for offset in sorted.indices { sorted[offset] = levels[start + offset] }
        sorted.sort()
        return sorted[sorted.count / 2]
    }

    private func width(_ index: Int) -> Double {
        let half = excesses[index] / 2
        func reach(_ direction: Int) -> Double {
            var place = index
            while excesses.indices.contains(place + direction), excesses[place + direction] > half { place += direction }
            guard excesses.indices.contains(place + direction) else { return Double(abs(place - index)) }
            let inner = excesses[place], outer = excesses[place + direction]
            return Double(abs(place - index)) + Double((inner - half) / (inner - outer))
        }
        return max((reach(-1) + reach(1)) / Double(Self.perOctave), Self.window)
    }
}

/// Keeps the list calm: an entry needs a second of evidence to appear, stays while it is in doubt, leaves slowly and never
/// changes its place, because the list is ordered by frequency.
struct AdviceList {
    static let limit = 5
    private static let evidence = 1.0
    /// Doubt counts a quarter: an entry stays for about four seconds after the last sign of it.
    private static let doubt = 0.25
    private static let reach = 1.0 / 6

    private struct Entry {
        var advice: Advice
        var evidence: Double
        var isShown: Bool
    }

    private var entries: [Entry] = []
    private var nextID = 0

    var shown: [Advice] { entries.filter(\.isShown).map(\.advice).sorted { $0.hz < $1.hz } }

    mutating func update(_ found: [Resonance], elapsed: Double) {
        var open = found
        let share = 1 - exp(-elapsed)
        for index in entries.indices {
            let hz = entries[index].advice.hz
            if let match = open.firstIndex(where: { abs(log2($0.hz / hz)) < Self.reach }) {
                let new = open.remove(at: match)
                var known = entries[index].advice.resonance
                known.hz *= pow(new.hz / known.hz, share)
                known.excess += share * (new.excess - known.excess)
                known.octaves += share * (new.octaves - known.octaves)
                entries[index].advice.resonance = known
                entries[index].evidence = min(entries[index].evidence + elapsed, Self.evidence)
            } else {
                entries[index].evidence -= elapsed * (entries[index].isShown ? Self.doubt : 1)
            }
        }
        entries.removeAll { $0.evidence <= 0 }
        for resonance in open {
            entries.append(Entry(advice: Advice(id: nextID, resonance: resonance), evidence: elapsed, isShown: false))
            nextID += 1
        }
        var places = Self.limit - entries.filter(\.isShown).count
        for index in entries.indices where !entries[index].isShown && entries[index].evidence >= Self.evidence - 1e-9 && places > 0 {
            entries[index].isShown = true
            places -= 1
        }
    }
}
