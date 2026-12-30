package com.croscor.audiospectrumpro.tuner

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.CappedText
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf

/**
 * The strings of the instrument. The one that is heard lights up in the colour of its frequency; a tap plays the note and
 * keeps the tuner on it.
 */
@Composable
internal fun StringButtons(model: TunerModel, isLargeAndNarrow: Boolean) = Instrument {
    val strings = model.strings
    // Large targets matter more than one row: six strings stand three by three, as the pegs of a guitar do.
    val columns = if (isLargeAndNarrow) 2 else if (strings.size <= 5) strings.size else (strings.size + 1) / 2
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for (row in strings.indices.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
                for (index in row) StringButton(model, strings[index], index, strings.size, Modifier.weight(1f))
                if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
            }
        }
    }
}

@Composable
private fun StringButton(model: TunerModel, note: Int, index: Int, count: Int, modifier: Modifier) {
    val palette = LocalPalette.current
    val isLit = model.lit == note
    val isLocked = model.locked == note
    val isTuned = index in model.tuned
    val ink = if (isLit) palette.onAccent else palette.ink
    val label = NoteName.label(note, model.usesFlats)
    Box(
        modifier.noteKey(model, note, isLit, palette.raised, textOf(R.string.tuner_string_label, Tuning.number(index, count), label), isTuned)
            .defaultMinSize(minHeight = 64.dp),
        Alignment.Center,
    ) {
        Row(Modifier.padding(horizontal = Space.xs)) {
            AppText(NoteName.letter(note, model.usesFlats), Modifier.alignByBaseline(),
                Type.title2.copy(fontSize = 28.sp, lineHeight = 34.sp, fontFamily = Type.condensed), ink, maxLines = 1)
            AppText(LocalFmt.current.number(NoteName.octave(note).toDouble()), Modifier.alignByBaseline().padding(start = 2.dp).alpha(0.75f),
                Type.body.copy(fontWeight = FontWeight.Medium), ink, maxLines = 1)
        }
        if (isLocked || isTuned) {
            AppIcon(if (isLocked) R.drawable.ic_lock_simple_fill else R.drawable.ic_check, null, Modifier.align(Alignment.TopEnd).padding(Space.s), 14.dp,
                if (isLit) palette.onAccent else if (isLocked) palette.accent else palette.good)
        }
    }
}

/** One octave of a piano for the chromatic mode. It follows the note that is heard. */
@Composable
internal fun NoteKeyboard(model: TunerModel) = Instrument {
    var octave by rememberSaveable { mutableIntStateOf(4) }
    val target = model.reading?.target
    LaunchedEffect(target) {
        if (target != null && model.locked == null) octave = NoteName.octave(target).coerceIn(OCTAVES)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuietButton(R.drawable.ic_caret_left, textOf(R.string.tuner_octave_down), { octave-- }, isEnabled = octave > OCTAVES.first)
            AppText(textOf(R.string.tuner_octave, octave), Modifier.weight(1f), Type.subheadline, LocalPalette.current.secondary, TextAlign.Center)
            QuietButton(R.drawable.ic_caret_right, textOf(R.string.tuner_octave_up), { octave++ }, isEnabled = octave < OCTAVES.last)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(150.dp)) {
            val gap = 4.dp
            val width = (maxWidth + gap) / 7
            val first = (octave + 1) * 12
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (semitone in WHITE) PianoKey(model, first + semitone, false, Modifier.weight(1f).fillMaxHeight())
            }
            for ((semitone, place) in BLACK) {
                PianoKey(model, first + semitone, true, Modifier.offset(x = width * (place - 0.34f) - gap / 2).size(width * 0.68f, maxHeight * 0.58f))
            }
        }
    }
}

private val OCTAVES = 1..7
private val WHITE = intArrayOf(0, 2, 4, 5, 7, 9, 11)
/** Semitone and the white key it stands behind. */
private val BLACK = listOf(1 to 1, 3 to 2, 6 to 4, 8 to 5, 10 to 6)

@Composable
private fun PianoKey(model: TunerModel, note: Int, isBlack: Boolean, modifier: Modifier) {
    val palette = LocalPalette.current
    val isLit = model.lit == note
    val isLocked = model.locked == note
    val color = if (isLit) palette.onAccent else if (isLocked) palette.accent else palette.secondary
    Column(
        modifier.noteKey(model, note, isLit, if (isBlack) palette.background else palette.raised, NoteName.label(note)).padding(bottom = Space.m),
        Arrangement.spacedBy(Space.xs, Alignment.Bottom), Alignment.CenterHorizontally,
    ) {
        if (isLocked) AppIcon(R.drawable.ic_lock_simple_fill, null, size = 14.dp, tint = color)
        if (!isBlack) CappedText { AppText(NoteName.letter(note), style = Type.headline.semibold(), color = color, maxLines = 1) }
    }
}

/** The ground of a key that lights up in the colour of its note, and what a tap on it does. */
@Composable
private fun Modifier.noteKey(model: TunerModel, note: Int, isLit: Boolean, ground: Color, label: String, isTuned: Boolean = false): Modifier {
    val palette = LocalPalette.current
    val color by animateColorAsState(if (isLit) palette.hue(model.frequency(note)) else ground,
        if (LocalReducedMotion.current) snap() else tween(180), label = "key")
    val isLocked = model.locked == note
    val state = listOfNotNull(if (isLocked) textOf(R.string.tuner_locked) else null, if (isTuned) textOf(R.string.tuner_in_tune) else null)
    return clip(Space.block).background(color).clickable(onClickLabel = textOf(R.string.tuner_string_hint), role = Role.Button) { model.tap(note) }.clearAndSetSemantics {
        contentDescription = label
        stateDescription = state.joinToString(", ")
        selected = isLocked
    }
}
