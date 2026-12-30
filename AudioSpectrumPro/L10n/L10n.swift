//  L10n.swift
//  AudioSpectrumPro

import SwiftUI

/// All texts of the interface in one language: `l10n.spectrum.freeze`.
///
/// Texts live in `Resources/<language>.lproj/<Table>.strings`, the typed accessors are made by `tools/l10n.py gen`.
/// The person can choose a language inside the app, so texts are read from that language's folder and not through
/// `NSLocalizedString`, which always follows the system.
struct L10n: Equatable {
    /// "en", "pt-BR", "zh-Hans"
    let code: String
    let app: AppStrings
    let spectrum: SpectrumStrings
    let levels: LevelsStrings
    let room: RoomStrings
    let tuner: TunerStrings
    let generator: GeneratorStrings
    let fmt: Fmt

    init(code: String) {
        self.code = code
        func table(_ name: String) -> StringTable { StringTable(name: name, code: code) }
        app = AppStrings(table: table("App"))
        spectrum = SpectrumStrings(table: table("Spectrum"))
        levels = LevelsStrings(table: table("Levels"))
        room = RoomStrings(table: table("Room"))
        tuner = TunerStrings(table: table("Tuner"))
        generator = GeneratorStrings(table: table("Generator"))
        fmt = Fmt(code: code, units: app)
    }

    static func == (a: L10n, b: L10n) -> Bool { a.code == b.code }

    var layoutDirection: LayoutDirection {
        Locale.Language(identifier: code).characterDirection == .rightToLeft ? .rightToLeft : .leftToRight
    }

    /// Languages the app ships with, English first, then by their own names.
    static let available: [String] = {
        let codes = Bundle.main.localizations.filter { $0 != "Base" && $0 != "en" }
        return ["en"] + codes.sorted { name(of: $0).localizedCaseInsensitiveCompare(name(of: $1)) == .orderedAscending }
    }()

    /// The name of a language in that language: "Deutsch", "日本語".
    static func name(of code: String) -> String {
        let locale = Locale(identifier: code)
        let name = locale.localizedString(forIdentifier: code) ?? code
        return name.prefix(1).capitalized(with: locale) + name.dropFirst()
    }
}

/// One `.strings` file of one language. A text that is missing there comes out in English, never as a bare key.
struct StringTable {
    private let bundle: Bundle
    private let english: Bundle
    private let name: String
    private let locale: Locale

    init(name: String, code: String) {
        self.name = name
        func folder(_ code: String) -> Bundle? { Bundle.main.path(forResource: code, ofType: "lproj").flatMap(Bundle.init(path:)) }
        english = folder("en") ?? .main
        bundle = folder(code) ?? english
        locale = Locale(identifier: code)
    }

    subscript(key: String) -> String {
        let text = bundle.localizedString(forKey: key, value: "\u{0}", table: name)
        return text == "\u{0}" ? english.localizedString(forKey: key, value: key, table: name) : text
    }

    func format(_ key: String, _ arguments: CVarArg...) -> String {
        String(format: self[key], locale: Locale(identifier: "en"), arguments: arguments)
    }
}

/// Numbers with units, in the way of the chosen language: 1,25 kHz in German, 1.25 kHz in English.
/// The space between them does not break, so a value never loses its unit to the next line.
/// Digits are always 0-9: a measuring instrument is read together with mixers and documents that use them.
struct Fmt {
    let locale: Locale
    private let units: AppStrings
    /// Shown instead of a number that is not there yet.
    static let none = "–"

    init(code: String, units: AppStrings) {
        locale = Locale(identifier: code + "@numbers=latn")
        self.units = units
    }

    func number(_ value: Double, digits: Int = 0) -> String {
        guard value.isFinite else { return Self.none }
        let rounded = abs(value) < 0.5 * pow(10, -Double(digits)) ? 0 : value       // never "-0.0"
        return write(rounded, .number.precision(.fractionLength(digits)))
    }

    /// The minus of typography, as wide as a plus: a hyphen gets lost in front of a large number.
    private func write(_ value: Double, _ style: FloatingPointFormatStyle<Double>) -> String {
        value.formatted(style.grouping(.never).locale(locale)).replacingOccurrences(of: "-", with: "−")
    }

    /// With an explicit plus: "+2.3".
    func signed(_ value: Double, digits: Int = 1) -> String {
        guard value.isFinite else { return Self.none }
        let isZero = abs(value) < 0.5 * pow(10, -Double(digits))
        return isZero ? number(0, digits: digits)
            : write(value, .number.precision(.fractionLength(digits)).sign(strategy: .always()))
    }

    /// 82.4 / Hz, 440 / Hz, 1.25 / kHz, 12.5 / kHz
    func hzParts(_ hz: Double) -> (value: String, unit: String) {
        switch hz {
        case ..<100:    return (number(hz, digits: 1), units.unitHz)
        case ..<1_000:  return (number(hz), units.unitHz)
        case ..<9_995:  return (number(hz / 1_000, digits: 2), units.unitKHz)
        default:        return (number(hz / 1_000, digits: 1), units.unitKHz)
        }
    }

    func hz(_ hz: Double) -> String { let p = hzParts(hz); return "\(p.value)\u{A0}\(p.unit)" }

    /// For chart axes: 50, 100, 1k, 10k.
    func axis(_ hz: Double) -> String { hz >= 1_000 ? "\(number(hz / 1_000, digits: hz.truncatingRemainder(dividingBy: 1_000) == 0 ? 0 : 1))k" : number(hz) }

    func db(_ value: Double, digits: Int = 1) -> String { "\(number(value, digits: digits))\u{A0}\(units.unitDB)" }
    func seconds(_ value: Double, digits: Int = 2) -> String { "\(number(value, digits: digits))\u{A0}\(units.unitSeconds)" }
    func percent(_ share: Double) -> String { share.formatted(.percent.precision(.fractionLength(0)).locale(locale)) }

    func date(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(date: .abbreviated, time: .shortened).locale(locale))
    }
}

extension String {
    /// A number as people type it, made readable for `Double`: any digits, any decimal separator.
    var plainNumber: String {
        map { character -> String in
            if let digit = character.wholeNumberValue { return String(digit) }
            return [",", "٫"].contains(character) ? "." : String(character)
        }.joined()
    }
}

private struct L10nKey: EnvironmentKey { static let defaultValue = L10n(code: "en") }

extension EnvironmentValues {
    var l10n: L10n {
        get { self[L10nKey.self] }
        set { self[L10nKey.self] = newValue }
    }
}
