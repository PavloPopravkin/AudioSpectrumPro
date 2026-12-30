package com.croscor.audiospectrumpro.spectrum

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.round

/** The answer of the screen: the frequency of the strongest tone or of the cursor, its note and its level. */
@Composable
internal fun SpectrumReadout(model: SpectrumModel, a4: Double, isLargeText: Boolean, modifier: Modifier = Modifier) {
    val reading = model.reading()
    if (isLargeText) {
        Column(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FrequencyReadout(reading, 96.dp, Modifier.weight(1f))
                RemoveCursor(model)
            }
            LevelReadout(model, reading)
            Note(model, reading, a4)
            Source(model, reading)
        }
        return
    }
    Row(modifier, Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
        // The line of such a large letter is much higher than its digits. The row takes only their height.
        FrequencyReadout(reading, 96.dp, Modifier.weight(1.3f).height(84.dp).wrapContentHeight(unbounded = true))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            LevelReadout(model, reading)
            Note(model, reading, a4)
            Source(model, reading)
        }
        RemoveCursor(model)
    }
}

/** One line for the chart that fills the screen. */
@Composable
internal fun CompactReadout(model: SpectrumModel, a4: Double, modifier: Modifier = Modifier) {
    val reading = model.reading()
    Row(modifier, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
        Row(Modifier.weight(1f, fill = false), Arrangement.spacedBy(Space.m)) {
            FrequencyReadout(reading, 44.dp, Modifier.alignByBaseline())
            LevelReadout(model, reading, Modifier.alignByBaseline())
            Box(Modifier.weight(1f, fill = false).alignByBaseline()) { Note(model, reading, a4) }
        }
        RemoveCursor(model)
    }
}

@Composable
private fun FrequencyReadout(reading: SpectrumReading?, size: Dp, modifier: Modifier) {
    val palette = LocalPalette.current
    val parts = reading?.let { LocalFmt.current.hzParts(it.hz) }
    Readout(parts?.first ?: Fmt.NONE, modifier, parts?.second, size, reading?.let { palette.hue(it.hz) } ?: palette.tertiary)
}

/** Moving tenths cannot be read; on a frozen picture they can. */
@Composable
private fun LevelReadout(model: SpectrumModel, reading: SpectrumReading?, modifier: Modifier = Modifier) = Readout(
    reading?.let { LocalFmt.current.number(it.level, if (model.isFrozen) 1 else 0) } ?: Fmt.NONE, modifier, textOf(R.string.app_unit_d_b), 28.dp,
)

/** The difference to the kept curve, or the note, or the edges of the band. */
@Composable
private fun Note(model: SpectrumModel, reading: SpectrumReading?, a4: Double) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    if (reading == null) {
        if (model.mode == SpectrumMode.SCOPE) Line(textOf(R.string.spectrum_no_tone))
    } else if (reading.difference != null) {
        val difference = fmt.join(fmt.signed(reading.difference), textOf(R.string.app_unit_d_b))
        AppText(textOf(R.string.spectrum_to_reference, difference), style = LINE, maxLines = 1, shrinkTo = 0.7f)
    } else if (model.mode == SpectrumMode.BARS) {
        val (low, high) = ThirdOctave.edges(ThirdOctave.index(reading.hz)).let { it.start to it.endInclusive }
        Line("${fmt.axis(threeDigits(low))} ${Fmt.NONE} ${fmt.axis(threeDigits(high))}")
    } else {
        val pitch = Pitch.of(reading.hz, a4) ?: return
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            AppText(pitch.label, Modifier.alignByBaseline(), LINE.semibold(), maxLines = 1)
            Line(textOf(R.string.spectrum_cents, fmt.signed(pitch.cents, 0)), Modifier.alignByBaseline())
        }
    }
}

/** Edges of a band: 141 Hz, 1.12 kHz. */
private fun threeDigits(hz: Double) = if (hz < 1_000) round(hz) else round(hz / 10) * 10

/** What the frequency belongs to. */
@Composable
private fun Source(model: SpectrumModel, reading: SpectrumReading?) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    if (model.summary.isClipping) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_warning_fill, null, size = 14.dp, tint = palette.bad)
            AppText(textOf(R.string.spectrum_clipping), style = SMALL, color = palette.bad, maxLines = 1, shrinkTo = 0.7f)
        }
        return
    }
    if (reading == null) return
    val text = when {
        model.mode == SpectrumMode.SCOPE ->
            "${textOf(R.string.spectrum_period)} ${fmt.join(fmt.number(1_000 / reading.hz, 2), textOf(R.string.spectrum_unit_ms))}"
        reading.isCursor -> textOf(R.string.spectrum_cursor)
        else -> textOf(R.string.spectrum_strongest)
    }
    AppText(text, style = SMALL, color = palette.secondary, maxLines = 1, shrinkTo = 0.7f)
}

@Composable
private fun Line(text: String, modifier: Modifier = Modifier) =
    AppText(text, modifier, LINE, LocalPalette.current.secondary, TextAlign.End, maxLines = 1, shrinkTo = 0.7f)

@Composable
private fun RemoveCursor(model: SpectrumModel) {
    if (model.cursor == null || model.mode == SpectrumMode.SCOPE) return
    val palette = LocalPalette.current
    Box(Modifier.size(Space.touch).clickable(role = Role.Button) { model.cursor = null }, Alignment.Center) {
        Box(Modifier.size(32.dp).background(palette.raised, Space.block), Alignment.Center) {
            AppIcon(R.drawable.ic_x, textOf(R.string.spectrum_remove_cursor), size = 16.dp, tint = palette.secondary)
        }
    }
}

/** Digits of equal width, so that a changing number does not shake. */
private val LINE = Type.body.copy(fontFeatureSettings = "tnum")
private val SMALL = Type.footnote.copy(fontFeatureSettings = "tnum")
