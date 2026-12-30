//  RoomStore.swift
//  AudioSpectrumPro

import Foundation

struct SavedRoom: Codable, Hashable, Identifiable {
    var id = UUID()
    let name: String
    let measurement: RoomMeasurement

    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// Measured rooms, newest first, in one JSON file in Application Support.
@MainActor
final class RoomStore: ObservableObject {
    @Published private(set) var rooms: [SavedRoom] = []
    private let file: URL
    /// False while the file holds something that could be neither read nor put aside: saving would destroy it.
    private var canWrite = true

    init(file: URL = URL.applicationSupportDirectory.appending(path: "rooms.json")) {
        self.file = file
        guard FileManager.default.fileExists(atPath: file.path) else { return }
        guard let data = try? Data(contentsOf: file) else { canWrite = false; return }
        do {
            rooms = try JSONDecoder().decode([SavedRoom].self, from: data)
        } catch {
            // Keep what cannot be read instead of writing over it.
            do { try FileManager.default.moveItem(at: file, to: placeAside) } catch { canWrite = false }
        }
    }

    /// The first free name: an older file that was put aside stays too.
    private var placeAside: URL {
        var place = file.appendingPathExtension("unreadable"), number = 1
        while FileManager.default.fileExists(atPath: place.path) {
            number += 1
            place = file.appendingPathExtension("unreadable\(number)")
        }
        return place
    }

    /// The first numbered name that no room has. After a deletion the count alone would repeat one.
    func freeName(_ name: (Int) -> String) -> String {
        let taken = Set(rooms.map(\.name))
        var number = rooms.count + 1
        while taken.contains(name(number)) { number += 1 }
        return name(number)
    }

    @discardableResult
    func add(_ room: SavedRoom) -> Bool { keep([room] + rooms) }

    @discardableResult
    func delete(_ room: SavedRoom) -> Bool { keep(rooms.filter { $0.id != room.id }) }

    /// The list shows only what is really on the disk. False when the phone is full.
    private func keep(_ new: [SavedRoom]) -> Bool {
        guard canWrite else { return false }
        do {
            try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(new).write(to: file, options: .atomic)
        } catch {
            return false
        }
        rooms = new
        return true
    }
}
