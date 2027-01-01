package com.croscor.audiospectrumpro.generator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.Fader
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.round

@Composable
fun GeneratorScreen(env: AppEnvironment) {
    val model = env.model { GeneratorModel(env) }
    ScreenFrame(env, textOf(R.string.generator_title), actions = { Help() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight && maxWidth > 600.dp) WidePage(env, model) else TallPage(env, model)
        }
    }
}

@Composable
private fun WidePage(env: AppEnvironment, model: GeneratorModel) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
        Row(Modifier.widthIn(max = 1_072.dp).padding(horizontal = Space.edge, vertical = Space.m), Arrangement.spacedBy(Space.xl)) {
            Column(Modifier.weight(62f), Arrangement.spacedBy(Space.l)) {
                KindPicker(model)
                Signal(env, model, isTight = false)
            }
            Column(Modifier.weight(38f), Arrangement.spacedBy(Space.l)) {
                Sound(env, model, hasLevel = true)
                PlayButton(model)
            }
        }
    }
}

@Composable
private fun TallPage(env: AppEnvironment, model: GeneratorModel) {
    val isLargeText = isLargeText
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Fills the space above the button and scrolls when the text is larger than that.
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 760.dp)) {
            // Anything smaller than the largest phones: closer together, so that nothing hides under the edge.
            val isTight = maxHeight < 560.dp
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).fillMaxWidth()
                    .padding(horizontal = Space.edge, vertical = Space.m),
                Arrangement.spacedBy(if (isTight) Space.m else Space.l),
            ) {
                KindPicker(model)
                Spacer(Modifier.weight(1f))
                Signal(env, model, isTight)
                Spacer(Modifier.weight(1f))
                Sound(env, model, hasLevel = isLargeText)
            }
        }
        // How loud it is and how to stop it: always under the thumb, whatever else has to scroll.
        Column(Modifier.widthIn(max = 760.dp).padding(horizontal = Space.edge, vertical = Space.m), Arrangement.spacedBy(Space.m)) {
            if (!isLargeText) Level(model)
            PlayButton(model)
        }
    }
}

@Composable
private fun KindPicker(model: GeneratorModel) =
    Segments(textOf(R.string.generator_title), model.kind, SignalKind.entries, { kind ->
        textOf(when (kind) {
            SignalKind.TONE -> R.string.generator_kind_tone
            SignalKind.SWEEP -> R.string.generator_kind_sweep
            SignalKind.PINK -> R.string.generator_kind_pink
            SignalKind.WHITE -> R.string.generator_kind_white
        })
    }) { model.kind = it }

@Composable
private fun Signal(env: AppEnvironment, model: GeneratorModel, isTight: Boolean) = when (model.kind) {
    SignalKind.TONE -> ToneControls(model, env.settings.a4.value, isTight)
    SignalKind.SWEEP -> SweepControls(model, env.settings.a4.value, isTight)
    SignalKind.PINK -> Noise(model, textOf(R.string.generator_pink_title), textOf(R.string.generator_pink_text))
    SignalKind.WHITE -> Noise(model, textOf(R.string.generator_white_title), textOf(R.string.generator_white_text))
}

@Composable
private fun Noise(model: GeneratorModel, title: String, text: String) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
        NoisePicture(model.kind == SignalKind.PINK, model.isOn, Modifier.padding(bottom = Space.s))
        AppText(title, style = Type.title2)
        AppText(text, color = LocalPalette.current.secondary)
    }
}

// How it sounds

@Composable
private fun Level(model: GeneratorModel) {
    val fmt = LocalFmt.current
    val title = textOf(R.string.generator_level)
    Column {
        // The fader says the same to TalkBack.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
            AppText(title, Modifier.weight(1f), color = LocalPalette.current.secondary)
            Readout(fmt.number(model.level), unit = textOf(R.string.app_unit_d_b), size = 28.dp)
        }
        Fader(title, fmt.db(model.level, 0), model.level, GeneratorModel.QUIETEST..model.loudest) { model.level = round(it) }
    }
}

