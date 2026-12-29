//  FileView.swift
//  AudioSpectrumPro

import SwiftUI
import UniformTypeIdentifiers

struct FileView: View {
    @ObservedObject var session: FileSession
    @Environment(\.l10n) private var l10n
    @State private var isChoosing = false

    var body: some View {
        Group {
            switch session.state {
            case .empty:
                scrolling(Message(symbol: "waveform.badge.magnifyingglass", title: l10n.levels.fileTitle, text: l10n.levels.fileText,
                                  action: (l10n.levels.chooseFile, choose)))
            case .measuring(let name, let progress):
                FileProgress(name: name, progress: progress, cancel: session.cancel)
            case .done(let file):
                FileResult(file: file, chooseAnother: choose)
            case .failed(let error):
                scrolling(Message(symbol: "exclamationmark.triangle", title: l10n.levels.fileFailedTitle, text: text(error),
                                  action: (l10n.levels.chooseAnother, choose)))
            }
        }
        .fileImporter(isPresented: $isChoosing, allowedContentTypes: [.audio, .movie]) { result in
            if case .success(let url) = result { session.open(url) }
        }
    }

    private func choose() { isChoosing = true }

    /// In the middle of the window, and still readable to the end at the largest text size.
    private func scrolling(_ message: Message) -> some View {
        GeometryReader { window in ScrollView { message.frame(minHeight: window.size.height) } }
    }

    private func text(_ error: FileLoudnessError) -> String {
        switch error {
        case .unreadable: return l10n.levels.fileUnreadable
        case .noSound:    return l10n.levels.fileNoSound
        case .protected:  return l10n.levels.fileProtected
        case .silent:     return l10n.levels.fileSilent
        }
    }
}

private struct FileProgress: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let name: String
    let progress: Double
    let cancel: () -> Void

    var body: some View {
        VStack(spacing: Space.l) {
            Readout(value: l10n.fmt.percent(progress), size: 96)
            VStack(alignment: .leading, spacing: Space.s) {
                Text(name).font(.body).foregroundStyle(palette.secondary).lineLimit(2).truncationMode(.middle)
                Rectangle().fill(palette.raised)
                    .overlay { Rectangle().fill(palette.accent).scaleEffect(x: progress, anchor: .leading) }
                    .frame(height: 6)
                    .animation(.linear(duration: 0.15), value: progress)
            }
            Button(l10n.app.cancel, action: cancel).buttonStyle(.quiet)
        }
        .frame(maxWidth: 420)
        .padding(Space.xl)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l10n.levels.measuringFile)
    }
}

private struct FileResult: View {
    @Environment(\.l10n) private var l10n
    let file: FileLoudness
    let chooseAnother: () -> Void

    var body: some View {
        MeterLayout {
            FileSummary(file: file)
        } details: {
            FileDetails(file: file)
        } controls: {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Space.m) { actions }
                VStack(alignment: .leading, spacing: Space.m) { actions }
            }
        }
    }

    @ViewBuilder private var actions: some View {
        ShareButton(title: l10n.levels.modeLoudness, screen: "file") {
            FileSummary(file: file)
            FileDetails(file: file)
        }
        .buttonStyle(.quiet)
        Button(action: chooseAnother) { Label(l10n.levels.chooseAnother, systemImage: "folder") }.buttonStyle(.quiet)
    }
}

private struct FileSummary: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let file: FileLoudness

    private var isPeakHigh: Bool { file.truePeak > LoudnessTarget.peakLimit }

    var body: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            Text(file.name).font(.title3.weight(.semibold)).foregroundStyle(palette.ink).lineLimit(2).truncationMode(.middle)
            Text(facts).font(.subheadline).foregroundStyle(palette.secondary)
        }
        IntegratedReadout(loudness: file.integrated)
        ValueGrid(items: [
            .init(title: l10n.levels.truePeak, value: text(file.truePeak), unit: l10n.levels.unitDBTP,
                  color: isPeakHigh ? palette.warning : nil),
            .init(title: l10n.levels.range, value: text(file.range), unit: l10n.levels.unitLU),
            .init(title: l10n.levels.loudestShortTerm, value: text(file.loudestShortTerm), unit: l10n.levels.unitLUFS)
        ])
        if isPeakHigh { Notice(text: l10n.levels.peakTooHigh, tone: .warning) }
    }

    private var facts: String {
        let channels = file.channels == 1 ? l10n.levels.mono : file.channels == 2 ? l10n.levels.stereo
            : l10n.levels.mixedChannels(file.channels)
        let rate = "\(l10n.fmt.number(file.sampleRate / 1_000, digits: file.sampleRate.truncatingRemainder(dividingBy: 1_000) == 0 ? 0 : 1)) \(l10n.app.unitKHz)"
        return [l10n.clock(file.duration), channels, rate].joined(separator: "  ·  ")
    }

    private func text(_ value: Double?) -> String { value.map { l10n.fmt.number($0, digits: 1) } ?? Fmt.none }
}

private struct FileDetails: View {
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    let file: FileLoudness

    var body: some View {
        LoudnessChart(timeline: file.timeline, scale: -40...0, leading: l10n.levels.start, trailing: l10n.clock(file.duration))
            .frame(minHeight: 150)
        VStack(spacing: Space.m) {
            ForEach(LoudnessTarget.allCases) { row($0) }
        }
    }

    private func row(_ target: LoudnessTarget) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.m) {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(target.name(l10n)) \(l10n.fmt.number(target.lufs))").font(.body.weight(.medium)).foregroundStyle(palette.ink)
                Text(l10n.text(target.adjustment(integrated: file.integrated, truePeak: file.truePeak)))
                    .font(.subheadline).foregroundStyle(palette.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Readout(value: l10n.fmt.signed(target.distance(from: file.integrated)), unit: l10n.levels.unitLU, size: 28)
                // In a picture made without a window the row would otherwise be squeezed and the number with it.
                .fixedSize()
        }
        .accessibilityElement(children: .combine)
    }
}
