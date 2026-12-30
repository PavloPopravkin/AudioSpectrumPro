package com.croscor.audiospectrumpro.tuner

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.Player
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf

@Composable
fun TunerScreen(env: AppEnvironment) {
    val model = env.model { TunerModel(env) }
    var isSetupOpen by rememberSaveable { mutableStateOf(env.demoState == "strings") }
    val a4 by env.settings.a4
    LaunchedEffect(a4) { model.a4 = a4 }
    val isSounding = env.hub.playing == Player.TUNER
    LaunchedEffect(isSounding) { if (!isSounding) model.toneEnded() }

    ScreenFrame(env, textOf(R.string.tuner_title), actions = { Help() }) {
        MicrophoneGate(env) {
            WhileListening(env.hub, model::start, model::stop)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val height = maxHeight
                val isWide = maxWidth > maxHeight && maxWidth > 600.dp
                Box(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                        .padding(horizontal = Space.edge, vertical = Space.m),
                    Alignment.Center,
                ) {
                    if (isWide) {
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.xl, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                            val isShort = height < 340.dp && !isLargeText
                            Box(Modifier.weight(1f, fill = false).widthIn(max = 560.dp)) { TunerReadout(model, isShort, isLargeAndNarrow = false) }
                            Column(Modifier.weight(1f, fill = false).widthIn(max = 420.dp), Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally) {
                                SetupButton(model, a4) { isSetupOpen = true }
                                Notes(model, isLargeAndNarrow = false)
                            }
                        }
                    } else {
                        // The keyboard is taller than two rows of strings, and it has to be seen whole on a phone of 16:9.
                        val isShort = height < (if (model.tuning == null) 620.dp else 540.dp) && !isLargeText
                        Column(
                            Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = height - Space.m * 2),
                            Arrangement.SpaceBetween, Alignment.CenterHorizontally,
                        ) {
                            SetupButton(model, a4) { isSetupOpen = true }
                            Box(Modifier.padding(vertical = if (isShort) Space.s else Space.l)) { TunerReadout(model, isShort, isLargeText) }
                            Notes(model, isLargeText)
                        }
                    }
                }
            }
        }
    }
    if (isSetupOpen) TunerSetup(env, model) { isSetupOpen = false }
}

/** From here on what stands side by side goes below each other. */
internal val isLargeText @Composable get() = LocalDensity.current.fontScale >= 1.5f

@Composable
private fun Help() = HelpButton(textOf(R.string.tuner_title), listOf(
    HelpTopic(R.drawable.ic_guitar, textOf(R.string.tuner_help_strings_title), textOf(R.string.tuner_help_strings_text)),
    HelpTopic(R.drawable.ic_gauge, textOf(R.string.tuner_help_cents_title), textOf(R.string.tuner_help_cents_text)),
    HelpTopic(R.drawable.ic_waveform, textOf(R.string.tuner_help_sound_title), textOf(R.string.tuner_help_sound_text)),
))

@Composable
private fun Notes(model: TunerModel, isLargeAndNarrow: Boolean) =
    if (model.strings.isEmpty()) NoteKeyboard(model) else StringButtons(model, isLargeAndNarrow)

/** What is tuned and how: "Guitar · Drop D · Capo 2". Opens the sheet where that is chosen. */
@Composable
private fun SetupButton(model: TunerModel, a4: Double, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val tuning = model.tuning
    val title = listOfNotNull(
        textOf(model.instrument.title),
        if (tuning != null && model.instrument.tunings.size > 1) textOf(tuning.name.title) else null,
        if (model.instrument.takesCapo && model.capo > 0) "${textOf(R.string.tuner_capo)} ${fmt.number(model.capo.toDouble())}" else null,
        if (a4 != 440.0) "A4 ${fmt.number(a4)}" else null,
    ).joinToString(" · ")
    Row(
        Modifier.clip(Space.block).background(palette.raised)
            .clickable(onClickLabel = textOf(R.string.tuner_setup), role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = Space.touch).padding(horizontal = 14.dp, vertical = Space.xs),
        Arrangement.spacedBy(Space.s), Alignment.CenterVertically,
    ) {
        AppText(title, Modifier.weight(1f, fill = false), Type.subheadline.medium(), align = TextAlign.Center,
            maxLines = if (isLargeText) Int.MAX_VALUE else 1, shrinkTo = if (isLargeText) 1f else 0.75f)
        AppIcon(R.drawable.ic_caret_down, null, size = 14.dp, tint = palette.accent)
    }
}
