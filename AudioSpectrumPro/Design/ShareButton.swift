//  ShareButton.swift
//  AudioSpectrumPro

import SwiftUI

/// Shares a picture of a result: a title, the date, the content and the name of the app underneath.
/// The picture is made at the moment of the tap, always in the light palette, so that it reads in a chat and on paper.
struct ShareButton<Content: View>: View {
    @Environment(\.l10n) private var l10n
    @State private var picture: Picture?
    /// Heading of the picture and the "screen" of the `share` event.
    let title: String
    /// When the result was measured, nil = now.
    var date: Date?
    let screen: String
    /// Extra text or files, for example a table of the values.
    var extras: () -> [Any] = { [] }
    @ViewBuilder let content: () -> Content

    private struct Picture: Identifiable { let id = UUID(); let items: [Any] }

    var body: some View {
        Button {
            guard let image = render() else { return }
            Analytics.shared.event("share", ["screen": screen])
            picture = Picture(items: [image] + extras())
        } label: {
            Label(l10n.app.share, systemImage: "square.and.arrow.up")
        }
        .sheet(item: $picture) { ActivitySheet(items: $0.items).presentationDetents([.medium, .large]) }
    }

    @MainActor private func render() -> UIImage? {
        let palette = Palette.light
        let view = VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.title2.weight(.semibold)).foregroundStyle(palette.ink)
                Text(l10n.fmt.date(date ?? Date())).font(.subheadline).foregroundStyle(palette.secondary)
            }
            content()
            Text(verbatim: "Audio Spectrum Pro").font(.footnote.weight(.medium)).foregroundStyle(palette.secondary)
        }
        .padding(28)
        .frame(width: 600, alignment: .leading)
        .background(palette.background)
        .environment(\.palette, palette)
        .environment(\.l10n, l10n)
        .environment(\.layoutDirection, l10n.layoutDirection)
        .environment(\.colorScheme, .light)
        let renderer = ImageRenderer(content: view)
        renderer.scale = 2
        renderer.isOpaque = true
        return renderer.uiImage
    }
}

private struct ActivitySheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
