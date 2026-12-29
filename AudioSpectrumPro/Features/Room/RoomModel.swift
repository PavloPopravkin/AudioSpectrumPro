//  RoomModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class RoomModel: ObservableObject {
    let hub: AudioHub

    init(hub: AudioHub) { self.hub = hub }
}
