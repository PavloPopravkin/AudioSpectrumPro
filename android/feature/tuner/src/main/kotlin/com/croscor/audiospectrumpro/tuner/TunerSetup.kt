@file:OptIn(ExperimentalLayoutApi::class)

package com.croscor.audiospectrumpro.tuner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fader
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.RowGroup
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.StepButtons
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.round

/** Everything that is chosen once and then forgotten: instrument, tuning, concert pitch, capo, noise gate. */
@Composable
internal fun TunerSetup(env: AppEnvironment, model: TunerModel, onClose: () -> Unit) = AppSheet(textOf(R.string.tuner_setup), onClose, isFullHeight = true) {
    Instruments(model)
    if (model.instrument.tunings.size > 1) {
        Group(textOf(R.string.tuner_tuning_section)) {
            RowGroup { model.instrument.tunings.forEachIndexed { index, tuning -> TuningRow(model, index, tuning) } }
        }
    }
    if (model.instrument.takesCapo) {
        val title = textOf(R.string.tuner_capo)
        val capo = if (model.capo == 0) textOf(R.string.tuner_capo_none) else textOf(R.string.tuner_capo_fret, model.capo)
        RowGroup(note = textOf(R.string.tuner_capo_note)) {
            ValueRow(title, capo) {
                StepButtons(title, capo, canDecrease = model.capo > TunerModel.CAPOS.first, canIncrease = model.capo < TunerModel.CAPOS.last) { model.capo += it }
            }
        }
    }
    Group(textOf(R.string.tuner_reference_pitch)) {
        var a4 by env.settings.a4
        val hz = LocalFmt.current.hz(a4)
        RowGroup(note = textOf(R.string.tuner_reference_pitch_note)) {
            ValueRow("A4", hz) {
                StepButtons("A4", hz, canDecrease = a4 > A4.start, canIncrease = a4 < A4.endInclusive) { a4 = (a4 + it).coerceIn(A4) }
            }
            Presets(a4) { a4 = it }
        }
    }
    RowGroup(note = textOf(R.string.tuner_noise_gate_note)) {
        val title = textOf(R.string.tuner_noise_gate)
        val level = LocalFmt.current.db(model.gate, 0)
        ValueRow(title, level)
        Fader(title, level, model.gate, TunerModel.GATES, Modifier.padding(horizontal = 16.dp)) { model.gate = round(it) }
    }
}

private val A4 = 400.0..480.0
/** The pitches orchestras and old recordings use. */
private val PRESETS = listOf(415.0, 432.0, 440.0, 442.0, 443.0)

@Composable
private fun Group(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Heading(title)
    content()
}

@Composable
private fun Instruments(model: TunerModel) = BoxWithConstraints {
    val haptics = LocalHaptics.current
    val columns = if (isLargeText) 1 else ((maxWidth + Space.s) / (104.dp + Space.s)).toInt().coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for (row in TunerInstrument.entries.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                for (instrument in row) {
                    QuietButton(textOf(instrument.title), { haptics.tick(); model.choose(instrument) }, Modifier.weight(1f),
                        isOn = model.instrument == instrument, isMarked = true)
                }
                if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
            }
        }
    }
}

@Composable
private fun TuningRow(model: TunerModel, index: Int, tuning: Tuning) {
    val haptics = LocalHaptics.current
    val isChosen = model.tuning == tuning
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { haptics.tick(); model.chooseTuning(index) }
            .semantics { selected = isChosen }.defaultMinSize(minHeight = 52.dp).padding(horizontal = 16.dp, vertical = Space.s),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        // The marks keep the last ♯ or ♭ behind its letter in a line from right to left.
        NameAndValue(textOf(tuning.name.title), "\u200E${tuning.letters}\u200E", Modifier.weight(1f))
        if (isChosen) AppIcon(R.drawable.ic_check, null, size = 20.dp) else Spacer(Modifier.size(20.dp))
    }
}

@Composable
private fun ValueRow(title: String, value: String, control: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).padding(horizontal = 16.dp, vertical = Space.xs),
    Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
) {
    NameAndValue(title, value, Modifier.weight(1f).semantics(mergeDescendants = true) {})
    control()
}

/** On one line, or below each other where the line is too short. */
@Composable
private fun NameAndValue(name: String, value: String, modifier: Modifier) = FlowRow(modifier, Arrangement.SpaceBetween) {
    AppText(name, Modifier.padding(end = Space.m))
    AppText(value, color = LocalPalette.current.secondary)
}

@Composable
private fun Presets(a4: Double, onChoose: (Double) -> Unit) {
    val haptics = LocalHaptics.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = Space.s), Arrangement.spacedBy(Space.s)) {
        for (hz in PRESETS) QuietButton(LocalFmt.current.number(hz), { haptics.tick(); onChoose(hz) }, Modifier.weight(1f), isOn = a4 == hz)
    }
}