@Composable
private fun Sound(env: AppEnvironment, model: GeneratorModel, hasLevel: Boolean) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
        // Derived: the frequency changes with every frame while the wheel turns.
        val isTooLowForThePhone by remember {
            derivedStateOf {
                model.isOn && model.kind == SignalKind.TONE && model.shape == WaveShape.SINE &&
                    model.frequency < 200 && env.hub.route.isBuiltInSpeaker
            }
        }
        if (isTooLowForThePhone) Notice(textOf(R.string.generator_phone_speaker_note))
        if (hasLevel) Level(model)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            if (model.kind == SignalKind.TONE) ShapeChoice(model)
            OutputChoice(model)
        }
    }
}

@Composable
private fun ShapeChoice(model: GeneratorModel) {
    val title = textOf(R.string.generator_shape)
    val name: @Composable (WaveShape) -> String = {
        textOf(when (it) {
            WaveShape.SINE -> R.string.generator_shape_sine
            WaveShape.SQUARE -> R.string.generator_shape_square
            WaveShape.TRIANGLE -> R.string.generator_shape_triangle
            WaveShape.SAW -> R.string.generator_shape_saw
        })
    }
    val icon = when (model.shape) {
        WaveShape.SINE -> R.drawable.ic_wave_sine
        WaveShape.SQUARE -> R.drawable.ic_wave_square
        WaveShape.TRIANGLE -> R.drawable.ic_wave_triangle
        WaveShape.SAW -> R.drawable.ic_wave_sawtooth
    }
    ChoiceMenu(model.shape, WaveShape.entries, name, { model.shape = it }) { open ->
        val now = name(model.shape)
        QuietButton(now, open, Modifier.semantics { contentDescription = title; stateDescription = now }, icon = icon)
    }
}

@Composable
private fun OutputChoice(model: GeneratorModel) {
    val title = textOf(R.string.generator_output)
    val name: @Composable (SignalOutput) -> String = {
        textOf(when (it) {
            SignalOutput.BOTH -> R.string.generator_output_both
            SignalOutput.LEFT -> R.string.generator_output_left
            SignalOutput.RIGHT -> R.string.generator_output_right
            SignalOutput.OPPOSITE -> R.string.generator_output_opposite
        })
    }
    ChoiceMenu(model.output, SignalOutput.entries, name, { model.output = it }) { open ->
        val now = name(model.output)
        QuietButton("$title: $now", open, Modifier.semantics { contentDescription = title; stateDescription = now }, icon = R.drawable.ic_speaker_hifi)
    }
}

@Composable
private fun PlayButton(model: GeneratorModel) {
    val haptics = LocalHaptics.current
    PrimaryButton(
        textOf(if (model.isOn) R.string.generator_stop else R.string.generator_play), { haptics.press(); model.toggle() },
        icon = if (model.isOn) R.drawable.ic_stop_fill else R.drawable.ic_play_fill,
    )
}

@Composable
private fun Help() = HelpButton(textOf(R.string.generator_title), listOf(
    HelpTopic(R.drawable.ic_speaker_high, textOf(R.string.generator_help_level_title), textOf(R.string.generator_help_level_text)),
    HelpTopic(R.drawable.ic_arrow_up_right, textOf(R.string.generator_help_sweep_title), textOf(R.string.generator_help_sweep_text)),
    HelpTopic(R.drawable.ic_chart_bar, textOf(R.string.generator_help_noise_title), textOf(R.string.generator_help_noise_text)),
    HelpTopic(R.drawable.ic_speaker_hifi, textOf(R.string.generator_help_output_title), textOf(R.string.generator_help_output_text)),
    HelpTopic(R.drawable.ic_copy, textOf(R.string.generator_help_tabs_title), textOf(R.string.generator_help_tabs_text)),
))
