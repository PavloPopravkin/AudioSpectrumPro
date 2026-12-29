//  MeterLayout.swift
//  AudioSpectrumPro

import SwiftUI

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
            page(isWide: isWide, isPinned: isPinned)
                .safeAreaInset(edge: .bottom, spacing: 0) { if isPinned { pinned } }
        }
    }

    private func page(isWide: Bool, isPinned: Bool) -> some View {
        let layout = isWide ? AnyLayout(HStackLayout(alignment: .top, spacing: Space.xl))
                            : AnyLayout(VStackLayout(alignment: .leading, spacing: Space.l))
        return GeometryReader { room in
            ScrollView {
                layout {
                    VStack(alignment: .leading, spacing: Space.m) { answer }
                        .frame(maxWidth: .infinity, alignment: .topLeading)
                    VStack(alignment: .leading, spacing: Space.l) {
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
