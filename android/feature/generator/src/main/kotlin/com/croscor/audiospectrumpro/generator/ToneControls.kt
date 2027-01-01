package com.croscor.audiospectrumpro.generator

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.NumberDialog
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val QUICK = listOf(31.5, 63.0, 100.0, 125.0, 250.0, 440.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0, 10_000.0, 16_000.0)
private val THIRD = 2.0.pow(1.0 / 3)

@Composable
internal fun ToneControls(model: GeneratorModel, a4: Double, isTight: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(if (isTight) Space.m else Space.l)) {
        Frequency(model, a4, isTight)
        FrequencyWheel({ model.frequency }, a4, onChange = model::changeFrequency)
        Steps(model)
        QuickValues(model)
    }
}

/** The large number, which opens the entry with the keyboard, and the note. Apart, because it alone changes with every turn of the wheel. */
@Composable
private fun Frequency(model: GeneratorModel, a4: Double, isTight: Boolean) {
    val fmt = LocalFmt.current
    var isTyping by rememberSaveable { mutableStateOf(false) }
    val hz = model.frequency
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.clickable(onClickLabel = textOf(R.string.generator_edit_hint), role = Role.Button) { isTyping = true }) {
            Readout(fmt.exactHz(hz), unit = textOf(R.string.app_unit_hz), size = if (isTight) 80.dp else 96.dp, color = LocalPalette.current.hue(hz))
        }
        val pitch = Pitch.of(hz, a4)
        val cents = pitch?.cents?.roundToInt() ?: 0
        Instrument {
            AppText(
                (pitch?.label ?: " ") + if (cents == 0) "" else "  ${fmt.signed(cents.toDouble(), 0)} ¢",
                style = Type.title3.copy(fontFeatureSettings = "tnum"), color = LocalPalette.current.secondary,
            )
        }
    }
    if (isTyping) FrequencyDialog(hz, { isTyping = false }, model::changeFrequency)
}

@Composable
internal fun FrequencyDialog(current: Double, onClose: () -> Unit, onSet: (Double) -> Unit) = NumberDialog(
    textOf(R.string.generator_enter_frequency), LocalFmt.current.exactHz(current), FrequencyScale.LOW..FrequencyScale.HIGH,
    textOf(R.string.generator_set), onClose, textOf(R.string.generator_enter_frequency_note), textOf(R.string.app_unit_hz),
    GeneratorModel::parse,
) { onSet(it); onClose() }

private class Step(val title: String, val spoken: String = title, val change: (Double) -> Double)

@Composable
private fun Steps(model: GeneratorModel) = Instrument {
    val fmt = LocalFmt.current
    val unit = textOf(R.string.app_unit_hz)
    val thirdDown = Step(textOf(R.string.generator_third_down), textOf(R.string.generator_third_down_spoken)) { it / THIRD }
    val down = Step(fmt.join(fmt.signed(-1.0, 0), unit)) { it - 1 }
    val up = Step(fmt.join(fmt.signed(1.0, 0), unit)) { it + 1 }
    val thirdUp = Step(textOf(R.string.generator_third_up), textOf(R.string.generator_third_up_spoken)) { it * THIRD }
    val rows = if (isLargeText) listOf(listOf(thirdDown, thirdUp), listOf(down, up)) else listOf(listOf(thirdDown, down, up, thirdUp))
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for (row in rows) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
            for (step in row) RepeatingButton(step.title, step.spoken, Modifier.weight(1f)) { model.changeFrequency(step.change(model.frequency)) }
        }
    }
}

/** Letters so large that a row of four or a second line of controls has no room. */
internal val isLargeText: Boolean @Composable get() = LocalDensity.current.fontScale >= 1.5f

/** Acts when it is let go, and again and again while the finger stays down. */
@Composable
private fun RepeatingButton(text: String, spoken: String, modifier: Modifier, onStep: () -> Unit) {
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState { haptics.tick(); onStep() }
    val press = remember { object { var hasRepeated = false } }
    QuietButton(
        text, { if (!press.hasRepeated) step(); press.hasRepeated = false },
        modifier.semantics { contentDescription = spoken }.pointerInput(Unit) {
            awaitEachGesture {
                // Only watches: the button below answers the finger as every other one.
                awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
                press.hasRepeated = false
                val repeats = scope.launch {
                    delay(450)
                    while (true) { press.hasRepeated = true; step(); delay(90) }
                }
                try {
                    if (waitForUpOrCancellation(PointerEventPass.Initial) == null) press.hasRepeated = false
                } finally {
                    repeats.cancel()
                }
            }
        },
    )
}

@Composable
private fun QuickValues(model: GeneratorModel) = Instrument {
    val fmt = LocalFmt.current
    val haptics = LocalHaptics.current
    val middle = with(LocalDensity.current) { 140.dp.roundToPx() }
    val nearest = remember { QUICK.indices.minBy { abs(ln(QUICK[it] / model.frequency)) } }
    LazyRow(
        Modifier.bleed(Space.edge), rememberLazyListState(nearest, -middle), PaddingValues(horizontal = Space.edge),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        items(QUICK) { hz ->
            val isOn by remember { derivedStateOf { model.frequency == hz } }
            QuietButton(
                if (hz == 31.5) fmt.number(hz, 1) else fmt.axis(hz), { haptics.tick(); model.changeFrequency(hz) },
                Modifier.semantics { contentDescription = fmt.hz(hz) }, isOn,
            )
        }
    }
}

/** Reaches out to the edge of the screen on both sides, past the padding of the page. */
private fun Modifier.bleed(edge: Dp) = layout { measurable, constraints ->
    val out = edge.roundToPx()
    val wide = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * out, maxWidth = constraints.maxWidth + 2 * out))
    layout(constraints.maxWidth, wide.height) { wide.place(-out, 0) }
}
