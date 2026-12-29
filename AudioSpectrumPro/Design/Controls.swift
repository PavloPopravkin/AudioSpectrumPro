//  Controls.swift
//  AudioSpectrumPro
//
//  Square controls in place of the round ones of the system: a switch between few choices, a fader, a toggle, a pair of
//  step buttons, toolbar buttons without a bubble. Menus, alerts and the share sheet stay those of the system.

import SwiftUI

extension Shape where Self == RoundedRectangle {
    /// The corner of everything that can be pressed or that groups content.
    static var block: RoundedRectangle { RoundedRectangle(cornerRadius: Space.corner) }
    /// Inside a block, and for small marks.
    static var inner: RoundedRectangle { RoundedRectangle(cornerRadius: Space.inner) }
}

/// The title of a screen or a sheet in the ink of the theme; the system writes it in white or black.
private struct ScreenTitle: ViewModifier {
    @Environment(\.palette) private var palette
    let title: String
    let isDrawn: Bool

    func body(content: Content) -> some View {
        content
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    if isDrawn {
                        Text(title).font(.headline).foregroundStyle(palette.ink).lineLimit(1)
                            .dynamicTypeSize(...DynamicTypeSize.xLarge)
                            .accessibilityAddTraits(.isHeader)
                    }
                }
            }
    }
}

extension View {
    func screenTitle(_ title: String, isDrawn: Bool = true) -> some View { modifier(ScreenTitle(title: title, isDrawn: isDrawn)) }
}

/// One of a few choices that all stay in sight.
struct Segments<Choice: Hashable>: View {
    @Environment(\.palette) private var palette
    let title: String
    @Binding var selection: Choice
    let choices: [Choice]
    let name: (Choice) -> String

    init(_ title: String, selection: Binding<Choice>, choices: [Choice], name: @escaping (Choice) -> String) {
        self.title = title
        _selection = selection
        self.choices = choices
        self.name = name
    }

    var body: some View {
        HStack(spacing: Space.inner) {
            ForEach(choices, id: \.self, content: segment)
        }
        .padding(Space.inner)
        .background(palette.strip, in: .block)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }

    private func segment(_ choice: Choice) -> some View {
        let isChosen = choice == selection
        return Button {
            guard !isChosen else { return }
            Haptics.tick()
            selection = choice
        } label: {
            Text(name(choice))
                .font(.subheadline.weight(isChosen ? .semibold : .medium))
                .foregroundStyle(isChosen ? palette.ink : palette.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.65)
                .padding(.horizontal, 6)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(isChosen ? palette.chosen : .clear, in: .inner)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // The words share one line. Like the system's own switch it stops growing and shows a large copy under the finger.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .accessibilityShowsLargeContentViewer { Text(name(choice)) }
        .accessibilityAddTraits(isChosen ? .isSelected : [])
    }
}

/// A value along a line. It follows the way of the finger and does not jump to where it was touched: a touch beside the
/// cap never makes a sound louder at once.
struct Fader: View {
    @Environment(\.palette) private var palette
    let title: String
    /// The value in words, for VoiceOver.
    let spoken: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    var ended: () -> Void = {}
    @State private var origin: Double?

    private static let cap = CGSize(width: 12, height: 30)

    var body: some View {
        GeometryReader { space in
            let way = max(space.size.width - Self.cap.width, 1)
            let share = min(max((value - range.lowerBound) / (range.upperBound - range.lowerBound), 0), 1)
            ZStack(alignment: .leading) {
                Rectangle().fill(palette.raised).frame(height: 4)
                Rectangle().fill(palette.secondary).frame(width: way * share, height: 4)
                RoundedRectangle(cornerRadius: Space.inner).fill(palette.accent)
                    .frame(width: Self.cap.width, height: Self.cap.height)
                    .padding(.horizontal, 3)
                    .background(palette.background)
                    .offset(x: way * share - 3)
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 2)
                .onChanged { drag in
                    let start = origin ?? value
                    origin = start
                    set(start + drag.translation.width / way * (range.upperBound - range.lowerBound))
                }
                .onEnded { _ in origin = nil; ended() })
        }
        .frame(height: 44)
        .instrument()
        .accessibilityElement()
        .accessibilityLabel(title)
        .accessibilityValue(spoken)
        .accessibilityAdjustableAction { direction in
            let step = (range.upperBound - range.lowerBound) / 20
            set(value + (direction == .increment ? step : -step))
            ended()
        }
    }

    private func set(_ new: Double) { value = min(max(new, range.lowerBound), range.upperBound) }
}

/// Less and more, side by side.
struct StepButtons: View {
    let title: String
    /// The value in words, for VoiceOver.
    let spoken: String
    var canDecrease = true
    var canIncrease = true
    let step: (Double) -> Void

    var body: some View {
        HStack(spacing: Space.xs) {
            button("minus", -1).disabled(!canDecrease)
            button("plus", 1).disabled(!canIncrease)
        }
        .instrument()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityValue(spoken)
        .accessibilityAdjustableAction { step($0 == .increment ? 1 : -1) }
    }

    @ViewBuilder private func button(_ symbol: String, _ change: Double) -> some View {
        let button = Button { Haptics.tick(); step(change) } label: { Image(systemName: symbol) }.buttonStyle(.quiet)
        if #available(iOS 17, *) { button.buttonRepeatBehavior(.enabled) } else { button }
    }
}

/// On and off. VoiceOver meets the switch of the system.
struct SquareToggleStyle: ToggleStyle {
    @Environment(\.palette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        Button { Haptics.tick(); configuration.isOn.toggle() } label: {
            HStack(spacing: Space.m) {
                configuration.label
                Spacer(minLength: 0)
                RoundedRectangle(cornerRadius: Space.inner)
                    .fill(configuration.isOn ? palette.onAccent : palette.secondary)
                    .frame(width: 22, height: 22)
                    .frame(width: 48, height: 28, alignment: configuration.isOn ? .trailing : .leading)
                    .padding(.horizontal, 3)
                    .background(configuration.isOn ? palette.accent : palette.raised, in: .block)
                    .animation(reduceMotion ? nil : .easeOut(duration: 0.15), value: configuration.isOn)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityRepresentation { Toggle(isOn: configuration.$isOn) { configuration.label } }
    }
}

extension ToggleStyle where Self == SquareToggleStyle { static var square: SquareToggleStyle { .init() } }

extension ToolbarContent {
    /// Without the glass bubble that iOS 26 puts behind every button of a bar.
    @ToolbarContentBuilder func flat() -> some ToolbarContent {
        if #available(iOS 26, *) { sharedBackgroundVisibility(.hidden) } else { self }
    }
}

/// Closes a sheet.
struct DoneItem: ToolbarContent {
    let title: String
    let action: () -> Void

    var body: some ToolbarContent {
        ToolbarItem(placement: .navigationBarTrailing) { Button(title, action: action).fontWeight(.semibold) }.flat()
    }
}
