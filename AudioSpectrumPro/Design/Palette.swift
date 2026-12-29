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
/// One rule carries the design: **colour means frequency**. Low is copper, the middle is bone, high is steel: a sound at
/// 160 Hz is the same copper in the spectrum, in the advice, in the room result and on the generator dial (`hue(_:)`).
/// Everything that is not sound is graphite. The accent has no colour at all: what is pressed or switched on is light.
struct Palette: Equatable {
    var background: Color
    /// Grouped content on the background.
    var surface: Color
    /// Controls and selected things on a surface.
    var raised: Color
    /// The ground of a switch and the choice on it.
    var strip: Color
    var chosen: Color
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

    /// The colour of a frequency, from copper at 20 Hz to steel at 20 kHz.
    func hue(_ hz: Double) -> Color {
        let place = min(max(FrequencyScale.position(hz), 0), 1) * Double(ramp.count - 1)
        let index = min(Int(place), ramp.count - 2)
        return Color(mixing: ramp[index], ramp[index + 1], place - Double(index))
    }

    /// The colours for filled areas, along a frequency axis that takes the whole width.
    var spectrum: Gradient { Gradient(colors: fill.map { Color(hex: $0) }) }

    private static let metal: [UInt32] = [0xCF8D65, 0xD39E79, 0xD6AD8D, 0xD5B9A0, 0xD0C1B2, 0xAFC7DB, 0xA1C4E0, 0x91BCE0, 0x7EB1DD, 0x6AA4D7]
    private static let ember: [UInt32] = [0xC23A2C, 0xCC4031, 0xD64736, 0xE04F3D, 0xEA5845, 0xF4614E, 0xFA6B58, 0xFF7664, 0xFF8472, 0xFF9484]

    static let dark = Palette(
        background: Color(hex: 0x111214), surface: Color(hex: 0x1B1D20), raised: Color(hex: 0x2A2C31),
        strip: Color(hex: 0x1B1D20), chosen: Color(hex: 0x34373D),
        ink: Color(hex: 0xF3F3F1), secondary: Color(hex: 0xADAEB3), tertiary: Color(hex: 0x8B8C92),
        grid: Color(hex: 0xF3F3F1).opacity(0.10),
        accent: Color(hex: 0xF3F3F1), onAccent: Color(hex: 0x111214),
        good: Color(hex: 0x7CC08C), warning: Color(hex: 0xE3A63B), bad: Color(hex: 0xE8695F),
        ramp: metal, fill: metal)

    static let light = Palette(
        background: Color(hex: 0xF3F4F6), surface: Color(hex: 0xFFFFFF), raised: Color(hex: 0xE4E6EA),
        strip: Color(hex: 0xE4E6EA), chosen: Color(hex: 0xFFFFFF),
        ink: Color(hex: 0x16171A), secondary: Color(hex: 0x55575E), tertiary: Color(hex: 0x6B6D75),
        grid: Color(hex: 0x16171A).opacity(0.10),
        accent: Color(hex: 0x16171A), onAccent: .white,
        good: Color(hex: 0x2F7A45), warning: Color(hex: 0x8F6400), bad: Color(hex: 0xB83A35),
        ramp: [0x8E522A, 0x875633, 0x7F5A3C, 0x775E47, 0x6E6153, 0x4F6679, 0x466782, 0x3D688A, 0x336892, 0x29689A],
        fill: [0xBC7549, 0xB37B52, 0xAA7F5D, 0xA08369, 0x958677, 0x738DA2, 0x688EAC, 0x5E8FB6, 0x548FC0, 0x4A8FC9])

    static let stage = Palette(
        background: Color(hex: 0x0D0304), surface: Color(hex: 0x1C0708), raised: Color(hex: 0x331011),
        strip: Color(hex: 0x1C0708), chosen: Color(hex: 0x3D1415),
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
