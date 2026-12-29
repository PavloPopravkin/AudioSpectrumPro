//  Components.swift
//  AudioSpectrumPro
//
//  The shared kit. A screen is built from these and from system controls; it does not invent its own buttons,
//  number styles or cards.

import SwiftUI

/// Spacing steps. Tight inside a group, generous between groups.
enum Space {
    static let xs: CGFloat = 4
    static let s: CGFloat = 8
    static let m: CGFloat = 12
    static let l: CGFloat = 20
    static let xl: CGFloat = 32
    /// Distance from the edge of the screen.
    static let edge: CGFloat = 20
    static let corner: CGFloat = 18
}

/// A measured number: tall narrow digits that stay in place while they change, and a small unit.
///
/// Sizes in use: 96 for the one number a screen is about, 44 for its companion, 28 in a row of values.
struct Readout: View {
    @Environment(\.palette) private var palette
    @ScaledMetric private var scale: CGFloat = 1

    let value: String
    var unit: String?
    var size: CGFloat = 44
    var color: Color?

    var body: some View {
        // Large text sizes grow big numbers less: they are readable already and must not push the chart away.
        let points = size * (1 + (scale - 1) * min(1, 24 / size))
        HStack(alignment: .firstTextBaseline, spacing: max(3, points * 0.07)) {
            Text(value)
                .font(.system(size: points, weight: .semibold).width(.compressed).monospacedDigit())
            if let unit {
                Text(unit)
                    .font(.system(size: max(13 * scale, points * 0.32), weight: .medium).width(.condensed))
                    .foregroundStyle(palette.secondary)
            }
        }
        .foregroundStyle(color ?? palette.ink)
        .lineLimit(1)
        .minimumScaleFactor(0.5)
        .accessibilityElement(children: .combine)
    }
}

/// A small value with its name above, for rows like Min / Average / Max.
struct ValueTile: View {
    @Environment(\.palette) private var palette
    let title: String
    let value: String
    var unit: String?
    var color: Color?

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.footnote).foregroundStyle(palette.secondary).lineLimit(1).minimumScaleFactor(0.7)
            Readout(value: value, unit: unit, size: 28, color: color)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Content set apart by a quiet fill: no outline, no shadow. Never put one inside another.
struct Panel<Content: View>: View {
    @Environment(\.palette) private var palette
    var padding: CGFloat = 16
    @ViewBuilder let content: Content

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.surface, in: RoundedRectangle(cornerRadius: Space.corner, style: .continuous))
    }
}

/// The one main action of a screen.
struct PrimaryButtonStyle: ButtonStyle {
    @Environment(\.palette) private var palette
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .foregroundStyle(isEnabled ? palette.onAccent : palette.tertiary)
            .multilineTextAlignment(.center)
            .padding(.horizontal, Space.l)
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(isEnabled ? palette.accent : palette.raised, in: Capsule())
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

/// Everything else that can be pressed: neutral fill, with a veil of the accent while it is switched on.
struct QuietButtonStyle: ButtonStyle {
    @Environment(\.palette) private var palette
    @Environment(\.accessibilityDifferentiateWithoutColor) private var needsMark
    var isOn = false
    /// A check mark for a choice that nothing else on the button tells.
    var isMarked = false
    /// Accent text on `raised` has only 4:1 in the light theme. Ink on this much accent keeps 4.5:1 in all three.
    static let veil = 0.16

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.medium))
            .foregroundStyle(palette.ink)
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .padding(.horizontal, 14)
            .frame(minWidth: 44, minHeight: 44)
            .background(palette.accent.opacity(isOn ? Self.veil : 0), in: Capsule())
            .background(palette.raised, in: Capsule())
            .overlay(alignment: .topTrailing) { if isOn && (isMarked || needsMark) { mark } }
            .opacity(configuration.isPressed ? 0.7 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
            .accessibilityAddTraits(isOn ? .isSelected : [])
    }

    private var mark: some View {
        Image(systemName: "checkmark.circle.fill")
            .font(.system(size: 16, weight: .semibold))
            .symbolRenderingMode(.palette)
            .foregroundStyle(palette.onAccent, palette.accent)
            .offset(x: 1, y: -3)
            .accessibilityHidden(true)
    }
}

