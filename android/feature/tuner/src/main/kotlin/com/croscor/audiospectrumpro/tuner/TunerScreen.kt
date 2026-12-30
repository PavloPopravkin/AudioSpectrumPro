package com.croscor.audiospectrumpro.tuner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.Panel
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.StepButtons
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf

/** A placeholder with the concert pitch, which other screens read too. */
@Composable
fun TunerScreen(env: AppEnvironment) {
    var a4 by env.settings.a4
    val hz = LocalFmt.current.hz(a4)
    ScreenFrame(env, textOf(R.string.tuner_title)) {
        MicrophoneGate(env) {
            Column(Modifier.padding(horizontal = Space.edge), Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Readout("A", size = 96.dp)
                AppText(textOf(R.string.tuner_play_note), style = Type.title3, color = LocalPalette.current.secondary)
                Spacer(Modifier.weight(1f))
                Panel(Modifier.padding(bottom = Space.edge)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText("A4 = $hz", Modifier.weight(1f))
                        StepButtons("A4", hz, canDecrease = a4 > 400, canIncrease = a4 < 480) { a4 += it }
                    }
                }
            }
        }
    }
}
