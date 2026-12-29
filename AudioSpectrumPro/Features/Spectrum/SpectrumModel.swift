//  SpectrumModel.swift
//  AudioSpectrumPro

import SwiftUI

@MainActor
final class SpectrumModel: ObservableObject {
    let hub: AudioHub

    init(hub: AudioHub) { self.hub = hub }
}
