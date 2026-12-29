//  AudioSpectrumProApp.swift
//  AudioSpectrumPro
//
//  Created by Dmitry Popravkin on 11.04.2026.

import SwiftUI

@main
struct AudioSpectrumProApp: App {
    @StateObject private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model.settings)
                .environmentObject(model.hub)
                .environmentObject(model.spectrum)
                .environmentObject(model.levels)
                .environmentObject(model.room)
                .environmentObject(model.tuner)
                .environmentObject(model.generator)
        }
    }
}

/// Holds one model per tab for the life of the app, so that a tab goes on where it was left.
@MainActor
final class AppModel: ObservableObject {
    let settings = AppSettings()
    let hub = AudioHub()
    let spectrum: SpectrumModel
    let levels: LevelsModel
    let room: RoomModel
    let tuner: TunerModel
    let generator: GeneratorModel

    init() {
        spectrum = SpectrumModel(hub: hub)
        levels = LevelsModel(hub: hub)
        room = RoomModel(hub: hub)
        tuner = TunerModel(hub: hub)
        generator = GeneratorModel(hub: hub)
    }
}
