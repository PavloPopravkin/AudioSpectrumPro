//  WhileListening.swift
//  AudioSpectrumPro

import SwiftUI

extension View {
    /// Runs the analysis of a screen only while the screen is visible and the microphone delivers.
    /// `start` can be called again after an interruption or a change of the sample rate; `stop` always comes between.
    func whileListening(start: @escaping () -> Void, stop: @escaping () -> Void) -> some View {
        modifier(WhileListening(start: start, stop: stop))
    }
}

private struct WhileListening: ViewModifier {
    @EnvironmentObject private var hub: AudioHub
    @State private var isVisible = false
    @State private var isRunning = false
    let start: () -> Void
    let stop: () -> Void

    func body(content: Content) -> some View {
        content
            .onAppear { isVisible = true; update(hub.phase) }
            .onDisappear { isVisible = false; update(hub.phase) }
            .onChange(of: hub.phase) { update($0) }
    }

    private func update(_ phase: AudioHub.Phase) {
        let shouldRun = isVisible && phase == .listening
        guard shouldRun != isRunning else { return }
        isRunning = shouldRun
        shouldRun ? start() : stop()
    }
}
