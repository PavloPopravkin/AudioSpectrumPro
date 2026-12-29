//  LevelsModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class LevelsModel: ObservableObject {
    let hub: AudioHub

    init(hub: AudioHub) { self.hub = hub }
}
