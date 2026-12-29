//  TunerInstrument.swift
//  AudioSpectrumPro

import Foundation

/// The notes of the strings, in the order they lie on the instrument.
struct Tuning: Equatable {
    enum Name: String, CaseIterable {
        case standard, dropD, openG, dadgad, halfStepDown, wholeStepDown, dropC, openD, openE, sevenString
        case fourString, fiveString, sixString
        case lowG, dTuning, baritone
        case doubleC, tenor, octave
        case greek, irish, academic, folk
    }

    let name: Name
    /// MIDI numbers.
    let strings: [Int]
    /// Players call the strings of some tunings E♭ and A♭, not D♯ and G♯.
    let usesFlats: Bool

    init(_ name: Name, _ notes: String) {
        self.name = name
        strings = notes.split(separator: " ").compactMap { NoteName.midi(String($0)) }
        usesFlats = notes.contains("♭")
    }

    /// "E A D G B E"
    var letters: String { strings.map { NoteName.letter($0, flats: usesFlats) }.joined(separator: " ") }

    /// Players count from the other side: the string on the right is number 1, and the short fifth string of a banjo is 5.
    static func number(at index: Int, of count: Int) -> Int { count - index }
}

/// The raw values are stored since version 1.
enum TunerInstrument: String, CaseIterable, Identifiable {
    case chromatic, guitar, bass, ukulele, violin, viola, cello, mandolin, banjo, bouzouki, balalaika

    var id: String { rawValue }

    /// The position of a tuning is stored: new ones go to the end.
    var tunings: [Tuning] {
        switch self {
        case .chromatic:
            return []
        case .guitar:
            return [Tuning(.standard, "E2 A2 D3 G3 B3 E4"),
                    Tuning(.dropD, "D2 A2 D3 G3 B3 E4"),
                    Tuning(.openG, "D2 G2 D3 G3 B3 D4"),
                    Tuning(.dadgad, "D2 A2 D3 G3 A3 D4"),
                    Tuning(.halfStepDown, "E♭2 A♭2 D♭3 G♭3 B♭3 E♭4"),
                    Tuning(.wholeStepDown, "D2 G2 C3 F3 A3 D4"),
                    Tuning(.dropC, "C2 G2 C3 F3 A3 D4"),
                    Tuning(.openD, "D2 A2 D3 F♯3 A3 D4"),
                    Tuning(.openE, "E2 B2 E3 G♯3 B3 E4"),
                    Tuning(.sevenString, "B1 E2 A2 D3 G3 B3 E4")]
        case .bass:
            return [Tuning(.fourString, "E1 A1 D2 G2"),
                    Tuning(.fiveString, "B0 E1 A1 D2 G2"),
                    Tuning(.sixString, "B0 E1 A1 D2 G2 C3"),
                    Tuning(.dropD, "D1 A1 D2 G2"),
                    Tuning(.halfStepDown, "E♭1 A♭1 D♭2 G♭2")]
        case .ukulele:
            return [Tuning(.standard, "G4 C4 E4 A4"),
                    Tuning(.lowG, "G3 C4 E4 A4"),
                    Tuning(.baritone, "D3 G3 B3 E4"),
                    Tuning(.dTuning, "A4 D4 F♯4 B4")]
        case .violin:
            return [Tuning(.standard, "G3 D4 A4 E5")]
        case .viola:
            return [Tuning(.standard, "C3 G3 D4 A4")]
        case .cello:
            return [Tuning(.standard, "C2 G2 D3 A3")]
        case .mandolin:
            return [Tuning(.standard, "G3 D4 A4 E5"),
                    Tuning(.octave, "G2 D3 A3 E4")]
        case .banjo:
            return [Tuning(.standard, "G4 D3 G3 B3 D4"),
                    Tuning(.doubleC, "G4 C3 G3 C4 D4"),
                    Tuning(.tenor, "C3 G3 D4 A4")]
        case .bouzouki:
            return [Tuning(.greek, "C3 F3 A3 D4"),
                    Tuning(.irish, "G2 D3 A3 D4")]
        case .balalaika:
            // The two lower strings of the academic tuning are the same note.
            return [Tuning(.academic, "E4 A4"),
                    Tuning(.folk, "G4 B4 D5")]
        }
    }

