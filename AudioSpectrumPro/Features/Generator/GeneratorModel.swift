//  GeneratorModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class GeneratorModel: ObservableObject {
    let hub: AudioHub
    /// The generator goes on while other tabs are open; the shell shows a button that stops it.
    @Published private(set) var isOn = false

    init(hub: AudioHub) { self.hub = hub }

    func stop() { isOn = false; hub.stopPlaying() }
}
