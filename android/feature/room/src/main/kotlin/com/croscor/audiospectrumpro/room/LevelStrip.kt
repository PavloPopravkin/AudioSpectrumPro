package com.croscor.audiospectrumpro.room

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.room.RoomMeasurement.Method
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Palette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf
import kotlinx.coroutines.delay
import kotlin.math.max

/**
 * The sound of a measurement as a row of bars. During a sweep time is frequency, so the row is also a frequency axis and
 * takes its colours; what comes after it is the room alone and stays neutral.
 */
@Composable
internal fun LevelStrip(trace: LiveBox<LevelTrace>, sweep: ExponentialSweep, method: Method, isRunning: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val fmt = LocalFmt.current
    val measurer = rememberTextMeasurer()
    val caption = Type.caption.copy(color = palette.secondary)
    val loudEnough = textOf(R.string.room_loud_enough)
    val clapLabel = remember(loudEnough, caption, density) { measurer.measure(loudEnough, caption, maxLines = 1) }
    val names = listOf(125.0, 500.0, 2_000.0, 8_000.0).map { it to bandName(it) }
    val axis = remember(names, sweep, caption, density) { names.map { (hz, name) -> AxisName(sweep.timeOf(hz), measurer.measure(name, caption, maxLines = 1)) } }
    val painter = remember(palette, sweep, density) { StripPainter(palette, sweep, density) }

    // The frequency of this moment: a text is too slow to lay out for every frame, and nobody reads it that fast.
    var tone by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(isRunning, method, sweep, palette, density) {
        tone = null
        while (isRunning && method == Method.SWEEP) {
            val now = trace.value.sweepTime
            val hz = sweep.frequencyAt(now)
            tone = if (now >= 0 && now < sweep.duration) {
                measurer.measure(fmt.hz(hz), Type.footnote.semibold().copy(color = palette.hue(hz), fontFeatureSettings = "tnum"), maxLines = 1)
            } else null
            delay(120)
        }
    }

    LiveCanvas(modifier.clearAndSetSemantics {}, isRunning) {
        with(painter) { if (method == Method.SWEEP) sweep(trace.value, isRunning, axis, tone) else clap(trace.value, clapLabel) }
    }
}

private class AxisName(val time: Double, val text: TextLayoutResult)

/** Draws 60 times a second and makes no objects while it does. */
private class StripPainter(private val palette: Palette, private val sweep: ExponentialSweep, density: Density) {
    private val bar = with(density) { 4.dp.toPx() }
    private val pitch = with(density) { 7.dp.toPx() }
    private val gap = with(density) { 8.dp.toPx() }
    private val line = with(density) { 1.dp.toPx() }
    /** Free above and below the bars, for the words. */
    private val labels = with(density) { 26.dp.toPx() * max(1f, fontScale) }
    private val dash = PathEffect.dashPathEffect(floatArrayOf(4 * line, 4 * line))
    private val total = sweep.duration + SweepTake.TAIL
    /** One for every bar, made again only for another width. */
    private var colors = emptyArray<Color>()

    fun DrawScope.sweep(trace: LevelTrace, isRunning: Boolean, axis: List<AxisName>, tone: TextLayoutResult?) {
        val count = max(1, (size.width / pitch).toInt())
        val slot = total / count
        if (colors.size != count) {
            colors = Array(count) { if (it * slot < sweep.duration) palette.hue(sweep.frequencyAt(it * slot)) else palette.secondary }
        }
        val now = if (isRunning) trace.sweepTime else Double.NaN       // no comparison with NaN is true
        for (index in 0 until count) {
            val start = index * slot
            val isPast = start < now
            val height = if (isPast) height(trace, (start / LevelMeter.BLOCK).toInt(), ((start + slot) / LevelMeter.BLOCK).toInt()) else bar
            bar(index * pitch, height, colors[index], if (isPast) 1f else 0.4f)
        }
        val width = count * pitch
        if (now < sweep.duration) {
            if (tone == null) return
            val half = tone.size.width / 2f
            val x = (now / total).toFloat() * width
            drawText(tone, topLeft = Offset(x.coerceIn(half, max(half, size.width - half)) - half, (labels - tone.size.height) / 2))
        } else if (now.isNaN()) {
            var free = 0f
            for (index in axis.indices) {
                val x = (axis[index].time / total).toFloat() * width
                if (x < free) continue      // large letters leave room for fewer names
                drawText(axis[index].text, topLeft = Offset(x, size.height / 2 + 1.75f * gap))
                free = x + axis[index].text.size.width + gap
            }
        }
    }

    /** The last seconds run from right to left; two dashed lines show how loud a clap has to be. */
    fun DrawScope.clap(trace: LevelTrace, label: TextLayoutResult) {
        val end = trace.dropped + trace.levels.size
        val shift = (end % BLOCKS) / BLOCKS.toFloat() * pitch
        // A new bar comes in from outside of the edge.
        clipRect {
            for (step in 0..(size.width / pitch).toInt() + 1) {
                val from = (end / BLOCKS - step) * BLOCKS - trace.dropped
                val isHeard = from + BLOCKS > 0 && from < trace.levels.size
                bar(size.width - bar - step * pitch - shift + pitch, if (isHeard) height(trace, from, from + BLOCKS) else bar,
                    if (isHeard) palette.ink else palette.tertiary, if (isHeard) 1f else 0.4f)
            }
        }
        val middle = size.height / 2
        val reach = ClapTake.RISE / SPAN * (size.height - 2 * labels) / 2
        drawLine(palette.secondary, Offset(0f, middle - reach), Offset(size.width, middle - reach), line, pathEffect = dash)
        drawLine(palette.secondary, Offset(0f, middle + reach), Offset(size.width, middle + reach), line, pathEffect = dash)
        drawText(label, topLeft = Offset(0f, middle - reach - gap / 2 - label.size.height))
    }

    private fun DrawScope.bar(x: Float, height: Float, color: Color, alpha: Float) =
        drawRect(color, Offset(x, (size.height - height) / 2), Size(bar, height), alpha)

    /** Of the loudest level in the blocks [from] until [to]. */
    private fun DrawScope.height(trace: LevelTrace, from: Int, to: Int): Float {
        var loudest = LevelMeter.SILENCE
        for (index in max(0, from) until minOf(to, trace.levels.size)) loudest = max(loudest, trace.levels[index])
        val share = ((loudest - trace.background) / SPAN).coerceIn(0f, 1f)
        return max(bar, share * (size.height - 2 * labels))
    }

    private companion object {
        /** Level above the quiet room that fills the height, dB. */
        const val SPAN = 55f
        /** Levels in one bar of the clap. */
        const val BLOCKS = 8
    }
}
