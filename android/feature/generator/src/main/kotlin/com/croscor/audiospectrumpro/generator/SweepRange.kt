package com.croscor.audiospectrumpro.generator

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.abs

private val HEIGHT = 64.dp
private val LABELLED = listOf(20.0, 100.0, 1_000.0, 10_000.0)

/**
 * The whole audible band with two handles for the ends of the sweep and a line where it is now.
 * A finger takes the nearer handle and moves it along, so two handles that stand together can always be told apart.
 */
@Composable
internal fun SweepRange(model: GeneratorModel, a4: Double, modifier: Modifier = Modifier) = Instrument {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val density = LocalDensity.current
    val unit = textOf(R.string.app_unit_hz)
    val measurer = rememberTextMeasurer(LABELLED.size)
    val labels = remember(fmt, measurer, density) { LABELLED.map { measurer.measure(fmt.axis(it), Type.footnote) } }
    val labelRoom = with(density) { labels[0].size.height.toDp() }
    BoxWithConstraints(modifier.fillMaxWidth().height(HEIGHT + 5.dp + labelRoom)) {
        val edge = with(density) { Space.touch.toPx() / 2 }
        val width = (constraints.maxWidth - 2 * edge).coerceAtLeast(1f)
        fun x(hz: Double) = (edge + FrequencyScale.position(hz) * width).toFloat()
        // The brush does not depend on where a part begins: a frequency keeps its colour.
        val colours = remember(palette, width) { Brush.horizontalGradient(palette.fill, edge, edge + width) }
        LiveCanvas(Modifier.fillMaxSize(), isRunning = model.isOn) {
            val middle = HEIGHT.toPx() / 2
            val low = x(model.sweepLow)
            val high = x(model.sweepHigh)
            val band = 16.dp.toPx()
            drawRect(colours, Offset(edge, middle - band / 2), Size(width, band), alpha = 0.22f)
            drawRect(colours, Offset(low, middle - band / 2), Size((high - low).coerceAtLeast(0f), band))
            if (model.isOn) {
                val line = 3.dp.toPx()
                drawRect(palette.ink, Offset(x(model.sweepPlace.hz) - line / 2, middle - 22.dp.toPx()), Size(line, 44.dp.toPx()))
            }
            for (i in 0..1) {
                val at = if (i == 0) low else high
                // Like the cap of a fader, set apart from the band by a gap in the colour of the background.
                val cap = Size(12.dp.toPx(), 36.dp.toPx())
                val gap = 3.dp.toPx()
                drawRect(palette.background, Offset(at - cap.width / 2 - gap, middle - cap.height / 2), Size(cap.width + 2 * gap, cap.height))
                drawRoundRect(palette.accent, Offset(at - cap.width / 2, middle - cap.height / 2), cap, CornerRadius(2.dp.toPx()))
            }
            for (i in labels.indices) {
                drawText(labels[i], palette.tertiary, Offset(x(LABELLED[i]) - labels[i].size.width / 2, size.height - labels[i].size.height))
            }
        }

        var movesHigh by remember { mutableStateOf(false) }
        var finger by remember { mutableDoubleStateOf(0.0) }
        Box(
            Modifier.fillMaxWidth().height(HEIGHT).draggable(
                rememberDraggableState { way ->
                    finger += way / width
                    val hz = FrequencyScale.hz(finger.coerceIn(0.0, 1.0))
                    if (movesHigh) model.changeSweepHigh(hz) else model.changeSweepLow(hz)
                },
                Orientation.Horizontal,
                onDragStarted = { start ->
                    movesHigh = abs(start.x - x(model.sweepHigh)) < abs(start.x - x(model.sweepLow))
                    finger = FrequencyScale.position(if (movesHigh) model.sweepHigh else model.sweepLow)
                },
                onDragStopped = { model.sweepChanged() },
            ),
        ) {
            // For TalkBack only: the finger is taken care of above.
            Box(Modifier.offset { IntOffset((x(model.sweepLow) - edge).toInt(), 0) }.size(Space.touch, HEIGHT)
                .adjustsFrequency(textOf(R.string.generator_sweep_from), { fmt.spokenHz(it, unit, a4) }, { model.sweepLow }) { model.changeSweepLow(it); model.sweepChanged() })
            Box(Modifier.offset { IntOffset((x(model.sweepHigh) - edge).toInt(), 0) }.size(Space.touch, HEIGHT)
                .adjustsFrequency(textOf(R.string.generator_sweep_to), { fmt.spokenHz(it, unit, a4) }, { model.sweepHigh }) { model.changeSweepHigh(it); model.sweepChanged() })
        }
    }
}
