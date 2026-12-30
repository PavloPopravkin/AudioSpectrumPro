package com.croscor.audiospectrumpro.spectrum

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.croscor.audiospectrumpro.audio.AudioHub
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.dsp.Pitch
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.ShareButton
import com.croscor.audiospectrumpro.ui.ShareExtras
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.isCompactHeight
import com.croscor.audiospectrumpro.ui.textOf
import com.croscor.audiospectrumpro.ui.windowWidth

/** From here on a column of advice fits beside a chart that is still large. */
private val WIDE = 760.dp

@Composable
fun SpectrumScreen(env: AppEnvironment) {
    val model = env.model { SpectrumModel(env) }
    val a4 = env.settings.a4.value
    val phase = env.hub.phase
    LaunchedEffect(model) { model.showDemoState() }

    // The shell takes the tabs away for the same shape of the window, see `PHONE_LENGTH` there.
    val isFlat = isCompactHeight && windowWidth >= 530.dp
    val hasSound = phase != AudioHub.Phase.IDLE || model.hasPicture
    if (isFlat && hasSound && phase != AudioHub.Phase.DENIED && phase != AudioHub.Phase.FAILED) {
        MicrophoneGate(env) {
            WhileListening(env.hub, model::start, model::stop)
            FullScreen(env, model, a4)
        }
    } else {
        ScreenFrame(env, textOf(R.string.spectrum_title), actions = { Actions(env, model, a4) }) {
            MicrophoneGate(env) {
                WhileListening(env.hub, model::start, model::stop)
                // For the moment until the microphone runs, this layout is not worth squeezing in.
                if (!isFlat) Layouts(model, a4)
            }
        }
    }
    if (model.isAdviceOpen) AdviceSheet(model)
}

// Layouts

@Composable
private fun Layouts(model: SpectrumModel, a4: Double) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val isLargeText = LocalDensity.current.fontScale > 1.35f && maxWidth < WIDE
    when {
        maxWidth >= WIDE -> Row {
            Column(Modifier.weight(1f).padding(vertical = Space.m), Arrangement.spacedBy(Space.m)) {
                ModePicker(model, Modifier.padding(horizontal = Space.edge).widthIn(max = 420.dp))
                SpectrumReadout(model, a4, false, Modifier.padding(horizontal = Space.edge))
                SpectrumChart(model, a4, Modifier.weight(1f).fillMaxWidth())
                SpectrumControls(model, Modifier.padding(horizontal = Space.edge).widthIn(max = 640.dp))
            }
            Side(model, a4, Modifier.width(minOf(this@BoxWithConstraints.maxWidth * 0.32f, 380.dp)))
        }
        isLargeText || maxHeight < 450.dp -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = Space.s), Arrangement.spacedBy(Space.m)) {
            Tall(model, a4, isLargeText, Modifier.height(maxOf(this@BoxWithConstraints.maxHeight * 0.45f, 260.dp)))
        }
        else -> Column(Modifier.fillMaxSize().padding(vertical = Space.s), Arrangement.spacedBy(Space.m)) {
            Tall(model, a4, false, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ColumnScope.Tall(model: SpectrumModel, a4: Double, isLargeText: Boolean, chart: Modifier) {
    ModePicker(model, Modifier.padding(horizontal = Space.edge))
    SpectrumReadout(model, a4, isLargeText, Modifier.padding(horizontal = Space.edge))
    SpectrumChart(model, a4, chart.fillMaxWidth())
    AdviceStrip(model)
    SpectrumControls(model, Modifier.padding(horizontal = Space.edge))
}

/** Peaks and advice beside a wide chart. */
@Composable
private fun Side(model: SpectrumModel, a4: Double, modifier: Modifier) = Column(
    modifier.fillMaxHeight().background(LocalPalette.current.surface).verticalScroll(rememberScrollState()).padding(Space.edge),
    Arrangement.spacedBy(Space.l),
) {
    Heading(textOf(R.string.spectrum_peaks))
    // Room for all of them, so that the advice below stays where it is.
    Box(Modifier.defaultMinSize(minHeight = Space.touch * PeakFinder.LIMIT)) {
        PeakTable(model.summary.peaks, model.gain, a4, model::show)
    }
    Heading(textOf(R.string.spectrum_advice))
    AdviceDetails(model, model::show)
}

/** A phone on its side: the chart takes everything, and what is needed lies on top of it. */
@Composable
private fun FullScreen(env: AppEnvironment, model: SpectrumModel, a4: Double) = BoxWithConstraints(Modifier.fillMaxSize()) {
    HideSystemBars()
    val isLong = maxWidth >= 840.dp
    SpectrumChart(model, a4, Modifier.fillMaxSize(), topInset = 60.dp)
    val feedback = model.summary.feedback
    Column(Modifier.padding(horizontal = Space.m, vertical = Space.s), Arrangement.spacedBy(Space.s), Alignment.End) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            CompactReadout(model, a4, Modifier.weight(1f))
            if (feedback != null && isLong) FeedbackKey(feedback) { model.show(feedback) }
            if (env.isGeneratorElsewhere) QuietButton(R.drawable.ic_speaker_high_fill, textOf(R.string.app_stop_generator), env.hub::stopPlaying)
            CompactControls(model)
            ModeMenu(model)
        }
        if (feedback != null && !isLong) FeedbackKey(feedback) { model.show(feedback) }
    }
}

@Composable
private fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = WindowInsetsControllerCompat(window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

// Title bar

@Composable
private fun Actions(env: AppEnvironment, model: SpectrumModel, a4: Double) {
    HelpButton(textOf(R.string.spectrum_title), listOf(
        HelpTopic(R.drawable.ic_hand_pointing, textOf(R.string.spectrum_help_touch_title), textOf(R.string.spectrum_help_touch_text)),
        HelpTopic(R.drawable.ic_pause_fill, textOf(R.string.spectrum_help_freeze_title), textOf(R.string.spectrum_help_freeze_text)),
        HelpTopic(R.drawable.ic_ruler, textOf(R.string.spectrum_help_level_title), textOf(R.string.spectrum_help_level_text)),
        HelpTopic(R.drawable.ic_line_segment, textOf(R.string.spectrum_help_tilt_title), textOf(R.string.spectrum_help_tilt_text)),
        HelpTopic(R.drawable.ic_ear, textOf(R.string.spectrum_help_advice_title), textOf(R.string.spectrum_help_advice_text)),
        HelpTopic(R.drawable.ic_wave_sine, textOf(R.string.spectrum_help_scope_title), textOf(R.string.spectrum_help_scope_text)),
    ))
    val fmt = LocalFmt.current
    ShareButton(env, textOf(model.mode.title), "spectrum", extras = {
        ShareExtras(model.summary.peaks.joinToString("\n") {
            "${fmt.hz(it.hz)}  ${Pitch.of(it.hz, a4)?.label.orEmpty()}  ${fmt.db(it.level + model.gain)}"
        })
    }) { SharedChart(model, a4) }
}

/** What a shared picture shows: the present chart with the names of its peaks, standing still. */
@Composable
internal fun SharedChart(model: SpectrumModel, a4: Double) {
    val painter = rememberPainter(a4)
    val peaks = model.summary.peaks
    Instrument {
        Canvas(Modifier.fillMaxWidth().height(340.dp)) { with(painter) { draw(model.frame.value, model.look.copy(labels = peaks)) } }
    }
    if (model.mode == SpectrumMode.SPECTRUM) PeakTable(peaks, model.gain, a4)
}
