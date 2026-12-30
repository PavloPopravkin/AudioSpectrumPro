package com.croscor.audiospectrumpro.spectrum

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Palette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

@Composable
internal fun rememberPainter(a4: Double): SpectrumPainter {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val milliseconds = textOf(R.string.spectrum_unit_ms)
    return remember(palette, fmt, density, a4, measurer, milliseconds) {
        // The numbers of a chart grow with the text size of the phone, but the curve has to keep its room.
        SpectrumPainter(palette, fmt, a4, milliseconds, measurer, Density(density.density, min(density.fontScale, 1.6f)))
    }
}

/**
 * Draws one picture of the spectrum, the bars or the wave: the live chart for every frame of the screen, a shared picture
 * once. Paths, brushes and written numbers are kept from one frame to the next, so a running chart leaves no garbage.
 */
internal class SpectrumPainter(
    private val palette: Palette, private val fmt: Fmt, private val a4: Double, private val milliseconds: String,
    private val measurer: TextMeasurer, private val density: Density,
) {
    private class Written(val text: TextLayoutResult, val x: Float)

    private val small = Type.caption.copy(fontFeatureSettings = "tnum")
    private val line = Path()
    private val body = Path()
    private val other = Path()
    private val thin = Stroke(1.dp.px)
    private val strong = Stroke(1.5.dp.px, join = StrokeJoin.Round)
    private val fine = Stroke(1.dp.px, join = StrokeJoin.Round)
    private val waving = Stroke(1.75.dp.px, join = StrokeJoin.Round)
    private val overloaded = Stroke(4.dp.px, join = StrokeJoin.Round)
    private val hairline = 0.5.dp.px
    private val hues = Array(ThirdOctave.COUNT) { palette.hue(ThirdOctave.nominal(it)) }
    private val tilts = DoubleArray(SpectrumLine.COLUMNS) { SpectrumRange.tilt(FrequencyScale.hz(it / (SpectrumLine.COLUMNS - 1.0))) }
    private val axisHeight = write("0", palette.secondary).size.height + Space.s.px

    // What is written along the edges, and what it was written for.
    private var frequencies = emptyList<Written>()
    private var frequenciesWidth = 0f
    private var frequenciesMode: SpectrumMode? = null
    private val levels = arrayOfNulls<TextLayoutResult>(12)
    private var times = emptyList<Written>()
    private var timesWidth = 0f
    private var timesSpan = 0.0
    private var heights = emptyList<TextLayoutResult>()
    private var heightsValue = 0L
    private var heightsDigits = -1

    private var filling: Brush = SolidColor(Color.Transparent)
    private var fillingSize = Size.Unspecified
    private var fillingTop = 0f

    // The picture that is being drawn.
    private lateinit var look: PlotLook
    private var width = 0f
    /** The curves lie between these two; the axis is under them. */
    private var ceiling = 0f
    private var base = 0f
    private var top = 0.0
    private var span = 60.0
    private var growth = 1f

    private val Dp.px get() = value * density.density

    /** [growth] is 0 at the baseline and 1 for the finished picture. Controls lie over [topInset]: the grid goes under them, the curve and the cursor do not. */
    fun DrawScope.draw(frame: SpectrumFrame, look: PlotLook, growth: Float = 1f, topInset: Dp = 0.dp) {
        val painter = this@SpectrumPainter
        painter.look = look
        painter.growth = growth
        painter.width = size.width
        ceiling = topInset.px
        painter.base = max(size.height - axisHeight, ceiling + 1)
        if (look.range == SpectrumRange.AUTOMATIC) {
            top = if (look.mode == SpectrumMode.BARS) frame.bandTop else frame.lineTop
            span = SpectrumRange.automaticSpan(look.mode)
        } else {
            top = look.range.top
            span = look.range.top - look.range.bottom
        }
        when (look.mode) {
            SpectrumMode.SPECTRUM -> {
                drawFrequencies()
                drawLevelLines()
                drawCurves(frame)
                drawLevelNames()
                drawMarks(frame)
            }
            SpectrumMode.BARS -> {
                drawFrequencies()
                drawLevelLines()
                drawBars(frame)
                drawLevelNames()
            }
            SpectrumMode.SCOPE -> drawWave(frame)
        }
    }

    private fun write(text: String, color: Color, style: TextStyle = small) =
        measurer.measure(text, style.copy(color = color), density = density, layoutDirection = LayoutDirection.Ltr)

    // Axes

    private fun x(hz: Double): Float = width * look.mode.position(hz).toFloat()

    /** Height on the chart of a measured level. [tilt] is added to it where the picture is tilted. */
    private fun y(level: Float, tilt: Double = 0.0): Float {
        val shown = level + look.gain + if (look.isTilted) tilt else 0.0
        return base - (base - ceiling) * (1 - (top - shown) / span).coerceIn(0.0, 1.02).toFloat() * growth
    }

    private fun DrawScope.drawFrequencies() {
        if (look.mode == SpectrumMode.SPECTRUM) {
            for (index in 1 until FrequencyScale.lines.size - 1) {
                val x = x(FrequencyScale.lines[index])
                drawLine(palette.grid, Offset(x, 0f), Offset(x, base), hairline, alpha = 0.55f)
            }
        }
        if (frequenciesWidth != width || frequenciesMode != look.mode) {
            frequenciesWidth = width
            frequenciesMode = look.mode
            frequencies = writeFrequencies()
        }
        for (index in frequencies.indices) drawText(frequencies[index].text, topLeft = Offset(frequencies[index].x, base + Space.s.px / 2))
    }

    /** The round numbers first: when there is little room, the others give way. */
    private fun writeFrequencies(): List<Written> {
        val written = ArrayList<Written>()
        for (hz in FrequencyScale.labels.sortedBy { if (log10(it) % 1 == 0.0) 0 else 1 }) {
            val text = write(fmt.axis(hz), palette.secondary)
            val x = x(hz) - text.size.width / 2f
            val gap = 5.dp.px
            if (written.none { x < it.x + it.text.size.width + gap && it.x < x + text.size.width + gap }) written += Written(text, x)
        }
        return written
    }

    /** Lines lie every 20 dB. [index] counts them from the highest one down. */
    private fun levelOf(index: Int): Double = floor(top / LEVEL_STEP) * LEVEL_STEP - index * LEVEL_STEP
    private fun heightOf(level: Double): Float = ceiling + (base - ceiling) * ((top - level) / span).toFloat()
    private val levelCount get() = floor((floor(top / LEVEL_STEP) * LEVEL_STEP - (top - span)) / LEVEL_STEP).toInt() + 1

    private fun DrawScope.drawLevelLines() {
        for (index in 0 until levelCount) {
            val y = heightOf(levelOf(index))
            drawLine(palette.grid, Offset(0f, y), Offset(size.width, y), hairline)
        }
    }

    /** On the right, where music is quiet, and over the curve, so that a loud sound does not hide them. */
    private fun DrawScope.drawLevelNames() {
        for (index in 0 until levelCount) {
            val level = levelOf(index)
            val y = heightOf(level)
            if (y <= ceiling + 14.dp.px) continue
            val place = ((level + 140) / LEVEL_STEP).toInt().coerceIn(levels.indices)
            val text = levels[place] ?: write(fmt.db(level, 0), palette.secondary).also { levels[place] = it }
            val left = size.width - Space.s.px - text.size.width
            val top = y - 3.dp.px - text.size.height
            drawGround(left, top, text, 1.dp.px, 0.8f)
            drawText(text, topLeft = Offset(left, top))
        }
    }

    /** Keeps a text readable over a curve. */
    private fun DrawScope.drawGround(left: Float, top: Float, text: TextLayoutResult, above: Float, alpha: Float) = drawRoundRect(
        palette.background, Offset(left - 4.dp.px, top - above), Size(text.size.width + 8.dp.px, text.size.height + 2 * above),
        CornerRadius(2.dp.px), alpha = alpha,
    )

    // Spectrum

    private fun trace(path: Path, values: FloatArray) {
        path.rewind()
        val step = width / (values.size - 1)
        path.moveTo(0f, y(values[0], tilts[0]))
        for (column in 1 until values.size) path.lineTo(column * step, y(values[column], tilts[column]))
    }

    private fun DrawScope.drawCurves(frame: SpectrumFrame) {
        trace(line, frame.line)
        body.rewind()
        body.addPath(line)
        body.lineTo(width, base)
        body.lineTo(0f, base)
        body.close()
        drawPath(body, fillingFor(size))
        if (look.showsHold) {
            trace(other, frame.hold)
            drawPath(other, palette.spectrum, alpha = 0.6f, style = thin)
        }
        drawPath(line, palette.spectrum, style = strong)
        look.reference?.let {
            trace(other, it.line)
            drawPath(other, palette.ink, alpha = 0.85f, style = fine)
        }
    }

    /**
     * Full colour where the sound is loud, almost none at the baseline: the height is what the eye should read.
     *
     * Two gradients at once would need a layer of their own in every frame. A small picture of them, stretched, does not.
     */
    private fun fillingFor(size: Size): Brush {
        if (fillingSize == size && fillingTop == ceiling) return filling
        fillingSize = size
        fillingTop = ceiling
        val picture = ImageBitmap(512, 128)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(picture), Size(512f, 128f)) {
            drawRect(palette.spectrum)
            drawRect(Brush.verticalGradient(0.1f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.07f)), blendMode = BlendMode.DstIn)
        }
        val shader = ImageShader(picture)
        shader.setLocalMatrix(android.graphics.Matrix().apply {
            setScale(size.width / picture.width, (base - ceiling) / picture.height)
            postTranslate(0f, ceiling)
        })
        return ShaderBrush(shader).also { filling = it }
    }

    private fun DrawScope.drawMarks(frame: SpectrumFrame) {
        val cursor = look.cursor
        val strongest = look.strongest
        if (cursor != null) {
            val x = x(cursor)
            drawLine(palette.ink, Offset(x, ceiling), Offset(x, base), 1.dp.px, alpha = 0.7f)
            look.reference?.let { drawDot(point(cursor, it.line), palette.ink, 3.dp) }
            drawDot(point(cursor, frame.line), palette.hue(cursor), 5.dp)
        } else if (look.labels.isEmpty() && strongest != null) {
            drawDot(point(strongest, frame.line), palette.hue(strongest), 5.dp)
        }
        if (look.labels.isNotEmpty()) drawLabels(frame)
    }

    private fun point(hz: Double, values: FloatArray) = Offset(x(hz), y(SpectrumFrame.level(values, hz), SpectrumRange.tilt(hz)))

    private fun DrawScope.drawDot(point: Offset, color: Color, radius: Dp) {
        drawCircle(palette.background, (radius + 2.5.dp).px, point)
        drawCircle(color, radius.px, point)
    }

    /** The frequency of a peak over its note. */
    private fun name(peak: SpectrumPeak): TextLayoutResult {
        val text = buildAnnotatedString {
            withStyle(SpanStyle(palette.ink)) { append(fmt.hz(peak.hz)) }
            withStyle(SpanStyle(palette.secondary, Type.caption.fontSize, Type.caption.fontWeight)) {
                append("\n" + Pitch.of(peak.hz, a4)?.label.orEmpty())
            }
        }
        val style = Type.footnote.semibold().copy(lineHeight = Type.caption.lineHeight, fontFeatureSettings = "tnum")
        return measurer.measure(text, style, density = density, layoutDirection = LayoutDirection.Ltr)
    }

    /** Only on a picture that stands still, so this may take its time. */
    private fun DrawScope.drawLabels(frame: SpectrumFrame) {
        val texts = look.labels.map(::name)
        val points = look.labels.map { point(it.hz, frame.line) }
        val unit = 1.dp.px
        val frames = LabelPlacer.place(
            texts.indices.map { LabelPlacer.Label(points[it] / unit, Size(texts[it].size.width / unit, texts[it].size.height / unit)) },
            Rect(8f, ceiling / unit + 2, size.width / unit - 8, base / unit), look.cursor?.let { x(it) / unit },
        )
        for ((index, peak) in look.labels.withIndex()) {
            if (peak.hz != look.cursor) drawDot(points[index], palette.hue(peak.hz), 3.5.dp)
            val place = frames[index] ?: continue
            drawGround(place.left * unit, place.top * unit, texts[index], 2 * unit, 0.78f)
            drawText(texts[index], topLeft = place.topLeft * unit)
        }
    }

    // Bars

    private fun DrawScope.drawBars(frame: SpectrumFrame) {
        val slot = width / ThirdOctave.COUNT
        val gap = max(slot * 0.16f, 1.dp.px)
        val chosen = look.cursor?.let(ThirdOctave::index) ?: -1
        for (band in 0 until ThirdOctave.COUNT) {
            val left = band * slot + gap / 2
            val top = y(frame.bands[band])
            val isDim = chosen >= 0 && chosen != band
            drawRect(hues[band], Offset(left, top), Size(slot - gap, max(base - top, 0f)), if (isDim) 0.4f else 0.92f)
            val mark = y(frame.bandMarks[band])
            if (mark < base - 1.dp.px) {
                drawRect(hues[band], Offset(left, mark - 3.dp.px), Size(slot - gap, 2.dp.px), if (isDim) 0.5f else 1f)
            }
            look.reference?.let {
                drawRect(palette.ink, Offset(band * slot, y(it.bands[band]) - 0.75.dp.px), Size(slot, 1.5.dp.px))
            }
        }
    }

    // Oscilloscope

    private fun DrawScope.drawWave(frame: SpectrumFrame) {
        val wave = frame.wave
        val waveTop = if (look.scopeHeight > 0) 1 / look.scopeHeight else frame.waveTop
        val middle = (ceiling + base) / 2
        val half = (base - ceiling) / 2 * 0.94f
        fun height(share: Double) = middle - half * share.coerceIn(-1.06, 1.06).toFloat() * growth

        for (step in -2..2) {
            val y = height(step * 0.5)
            if (step == 0) drawLine(palette.grid, Offset(0f, y), Offset(size.width, y), 1.dp.px, alpha = min(2 * palette.grid.alpha, 1f) / palette.grid.alpha)
            else drawLine(palette.grid, Offset(0f, y), Offset(size.width, y), hairline)
        }
        for (division in 1 until DIVISIONS) {
            val x = width * division / DIVISIONS
            drawLine(palette.grid, Offset(x, 0f), Offset(x, base), hairline)
        }
        drawTimes(wave.span)
        drawHeights(waveTop, height(-0.5), height(0.5))

        val values = wave.values
        if (values.size < 2) return
        line.rewind()
        line.moveTo((width * wave.start).toFloat(), height(values[0] / waveTop))
        for (index in 1 until values.size) line.lineTo((width * (wave.start + index * wave.step)).toFloat(), height(values[index] / waveTop))
        drawPath(line, look.tone?.let(palette::hue) ?: palette.ink, style = waving)
        if (wave.peak < Oscilloscope.CLIPPING) return
        // Everything that touched full scale, drawn once more over the wave.
        val limit = Oscilloscope.CLIPPING / waveTop
        clipRect(bottom = height(limit) + 2.dp.px) { drawPath(line, palette.bad, style = overloaded) }
        clipRect(top = height(-limit) - 2.dp.px) { drawPath(line, palette.bad, style = overloaded) }
    }

    private fun DrawScope.drawTimes(span: Double) {
        if (timesWidth != width || timesSpan != span) {
            timesWidth = width
            timesSpan = span
            times = (0..DIVISIONS).map { division ->
                val time = fmt.number(span * 1_000 * division / DIVISIONS)
                val text = write(if (division == DIVISIONS) fmt.join(time, milliseconds) else time, palette.secondary)
                val x = width * division / DIVISIONS
                Written(text, when (division) {
                    0 -> Space.s.px
                    DIVISIONS -> x - text.size.width - Space.s.px
                    else -> x - text.size.width / 2f
                })
            }
        }
        for (index in times.indices) drawText(times[index].text, topLeft = Offset(times[index].x, base + Space.s.px / 2))
    }

    /** The amplitudes at a quarter and three quarters of the height, with two digits that count: 0.25, 0.005. */
    private fun DrawScope.drawHeights(waveTop: Double, lower: Float, upper: Float) {
        val value = 0.5 * waveTop
        val digits = (ceil(-log10(abs(value))).toInt() + 1).coerceIn(1, 5)
        val rounded = (value * 10.0.pow(digits)).roundToLong()
        if (rounded != heightsValue || digits != heightsDigits) {
            heightsValue = rounded
            heightsDigits = digits
            heights = listOf(write(fmt.number(-value, digits), palette.tertiary), write(fmt.number(value, digits), palette.tertiary))
        }
        drawText(heights[0], topLeft = Offset(Space.s.px, lower - 1.dp.px - heights[0].size.height))
        drawText(heights[1], topLeft = Offset(Space.s.px, upper - 1.dp.px - heights[1].size.height))
    }

    private companion object {
        const val LEVEL_STEP = 20.0
        const val DIVISIONS = 5
    }
}
