//  TunerModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class TunerModel: ObservableObject {
    let hub: AudioHub

    init(hub: AudioHub) { self.hub = hub }
}
