package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.HelpButton
import com.croscor.audiospectrumpro.ui.HelpTopic
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.isCompactHeight
import com.croscor.audiospectrumpro.ui.textOf
import com.croscor.audiospectrumpro.ui.windowWidth

/** Sound level, loudness of a programme, loudness of a file. */
@Composable
fun LevelsScreen(env: AppEnvironment) {
    val model = env.model { LevelsModel(env) }
    var mode by env.settings.levelsMode.choice<LevelsMode>()
    val picker = @Composable { modifier: Modifier ->
        Segments(textOf(R.string.app_tab_levels), mode, LevelsMode.entries, { textOf(it.title) }, modifier) {
            mode = it
            env.analytics.event("levels_mode", mapOf("mode" to it.name.lowercase()))
        }
    }
    // A phone on its side has no height to give away: there the switch takes the place of the title. Half of a split screen
    // is as low, but too narrow for that.
    val isLow = isCompactHeight && windowWidth >= 530.dp
    ScreenFrame(
        env, textOf(R.string.app_tab_levels),
        actions = {
            if (mode == LevelsMode.FILE) FileShareButton(env, model.file)
            HelpButton(textOf(R.string.levels_help_title), if (mode == LevelsMode.LEVEL) levelTopics() else loudnessTopics())
        },
        center = if (isLow) ({ picker(Modifier.width(360.dp)) }) else null,
    ) {
        Column {
            if (!isLow) {
                Box(Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = Space.s), Alignment.Center) { picker(Modifier.widthIn(max = 480.dp)) }
            }
            when (mode) {
                LevelsMode.LEVEL -> MicrophoneGate(env) { SoundLevelView(env, model.level) }
                LevelsMode.LOUDNESS -> MicrophoneGate(env) { LoudnessView(env, model.loudness) }
                LevelsMode.FILE -> FileView(model.file)
            }
        }
    }
}

private val LevelsMode.title get() = when (this) {
    LevelsMode.LEVEL -> R.string.levels_mode_level
    LevelsMode.LOUDNESS -> R.string.levels_mode_loudness
    LevelsMode.FILE -> R.string.levels_mode_file
}

@Composable
private fun levelTopics() = listOf(
    HelpTopic(R.drawable.ic_ear, textOf(R.string.levels_help_weighting_title), textOf(R.string.levels_help_weighting_text)),
    HelpTopic(R.drawable.ic_timer, textOf(R.string.levels_help_speed_title), textOf(R.string.levels_help_speed_text)),
    HelpTopic(R.drawable.ic_crosshair, textOf(R.string.levels_help_accuracy_title), textOf(R.string.levels_help_accuracy_text)),
    HelpTopic(R.drawable.ic_clock_countdown, textOf(R.string.levels_help_safe_title), textOf(R.string.levels_help_safe_text)),
)

@Composable
private fun loudnessTopics() = listOf(
    HelpTopic(R.drawable.ic_waveform, textOf(R.string.levels_help_loudness_title), textOf(R.string.levels_help_loudness_text)),
    HelpTopic(R.drawable.ic_target, textOf(R.string.levels_help_targets_title), textOf(R.string.levels_help_targets_text)),
    HelpTopic(R.drawable.ic_arrow_line_up, textOf(R.string.levels_help_peak_title), textOf(R.string.levels_help_peak_text)),
)
