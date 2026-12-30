package com.croscor.audiospectrumpro.room

import androidx.compose.runtime.Composable
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.BarButton
import com.croscor.audiospectrumpro.ui.Message
import com.croscor.audiospectrumpro.ui.MicrophoneGate
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.ScreenFrame
import com.croscor.audiospectrumpro.ui.textOf

/** A placeholder. Saved rooms will be read outside of the gate, because they need no microphone. */
@Composable
fun RoomScreen(env: AppEnvironment) {
    ScreenFrame(env, textOf(R.string.room_title), actions = { BarButton(R.drawable.ic_list_bullets, textOf(R.string.room_title), {}) }) {
        MicrophoneGate(env) {
            Message(R.drawable.ic_bank, textOf(R.string.room_ready_title), textOf(R.string.room_ready_text), action = textOf(R.string.room_measure) to {})
        }
    }
}
