package com.croscor.audiospectrumpro.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.Player

/**
 * The frame of every tab: the settings, the stop button of a generator that plays in the background, the title, and the
 * [actions] of the screen at the end. [center] stands in the place of the title, for a phone on its side.
 * The shell has taken care of the edges of the system: [content] may use all of its room.
 */
@Composable
fun ScreenFrame(
    env: AppEnvironment,
    title: String,
    actions: @Composable () -> Unit = {},
    center: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TitleBar(
            start = {
                BarButton(R.drawable.ic_gear_six, textOf(R.string.app_settings), env.openSettings)
                if (env.isGeneratorElsewhere) {
                    BarButton(R.drawable.ic_speaker_high_fill, textOf(R.string.app_stop_generator), { env.hub.stopPlaying() })
                }
            },
            end = actions,
        ) { if (center != null) center() else ScreenTitle(title) }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

@Composable
internal fun ScreenTitle(text: String) = CappedText {
    AppText(text, Modifier.semantics { heading() }, Type.headline, align = TextAlign.Center, maxLines = 1, shrinkTo = 0.75f)
}

/** Something at the start, something at the end, and between them the title: in the middle of the bar if it fits there. */
@Composable
internal fun TitleBar(start: (@Composable () -> Unit)?, end: (@Composable () -> Unit)?, title: @Composable () -> Unit) {
    Layout(
        contents = listOf({ Row(verticalAlignment = Alignment.CenterVertically) { start?.invoke() } },
            { Row(verticalAlignment = Alignment.CenterVertically) { end?.invoke() } }, { Box { title() } }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xs),
    ) { (starts, ends, titles), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val first = starts.first().measure(loose)
        val last = ends.first().measure(loose.copy(maxWidth = (loose.maxWidth - first.width).coerceAtLeast(0)))
        val gap = Space.s.roundToPx()
        val room = (constraints.maxWidth - first.width - last.width - 2 * gap).coerceAtLeast(0)
        val middle = titles.first().measure(loose.copy(maxWidth = room))
        val height = maxOf(56.dp.roundToPx(), first.height, last.height, middle.height)
        layout(constraints.maxWidth, height) {
            val least = first.width + gap
            val centered = (constraints.maxWidth - middle.width) / 2
            first.placeRelative(0, (height - first.height) / 2)
            last.placeRelative(constraints.maxWidth - last.width, (height - last.height) / 2)
            middle.placeRelative(centered.coerceIn(least, maxOf(least, least + room - middle.width)), (height - middle.height) / 2)
        }
    }
}
