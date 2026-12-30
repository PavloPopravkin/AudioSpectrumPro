package com.croscor.audiospectrumpro.spectrum

import androidx.annotation.StringRes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.QuietKey
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf

private val SoundRegion.label
    @StringRes get() = when (this) {
        SoundRegion.RUMBLE -> R.string.spectrum_region_rumble
        SoundRegion.BOOM -> R.string.spectrum_region_boom
        SoundRegion.MUD -> R.string.spectrum_region_mud
        SoundRegion.BOX -> R.string.spectrum_region_box
        SoundRegion.NOSE -> R.string.spectrum_region_nose
        SoundRegion.HARSH -> R.string.spectrum_region_harsh
        SoundRegion.SIBILANCE -> R.string.spectrum_region_sibilance
        SoundRegion.HISS -> R.string.spectrum_region_hiss
    }

private val SoundRegion.text
    @StringRes get() = when (this) {
        SoundRegion.RUMBLE -> R.string.spectrum_text_rumble
        SoundRegion.BOOM -> R.string.spectrum_text_boom
        SoundRegion.MUD -> R.string.spectrum_text_mud
        SoundRegion.BOX -> R.string.spectrum_text_box
        SoundRegion.NOSE -> R.string.spectrum_text_nose
        SoundRegion.HARSH -> R.string.spectrum_text_harsh
        SoundRegion.SIBILANCE -> R.string.spectrum_text_sibilance
        SoundRegion.HISS -> R.string.spectrum_text_hiss
    }

private val WORD = Type.subheadline.medium().copy(fontFeatureSettings = "tnum")
private val VALUE = Type.body.copy(fontFeatureSettings = "tnum")

/** One line of keys under the chart. It keeps its height, so nothing moves when advice comes or goes. */
@Composable
internal fun AdviceStrip(model: SpectrumModel, modifier: Modifier = Modifier) {
    val summary = model.summary
    LazyRow(
        modifier.fillMaxWidth().defaultMinSize(minHeight = Space.touch), contentPadding = PaddingValues(horizontal = Space.edge),
        horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically,
    ) {
        item("open") { QuietButton(textOf(R.string.spectrum_advice), model::openAdvice, icon = R.drawable.ic_ear) }
        summary.feedback?.let { hz -> item("feedback") { FeedbackKey(hz, softly()) { model.show(hz) } } }
        items(summary.advice, { it.id }) { AdviceKey(it, model.isShown(it.hz), softly()) { model.show(it.hz) } }
        if (summary.advice.isEmpty() && summary.feedback == null) {
            item("none") {
                AppText(textOf(R.string.spectrum_advice_none), softly().padding(start = Space.xs), Type.subheadline, LocalPalette.current.secondary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun LazyItemScope.softly(): Modifier = if (LocalReducedMotion.current) Modifier else Modifier.animateItem(tween(200), snap(), tween(200))

@Composable
internal fun FeedbackKey(hz: Double, modifier: Modifier = Modifier, onClick: () -> Unit) = QuietKey(onClick, modifier) { color ->
    AppIcon(R.drawable.ic_warning_fill, null, size = 18.dp, tint = LocalPalette.current.warning)
    AppText(textOf(R.string.spectrum_feedback, LocalFmt.current.hz(hz)), style = WORD, color = color, maxLines = 1)
}

@Composable
private fun AdviceKey(advice: Advice, isChosen: Boolean, modifier: Modifier, onClick: () -> Unit) = QuietKey(onClick, modifier, isChosen) { color ->
    HueMark(advice.hz)
    AppText(LocalFmt.current.hz(advice.hz), style = WORD, color = color, maxLines = 1)
    AppText(textOf(advice.region.label), style = WORD, color = if (isChosen) color.copy(alpha = 0.75f) else LocalPalette.current.secondary, maxLines = 1)
}

@Composable
private fun HueMark(hz: Double) = Box(Modifier.size(9.dp).background(LocalPalette.current.hue(hz)))

/** The full list with explanations: in a sheet, and beside the chart where there is room. */
@Composable
internal fun AdviceDetails(model: SpectrumModel, onChoose: (Double) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
    val summary = model.summary
    summary.feedback?.let { Notice(textOf(R.string.spectrum_feedback_text, LocalFmt.current.hz(it)), tone = Tone.WARNING) }
    if (summary.advice.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Heading(textOf(R.string.spectrum_advice_none))
            AppText(textOf(R.string.spectrum_advice_none_text), style = Type.subheadline, color = LocalPalette.current.secondary)
        }
    }
    for (advice in summary.advice) AdviceRow(advice) { onChoose(advice.hz) }
    Notice(textOf(R.string.spectrum_advice_note))
}

@Composable
private fun AdviceRow(advice: Advice, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), Arrangement.spacedBy(Space.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            val (number, unit) = fmt.hzParts(advice.hz)
            Readout(number, Modifier.alignByBaseline(), unit, 28.dp, palette.hue(advice.hz))
            AppText(textOf(R.string.spectrum_advice_excess, fmt.db(advice.excess, 0)), Modifier.weight(1f).alignByBaseline(),
                Type.footnote, palette.secondary, TextAlign.End)
        }
        AppText(textOf(R.string.spectrum_advice_try, fmt.db(-advice.cut), fmt.hz(advice.hz), fmt.number(advice.q, 1)), style = Type.headline)
        AppText(textOf(advice.region.text), style = Type.subheadline, color = palette.secondary)
    }
}

@Composable
internal fun AdviceSheet(model: SpectrumModel) = AppSheet(textOf(R.string.spectrum_advice), { model.isAdviceOpen = false }) {
    AdviceDetails(model) {
        model.show(it)
        model.isAdviceOpen = false
    }
}

/** The strongest tones as a table, strongest first. Without [onChoose] it is only to be read. */
@Composable
internal fun PeakTable(peaks: List<SpectrumPeak>, gain: Double, a4: Double, onChoose: ((Double) -> Unit)? = null) = Column {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    if (peaks.isEmpty()) AppText(textOf(R.string.spectrum_peaks_none), style = Type.subheadline, color = palette.secondary)
    for (peak in peaks) {
        val row = if (onChoose == null) Modifier.semantics(mergeDescendants = true) {}.defaultMinSize(minHeight = 26.dp)
            else Modifier.clickable(role = Role.Button) { onChoose(peak.hz) }.defaultMinSize(minHeight = Space.touch)
        Row(row.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            HueMark(peak.hz)
            AppText(fmt.hz(peak.hz), style = VALUE.semibold(), maxLines = 1)
            AppText(Pitch.of(peak.hz, a4)?.label.orEmpty(), Modifier.weight(1f), VALUE, palette.secondary, maxLines = 1)
            AppText(fmt.db(peak.level + gain, 0), style = VALUE, maxLines = 1)
        }
    }
}
