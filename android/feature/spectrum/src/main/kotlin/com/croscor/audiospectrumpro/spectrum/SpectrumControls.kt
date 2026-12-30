package com.croscor.audiospectrumpro.spectrum

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.CappedText
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.QuietKey
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.RowButton
import com.croscor.audiospectrumpro.ui.RowGroup
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.StepButtons
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf

internal val SpectrumMode.title
    @StringRes get() = when (this) {
        SpectrumMode.SPECTRUM -> R.string.spectrum_mode_spectrum
        SpectrumMode.BARS -> R.string.spectrum_mode_bars
        SpectrumMode.SCOPE -> R.string.spectrum_mode_scope
    }

private val SpectrumMode.icon
    @DrawableRes get() = when (this) {
        SpectrumMode.SPECTRUM -> R.drawable.ic_pulse
        SpectrumMode.BARS -> R.drawable.ic_chart_bar
        SpectrumMode.SCOPE -> R.drawable.ic_wave_sine
    }

@Composable
internal fun ModePicker(model: SpectrumModel, modifier: Modifier = Modifier) =
    Segments(textOf(R.string.spectrum_mode), model.mode, SpectrumMode.entries, { textOf(it.title) }, modifier) { model.mode = it }

/** The same choice as one symbol, for the chart that fills the screen. */
@Composable
internal fun ModeMenu(model: SpectrumModel) =
    ChoiceMenu(model.mode, SpectrumMode.entries, { textOf(it.title) }, { model.mode = it }) { open ->
        QuietButton(model.mode.icon, "${textOf(R.string.spectrum_mode)}, ${textOf(model.mode.title)}", open)
    }

/** How much a key says, by the room there is. */
private enum class KeyStyle { SYMBOL, SYMBOL_AND_WORD, WORD, CAPTION }

