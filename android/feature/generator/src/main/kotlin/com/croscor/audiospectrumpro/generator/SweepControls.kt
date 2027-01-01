package com.croscor.audiospectrumpro.generator

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fader
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.SquareToggle
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.round
import kotlinx.coroutines.delay

@Composable
internal fun SweepControls(model: GeneratorModel, a4: Double, isTight: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(if (isTight) Space.m else Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
        Now(model, isTight)
        SweepRange(model, a4)
        Instrument {
            Row(Modifier.fillMaxWidth()) {
                End(textOf(R.string.generator_sweep_from), model.sweepLow, Alignment.Start, Modifier.weight(1f)) { model.changeSweepLow(it); model.sweepChanged() }
                End(textOf(R.string.generator_sweep_to), model.sweepHigh, Alignment.End, Modifier.weight(1f)) { model.changeSweepHigh(it); model.sweepChanged() }
            }
        }
        Column {
            val seconds = LocalFmt.current.seconds(model.sweepDuration, 0)
            val title = textOf(R.string.generator_sweep_time)
            // The fader says the same to TalkBack.
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(Space.m)) {
                AppText(title, Modifier.weight(1f), color = LocalPalette.current.secondary)
                Instrument { AppText(seconds, style = Type.body.copy(fontFeatureSettings = "tnum")) }
            }
            Fader(title, seconds, model.sweepDuration, 1.0..60.0, onEnd = model::sweepChanged) { model.sweepDuration = round(it) }
            SquareToggle(textOf(R.string.generator_sweep_repeat), model.sweepRepeats) { model.sweepRepeats = it }
        }
    }
}

/** The frequency of this moment, ten times a second so that the digits can be read. */
@Composable
private fun Now(model: GeneratorModel, isTight: Boolean) {
    var place by remember { mutableDoubleStateOf(model.sweepPlace.hz) }
    LaunchedEffect(model.isOn) {
        while (model.isOn) { place = model.sweepPlace.hz; delay(100) }
    }
    val hz = GeneratorModel.rounded(if (model.isOn) place else model.sweepLow)
    Readout(LocalFmt.current.exactHz(hz), unit = textOf(R.string.app_unit_hz), size = if (isTight) 80.dp else 96.dp, color = LocalPalette.current.hue(hz))
}

@Composable
private fun End(title: String, hz: Double, side: Alignment.Horizontal, modifier: Modifier, onSet: (Double) -> Unit) {
    var isTyping by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier.clickable(onClickLabel = textOf(R.string.generator_edit_hint), role = Role.Button) { isTyping = true }.defaultMinSize(minHeight = Space.touch),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), side,
    ) {
        AppText(title, style = Type.footnote, color = LocalPalette.current.secondary)
        Readout(LocalFmt.current.exactHz(hz), unit = textOf(R.string.app_unit_hz), size = 28.dp)
    }
    if (isTyping) FrequencyDialog(hz, { isTyping = false }, onSet)
}
