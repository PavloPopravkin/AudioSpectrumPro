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

    init(file: URL = URL.applicationSupportDirectory.appending(path: "rooms.json")) {
        self.file = file
        guard let data = try? Data(contentsOf: file) else { return }
        do {
            rooms = try JSONDecoder().decode([SavedRoom].self, from: data)
        } catch {
            // Keep what cannot be read instead of writing over it.
            try? FileManager.default.moveItem(at: file, to: file.appendingPathExtension("unreadable"))
        }
    }

    func add(_ room: SavedRoom) { rooms.insert(room, at: 0); write() }

    func delete(_ room: SavedRoom) { rooms.removeAll { $0.id == room.id }; write() }

    private func write() {
        do {
            try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(rooms).write(to: file, options: .atomic)
        } catch {
            assertionFailure("rooms.json: \(error)")
        }
    }
}
