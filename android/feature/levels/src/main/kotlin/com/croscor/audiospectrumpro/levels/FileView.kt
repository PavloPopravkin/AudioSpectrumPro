package com.croscor.audiospectrumpro.levels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Message
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ShareButton
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf

@Composable
internal fun FileView(session: FileSession) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> if (uri != null) session.open(context, uri) }
    // Ogg counts as an application with some file providers.
    val choose = { picker.launch(arrayOf("audio/*", "video/*", "application/ogg")) }
    when (val state = session.state) {
        FileSession.State.Empty ->
            Message(R.drawable.ic_waveform, textOf(R.string.levels_file_title), textOf(R.string.levels_file_text), action = textOf(R.string.levels_choose_file) to choose)
        is FileSession.State.Measuring -> FileProgress(state, session::cancel)
        is FileSession.State.Done -> MeterLayout(
            answer = { FileSummary(state.file) },
            details = { FileDetails(state.file) },
            controls = { Actions { QuietButton(textOf(R.string.levels_choose_another), choose, icon = R.drawable.ic_folder_open) } },
        )
        is FileSession.State.Failed ->
            Message(R.drawable.ic_warning, textOf(R.string.levels_file_failed_title), textOf(state.problem.text), action = textOf(R.string.levels_choose_another) to choose)
    }
}

private val FileProblem.text get() = when (this) {
    FileProblem.UNREADABLE -> R.string.levels_file_unreadable
    FileProblem.NO_SOUND -> R.string.levels_file_no_sound
    FileProblem.PROTECTED -> R.string.levels_file_protected
    FileProblem.SILENT -> R.string.levels_file_silent
}

/** Stands in the title bar while there is a result. */
@Composable
internal fun FileShareButton(env: AppEnvironment, session: FileSession) {
    val file = (session.state as? FileSession.State.Done)?.file ?: return
    ShareButton(env, textOf(R.string.levels_mode_loudness), "file") { FilePicture(file) }
}

/** What a shared picture shows between its title and the name of the app. */
@Composable
internal fun FilePicture(file: FileLoudness) {
    FileSummary(file)
    FillingColumn(Space.l) { FileDetails(file) }
}

@Composable
private fun FileProgress(state: FileSession.State.Measuring, cancel: () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    val palette = LocalPalette.current
    val name = textOf(R.string.levels_measuring_file)
    val length by animateFloatAsState(state.progress.toFloat(), tween(150, easing = LinearEasing), label = "progress")
    val origin = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f, 0.5f)
    Column(
        Modifier.verticalScroll(rememberScrollState()).widthIn(max = 484.dp).padding(Space.xl).semantics {
            contentDescription = name
            progressBarRangeInfo = ProgressBarRangeInfo(state.progress.toFloat(), 0f..1f)
        },
        Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally,
    ) {
        Readout(LocalFmt.current.percent(state.progress), size = 96.dp)
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            AppText(state.name, color = palette.secondary, maxLines = 2)
            Box(Modifier.fillMaxWidth().height(6.dp).background(palette.raised)) {
                Box(Modifier.fillMaxSize().graphicsLayer { scaleX = length; transformOrigin = origin }.background(palette.accent))
            }
        }
        QuietButton(textOf(R.string.app_cancel), cancel)
    }
}

@Composable
private fun FileSummary(file: FileLoudness) = Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val isPeakHigh = file.truePeak > LoudnessTarget.PEAK_LIMIT
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        AppText(file.name, style = Type.title3.semibold(), maxLines = 2)
        AppText(factsOf(file), style = Type.subheadline, color = palette.secondary)
    }
    IntegratedReadout(file.integrated)
    ValueGrid(
        Value(textOf(R.string.levels_true_peak), fmt.tenth(file.truePeak), textOf(R.string.levels_unit_d_b_t_p), if (isPeakHigh) palette.warning else null),
        Value(textOf(R.string.levels_range), fmt.tenth(file.range), textOf(R.string.levels_unit_l_u)),
        Value(textOf(R.string.levels_loudest_short_term), fmt.tenth(file.loudestShortTerm), textOf(R.string.levels_unit_l_u_f_s)),
    )
    if (isPeakHigh) Notice(textOf(R.string.levels_peak_too_high), tone = Tone.WARNING)
}

@Composable
private fun factsOf(file: FileLoudness): String {
    val fmt = LocalFmt.current
    val channels = when (file.channels) {
        1 -> textOf(R.string.levels_mono)
        2 -> textOf(R.string.levels_stereo)
        else -> textOf(R.string.levels_mixed_channels, file.channels)
    }
    val rate = fmt.join(fmt.number(file.sampleRate / 1_000, if (file.sampleRate % 1_000 == 0.0) 0 else 1), textOf(R.string.app_unit_k_hz))
    return listOf(clock(file.duration), channels, rate).joinToString("  ·  ")
}

@Composable
private fun FileDetails(file: FileLoudness) {
    LoudnessChart({ file.timeline }, -40, textOf(R.string.levels_start), clock(file.duration), Modifier.fillsPage(), minHeight = 150.dp)
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        for (target in LoudnessTarget.entries) TargetRow(file, target)
    }
}

@Composable
private fun TargetRow(file: FileLoudness, target: LoudnessTarget) {
    val fmt = LocalFmt.current
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m)) {
        Column(Modifier.weight(1f).alignByBaseline(), Arrangement.spacedBy(2.dp)) {
            AppText("${textOf(target.title)} ${fmt.number(target.lufs.toDouble())}", style = Type.body.medium())
            AppText(textOf(target.adjustment(file.integrated, file.truePeak)), style = Type.subheadline, color = LocalPalette.current.secondary)
        }
        Readout(fmt.signed(target.distance(file.integrated)), Modifier.alignByBaseline(), textOf(R.string.levels_unit_l_u), 28.dp)
    }
}
