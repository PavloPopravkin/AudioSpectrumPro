package com.croscor.audiospectrumpro.room

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.max

/** The name of an octave band: 500 Hz, 2 kHz. */
@Composable
internal fun bandName(hz: Double): String {
    val fmt = LocalFmt.current
    return if (hz < 1_000) fmt.hz(hz) else fmt.join(fmt.number(hz / 1_000), textOf(R.string.app_unit_k_hz))
}

private class BandRow(val hz: Double, val band: BandDecay?, val other: BandDecay?)

/**
 * Reverberation time of every octave band, in the colours of the frequencies. A second room stands paler beside it.
 * [name] is null for a room without one.
 */
@Composable
internal fun BandBars(measurement: RoomMeasurement, name: String?, compared: SavedRoom?) {
    val other = compared?.measurement
    val rows = (measurement.bands + other?.bands.orEmpty()).map { it.hz }.distinct().sorted().map { hz ->
        BandRow(hz, measurement.bands.firstOrNull { it.hz == hz }, other?.bands?.firstOrNull { it.hz == hz })
    }
    val longest = max(0.3, (measurement.bands + other?.bands.orEmpty()).mapNotNull { it.seconds }.maxOrNull() ?: 1.0)
    // TalkBack cannot tell the rooms apart by colour.
    val spoken = if (compared == null) spoken(measurement)
        else "${name ?: textOf(R.string.room_this_room)}: ${spoken(measurement)}. ${compared.name}: ${spoken(compared.measurement)}"
    val title = textOf(R.string.room_per_band)
    Instrument {
        Box(Modifier.clearAndSetSemantics { contentDescription = "$title. $spoken" }) {
            // Large letters need a line for every band.
            if (LocalDensity.current.fontScale >= 1.4f) Lines(rows, longest, other != null) else Columns(rows, longest, other != null)
        }
    }
}

@Composable
private fun spoken(measurement: RoomMeasurement): String {
    val fmt = LocalFmt.current
    return measurement.bands.map { band ->
        val name = bandName(band.hz)
        if (band.seconds == null) textOf(R.string.room_band_none, name) else textOf(R.string.room_band_value, name, fmt.seconds(band.seconds))
    }.joinToString(", ")
}

@Composable
private fun Columns(rows: List<BandRow>, longest: Double, hasOther: Boolean) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(190.dp), Arrangement.spacedBy(Space.s)) {
        for (row in rows) {
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
                    Bar(row.band, longest, false, Modifier.weight(1f))
                    if (hasOther) Bar(row.other, longest, true, Modifier.weight(1f))
                }
                Column(Modifier.fillMaxWidth()) {
                    Value(row.band, palette.ink, Type.subheadline, Modifier.fillMaxWidth())
                    if (hasOther) Value(row.other, palette.secondary, Type.subheadline, Modifier.fillMaxWidth())
                    AppText(LocalFmt.current.axis(row.hz), Modifier.fillMaxWidth().padding(top = 2.dp), Type.footnote, palette.secondary, TextAlign.Center, maxLines = 1, shrinkTo = 0.7f)
                }
            }
        }
    }
}

@Composable
private fun Bar(band: BandDecay?, longest: Double, isOther: Boolean, modifier: Modifier) {
    Box(modifier.heightIn(min = 4.dp).fillMaxHeight(((band?.seconds ?: 0.0) / longest).toFloat()).background(colourOf(band, isOther)))
}

@Composable
private fun Lines(rows: List<BandRow>, longest: Double, hasOther: Boolean) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
        for (row in rows) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
                    AppText(bandName(row.hz), Modifier.weight(1f), color = palette.secondary)
                    Value(row.band, palette.ink, Type.body)
                    if (hasOther) Value(row.other, palette.secondary, Type.body)
                }
                Line(row.band, longest, false)
                if (hasOther) Line(row.other, longest, true)
            }
        }
    }
}

