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
                    .padding(.top, 4)       // the row would cut the check mark off
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }
                if model.instrument.tunings.count > 1 {
                    Section(l10n.tuner.tuningSection) {
                        ForEach(model.instrument.tunings.indices, id: \.self, content: tuning)
                    }
                    .listRowBackground(palette.surface)
                }
                if model.instrument.takesCapo {
                    Section {
                        Stepper(value: $model.capo, in: TunerModel.capos) {
                            LabeledContent(l10n.tuner.capo, value: model.capo == 0 ? l10n.tuner.capoNone : l10n.tuner.capoFret(model.capo))
                        }
                    } footer: {
                        Text(l10n.tuner.capoNote)
                    }
                    .listRowBackground(palette.surface)
                }
                Section {
                    Stepper(value: Binding(get: { settings.a4 }, set: { settings.a4 = $0 }), in: 400...480, step: 1) {
                        LabeledContent("A4", value: l10n.fmt.hz(settings.a4))
                    }
                    presets
                } header: {
                    Text(l10n.tuner.referencePitch)
                } footer: {
                    Text(l10n.tuner.referencePitchNote)
                }
                .listRowBackground(palette.surface)
                Section {
                    LabeledContent(l10n.tuner.noiseGate, value: l10n.fmt.db(model.gate, digits: 0))
                    Slider(value: Binding(get: { model.gate }, set: { model.gate = $0.rounded() }), in: TunerModel.gates) { Text(l10n.tuner.noiseGate) }
                        .accessibilityValue(l10n.fmt.db(model.gate, digits: 0))
                } footer: {
                    Text(l10n.tuner.noiseGateNote)
                }
                .listRowBackground(palette.surface)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(l10n.tuner.setup)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(l10n.app.done) { dismiss() } } }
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
                        .foregroundStyle(palette.ink)
                        .background(palette.accent.opacity(settings.a4 == hz ? QuietButtonStyle.veil : 0), in: Capsule())
                        .background(palette.raised, in: Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(settings.a4 == hz ? .isSelected : [])
            }
        }
        .minimumScaleFactor(0.6)
        .lineLimit(1)
    }
}
