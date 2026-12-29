//  DemoSignal.swift
//  AudioSpectrumPro

import UIKit

/// A made-up room for the simulator, UI tests and store screenshots, which have no microphone.
/// Launch argument `-demo music|howl|tone|guitar|quiet`; it does nothing in a release build.
final class DemoSignal: @unchecked Sendable {
    static let shared = DemoSignal()

    static let name: String? = {
        #if DEBUG
        UserDefaults.standard.string(forKey: "demo")
        #else
        nil
        #endif
    }()
    static var requested: Bool { name != nil }
    /// `-demo_state <word>`: a screen may open in that state ("frozen", "result") for a picture without taps.
    static var state: String? { requested ? UserDefaults.standard.string(forKey: "demo_state") : nil }

    /// `-demo_landscape YES`: the simulator cannot be turned from the command line, the app can turn itself.
    @MainActor static func turnIfAsked() async {
        guard requested, UserDefaults.standard.bool(forKey: "demo_landscape") else { return }
        try? await Task.sleep(nanoseconds: 700_000_000)      // the window has to be on the screen first
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: .landscapeRight))
        }
    }

    private let loop = AnalysisLoop("demo")
    private var written = 0
    private var started = Date()
    private var noise: UInt64 = 0x9E3779B97F4A7C15
    private var pink: (Float, Float, Float) = (0, 0, 0)

    func start(into ring: SampleRing, rate: Double) {
        started = Date(); written = 0
        // Fill the past first, so that the very first frame already shows a full picture.
        write(into: ring, count: Int(rate * 4), rate: rate)
        let offset = written
        loop.start(every: 0.01) { [self] in
            let due = offset + Int(Date().timeIntervalSince(started) * rate)
            write(into: ring, count: min(max(due - written, 0), 8192), rate: rate)
        }
    }

    func stop() { loop.stop() }

    private func write(into ring: SampleRing, count: Int, rate: Double) {
        guard count > 0 else { return }
        var samples = [Float](repeating: 0, count: count)
        let name = Self.name ?? "music"
        for i in 0..<count { samples[i] = sample(at: Double(written + i) / rate, name: name) }
        written += count
        samples.withUnsafeBufferPointer { ring.write($0.baseAddress!, count: count) }
    }

    private func sample(at t: Double, name: String) -> Float {
        noise ^= noise << 13; noise ^= noise >> 7; noise ^= noise << 17
        let white = Float(Int64(bitPattern: noise)) / Float(Int64.max)
        pink.0 = 0.99765 * pink.0 + white * 0.0990460
        pink.1 = 0.96300 * pink.1 + white * 0.2965164
        pink.2 = 0.57000 * pink.2 + white * 1.0526913
        let bed = (pink.0 + pink.1 + pink.2 + white * 0.1848) * 0.12
        func tone(_ f: Double, _ a: Double) -> Float { Float(a * sin(2 * .pi * f * t)) }
        switch name {
        case "tone":
            return tone(1000, 0.25) + bed * 0.01
        case "guitar":
            // Low E a little flat, with the strong overtones of a real string.
            let f = 82.41 * pow(2, -7.0 / 1200)
            return tone(f, 0.05) + tone(2 * f, 0.09) + tone(3 * f, 0.06) + tone(4 * f, 0.03) + bed * 0.01
        case "quiet":
            return bed * 0.004
        default:
            // A band in a small hall: beat, a boomy 160 Hz, a harsh 2.5 kHz. The harshness wavers like an instrument;
            // in "howl" it stands still, as a loudspeaker does that begins to feed back.
            let beat = pow(max(0, 1 - (t * 2).truncatingRemainder(dividingBy: 1) * 2.2), 2)
            let swell = 0.75 + 0.25 * sin(2 * .pi * 0.31 * t)
            return bed * Float(0.22 + 0.30 * beat) + tone(55, 0.10 * beat) + tone(162, 0.075 * swell)
                + tone(440, 0.020 * swell) + (name == "howl" ? tone(2510, 0.05) : Float(0.022 * sin(2 * .pi * 2510 * t + 2.6 * sin(2 * .pi * 5.3 * t))))
        }
    }
}
