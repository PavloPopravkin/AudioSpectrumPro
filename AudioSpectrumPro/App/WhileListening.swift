//  WhileListening.swift
//  AudioSpectrumPro

import SwiftUI

extension View {
    /// Runs the analysis of a screen only while the screen is visible and the microphone delivers.
    /// `start` is called again after an interruption and after another microphone was plugged in, because the sample rate
    /// may be a new one; `stop` always comes between.
    func whileListening(start: @escaping () -> Void, stop: @escaping () -> Void) -> some View {
        modifier(WhileListening(start: start, stop: stop))
    }
}

private struct WhileListening: ViewModifier {
    @EnvironmentObject private var hub: AudioHub
    @State private var isVisible = false
    /// The start of the microphone that the analysis runs on. Nil = it stands still.
    @State private var running: Int?
    let start: () -> Void
    let stop: () -> Void

    func body(content: Content) -> some View {
        content
            .onAppear { isVisible = true; update() }
            .onDisappear { isVisible = false; update() }
            .onChange(of: hub.phase) { _ in update() }
            .onChange(of: hub.capture) { _ in update() }
    }

    private func update() {
        let wanted = isVisible && hub.phase == .listening ? hub.capture : nil
        guard wanted != running else { return }
        if running != nil { stop() }
        running = wanted
        if wanted != nil { start() }
    }
}
