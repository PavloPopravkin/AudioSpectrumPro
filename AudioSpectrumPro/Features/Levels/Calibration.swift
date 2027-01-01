//  Calibration.swift
//  AudioSpectrumPro

import Combine
import Foundation
import Security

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
    /// See `PhoneMark`: the new phone can be of the same model. Nil in what version 2.0 saved.
    var device: String?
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
    /// Nil when the phone could not be told: then the model alone decides, and no calibration gets lost.
    private let device: String?

    init(defaults: UserDefaults = .standard, model: String = CalibrationStore.hardwareModel, device: String? = PhoneMark.read()) {
        self.defaults = defaults
        self.model = model
        self.device = device
        all = defaults.data(forKey: Self.key).flatMap { try? JSONDecoder().decode([Calibration].self, from: $0) } ?? []
        adopt()
        select(input: input)
    }

    /// A calibration of version 2.0 does not say on which phone it was made. The first start of a newer version is an
    /// update on that phone, so it stays and is marked from now on.
    private func adopt() {
        guard let device, all.contains(where: { $0.device == nil && $0.model == model }) else { return }
        for index in all.indices where all[index].device == nil && all[index].model == model { all[index].device = device }
        store()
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
        all.append(Calibration(offset: offset, date: date, model: model, input: input, device: device))
        store()
    }

    func remove() {
        all.removeAll(where: isForMicrophoneInUse)
        store()
    }

    private func isForMicrophoneInUse(_ calibration: Calibration) -> Bool {
        calibration.model == model && calibration.input == input && (device == nil || calibration.device == device)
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

/// Tells this phone from another one of the same model: a random mark in the keychain, in the part that never moves to
/// another phone. It says nothing about the person and does not leave the phone.
enum PhoneMark {
    private static let place: [CFString: Any] = [
        kSecClass: kSecClassGenericPassword, kSecAttrService: "levels_calibrations", kSecAttrAccount: "phone",
    ]

    /// Made at the first call. Nil when the keychain does not answer.
    static func read() -> String? {
        var search = place
        search[kSecReturnData] = true
        var found: CFTypeRef?
        let status = SecItemCopyMatching(search as CFDictionary, &found)
        if status == errSecSuccess { return (found as? Data).map { String(decoding: $0, as: UTF8.self) } }
        guard status == errSecItemNotFound else { return nil }

        let mark = UUID().uuidString
        var item = place
        item[kSecValueData] = Data(mark.utf8)
        item[kSecAttrAccessible] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess ? mark : nil
    }
}

/// Reads the number a person types from another meter: any decimal separator, any digits.
enum MeterInput {
    static func parse(_ text: String) -> Double? {
        Double(text.trimmingCharacters(in: .whitespaces).plainNumber).flatMap { (0...200).contains($0) ? $0 : nil }
    }
}
