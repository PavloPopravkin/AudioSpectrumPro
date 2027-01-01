package com.croscor.audiospectrumpro.generator

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.ui.Haptics
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalHaptics
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Way along the rim for the whole scale of ten octaves. */
private val LENGTH = 1_150.dp

/**
 * A thumb wheel with the frequencies on its rim, in their colours. It turns under the finger, runs on when it is let go
 * and ticks at every mark it passes. [frequency] is read while drawing, so a turn does not run this composable again.
 */
@Composable
internal fun FrequencyWheel(frequency: () -> Double, a4: Double, modifier: Modifier = Modifier, onChange: (Double) -> Unit) = Instrument {
    val fmt = LocalFmt.current
    val unit = textOf(R.string.app_unit_hz)
    val isCalm = LocalReducedMotion.current
    val haptics = LocalHaptics.current
    val length = with(LocalDensity.current) { LENGTH.toPx() }
    val scope = rememberCoroutineScope()
    val send by rememberUpdatedState(onChange)
    val wheel = remember { Wheel(frequency, scope, haptics) { send(it) } }
    LaunchedEffect(wheel, isCalm) {
        snapshotFlow(frequency).drop(1).collect { wheel.follow(isCalm) }
    }
    WheelFace(
        { wheel.place }, length,
        modifier.fillMaxWidth().height(112.dp)
            .draggable(
                rememberDraggableState { wheel.turn(it / length) },
                Orientation.Horizontal,
                // A wheel that runs stops under the finger.
                startDragImmediately = wheel.isRunning,
                onDragStarted = { wheel.hold() },
                onDragStopped = { velocity -> wheel.letGo(velocity / length, isCalm) },
            )
            .adjustsFrequency(textOf(R.string.generator_frequency), { fmt.spokenHz(it, unit, a4) }, frequency, onChange),
    )
}

/** Where the wheel stands and what moves it: a finger, its momentum, or a new frequency from a button. */
private class Wheel(private val frequency: () -> Double, private val scope: CoroutineScope, private val haptics: Haptics, private val send: (Double) -> Unit) {
    /** On the scale, 0 to 1. */
    var place by mutableDoubleStateOf(FrequencyScale.position(frequency()))
        private set
    var isRunning by mutableStateOf(false)
        private set
    private var isHeld = false
    private var finger = 0.0
    private var motion: Job? = null

    fun hold() {
        stop()
        isHeld = true
        finger = place
    }

    /** The rim goes with the finger: to the right are the lower frequencies that come from the left. */
    fun turn(way: Float) {
        finger -= way
        moveTo(finger)
    }

    /** [velocity] in lengths of the rim per second. */
    fun letGo(velocity: Float, isCalm: Boolean) {
        isHeld = false
        val way = -velocity * 0.25
        if (abs(way) <= 0.01 || isCalm) return
        val start = place
        isRunning = true
        motion = scope.launch {
            // Slows down like a heavy wheel: a third of the way that is left every tenth of a second.
            val began = withFrameNanos { it }
            var part = 0.0
            while (part <= 0.995) {
                part = 1 - exp(-(withFrameNanos { it } - began) * 1e-9 / 0.28)
                moveTo(start + way * part)
            }
            isRunning = false
        }
    }

    /** The frequency is another one. If it came from the wheel itself there is nothing to do. */
    fun follow(isCalm: Boolean) {
        val goal = FrequencyScale.position(frequency())
        // The tolerance is the rounding of the frequency.
        val isMine = abs(goal - place) <= 0.004
        if (isHeld || (isRunning && isMine)) return
        stop()
        if (isCalm || isMine) { place = goal; return }
        val start = place
        motion = scope.launch { animate(0f, 1f, animationSpec = tween(250, easing = EaseOut)) { part, _ -> place = start + (goal - start) * part } }
    }

    private fun stop() {
        motion?.cancel()
        isRunning = false
    }

    private fun moveTo(goal: Double) {
        val old = place
        place = goal.coerceIn(0.0, 1.0)
        send(FrequencyScale.hz(place))
        val from = FrequencyScale.hz(minOf(old, place))
        val to = FrequencyScale.hz(maxOf(old, place))
        if (FrequencyScale.lines.any { it > from && it <= to }) haptics.tick()
    }
}

/** The drawing. The rim is a cylinder seen from the front: marks draw together and fade towards the edges. */
@Composable
private fun WheelFace(place: () -> Double, length: Float, modifier: Modifier) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val measurer = rememberTextMeasurer(LABELS.size)
    val hues = remember(palette) { MARKS.map { palette.hue(it.hz) } }
    val style = Type.subheadline.medium()
    val labels = remember(fmt, measurer, LocalDensity.current) { LABELS.map { measurer.measure(fmt.axis(it), style) } }
    val labelPlaces = remember { DoubleArray(LABELS.size) { FrequencyScale.position(LABELS[it]) } }
    Canvas(modifier) {
        val radius = size.width * 0.52
        val room = labels[0].size.height
        val baseline = size.height - room - 9.dp.toPx()
        val now = place()
        for (i in MARKS.indices) {
            val mark = MARKS[i]
            val angle = (mark.place - now) * length / radius
            if (abs(angle) >= PI / 2) continue
            val near = cos(angle)
            val x = (size.width / 2 + radius * sin(angle)).toFloat()
            drawLine(
                hues[i], Offset(x, baseline), Offset(x, baseline * (if (mark.isMajor) 0.22f else 0.58f)),
                strokeWidth = ((if (mark.isMajor) 4.dp else 2.dp).toPx() * maxOf(0.35, near)).toFloat(),
                alpha = (near.pow(1.3) * (if (mark.isMajor) 1.0 else 0.6)).toFloat(),
            )
        }
        for (i in labels.indices) {
            val angle = (labelPlaces[i] - now) * length / radius
            if (abs(angle) >= PI / 2) continue
            val near = cos(angle)
            if (near <= 0.35) continue
            val x = size.width / 2 + radius * sin(angle) - labels[i].size.width / 2
            drawText(labels[i], palette.secondary, Offset(x.toFloat(), size.height - room), near.toFloat())
        }
        val top = Offset(size.width / 2, 0f)
        val bottom = Offset(size.width / 2, baseline + 4.dp.toPx())
        drawLine(palette.background, top, bottom, 9.dp.toPx())
        drawLine(palette.ink, top, bottom, 3.dp.toPx())
    }
}

private class Mark(val hz: Double, val isMajor: Boolean) { val place = FrequencyScale.position(hz) }

private val MARKS = buildList {
    // Fine marks where there is room, fewer where the scale draws together.
    val steps = (10 until 20) + (20 until 50 step 2) + (50 until 100 step 5)
    for (decade in listOf(10.0, 100.0, 1_000.0, 10_000.0)) for (step in steps) {
        val hz = decade * step / 10
        if (hz in FrequencyScale.LOW..FrequencyScale.HIGH) add(Mark(hz, step % 10 == 0))
    }
}
private val LABELS = listOf(FrequencyScale.LOW) + FrequencyScale.labels + FrequencyScale.HIGH
