//  RoomTable.swift
//  AudioSpectrumPro

import Foundation

/// The numbers of a measurement as a CSV file, with a point as decimal mark and English headings for other programs.
enum RoomTable {
    static func csv(_ measurement: RoomMeasurement) -> String {
        func number(_ value: Double?, _ digits: Int) -> String {
            value.map { $0.formatted(.number.precision(.fractionLength(digits)).grouping(.never).locale(Locale(identifier: "en_US_POSIX"))) } ?? ""
        }
        let rows = measurement.bands.map { band in
            [number(band.hz, 0), number(band.seconds, 2), band.basis?.rawValue ?? "", number(band.range, 1), number(band.seconds == nil ? nil : band.bend, 1)]
        }
        return ([["Frequency (Hz)", "RT60 (s)", "From", "Above noise (dB)", "Non-linearity (permille)"]] + rows)
            .map { $0.joined(separator: ",") }.joined(separator: "\r\n") + "\r\n"
    }

    static func file(_ measurement: RoomMeasurement, name: String) -> URL? {
        var safe = name.components(separatedBy: CharacterSet(charactersIn: "/\\:?%*|\"<>").union(.newlines)).joined(separator: "-")
        // A file name may take 255 bytes; one emoji alone can take 25.
        while safe.utf8.count > 200 { safe.removeLast() }
        let url = URL.temporaryDirectory.appending(path: "RT60 \(safe).csv")
        do { try Data(csv(measurement).utf8).write(to: url, options: .atomic) } catch { return nil }
        return url
    }
}
