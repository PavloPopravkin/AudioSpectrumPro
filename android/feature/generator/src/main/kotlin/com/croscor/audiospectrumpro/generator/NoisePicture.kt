package com.croscor.audiospectrumpro.generator

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.Type

/** Height of the picture in dB: ten octaves of pink noise fall by 30. */
private const val RANGE = 42f
private val LABELLED = listOf(100.0, 1_000.0, 10_000.0)

/**
 * How the energy of the noise lies over the frequencies, drawn like the line of the spectrum screen:
 * pink noise falls by 3 dB per octave, white noise is level.
 */
@Composable
internal fun NoisePicture(isPink: Boolean, isOn: Boolean, modifier: Modifier = Modifier) = Instrument {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val measurer = rememberTextMeasurer(LABELLED.size)
    val labels = remember(fmt, measurer, LocalDensity.current) { LABELLED.map { measurer.measure(fmt.axis(it), Type.footnote) } }
    val strength by animateFloatAsState(if (isOn) 0.45f else 0.16f, if (LocalReducedMotion.current) snap() else tween(200, easing = EaseOut), label = "noise")
    Spacer(modifier.fillMaxWidth().height(170.dp).drawWithCache {
        val floor = size.height - labels[0].size.height - 6.dp.toPx()
        val left = Offset(0f, floor * (if (isPink) 6 else 14) / RANGE)
        val right = Offset(size.width, floor * (if (isPink) 36 else 14) / RANGE)
        val area = Path().apply { moveTo(left.x, left.y); lineTo(right.x, right.y); lineTo(size.width, floor); lineTo(0f, floor); close() }
        onDrawBehind {
            drawPath(area, palette.spectrum, strength)
            drawLine(palette.spectrum, left, right, 3.dp.toPx())
            for (i in labels.indices) {
                val x = size.width * FrequencyScale.position(LABELLED[i]).toFloat() - labels[i].size.width / 2
                drawText(labels[i], palette.tertiary, Offset(x, size.height - labels[i].size.height))
            }
        }
    })
}
