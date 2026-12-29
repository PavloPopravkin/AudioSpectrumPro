//  TunerSetup.swift
//  AudioSpectrumPro

import SwiftUI

/// Everything that is chosen once and then forgotten: instrument, tuning, concert pitch, capo, noise gate.
struct TunerSetup: View {
    @EnvironmentObject private var model: TunerModel
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.l10n) private var l10n
    @Environment(\.palette) private var palette
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize

    private var isLarge: Bool { typeSize.isAccessibilitySize }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    LazyVGrid(columns: [isLarge ? GridItem(.flexible()) : GridItem(.adaptive(minimum: 104), spacing: Space.s)], spacing: Space.s) {
                        ForEach(TunerInstrument.allCases) { instrument in
                            Button { Haptics.tick(); model.choose(instrument) } label: {
                                Text(instrument.title(l10n))
                                    .lineLimit(isLarge ? nil : 1)
                                    .multilineTextAlignment(.center)
                                    .padding(.horizontal, isLarge ? Space.s : 0)       // for the check mark
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.quiet(isOn: model.instrument == instrument, isMarked: true))
                        }
                    }
                    .listRowInsets(EdgeInsets(top: 0, leading: Space.edge, bottom: 0, trailing: Space.edge))
                    .listRowBackground(Color.clear)
                }
                .listSectionSeparator(.hidden)
                if model.instrument.tunings.count > 1 {
                    Section(l10n.tuner.tuningSection) {
                        ForEach(model.instrument.tunings.indices, id: \.self, content: tuning)
                    }
                    .listRowBackground(palette.surface)
                    .listSectionSeparator(.hidden)
                }
                if model.instrument.takesCapo {
                    Section {
                        let capo = model.capo == 0 ? l10n.tuner.capoNone : l10n.tuner.capoFret(model.capo)
                        HStack(spacing: Space.m) {
                            LabeledContent(l10n.tuner.capo, value: capo)
                            StepButtons(title: l10n.tuner.capo, spoken: capo, canDecrease: model.capo > TunerModel.capos.lowerBound,
                                        canIncrease: model.capo < TunerModel.capos.upperBound) {
                                model.capo = min(max(model.capo + Int($0), TunerModel.capos.lowerBound), TunerModel.capos.upperBound)
                            }
                        }
                    } footer: {
                        Text(l10n.tuner.capoNote)
                    }
                    .listRowBackground(palette.surface)
                    .listSectionSeparator(.hidden)
                }
                Section {
                    HStack(spacing: Space.m) {
                        LabeledContent("A4", value: l10n.fmt.hz(settings.a4))
                        StepButtons(title: "A4", spoken: l10n.fmt.hz(settings.a4), canDecrease: settings.a4 > 400, canIncrease: settings.a4 < 480) {
                            settings.a4 = min(max(settings.a4 + $0, 400), 480)
                        }
                    }
                    presets
                } header: {
                    Text(l10n.tuner.referencePitch)
                } footer: {
                    Text(l10n.tuner.referencePitchNote)
                }
                .listRowBackground(palette.surface)
                .listSectionSeparator(.hidden)
                Section {
                    LabeledContent(l10n.tuner.noiseGate, value: l10n.fmt.db(model.gate, digits: 0))
                    Fader(title: l10n.tuner.noiseGate, spoken: l10n.fmt.db(model.gate, digits: 0),
                          value: Binding(get: { model.gate }, set: { model.gate = $0.rounded() }), range: TunerModel.gates)
                } footer: {
                    Text(l10n.tuner.noiseGateNote)
                }
                .listRowBackground(palette.surface)
                .listSectionSeparator(.hidden)
            }
            .foregroundStyle(palette.ink)
            .listStyle(.grouped)
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .screenTitle(l10n.tuner.setup)
            .toolbar { DoneItem(title: l10n.app.done) { dismiss() } }
        }
        .presentationDetents([.large])
        .inSheet()
    }

    private func tuning(_ index: Int) -> some View {
        let tuning = model.instrument.tunings[index], isChosen = model.tuning == tuning
        return Button { Haptics.tick(); model.chooseTuning(index) } label: {
            HStack {
                ViewThatFits(in: .horizontal) {
                    HStack { name(tuning); Spacer(minLength: Space.l); letters(tuning) }
                    VStack(alignment: .leading, spacing: 2) { name(tuning); letters(tuning) }
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                Image(systemName: "checkmark").foregroundStyle(palette.accent).opacity(isChosen ? 1 : 0).accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(isChosen ? [.isButton, .isSelected] : .isButton)
    }

    private func name(_ tuning: Tuning) -> some View { Text(tuning.name.title(l10n)).foregroundStyle(palette.ink) }

    private func letters(_ tuning: Tuning) -> some View {
        Text(tuning.letters).font(.callout.width(.condensed)).foregroundStyle(palette.secondary).instrument()
    }

    /// The pitches orchestras and old recordings use.
    private var presets: some View {
        HStack(spacing: Space.s) {
            ForEach([415.0, 432, 440, 442, 443], id: \.self) { hz in
                Button { Haptics.tick(); settings.a4 = hz } label: {
                    Text(l10n.fmt.number(hz)).font(.callout.monospacedDigit().weight(.medium)).frame(maxWidth: .infinity, minHeight: 44)
                        .foregroundStyle(settings.a4 == hz ? palette.onAccent : palette.ink)
                        .background(settings.a4 == hz ? palette.accent : palette.raised, in: .block)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(settings.a4 == hz ? .isSelected : [])
            }
        }
        .minimumScaleFactor(0.6)
        .lineLimit(1)
    }
}
