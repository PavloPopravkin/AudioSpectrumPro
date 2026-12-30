package com.croscor.audiospectrumpro.generator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.Fader
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.Panel
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.ValueTile
import com.croscor.audiospectrumpro.ui.textOf

/** A placeholder. What it will play goes to `env.hub.play(source, Player.GENERATOR)`; every other tab then has a stop button. */
@Composable
fun GeneratorScreen(env: AppEnvironment) {
    val frequency by env.settings.generatorFrequency
    var level by remember { mutableStateOf(-20.0) }
    val fmt = LocalFmt.current
    ScreenFrame(env, textOf(R.string.generator_title)) {
        Column(Modifier.padding(horizontal = Space.edge), Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            val (value, unit) = fmt.hzParts(frequency)
            Readout(value, unit = unit, size = 96.dp)
            Spacer(Modifier.weight(1f))
            Panel(spacing = Space.xs) {
                ValueTile(textOf(R.string.generator_level), fmt.number(level), unit = textOf(R.string.app_unit_d_b))
                Fader(textOf(R.string.generator_level), fmt.db(level, 0), level, -60.0..0.0) { level = it }
            }
            PrimaryButton(textOf(R.string.generator_play), {}, Modifier.padding(bottom = Space.edge), icon = R.drawable.ic_play_fill)
        }
    }
}
