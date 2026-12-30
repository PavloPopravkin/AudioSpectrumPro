package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold

/** A level over time, oldest first. Numbers and not objects: the chart asks for all of them in every drawing. */
internal abstract class Curve(val bottom: Int, val step: Int, val highestTop: Int) {
    /** Takes the newest measurement. Called at the start of a drawing, so that only the drawing follows it. */
    abstract fun update()
    abstract val size: Int

    /** The upper end of the scale now, [highestTop] or less. */
    open val top: Int get() = highestTop

    /** NaN = nothing was measured. */
    abstract fun line(index: Int): Double

    /** The soft band around the line. Without extremes it reaches from the line to the ground. */
    open fun low(index: Int): Double = bottom.toDouble()
    open fun high(index: Int): Double = line(index)
}

/**
 * One line, a soft band around it, few grid lines with their values.
 *
 * [places] is the number of points from edge to edge: fewer stand at the right end, where new ones come in. Null = as
 * many as there are. [spoken] is the chart in words, for TalkBack.
 */
@Composable
internal fun LevelChart(
    curve: Curve, leading: String, trailing: String, spoken: () -> String, modifier: Modifier = Modifier,
    places: Int? = null, target: Int? = null, minHeight: Dp = 76.dp,
) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = Type.caption.copy(fontFamily = Type.condensed)
    val labels = remember(curve.bottom, curve.step, curve.highestTop, fmt, density) {
        (curve.bottom..curve.highestTop step curve.step).map { measurer.measure(fmt.number(it.toDouble()), style, density = density) }
    }
    val targetLabel = remember(target, fmt, density) { target?.let { measurer.measure(fmt.number(it.toDouble()), style.semibold(), density = density) } }
    val line = remember { Path() }
    val area = remember { Path() }
    val dashes = remember(density) { with(density) { Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))) } }
    val stroke = remember(density) { Stroke(with(density) { 1.5.dp.toPx() }, join = StrokeJoin.Round) }
    // Room for the values of the grid lines, so that the curve never runs through them.
    val gutter = with(density) { labels.maxOf { it.size.width }.toDp() } + 6.dp

    Instrument {
        FillingColumn(Space.xs, modifier.clearAndSetSemantics { contentDescription = spoken() }) {
            Canvas(Modifier.fillsPage().fillMaxWidth().asHighAsAllowed(minHeight * density.fontScale.coerceAtLeast(1f))) {
                curve.update()
                val plot = Plot(gutter.toPx(), labels[0].size.height / 2f, size, curve.bottom, curve.top)
                for (index in labels.indices) drawGridLine(plot, curve.bottom + index * curve.step, labels[index], palette.grid, palette.tertiary)
                val count = maxOf(places ?: curve.size, 2)
                var index = 0
                while (index < curve.size) {
                    if (curve.line(index).isNaN()) { index++; continue }
                    index = trace(curve, index, plot, count - curve.size, count, line, area)
                    drawPath(area, palette.ink, alpha = 0.14f)
                    drawPath(line, palette.ink, style = stroke)
                }
                if (target != null && targetLabel != null) {
                    val y = plot.y(target.toDouble())
                    // A path: Android 8 draws a line without its dashes.
                    line.rewind()
                    line.moveTo(plot.left, y)
                    line.lineTo(size.width, y)
                    drawPath(line, palette.secondary, style = dashes)
                    drawText(targetLabel, palette.ink, Offset(size.width - targetLabel.size.width, y - 2.dp.toPx() - targetLabel.size.height))
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = gutter)) {
                AppText(leading, Modifier.weight(1f), Type.caption, palette.secondary)
                AppText(trailing, Modifier.weight(1f), Type.caption, palette.secondary, TextAlign.End)
            }
        }
    }
}

/** A canvas has no height of its own: it gets the least that is asked of it, or [least]. */
private fun Modifier.asHighAsAllowed(least: Dp) = layout { measurable, constraints ->
    val height = maxOf(constraints.minHeight, least.roundToPx())
    val drawing = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(drawing.width, height) { drawing.place(0, 0) }
}

/** Where things are in the drawing. Half a line of text stays free above and below, for the values of the outer lines. */
private class Plot(val left: Float, private val margin: Float, size: Size, private val bottom: Int, private val top: Int) {
    val right = size.width
    val ground = size.height - margin

    fun y(level: Double) = margin + (ground - margin) * (1 - ((level - bottom) / (top - bottom)).coerceIn(0.0, 1.0)).toFloat()
    fun x(place: Int, count: Int) = left + place.toFloat() / (count - 1) * (right - left)
    fun shows(level: Int) = level <= top
}

private fun DrawScope.drawGridLine(plot: Plot, level: Int, label: TextLayoutResult, grid: Color, text: Color) {
    if (!plot.shows(level)) return
    val y = plot.y(level.toDouble())
    drawRect(grid, Offset(plot.left, y), Size(plot.right - plot.left, 1.dp.toPx()))
    drawText(label, text, Offset(plot.left - 6.dp.toPx() - label.size.width, y - label.size.height / 2f))
}

/** Writes the stretch without a hole that begins at [start] into the paths. Gives back where it ends. */
private fun trace(curve: Curve, start: Int, plot: Plot, shift: Int, count: Int, line: Path, area: Path): Int {
    line.rewind()
    area.rewind()
    var end = start
    while (end < curve.size && !curve.line(end).isNaN()) {
        val x = plot.x(shift + end, count)
        val y = plot.y(curve.line(end))
        if (end == start) line.moveTo(x, y) else line.lineTo(x, y)
        val high = plot.y(curve.high(end))
        if (end == start) area.moveTo(x, high) else area.lineTo(x, high)
        end++
    }
    for (index in end - 1 downTo start) area.lineTo(plot.x(shift + index, count), plot.y(curve.low(index)))
    area.close()
    return end
}
