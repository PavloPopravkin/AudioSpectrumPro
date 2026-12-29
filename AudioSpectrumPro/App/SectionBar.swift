//  SectionBar.swift
//  AudioSpectrumPro

import SwiftUI

/// The five sections along the lower edge, from side to side. It stands in for the floating tab bar of the system.
struct SectionBar: View {
    @Environment(\.palette) private var palette
    @Environment(\.l10n) private var l10n
    @Environment(\.verticalSizeClass) private var height
    @Binding var section: AppSection

    var body: some View {
        HStack(spacing: Space.inner) {
            ForEach(AppSection.allCases, content: item)
        }
        .padding(.horizontal, Space.xs)
        .padding(.vertical, Space.xs)
        .frame(maxWidth: 640)
        .frame(maxWidth: .infinity)
        .background(palette.surface.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .modifier(TabBarTrait())
    }

    private func item(_ item: AppSection) -> some View {
        let isChosen = item == section
        // A phone on its side has no height to give away: there the word stands beside the symbol.
        let layout = height == .compact ? AnyLayout(HStackLayout(spacing: 6)) : AnyLayout(VStackLayout(spacing: 3))
        return Button {
            guard !isChosen else { return }
            Haptics.tick()
            section = item
        } label: {
            layout {
                Image(systemName: item.symbol).font(.system(size: 18, weight: .medium)).frame(height: 22)
                Text(item.title(l10n)).font(.system(size: 11, weight: isChosen ? .semibold : .medium)).lineLimit(1).minimumScaleFactor(0.75)
            }
            .foregroundStyle(isChosen ? palette.ink : palette.secondary)
            .padding(.horizontal, Space.xs)
            .frame(maxWidth: .infinity, minHeight: height == .compact ? 40 : 50)
            .background(isChosen ? palette.raised : .clear, in: .block)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isChosen ? .isSelected : [])
        .accessibilityShowsLargeContentViewer { Label(item.title(l10n), systemImage: item.symbol) }
    }
}

private struct TabBarTrait: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 17, *) { content.accessibilityAddTraits(.isTabBar) } else { content }
    }
}
