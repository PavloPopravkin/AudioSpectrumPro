//  RoomStoreTests.swift
//  AudioSpectrumProTests

import XCTest
@testable import AudioSpectrumPro

@MainActor
final class RoomStoreTests: XCTestCase {
    private let file = URL.temporaryDirectory.appending(path: "\(UUID().uuidString)/rooms.json")

    override func tearDown() { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) }

    private let measurement = RoomMeasurement(method: .sweep, date: Date(timeIntervalSinceReferenceDate: 800_000_000), bands: [
        BandDecay(hz: 250, flaw: .tooQuiet, range: 21.4),
        BandDecay(hz: 500, seconds: 1.2, basis: .t20, range: 41, bend: 2.5, curve: [0, -5.5, -11], step: 0.1),
        BandDecay(hz: 1_000, seconds: 1.0, basis: .t30, range: 52, bend: 0.8),
    ], isOverloaded: false)

    func testRoomsAreWrittenAndReadBack() {
        let store = RoomStore(file: file)
        XCTAssertTrue(store.rooms.isEmpty)
        store.add(SavedRoom(name: "Main hall", measurement: measurement))
        store.add(SavedRoom(name: "Зал", measurement: measurement))
        let again = RoomStore(file: file)
        XCTAssertEqual(again.rooms, store.rooms)
        XCTAssertEqual(again.rooms.map(\.name), ["Зал", "Main hall"])
        again.delete(again.rooms[0])
        XCTAssertEqual(RoomStore(file: file).rooms.map(\.name), ["Main hall"])
    }

    func testASuggestedNameIsNotTakenYet() {
        let store = RoomStore(file: file)
        for _ in 0..<3 { store.add(SavedRoom(name: store.freeName { "Room \($0)" }, measurement: measurement)) }
        XCTAssertEqual(store.rooms.map(\.name), ["Room 3", "Room 2", "Room 1"])
        store.delete(store.rooms[2])
        XCTAssertEqual(store.freeName { "Room \($0)" }, "Room 4")
    }

    func testAnUnreadableFileIsKeptAside() throws {
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data("not json".utf8).write(to: file)
        let store = RoomStore(file: file)
        XCTAssertTrue(store.rooms.isEmpty)
        store.add(SavedRoom(name: "New", measurement: measurement))
        XCTAssertEqual(try String(contentsOf: file.appendingPathExtension("unreadable")), "not json")
        XCTAssertEqual(RoomStore(file: file).rooms.count, 1)
    }

    func testASecondUnreadableFileDoesNotReplaceTheFirst() throws {
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        for text in ["first", "second"] {
            try Data(text.utf8).write(to: file)
            XCTAssertTrue(RoomStore(file: file).add(SavedRoom(name: "New", measurement: measurement)))
        }
        XCTAssertEqual(try String(contentsOf: file.appendingPathExtension("unreadable")), "first")
        XCTAssertEqual(try String(contentsOf: file.appendingPathExtension("unreadable2")), "second")
        XCTAssertEqual(RoomStore(file: file).rooms.count, 1)
    }

    /// A folder that cannot be written to stands in for a full phone.
    func testARoomThatCouldNotBeWrittenIsNotInTheList() throws {
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        let store = RoomStore(file: file.appending(path: "rooms.json"))
        try Data().write(to: file)
        XCTAssertFalse(store.add(SavedRoom(name: "Main hall", measurement: measurement)))
        XCTAssertTrue(store.rooms.isEmpty)
    }

    func testARoomThatCouldNotBeDeletedStaysOpen() throws {
        let store = RoomStore(file: file), model = RoomModel(hub: AudioHub(), store: store)
        model.save(measurement, name: "Main hall")
        let room = try XCTUnwrap(model.opened)
        // A file in place of the folder: nothing can be written.
        let folder = URL(fileURLWithPath: file.deletingLastPathComponent().path)
        try FileManager.default.removeItem(at: folder)
        try Data().write(to: folder)
        model.delete(room)
        XCTAssertTrue(model.isDeleteFailed)
        XCTAssertEqual(model.opened, room)
        XCTAssertEqual(store.rooms, [room])

        try FileManager.default.removeItem(at: folder)
        model.delete(room)
        XCTAssertNil(model.opened)
        XCTAssertTrue(store.rooms.isEmpty)
    }

    func testAVeryLongNameStillMakesATable() throws {
        for name in [String(repeating: "a", count: 300), String(repeating: "👨‍👩‍👧‍👦", count: 80)] {
            let url = try XCTUnwrap(RoomTable.file(measurement, name: name))
            XCTAssertLessThan(url.lastPathComponent.utf8.count, 255)
            try FileManager.default.removeItem(at: url)
        }
    }

    func testTheSingleNumberIsTheAverageOf500And1000() throws {
        XCTAssertEqual(try XCTUnwrap(measurement.seconds), 1.1, accuracy: 1e-9)
        XCTAssertTrue(measurement.isReliable)
        XCTAssertNil(measurement.bassRatio)
    }

    func testTableHasOneLinePerBand() {
        XCTAssertEqual(RoomTable.csv(measurement), """
            Frequency (Hz),RT60 (s),From,Above noise (dB),Non-linearity (permille)\r
            250,,,21.4,\r
            500,1.20,T20,41.0,2.5\r
            1000,1.00,T30,52.0,0.8\r\n
            """)
    }

    func testRecommendedTimes() {
        XCTAssertEqual(RoomUse.speech.seconds(volume: 1_000), 0.97, accuracy: 1e-9)
        XCTAssertEqual(RoomUse.lessons.seconds(volume: 200), 0.566, accuracy: 0.001)
        XCTAssertEqual(RoomUse.music.seconds(volume: 1_000), 1.42, accuracy: 1e-9)
        XCTAssertEqual(RoomUse.listening.seconds(volume: 100), 0.25, accuracy: 1e-9)
        // 200 m³ from 1.2 s to 0.6 s: 0.163 · 200 · (1/0.6 - 1/1.2)
        XCTAssertEqual(Sabine.absorption(volume: 200, from: 1.2, to: 0.6), 27.2, accuracy: 0.1)
    }
}
