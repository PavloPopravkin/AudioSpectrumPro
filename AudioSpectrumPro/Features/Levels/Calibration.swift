//  Calibration.swift
//  AudioSpectrumPro

import Combine
import Foundation

/// What has to be added to dBFS to get decibels of sound pressure, found by comparing with another meter.
struct Calibration: Codable, Equatable {
    /// Typical of the built-in microphones of phones; single devices differ by several decibels.
    static let defaultOffset = 105.0
    static let offsets = 80.0...130.0

    var offset: Double
    var date: Date
    /// Hardware name such as "iPhone15,2": settings move to a new phone, its microphone does not.
    var model: String
    /// See `CalibrationStore.key(of:)`.
    var input: String
}

/// Keeps one calibration per microphone and gives the one that fits the microphone in use.
@MainActor
final class CalibrationStore: ObservableObject {
    nonisolated static let builtInMicrophone = "built-in"
    private static let key = "levels_calibrations"

    @Published private(set) var current: Calibration?
    private var all: [Calibration]
    @Published private(set) var input = CalibrationStore.builtInMicrophone
    private let defaults: UserDefaults
    private let model: String

    init(defaults: UserDefaults = .standard, model: String = CalibrationStore.hardwareModel) {
        self.defaults = defaults
        self.model = model
        all = defaults.data(forKey: Self.key).flatMap { try? JSONDecoder().decode([Calibration].self, from: $0) } ?? []
        select(input: input)
    }

    var offset: Double { current?.offset ?? Calibration.defaultOffset }

    /// The name of a plugged-in microphone is for people: two of the same kind share it.
    nonisolated static func key(of route: AudioRoute) -> String {
        route.isBuiltInMicrophone ? builtInMicrophone : route.inputID
    }

    func select(input: String) {
        self.input = input
        current = all.first(where: isForMicrophoneInUse)
    }

    func save(offset: Double, date: Date = Date()) {
        all.removeAll(where: isForMicrophoneInUse)
        all.append(Calibration(offset: offset, date: date, model: model, input: input))
        store()
    }

    func remove() {
        all.removeAll(where: isForMicrophoneInUse)
        store()
    }

    private func isForMicrophoneInUse(_ calibration: Calibration) -> Bool {
        calibration.model == model && calibration.input == input
    }

    private func store() {
        defaults.set(try? JSONEncoder().encode(all), forKey: Self.key)
        select(input: input)
    }

    nonisolated static var hardwareModel: String {
        var info = utsname()
        uname(&info)
        return withUnsafeBytes(of: &info.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }
}

/// Reads the number a person types from another meter: any decimal separator, any digits.
enum MeterInput {
    static func parse(_ text: String) -> Double? {
        let plain = text.trimmingCharacters(in: .whitespaces).map { character -> String in
            if let digit = character.wholeNumberValue { return String(digit) }
            return [",", "٫"].contains(character) ? "." : String(character)
        }
        return Double(plain.joined()).flatMap { (0...200).contains($0) ? $0 : nil }
    }
}
