package com.croscor.audiospectrumpro.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Charts, dials, meters and keyboards run from left to right in every language. */
@Composable
fun Instrument(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content)

/**
 * A drawing that follows live data. [onDraw] runs once per frame of the display and gets its time in nanoseconds; read
 * the `LiveBox` in it, not outside. Only the drawing is made again, no composable runs: this is how 60 pictures a second
 * stay cheap. With [isRunning] off the last picture stands still.
 */
@Composable
fun LiveCanvas(modifier: Modifier = Modifier, isRunning: Boolean = true, onDraw: DrawScope.(time: Long) -> Unit) {
    val frame = remember { mutableLongStateOf(0) }
    LaunchedEffect(isRunning) {
        while (isRunning) withInfiniteAnimationFrameNanos { frame.longValue = it }
    }
    Instrument { Canvas(modifier) { onDraw(frame.longValue) } }
}

/** Width of the window, not of the display: half a tablet counts as a phone. */
val windowWidth: Dp @Composable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
val windowHeight: Dp @Composable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

/** A phone on its side: no height to give away. */
val isCompactHeight: Boolean @Composable get() = windowHeight < 480.dp
