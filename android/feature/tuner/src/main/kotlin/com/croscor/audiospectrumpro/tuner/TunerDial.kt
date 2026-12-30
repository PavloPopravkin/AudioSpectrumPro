package com.croscor.audiospectrumpro.tuner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Palette
import com.croscor.audiospectrumpro.ui.Type
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A wide arc from -50 to +50 cents with a needle. The space under the arc belongs to the note. */
@Composable
internal fun TunerDial(live: LiveBox<TunerFrame?>, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = with(density) { TextStyle(fontSize = 13.dp.toSp(), fontFamily = Type.condensed, fontWeight = FontWeight.Medium) }
    val low = remember(fmt, style) { measurer.measure(fmt.signed(-RANGE, 0), style) }
    val high = remember(fmt, style) { measurer.measure(fmt.signed(RANGE, 0), style) }
    val drawing = remember(density) { DialDrawing(density) }
    LiveCanvas(modifier) { time -> with(drawing) { draw(live.value, time * 1e-9, palette, low, high) } }
}

private const val RANGE = 50.0
/** Half of the arc, in degrees. */
private const val SWEEP = 54.0

/** 0 is the top of the arc. */
private fun degrees(cents: Double) = (cents / RANGE * SWEEP).toFloat()

/** Changes in every frame, so it is a plain object that nothing watches. All sizes in pixels. */
private class DialDrawing(density: Density) {
    private val px = density.density
    private val thickness = 16 * px
    private val band = Stroke(thickness)
    // A cut in the colour of the background keeps the needle apart from the band.
    private val cut = Stroke(5 * px, join = StrokeJoin.Round)
    private val needle = Needle()
    private val strength = Needle()
    private val shape = Path()
    private var radius = 0f
    private var pivot = Offset.Zero

    /** The needle points up; the drawing turns it. */
    private fun fit(width: Float) {
        radius = (width / 2 - 6 * px) / sin(SWEEP * PI / 180).toFloat()
        pivot = Offset(width / 2, radius + 2 * px)
        val foot = pivot.y - radius * 0.6f
        val half = 4 * px
        shape.rewind()
        shape.moveTo(pivot.x, pivot.y - radius - px)
        shape.lineTo(pivot.x + half, foot)
        shape.arcTo(Rect(pivot.x - half, foot - half, pivot.x + half, foot + half), 0f, 180f, false)
        shape.close()
    }

    fun DrawScope.draw(frame: TunerFrame?, now: Double, palette: Palette, low: TextLayoutResult, high: TextLayoutResult) {
        if (pivot.x != size.width / 2) fit(size.width)
        // The needle goes a little past the end of the scale, as far as the pin of a real one.
        needle.move((frame?.cents ?: 0.0).coerceIn(-RANGE - 3, RANGE + 3), now)
        strength.move(if (frame == null) 0.0 else if (frame.isHeld) 0.4 else 1.0, now)
        val cents = needle.position
        val share = strength.position.toFloat().coerceIn(0f, 1f)
        val isInTune = frame?.isClose ?: false
        val near = TuningJudge.IN_TUNE

        arc(-RANGE, RANGE, palette.raised)
        arc(-near, near, palette.good.copy(alpha = 0.45f))
        // From the middle to the needle: how far there is to go, visible from across a stage.
        if (isInTune) arc(-near, near, palette.good.copy(alpha = share))
        else if (cents > near) arc(near, cents, palette.warning.copy(alpha = share))
        else if (cents < -near) arc(cents, -near, palette.warning.copy(alpha = share))

        for (mark in -50..50 step 10) {
            val isLong = abs(mark) == 50
            val top = pivot.y - radius + thickness
            rotate(degrees(mark.toDouble()), pivot) {
                drawLine(if (isLong) palette.secondary else palette.tertiary, Offset(pivot.x, top + 6 * px),
                    Offset(pivot.x, top + (if (isLong) 20 else 13) * px), (if (isLong) 2.5f else 1.5f) * px)
            }
        }
        label(low, -RANGE, cents, palette.tertiary)
        label(high, RANGE, cents, palette.tertiary)

        rotate(degrees(cents), pivot) {
            drawPath(shape, palette.background, style = cut)
            drawPath(shape, (if (isInTune) palette.good else palette.ink).copy(alpha = 0.35f + 0.65f * share))
        }
    }

    private fun DrawScope.arc(from: Double, to: Double, color: Color) {
        val r = radius - thickness / 2
        drawArc(color, degrees(from) - 90, degrees(to) - degrees(from), false, Offset(pivot.x - r, pivot.y - r), Size(2 * r, 2 * r), style = band)
    }

    /** A needle at the end of the scale lies where the number stands: the number makes way. */
    private fun DrawScope.label(text: TextLayoutResult, mark: Double, cents: Double, color: Color) {
        val place = mark * 0.93
        val share = ((abs(cents - place) - 7) / 5).toFloat().coerceIn(0f, 1f)
        val angle = degrees(place) * PI / 180
        val distance = radius - thickness - 34 * px
        drawText(text, color, Offset(pivot.x + distance * sin(angle).toFloat() - text.size.width / 2f,
            pivot.y - distance * cos(angle).toFloat() - text.size.height / 2f), alpha = share)
    }
}
