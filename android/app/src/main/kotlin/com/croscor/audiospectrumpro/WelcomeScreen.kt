package com.croscor.audiospectrumpro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.exp
import kotlin.math.sin

/** The first screen: shows what the app does and explains the question about the microphone before the system asks it. */
@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    val palette = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = height), horizontalAlignment = Alignment.CenterHorizontally) {
            SoundHills(Modifier.fillMaxWidth().height(maxOf(180.dp, height * 0.42f)))
            Column(Modifier.widthIn(max = 420.dp).padding(Space.xl), Arrangement.spacedBy(Space.m)) {
                AppText(textOf(R.string.app_mic_ask_title), Modifier.fillMaxWidth().semantics { heading() }, Type.largeTitle, align = TextAlign.Center)
                AppText(textOf(R.string.app_mic_ask_text), Modifier.fillMaxWidth(), color = palette.secondary, align = TextAlign.Center)
                PrimaryButton(textOf(R.string.app_continue_button), onContinue, Modifier.padding(top = Space.l))
            }
        }
    }
}

/** Centre, width and height of a hill, and how often it swells. */
private class Hill(val x: Double, val width: Double, val height: Double, val speed: Double)

private val hills = listOf(Hill(0.215, 0.092, 0.30, 1.9), Hill(0.50, 0.098, 0.70, 1.3), Hill(0.775, 0.085, 0.40, 2.3))

/** Three frequencies, breathing like quiet music. */
@Composable
private fun SoundHills(modifier: Modifier) {
    val palette = LocalPalette.current
    val isStill = LocalReducedMotion.current
    val path = remember { Path() }
    LiveCanvas(modifier, isRunning = !isStill) { nanos ->
        val time = if (isStill) 0.0 else nanos * 1e-9
        path.rewind()
        path.moveTo(0f, size.height)
        val steps = 200
        for (i in 0..steps) {
            val x = i.toDouble() / steps
            path.lineTo((x * size.width).toFloat(), (size.height * (1 - level(x, time))).toFloat())
        }
        path.lineTo(size.width, size.height)
        path.close()
        drawPath(path, palette.spectrum)
    }
}

private fun level(x: Double, time: Double) = 0.10 + hills.sumOf { hill ->
    val swell = 1 + 0.16 * sin(time * hill.speed) + 0.07 * sin(time * hill.speed * 2.7 + hill.x * 9)
    val distance = (x - hill.x) / hill.width
    hill.height * swell * exp(-distance * distance)
}