extension ButtonStyle where Self == PrimaryButtonStyle { static var primary: PrimaryButtonStyle { .init() } }
extension ButtonStyle where Self == QuietButtonStyle {
    static var quiet: QuietButtonStyle { .init() }
    static func quiet(isOn: Bool, isMarked: Bool = false) -> QuietButtonStyle { .init(isOn: isOn, isMarked: isMarked) }
}

/// One line that explains a limit or a problem, with a symbol so that it does not depend on colour.
struct Notice: View {
    enum Tone { case info, warning, bad }
    @Environment(\.palette) private var palette
    let text: String
    var tone: Tone = .info

    var body: some View {
        Label {
            Text(text).fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: tone == .info ? "info.circle" : "exclamationmark.triangle")
                .foregroundStyle(tone == .info ? palette.secondary : tone == .warning ? palette.warning : palette.bad)
        }
        .font(.footnote)
        .foregroundStyle(palette.secondary)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A full-screen message with at most one action: no permission, nothing measured yet, a failure.
struct Message: View {
    @Environment(\.palette) private var palette
    let symbol: String
    let title: String
    let text: String
    var action: (title: String, run: () -> Void)?

    var body: some View {
        VStack(spacing: Space.m) {
            Image(systemName: symbol).font(.system(size: 44, weight: .light)).foregroundStyle(palette.accent)
                .padding(.bottom, Space.s).accessibilityHidden(true)
            Text(title).font(.title2.weight(.semibold)).foregroundStyle(palette.ink)
            Text(text).font(.body).foregroundStyle(palette.secondary)
            if let action {
                Button(action.title, action: action.run).buttonStyle(.primary).padding(.top, Space.l)
            }
        }
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: 420)
        .padding(Space.xl)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// The "?" of a screen: what the numbers mean and how to get good ones.
struct HelpButton: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @State private var isOpen = false
    let title: String
    let topics: [(symbol: String, title: String, text: String)]

    var body: some View {
        Button { isOpen = true } label: { Image(systemName: "questionmark.circle") }
            .accessibilityLabel(l10n.app.help)
            .sheet(isPresented: $isOpen) {
                NavigationStack {
                    ScrollView {
                        VStack(alignment: .leading, spacing: Space.l) {
                            ForEach(topics.indices, id: \.self) { index in
                                HStack(alignment: .top, spacing: 16) {
                                    Image(systemName: topics[index].symbol).font(.title3).foregroundStyle(palette.accent)
                                        .frame(width: 32).accessibilityHidden(true)
                                    VStack(alignment: .leading, spacing: Space.xs) {
                                        Text(topics[index].title).font(.headline).foregroundStyle(palette.ink)
                                        Text(topics[index].text).font(.body).foregroundStyle(palette.secondary)
                                    }
                                }
                            }
                        }
                        .padding(Space.edge)
                        .frame(maxWidth: 640, alignment: .leading)
                        .frame(maxWidth: .infinity)
                    }
                    .background(palette.background)
                    .navigationTitle(title)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(l10n.app.done) { isOpen = false } } }
                }
                .presentationDetents([.medium, .large])
                .inSheet()
            }
    }
}

private struct SheetEnvironment: ViewModifier {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.palette) private var palette

    func body(content: Content) -> some View {
        content
            .tint(palette.accent)
            .environment(\.layoutDirection, settings.l10n.layoutDirection)
            .environment(\.locale, Locale(identifier: settings.l10n.code))
            .preferredColorScheme(settings.theme.colorScheme)
    }
}

extension View {
    /// For the content of every `.sheet`, `.popover` and `.fullScreenCover`: the system starts them with the direction
    /// of writing and the brightness of the phone, not with those chosen in the app.
    func inSheet() -> some View { modifier(SheetEnvironment()) }

    /// Charts, dials, meters and keyboards run from left to right in every language.
    func instrument() -> some View { environment(\.layoutDirection, .leftToRight) }
}

/// Small physical answers. Silent while a measurement listens: the motor is loud enough to be recorded.
@MainActor
enum Haptics {
    static var isMuted = false
    static func tick() { if !isMuted { UISelectionFeedbackGenerator().selectionChanged() } }
    static func press() { if !isMuted { UIImpactFeedbackGenerator(style: .light).impactOccurred() } }
    static func success() { if !isMuted { UINotificationFeedbackGenerator().notificationOccurred(.success) } }
    static func failure() { if !isMuted { UINotificationFeedbackGenerator().notificationOccurred(.error) } }
}