/** Freeze, hold, compare and the settings of the chart, in reach of the thumb. */
@Composable
internal fun SpectrumControls(model: SpectrumModel, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val fmt = LocalFmt.current
    // Both words of the first key, so that it looks the same before and after it is pressed.
    val words = listOf(textOf(R.string.spectrum_freeze), textOf(R.string.spectrum_resume)) + if (model.mode == SpectrumMode.SCOPE) {
        listOf(timeName(model.scopeTime), heightName(model.scopeHeight))
    } else {
        listOf(textOf(R.string.spectrum_hold), textOf(R.string.spectrum_compare))
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = remember(words, maxWidth, density, fmt, model.mode) {
        val options = if (model.mode == SpectrumMode.SCOPE) 0.dp else Space.touch + Space.s
        val room = (maxWidth - options - Space.s * 2) / 3 - KEY_PADDING * 2
        val widest = with(density) { words.maxOf { measurer.measure(it, Type.subheadline.medium(), density = density).size.width }.toDp() }
        when {
            widest + 24.dp <= room -> KeyStyle.SYMBOL_AND_WORD
            widest <= room -> KeyStyle.WORD
            else -> KeyStyle.CAPTION
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        Keys(model, style) { Box(Modifier.weight(1f)) { it() } }
    }
}

/** Symbols without words, for the chart that fills the screen. */
@Composable
internal fun CompactControls(model: SpectrumModel) =
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) { Keys(model, KeyStyle.SYMBOL) { it() } }

/** The keys, each but the last in a [cell]. */
@Composable
private fun Keys(model: SpectrumModel, style: KeyStyle, cell: @Composable (key: @Composable () -> Unit) -> Unit) {
    val haptics = LocalHaptics.current
    val isFrozen = model.isFrozen
    cell {
        Key(if (isFrozen) R.drawable.ic_play_fill else R.drawable.ic_pause_fill,
            textOf(if (isFrozen) R.string.spectrum_resume else R.string.spectrum_freeze), style, isFrozen) {
            haptics.press()
            model.toggleFreeze()
        }
    }
    if (model.mode == SpectrumMode.SCOPE) {
        cell {
            ChoiceMenu(model.scopeTime, listOf(0.0) + ScopeTime.CHOICES, { timeName(it) }, { model.scopeTime = it }) { open ->
                Key(R.drawable.ic_arrows_horizontal, timeName(model.scopeTime), style, model.scopeTime > 0, title = textOf(R.string.spectrum_scope_time), onClick = open)
            }
        }
        cell {
            ChoiceMenu(model.scopeHeight, HEIGHTS, { heightName(it) }, { model.scopeHeight = it }) { open ->
                Key(R.drawable.ic_arrows_vertical, heightName(model.scopeHeight), style, model.scopeHeight > 0, title = textOf(R.string.spectrum_scope_height), onClick = open)
            }
        }
    } else {
        cell {
            Key(R.drawable.ic_arrow_line_up, textOf(R.string.spectrum_hold), style, model.holdsPeaks, isMarked = true) { model.holdsPeaks = !model.holdsPeaks }
        }
        cell {
            Key(R.drawable.ic_copy, textOf(R.string.spectrum_compare), style, model.reference != null, isMarked = true) { model.toggleCompare() }
        }
        OptionsButton(model)
    }
}

private val HEIGHTS = listOf(0.0, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0)
private val KEY_PADDING = 10.dp

@Composable
private fun timeName(seconds: Double): String =
    if (seconds > 0) LocalFmt.current.run { join(number(seconds * 1_000), textOf(R.string.spectrum_unit_ms)) } else textOf(R.string.spectrum_automatic)

@Composable
private fun heightName(times: Double): String =
    if (times > 0) "×\u00A0${LocalFmt.current.number(times)}" else textOf(R.string.spectrum_automatic)

/** [title] says what the [word] is a value of, where only TalkBack has to be told. */
@Composable
private fun Key(
    @DrawableRes icon: Int, word: String, style: KeyStyle, isOn: Boolean, isMarked: Boolean = false, title: String? = null, onClick: () -> Unit,
) {
    val description = if (title == null) word else "$title, $word"
    if (style == KeyStyle.SYMBOL) return QuietButton(icon, description, onClick, isOn = isOn)
    val padding = if (style == KeyStyle.CAPTION) 3.dp else KEY_PADDING
    QuietKey(onClick, Modifier.fillMaxWidth().semantics { if (title != null) contentDescription = description }, isOn, isMarked,
        padding = PaddingValues(horizontal = padding)) { color ->
        if (style == KeyStyle.CAPTION) {
            // Nobody has to guess what a symbol means, in languages with long words neither.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(icon, null, size = 18.dp, tint = color)
                CappedText { AppText(word, style = Type.caption.medium(), color = color, align = TextAlign.Center, maxLines = 1, shrinkTo = 0.7f) }
            }
        } else {
            if (style == KeyStyle.SYMBOL_AND_WORD) AppIcon(icon, null, size = 18.dp, tint = color)
            AppText(word, style = Type.subheadline.medium(), color = color, align = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun OptionsButton(model: SpectrumModel) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    QuietButton(R.drawable.ic_sliders_horizontal, textOf(R.string.spectrum_options), { isOpen = true })
    if (isOpen) OptionsSheet(model) { isOpen = false }
}

@Composable
private fun OptionsSheet(model: SpectrumModel, onClose: () -> Unit) = AppSheet(textOf(R.string.spectrum_options), onClose) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    Group(textOf(R.string.spectrum_averaging)) { title ->
        Segments(title, model.isSlow, listOf(false, true), {
            if (it) textOf(R.string.spectrum_averaging_slow, fmt.seconds(1.0, 0)) else textOf(R.string.spectrum_averaging_fast, fmt.seconds(0.125, 3))
        }) { model.isSlow = it }
    }
    if (model.mode == SpectrumMode.SPECTRUM) {
        Group(textOf(R.string.spectrum_tilt)) { title ->
            Segments(title, model.isTilted, listOf(false, true), {
                if (it) textOf(R.string.spectrum_tilt_per_octave, fmt.db(3.0, 0)) else textOf(R.string.spectrum_tilt_none)
            }) { model.isTilted = it }
        }
    }
    val gain = fmt.join(fmt.signed(model.gain, 0), textOf(R.string.app_unit_d_b))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
        Heading(textOf(R.string.spectrum_sensitivity), Modifier.weight(1f))
        AppText(gain, style = Type.body.copy(fontFeatureSettings = "tnum"), color = palette.secondary)
        StepButtons(textOf(R.string.spectrum_sensitivity), gain, canDecrease = model.gain > -12, canIncrease = model.gain < 24) {
            model.gain = (model.gain + 6 * it).coerceIn(-12.0, 24.0)
        }
    }
    Group(textOf(R.string.spectrum_range)) {
        RowGroup {
            for (range in SpectrumRange.entries) {
                val name = if (range == SpectrumRange.AUTOMATIC) textOf(R.string.spectrum_automatic)
                    else textOf(R.string.spectrum_range_from_to, fmt.number(range.bottom), fmt.db(range.top, 0))
                RowButton(name, { model.range = range }, isChosen = model.range == range)
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable (title: String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Heading(title)
    content(title)
}
