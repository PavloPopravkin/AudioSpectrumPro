//  Palette.swift
//  AudioSpectrumPro

import SwiftUI

/// The look the person chose in Settings.
enum Theme: String, CaseIterable, Identifiable {
    case system, light, dark
    /// Deep red on black for a dark venue: keeps night vision and does not light up the face.
    case stage

    var id: String { rawValue }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light:  return .light
        case .dark, .stage: return .dark
        }
    }
}

/// Every colour in the app.
///
/// One rule carries the design: **colour means frequency**. A sound at 160 Hz is the same orange in the spectrum, in the
/// advice, in the room result and on the generator dial (`hue(_:)`). Everything that is not sound stays neutral.
/// The accent is the colour of 1 kHz, the reference tone of audio, and marks only what can be tapped or is switched on.
struct Palette: Equatable {
    var background: Color
    /// Grouped content on the background.
    var surface: Color
    /// Controls and selected things on a surface.
    var raised: Color
    var ink: Color
    var secondary: Color
    var tertiary: Color
    var grid: Color
    var accent: Color
    /// Text on top of `accent`.
    var onAccent: Color
    var good: Color
    var warning: Color
    var bad: Color
    /// Dark enough for text and thin lines on `background`.
    fileprivate var ramp: [UInt32]
    /// For large areas, where a dark ramp would look muddy.
    fileprivate var fill: [UInt32]

    /// The colour of a frequency, from deep red at 20 Hz to violet at 20 kHz.
    func hue(_ hz: Double) -> Color {
        let place = min(max(FrequencyScale.position(hz), 0), 1) * Double(ramp.count - 1)
        let index = min(Int(place), ramp.count - 2)
        return Color(mixing: ramp[index], ramp[index + 1], place - Double(index))
    }

    /// The colours for filled areas, along a frequency axis that takes the whole width.
    var spectrum: Gradient { Gradient(colors: fill.map { Color(hex: $0) }) }

    private static let vivid: [UInt32] = [0xFC6568, 0xFE7551, 0xFB8D41, 0xF5A92D, 0xCCCD27, 0x35DCAB, 0x2AD5E5, 0x5CBEFE, 0x8EA5FE, 0xBF8BF7]
    private static let ember: [UInt32] = [0xC23A2C, 0xCC4031, 0xD64736, 0xE04F3D, 0xEA5845, 0xF4614E, 0xFA6B58, 0xFF7664, 0xFF8472, 0xFF9484]

    static let dark = Palette(
        background: Color(hex: 0x111214), surface: Color(hex: 0x1B1D20), raised: Color(hex: 0x2A2C31),
        ink: Color(hex: 0xF3F3F1), secondary: Color(hex: 0xADAEB3), tertiary: Color(hex: 0x8B8C92),
        grid: Color(hex: 0xF3F3F1).opacity(0.10),
        accent: Color(hex: 0x35DCAB), onAccent: Color(hex: 0x06231A),
        good: Color(hex: 0x5EDB81), warning: Color(hex: 0xF5AF00), bad: Color(hex: 0xF66D67),
        ramp: vivid, fill: vivid)

    static let light = Palette(
        background: Color(hex: 0xF3F4F6), surface: Color(hex: 0xFFFFFF), raised: Color(hex: 0xE4E6EA),
        ink: Color(hex: 0x16171A), secondary: Color(hex: 0x55575E), tertiary: Color(hex: 0x6B6D75),
        grid: Color(hex: 0x16171A).opacity(0.10),
        accent: Color(hex: 0x007E5E), onAccent: .white,
        good: Color(hex: 0x05803A), warning: Color(hex: 0x946900), bad: Color(hex: 0xC13C3B),
        ramp: [0xBC484B, 0xBB4D2F, 0xB45600, 0x9D6802, 0x797A01, 0x008967, 0x09848F, 0x097CB6, 0x576BCB, 0x8959BA],
        fill: vivid)

    static let stage = Palette(
        background: Color(hex: 0x0D0304), surface: Color(hex: 0x1C0708), raised: Color(hex: 0x331011),
        ink: Color(hex: 0xFF6A57), secondary: Color(hex: 0xE65745), tertiary: Color(hex: 0xC94D3E),
        grid: Color(hex: 0xFF6A57).opacity(0.14),
        accent: Color(hex: 0xFF6A57), onAccent: Color(hex: 0x1C0708),
        good: Color(hex: 0xFF8A78), warning: Color(hex: 0xE65745), bad: Color(hex: 0xFFB0A3),
        ramp: ember, fill: ember)

    static func resolve(_ theme: Theme, _ system: ColorScheme) -> Palette {
        switch theme {
        case .stage:  return .stage
        case .light:  return .light
        case .dark:   return .dark
        case .system: return system == .dark ? .dark : .light
        }
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }

    fileprivate init(mixing a: UInt32, _ b: UInt32, _ t: Double) {
        func channel(_ shift: UInt32) -> Double {
            (Double(a >> shift & 0xFF) * (1 - t) + Double(b >> shift & 0xFF) * t) / 255
        }
        self.init(.sRGB, red: channel(16), green: channel(8), blue: channel(0))
    }
}

private struct PaletteKey: EnvironmentKey { static let defaultValue = Palette.dark }

extension EnvironmentValues {
    var palette: Palette {
        get { self[PaletteKey.self] }
        set { self[PaletteKey.self] = newValue }
    }
}
