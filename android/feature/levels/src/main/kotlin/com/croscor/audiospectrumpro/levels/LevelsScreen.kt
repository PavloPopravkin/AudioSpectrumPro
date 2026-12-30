package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.Message
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.Panel
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.ValueTile
import com.croscor.audiospectrumpro.ui.textOf

private enum class LevelsMode { LEVEL, LOUDNESS, FILE }

/** A placeholder. The mode FILE is known to the shell: it needs no microphone. */
@Composable
fun LevelsScreen(env: AppEnvironment) {
    var mode by env.settings.levelsMode.choice<LevelsMode>()
    ScreenFrame(env, textOf(R.string.app_tab_levels)) {
        Column(Modifier.padding(horizontal = Space.edge), Arrangement.spacedBy(Space.l)) {
            Segments(textOf(R.string.app_tab_levels), mode, LevelsMode.entries, {
                textOf(when (it) {
                    LevelsMode.LEVEL -> R.string.levels_mode_level
                    LevelsMode.LOUDNESS -> R.string.levels_mode_loudness
                    LevelsMode.FILE -> R.string.levels_mode_file
                })
            }) { mode = it }
            if (mode == LevelsMode.FILE) {
                Message(R.drawable.ic_folder_open, textOf(R.string.levels_mode_file), textOf(R.string.app_mic_ask_text))
            } else {
                MicrophoneGate(env) {
                    Panel {
                        Readout(Fmt.NONE, unit = if (mode == LevelsMode.LEVEL) textOf(R.string.app_unit_d_b) else textOf(R.string.levels_unit_l_u_f_s), size = 96.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            ValueTile(textOf(R.string.levels_minimum), Fmt.NONE, Modifier.weight(1f))
                            ValueTile(textOf(R.string.levels_average), Fmt.NONE, Modifier.weight(1f))
                            ValueTile(textOf(R.string.levels_maximum), Fmt.NONE, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