    var takesCapo: Bool {
        switch self {
        case .guitar, .bass, .ukulele, .mandolin, .banjo, .bouzouki: return true
        case .chromatic, .violin, .viola, .cello, .balalaika: return false
        }
    }
}

enum NoteName {
    private static let flats = ["C", "D♭", "D", "E♭", "E", "F", "G♭", "G", "A♭", "A", "B♭", "B"]

    static func letter(_ midi: Int, flats useFlats: Bool = false) -> String {
        (useFlats ? flats : Pitch.names)[((midi % 12) + 12) % 12]
    }

    /// Scientific: A4 = 440 Hz.
    static func octave(_ midi: Int) -> Int { Int((Double(midi) / 12).rounded(.down)) - 1 }

    static func label(_ midi: Int, flats useFlats: Bool = false) -> String { "\(letter(midi, flats: useFlats))\(octave(midi))" }

    /// "F♯3" is 54.
    static func midi(_ label: String) -> Int? {
        guard let last = label.last, let octave = last.wholeNumberValue else { return nil }
        let letter = String(label.dropLast())
        guard let step = Pitch.names.firstIndex(of: letter) ?? flats.firstIndex(of: letter) else { return nil }
        return (octave + 1) * 12 + step
    }
}

// MARK: - Names

extension TunerInstrument {
    func title(_ l10n: L10n) -> String {
        switch self {
        case .chromatic: return l10n.tuner.instrChromatic
        case .guitar:    return l10n.tuner.instrGuitar
        case .bass:      return l10n.tuner.instrBass
        case .ukulele:   return l10n.tuner.instrUkulele
        case .violin:    return l10n.tuner.instrViolin
        case .viola:     return l10n.tuner.instrViola
        case .cello:     return l10n.tuner.instrCello
        case .mandolin:  return l10n.tuner.instrMandolin
        case .banjo:     return l10n.tuner.instrBanjo
        case .bouzouki:  return l10n.tuner.instrBouzouki
        case .balalaika: return l10n.tuner.instrBalalaika
        }
    }
}

extension Tuning.Name {
    func title(_ l10n: L10n) -> String {
        switch self {
        case .standard:      return l10n.tuner.tuningStandard
        case .dropD:         return l10n.tuner.tuningDropD
        case .openG:         return l10n.tuner.tuningOpenG
        case .dadgad:        return l10n.tuner.tuningDadgad
        case .halfStepDown:  return l10n.tuner.tuningHalfStepDown
        case .wholeStepDown: return l10n.tuner.tuningWholeStepDown
        case .dropC:         return l10n.tuner.tuningDropC
        case .openD:         return l10n.tuner.tuningOpenD
        case .openE:         return l10n.tuner.tuningOpenE
        case .sevenString:   return l10n.tuner.tuningSevenString
        case .fourString:    return l10n.tuner.tuningFourString
        case .fiveString:    return l10n.tuner.tuningFiveString
        case .sixString:     return l10n.tuner.tuningSixString
        case .lowG:          return l10n.tuner.tuningLowG
        case .dTuning:       return l10n.tuner.tuningDTuning
        case .baritone:      return l10n.tuner.tuningBaritone
        case .doubleC:       return l10n.tuner.tuningDoubleC
        case .tenor:         return l10n.tuner.tuningTenor
        case .octave:        return l10n.tuner.tuningOctave
        case .greek:         return l10n.tuner.tuningGreek
        case .irish:         return l10n.tuner.tuningIrish
        case .academic:      return l10n.tuner.tuningAcademic
        case .folk:          return l10n.tuner.tuningFolk
        }
    }
}
