package com.croscor.audiospectrumpro.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * Runs the analysis of a screen only while the screen is there and the microphone delivers.
 * [start] is called again after an interruption and after another microphone was plugged in, because the sample rate may
 * be a new one; [stop] always comes between.
 */
@Composable
fun WhileListening(hub: AudioHub, start: () -> Unit, stop: () -> Unit) {
    val currentStart by rememberUpdatedState(start)
    val currentStop by rememberUpdatedState(stop)
    val isListening = hub.phase == AudioHub.Phase.LISTENING
    DisposableEffect(hub, isListening, hub.capture) {
        if (isListening) currentStart()
        onDispose { if (isListening) currentStop() }
    }
}
