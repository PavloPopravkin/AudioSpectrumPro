package com.croscor.audiospectrumpro.tuner

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * The dial, the note under it and the verdict in words.
 * [isShort]: on a small phone the strings matter more than the size of the note; on its side it has no room for a large one.
 * [isLargeAndNarrow]: the text is so large that the numbers do not fit beside the note.
 */
@Composable
internal fun TunerReadout(model: TunerModel, isShort: Boolean, isLargeAndNarrow: Boolean) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val width = maxWidth
    // A larger screen is read from further away.
    val scale = if (isShort) 0.75f else maxOf(1f, width / 420.dp)
    val verdict = verdict(model)
    val label = textOf(R.string.tuner_dial)
    val spoken = onceASecond(spoken(model, verdict.text))
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label; stateDescription = spoken }) {
            TunerDial(model.live, Modifier.fillMaxWidth().height(width * 0.27f + 40.dp))
            Note(model, scale, isLargeAndNarrow, Modifier.padding(top = width * 0.235f))
        }
        VerdictLine(model, verdict)
        if (isLargeAndNarrow) {
            Cents(model, 34.dp * scale)
            Frequency(model, 34.dp * scale)
        }
    }
}

/** The note between its two numbers, so that the eye finds everything in one place. */
@Composable
private fun Note(model: TunerModel, scale: Float, isAlone: Boolean, modifier: Modifier) = Instrument {
    val palette = LocalPalette.current
    val reading = model.reading
    val target = reading?.target ?: model.playing ?: model.locked
    val color = if (reading == null) palette.tertiary else if (reading.isClose) palette.good else palette.ink
    Row(modifier.fillMaxWidth().alpha(if (reading?.isHeld == true) 0.55f else 1f), Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally)) {
        if (!isAlone) Box(Modifier.weight(1f).alignByBaseline()) { Cents(model, 34.dp * scale) }
        Readout(
            if (target == null) Fmt.NONE else NoteName.letter(target, model.usesFlats), Modifier.alignByBaseline(),
            target?.let { LocalFmt.current.number(NoteName.octave(it).toDouble()) }, 128.dp * scale, color,
        )
        if (!isAlone) Box(Modifier.weight(1f).alignByBaseline(), Alignment.TopEnd) { Frequency(model, 34.dp * scale) }
    }
}

@Composable
private fun Cents(model: TunerModel, size: Dp) {
    val reading = model.reading
    Readout(if (reading == null) " " else LocalFmt.current.signed(reading.cents, 0), unit = if (reading == null) null else textOf(R.string.tuner_cents), size = size)
}

@Composable
private fun Frequency(model: TunerModel, size: Dp) {
    val reading = model.reading
    Readout(if (reading == null) " " else LocalFmt.current.number(reading.frequency, 1), unit = if (reading == null) null else textOf(R.string.app_unit_hz), size = size)
}

private class Verdict(val text: String, @param:DrawableRes val icon: Int)

/** The arrow shows where the pitch has to go. */
@Composable
private fun verdict(model: TunerModel): Verdict {
    val reading = model.reading
    val playing = model.playing
    val locked = model.locked
    return when {
        reading != null && reading.isClose -> Verdict(textOf(if (model.isAllTuned) R.string.tuner_all_in_tune else R.string.tuner_in_tune), R.drawable.ic_check_circle_fill)
        reading != null && reading.cents < 0 -> Verdict(textOf(R.string.tuner_flat), R.drawable.ic_arrow_up)
        reading != null -> Verdict(textOf(R.string.tuner_sharp), R.drawable.ic_arrow_down)
        playing != null -> Verdict(textOf(R.string.tuner_listen_to, NoteName.label(playing, model.usesFlats)), R.drawable.ic_speaker_high_fill)
        locked != null -> Verdict(textOf(R.string.tuner_play_string, NoteName.label(locked, model.usesFlats)), R.drawable.ic_ear)
        else -> Verdict(textOf(R.string.tuner_play_note), R.drawable.ic_ear)
    }
}

@Composable
private fun VerdictLine(model: TunerModel, verdict: Verdict) {
    val palette = LocalPalette.current
    val reading = model.reading
    val color = if (reading == null) palette.secondary else if (reading.isClose) palette.good else palette.warning
    Row(
        Modifier.heightIn(min = 44.dp).alpha(if (reading?.isHeld == true) 0.55f else 1f)
            // The hands are on the instrument: TalkBack tells by itself when the string is done.
            .semantics(mergeDescendants = true) { if (reading?.isInTune == true) liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(Space.s), Alignment.CenterVertically,
    ) {
        AppIcon(verdict.icon, null, size = 28.dp, tint = color)
        AppText(verdict.text, Modifier.weight(1f, fill = false), Type.title2.copy(fontSize = 28.sp, lineHeight = 34.sp), color, TextAlign.Center, maxLines = 2, shrinkTo = 0.6f)
    }
}

@Composable
private fun spoken(model: TunerModel, verdict: String): String {
    val reading = model.reading ?: return verdict
    return textOf(R.string.tuner_spoken_reading, NoteName.label(reading.target, model.usesFlats), LocalFmt.current.number(abs(reading.cents)), verdict)
}

/** TalkBack reads every change of what it stands on. */
@Composable
private fun onceASecond(text: String): String {
    val newest by rememberUpdatedState(text)
    var calm by remember { mutableStateOf(text) }
    LaunchedEffect(Unit) { while (true) { calm = newest; delay(1_000) } }
    return calm
}
