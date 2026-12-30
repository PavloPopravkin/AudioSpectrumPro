package com.croscor.audiospectrumpro.spectrum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.AnalysisLoop
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.dsp.Decibel
import com.croscor.audiospectrumpro.dsp.FrequencyScale
import com.croscor.audiospectrumpro.dsp.LiveBox
import com.croscor.audiospectrumpro.dsp.PowerSpectrum
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.LiveCanvas
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.textOf

/** A placeholder: the raw FFT as bars, and the strongest frequency. It shows how live data reaches the screen. */
@Composable
fun SpectrumScreen(env: AppEnvironment) {
    val model = env.model { SpectrumModel(env) }
    val palette = LocalPalette.current
    ScreenFrame(env, textOf(R.string.spectrum_title), actions = {
        HelpButton(textOf(R.string.spectrum_title), listOf(HelpTopic(R.drawable.ic_pulse, textOf(R.string.spectrum_peaks), textOf(R.string.spectrum_advice_note))))
    }) {
        MicrophoneGate(env) {
            WhileListening(env.hub, model::start, model::stop)
            Column(Modifier.padding(horizontal = Space.edge), Arrangement.spacedBy(Space.m)) {
                val (value, unit) = LocalFmt.current.hzParts(model.strongest)
                Readout(value, unit = unit, size = 96.dp)
                LiveCanvas(Modifier.weight(1f).fillMaxWidth().padding(bottom = Space.edge)) {
                    val levels = model.levels.value
                    val step = env.hub.sampleRate / 2 / levels.size
                    for (bin in 1 until levels.size) {
                        val hz = bin * step
                        if (hz !in FrequencyScale.LOW..FrequencyScale.HIGH) continue
                        val x = FrequencyScale.position(hz).toFloat() * size.width
                        val height = ((levels[bin] + 100) / 100).coerceIn(0f, 1f) * size.height
                        drawLine(palette.hue(hz), Offset(x, size.height), Offset(x, size.height - height))
                    }
                }
            }
        }
    }
}

private class SpectrumModel(private val env: AppEnvironment) {
    /** Changes 60 times a second and is read by the drawing only. */
    val levels = LiveBox(FloatArray(SIZE / 2))
    /** Changes a few times a second and may rebuild a text. */
    var strongest by mutableStateOf(Double.NaN)
        private set

    private val loop = AnalysisLoop("spectrum")
    private val spectrum = PowerSpectrum(SIZE)
    private val sound = FloatArray(SIZE)
    private var beat = 0

    fun start() = loop.start(1.0 / 60) {
        env.hub.ring.latest(sound)
        spectrum.process(sound)
        levels.value = FloatArray(SIZE / 2).also { Decibel.convert(spectrum.power, it) }
        if (beat++ % 8 == 0) {
            strongest = spectrum.power.indices.maxBy { spectrum.power[it] } * env.hub.sampleRate / SIZE
        }
    }

    fun stop() = loop.stop()

    private companion object { const val SIZE = 4_096 }
}
