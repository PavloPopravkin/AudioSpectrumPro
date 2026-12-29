//  MeterLayout.swift
//  AudioSpectrumPro

import SwiftUI

/// How much height a meter has. The numbers take their size from it: a number that shrinks on its own does so by luck,
/// in one language and not in the next, and pushes the chart off the page.
enum MeterRoom {
    case large, phone, low

    init(height: CGFloat, isWide: Bool) {
        if isWide { self = height < 480 ? .low : .large } else { self = height < 580 ? .low : height < 760 ? .phone : .large }
    }

    /// The level, read from two metres.
    var level: CGFloat { self == .low ? 120 : 156 }
    /// The loudness of a programme, which shares the page with two bars and a chart.
    var programme: CGFloat { self == .large ? 96 : 52 }
    /// The value of a bar.
    var bar: CGFloat { self == .large ? 28 : 18 }
}

private struct MeterRoomKey: EnvironmentKey { static let defaultValue = MeterRoom.large }

extension EnvironmentValues {
    var meterRoom: MeterRoom {
        get { self[MeterRoomKey.self] }
        set { self[MeterRoomKey.self] = newValue }
    }
}

/// A number as large as the meter has room for.
struct MeterNumber: View {
    @Environment(\.meterRoom) private var room
    let value: String
    var unit: String?
    let size: KeyPath<MeterRoom, CGFloat>

    var body: some View { Readout(value: value, unit: unit, size: room[keyPath: size]) }
}

/// The answer first, everything about it below; beside it where the window is wider than high. Scrolls when it does not fit.
/// The controls stay at the lower edge, whatever the length of the text above; in a low or enlarged window they end the page.
struct MeterLayout<Answer: View, Details: View, Controls: View>: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.palette) private var palette
    @ViewBuilder let answer: Answer
    @ViewBuilder let details: Details
    @ViewBuilder let controls: Controls

    var body: some View {
        GeometryReader { window in
            let isWide = window.size.width >= max(640, window.size.height) && !typeSize.isAccessibilitySize
            let isPinned = !isWide && !typeSize.isAccessibilitySize
            let room = MeterRoom(height: window.size.height, isWide: isWide)
            page(isWide: isWide, isPinned: isPinned, gap: room == .large ? Space.l : Space.m)
                .environment(\.meterRoom, room)
                .safeAreaInset(edge: .bottom, spacing: 0) { if isPinned { pinned } }
        }
    }

    private func page(isWide: Bool, isPinned: Bool, gap: CGFloat) -> some View {
        let layout = isWide ? AnyLayout(HStackLayout(alignment: .top, spacing: Space.xl))
                            : AnyLayout(VStackLayout(alignment: .leading, spacing: gap))
        return GeometryReader { room in
            ScrollView {
                layout {
                    VStack(alignment: .leading, spacing: Space.m) { answer }
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .topLeading)
                    VStack(alignment: .leading, spacing: gap) {
                        details
                        if !isPinned { controls }
                    }
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                }
                .padding(.horizontal, Space.edge)
                .padding(.vertical, Space.m)
                .frame(maxWidth: isWide ? .infinity : 860, minHeight: room.size.height, alignment: .top)
                .frame(maxWidth: .infinity)
            }
        }
    }

    private var pinned: some View {
        controls
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, Space.edge)
            .padding(.vertical, Space.s)
            .frame(maxWidth: 860)
            .frame(maxWidth: .infinity)
            .background(palette.background)
    }
}

/// Values in one row, in two columns at large text sizes.
struct ValueGrid: View {
    struct Item: Identifiable {
        let title: String
        let value: String
        var unit: String?
        var color: Color?
        var id: String { title }
    }

    @Environment(\.dynamicTypeSize) private var typeSize
    let items: [Item]

    var body: some View {
        let count = typeSize.isAccessibilitySize ? 2 : items.count
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.s, alignment: .topLeading), count: count),
                  alignment: .leading, spacing: Space.m) {
            ForEach(items) { ValueTile(title: $0.title, value: $0.value, unit: $0.unit, color: $0.color) }
        }
    }
}
