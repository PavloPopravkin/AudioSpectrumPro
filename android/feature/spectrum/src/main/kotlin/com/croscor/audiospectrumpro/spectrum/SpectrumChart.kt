package com.croscor.audiospectrumpro.spectrum

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.Haptics
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.abs
import kotlin.math.roundToInt

/** How near a peak has to be to catch the cursor, and a tap to the cursor to remove it. */
private val REACH = 12.dp

/** The live chart: draws at the rate of the screen, follows the finger and speaks to TalkBack. */
@Composable
internal fun SpectrumChart(model: SpectrumModel, a4: Double, modifier: Modifier = Modifier, topInset: Dp = 0.dp) {
    val painter = rememberPainter(a4)
    val look by remember(model) { derivedStateOf { model.look } }
    val isStill = LocalReducedMotion.current
    val haptics = LocalHaptics.current
    val title = textOf(model.mode.title)
    val spoken = spoken(model.spoken, a4)
    LiveCanvas(
        modifier.pointerInput(model, model.mode) { if (model.mode != SpectrumMode.SCOPE) followFinger(model, haptics) }.semantics {
            contentDescription = title
            stateDescription = spoken
            // The wave of the scope has no cursor, so TalkBack must not offer to move one.
            if (model.mode != SpectrumMode.SCOPE) {
                val band = ThirdOctave.index(model.cursor ?: model.spoken?.hz ?: 1_000.0)
                val last = ThirdOctave.COUNT - 1
                progressBarRangeInfo = ProgressBarRangeInfo(band.toFloat(), 0f..last.toFloat(), last - 1)
                setProgress { goal ->
                    model.cursor = ThirdOctave.nominal(goal.roundToInt().coerceIn(0, last))
                    true
                }
            }
        },
        isRunning = !model.isFrozen,
    ) {
        val frame = model.frame.value
        with(painter) { draw(frame, look, if (isStill || look.labels.isNotEmpty()) 1f else growth(frame.began), topInset) }
    }
}

/** The first moment: the picture rises from the baseline, fast first and then softly. */
private fun growth(began: Long): Float {
    if (began == 0L) return 1f
    val rest = 1 - ((System.nanoTime() - began) / 0.55e9f).coerceIn(0f, 1f)
    return 1 - rest * rest * rest
}

@Composable
private fun spoken(reading: SpectrumReading?, a4: Double): String {
    if (reading == null) return textOf(R.string.spectrum_spoken_nothing)
    val fmt = LocalFmt.current
    return textOf(if (reading.isCursor) R.string.spectrum_spoken_cursor else R.string.spectrum_spoken_strongest,
        fmt.hz(reading.hz), Pitch.of(reading.hz, a4)?.label.orEmpty(), fmt.db(reading.level, 0))
}

/**
 * The cursor is where the finger is, from the first touch on. If the touch turns out to be something else, a page that
 * scrolls or the way back to the last app, the cursor returns to where it was.
 */
private suspend fun PointerInputScope.followFinger(model: SpectrumModel, haptics: Haptics) = awaitEachGesture {
    val reach = REACH.toPx()
    fun place(hz: Double) = size.width * model.mode.position(hz).toFloat()
    fun move(x: Float) {
        val near = if (model.mode == SpectrumMode.SPECTRUM) model.summary.peaks.minByOrNull { abs(place(it.hz) - x) } else null
        val hz = near?.hz?.takeIf { abs(place(it) - x) < reach } ?: model.mode.hz(x.toDouble() / size.width)
        val old = model.cursor
        if (hz == old) return
        if (old != null && ThirdOctave.index(old) != ThirdOctave.index(hz)) haptics.tick()
        model.cursor = hz
    }

    val down = awaitFirstDown()
    val old = model.cursor
    val isOnCursor = old != null && abs(place(old) - down.position.x) < reach
    var isTap = true
    var isMine = false
    move(down.position.x)
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        if (change == null || change.isConsumed) {
            model.cursor = old
            break
        }
        val way = change.position - down.position
        if (way.getDistance() > viewConfiguration.touchSlop) isTap = false
        if (change.changedToUp()) {
            if (isTap && isOnCursor) model.cursor = null
            break
        }
        if (abs(way.x) > viewConfiguration.touchSlop) isMine = true
        move(change.position.x)
        if (isMine) {
            change.consume()
        } else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) {
            model.cursor = old
            break
        }
    }
}