@Composable
private fun Line(band: BandDecay?, longest: Double, isOther: Boolean) =
    Box(Modifier.widthIn(min = 8.dp).fillMaxWidth(((band?.seconds ?: 0.0) / longest).toFloat()).height(8.dp).background(colourOf(band, isOther)))

/** The second room is paler; a band without a time is grey. */
@Composable
private fun colourOf(band: BandDecay?, isOther: Boolean): Color {
    val palette = LocalPalette.current
    return if (band?.seconds == null) palette.raised else palette.hue(band.hz).copy(alpha = if (isOther) 0.4f else 1f)
}

@Composable
private fun Value(band: BandDecay?, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val number = band?.seconds?.let { LocalFmt.current.number(it, 2) } ?: Fmt.NONE
    AppText(if (band?.seconds != null && band.isRough) "≈$number" else number, modifier,
        style.semibold().copy(fontFeatureSettings = "tnum"), color, TextAlign.Center, maxLines = 1, shrinkTo = 0.6f)
}

/** The falling level of one band with the straight line that gave the time, down to the noise. */
@Composable
internal fun DecayChart(band: BandDecay, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val measurer = rememberTextMeasurer()
    val style = Type.caption.copy(color = palette.tertiary)
    val unit = textOf(R.string.app_unit_seconds)
    val name = bandName(band.hz)
    val spoken = if (band.seconds == null) textOf(R.string.room_band_none, name) else textOf(R.string.room_decay_value, name, fmt.seconds(band.seconds))
    Instrument {
        Canvas(modifier.clearAndSetSemantics { contentDescription = spoken }) {
            val length = max(0.1, band.curve.size * band.step)
            fun text(text: String) = measurer.measure(text, style, maxLines = 1)
            val levels = (0 downTo BOTTOM step 20).map { it to text(fmt.number(it.toDouble())) }
            val end = text(unit)
            val left = levels.maxOf { it.second.size.width } + 6.dp.toPx()
            val top = end.size.height / 2f
            val bottom = size.height - end.size.height - 6.dp.toPx()
            fun x(time: Double) = left + (size.width - left) * (time / length).toFloat()
            fun y(level: Double) = top + (bottom - top) * (max(level, BOTTOM.toDouble()) / BOTTOM).toFloat()

            for ((level, label) in levels) {
                val y = y(level.toDouble())
                drawLine(palette.grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
                drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, y - label.size.height / 2f))
            }
            val under = size.height - end.size.height
            drawText(end, topLeft = Offset(size.width - end.size.width, under))
            val every = if (length > 4) 1.0 else if (length > 1.6) 0.5 else if (length > 0.6) 0.2 else 0.1
            var free = left
            for (step in 1..(length / every).toInt()) {
                val label = text(fmt.number(step * every, 1))
                val from = x(step * every) - label.size.width / 2f
                if (from < free || from + label.size.width > size.width - end.size.width - 6.dp.toPx()) continue
                drawText(label, topLeft = Offset(from, under))
                free = from + label.size.width + 8.dp.toPx()
            }

            clipRect(left, top - 2.dp.toPx(), size.width, bottom + 2.dp.toPx()) {
                val curve = Path()
                band.curve.forEachIndexed { index, level ->
                    if (index == 0) curve.moveTo(x(0.0), y(level.toDouble())) else curve.lineTo(x(index * band.step), y(level.toDouble()))
                }
                drawPath(curve, palette.hue(band.hz), style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
                val start = band.curve.indexOfFirst { it <= -5 }
                if (band.seconds != null && band.basis != null && start >= 0) {
                    // Through the point at -5 dB, over the part that was read.
                    val from = start * band.step
                    val to = from + (-5 - band.basis.bottom) * band.seconds / 60
                    drawLine(palette.ink, Offset(x(from), y(-5.0)), Offset(x(to), y(band.basis.bottom)), 1.5.dp.toPx(), StrokeCap.Butt,
                        PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                }
            }
        }
    }
}

/** The lowest level in the chart, dB. */
private const val BOTTOM = -60
