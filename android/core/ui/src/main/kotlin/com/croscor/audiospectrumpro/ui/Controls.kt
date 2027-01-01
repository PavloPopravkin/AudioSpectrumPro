package com.croscor.audiospectrumpro.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One of a few choices that all stay in sight. [title] is what the choice is about, for TalkBack. */
@Composable
fun <T> Segments(title: String, selection: T, choices: List<T>, name: @Composable (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHaptics.current
    CappedText {
        Row(
            modifier.fillMaxWidth().clip(Space.block).background(palette.strip).padding(2.dp).selectableGroup()
                .semantics { contentDescription = title },
            Arrangement.spacedBy(2.dp),
        ) {
            for (choice in choices) {
                val isChosen = choice == selection
                Box(
                    Modifier.weight(1f).height(44.dp).clip(Space.inner)
                        .background(if (isChosen) palette.chosen else palette.strip)
                        .selectable(isChosen, role = Role.RadioButton) { if (!isChosen) { haptics.tick(); onSelect(choice) } }
                        .padding(horizontal = 6.dp),
                    Alignment.Center,
                ) {
                    AppText(name(choice), style = if (isChosen) Type.subheadline.semibold() else Type.subheadline.medium(),
                        color = if (isChosen) palette.ink else palette.secondary, align = TextAlign.Center, maxLines = 1, shrinkTo = 0.65f)
                }
            }
        }
    }
}

/**
 * A value along a line. It follows the way of the finger and does not jump to where it was touched: a touch beside the
 * cap never makes a sound louder at once. [spoken] is the value in words, for TalkBack.
 */
@Composable
fun Fader(
    title: String,
    spoken: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    onEnd: () -> Unit = {},
    onChange: (Double) -> Unit,
) = Instrument {
    val palette = LocalPalette.current
    val length = range.endInclusive - range.start
    val current by rememberUpdatedState(value)
    // Where the finger is on the scale, also past its ends: on the way back the cap waits there for it.
    var finger by remember { mutableStateOf(0.0) }
    BoxWithConstraints(
        modifier.fillMaxWidth().height(Space.touch).semantics {
            contentDescription = title
            stateDescription = spoken
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.start.toFloat()..range.endInclusive.toFloat())
            setProgress { goal -> onChange(goal.toDouble().coerceIn(range)); onEnd(); true }
        },
    ) {
        val way = (constraints.maxWidth - with(androidx.compose.ui.platform.LocalDensity.current) { CAP_WIDTH.toPx() }).coerceAtLeast(1f)
        Canvas(
            Modifier.fillMaxSize().draggable(
                rememberDraggableState { delta ->
                    finger += delta / way * length
                    onChange(finger.coerceIn(range))
                },
                Orientation.Horizontal,
                onDragStarted = { finger = current },
                onDragStopped = { onEnd() },
            ),
        ) {
            val share = if (length > 0) ((value - range.start) / length).coerceIn(0.0, 1.0).toFloat() else 0f
            val cap = Size(CAP_WIDTH.toPx(), 30.dp.toPx())
            val gap = 3.dp.toPx()
            val line = 4.dp.toPx()
            val left = share * way
            val top = (size.height - line) / 2
            drawRect(palette.raised, Offset(0f, top), Size(size.width, line))
            drawRect(palette.secondary, Offset(0f, top), Size(left, line))
            drawRect(palette.background, Offset(left - gap, top), Size(cap.width + 2 * gap, line))
            drawRoundRect(palette.accent, Offset(left, (size.height - cap.height) / 2), cap, CornerRadius(2.dp.toPx()))
        }
    }
}

private val CAP_WIDTH = 12.dp

/**
 * Less and more, side by side: [onStep] gets -1 or 1, and goes on getting it while the finger stays down.
 * [spoken] is the value in words, for TalkBack.
 */
@Composable
fun StepButtons(
    title: String,
    spoken: String,
    modifier: Modifier = Modifier,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
    onStep: (Int) -> Unit,
) = Instrument {
    Row(modifier, Arrangement.spacedBy(Space.xs)) {
        StepKey(R.drawable.ic_minus, "$title ${Fmt.MINUS}", spoken, canDecrease) { onStep(-1) }
        StepKey(R.drawable.ic_plus, "$title +", spoken, canIncrease) { onStep(1) }
    }
}

@Composable
private fun StepKey(@DrawableRes icon: Int, description: String, spoken: String, isEnabled: Boolean, onStep: () -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState { haptics.tick(); onStep() }
    var isPressed by remember { mutableStateOf(false) }
    val press = Modifier.pointerInput(isEnabled) {
        if (isEnabled) detectTapGestures(onPress = {
            isPressed = true
            var hasRepeated = false
            val repeats = scope.launch {
                delay(450)
                while (true) { hasRepeated = true; step(); delay(90) }
            }
            // At the end of the range the key goes off under the finger, and that breaks this off too.
            val isTap = try {
                tryAwaitRelease()
            } finally {
                repeats.cancel()
                isPressed = false
            }
            if (isTap && !hasRepeated) step()
        })
    }
    Box(
        Modifier.size(Space.touch).clip(Space.block).background(if (isPressed) palette.chosen else palette.raised).then(press).semantics {
            contentDescription = description
            stateDescription = spoken
            role = Role.Button
            if (isEnabled) onClick { step(); true } else disabled()
        },
        Alignment.Center,
    ) { AppIcon(icon, null, size = 20.dp, tint = if (isEnabled) palette.ink else palette.tertiary) }
}

/** On and off, with its name in front. The whole line can be pressed. */
@Composable
fun SquareToggle(text: String, isOn: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHaptics.current
    val place by animateDpAsState(if (isOn) 23.dp else 3.dp, if (LocalReducedMotion.current) snap() else tween(150), label = "toggle")
    Row(
        modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch) { haptics.tick(); onChange(it) }
            .defaultMinSize(minHeight = Space.touch).padding(vertical = Space.s),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        AppText(text, Modifier.weight(1f))
        Box(Modifier.size(48.dp, 28.dp).clip(Space.block).background(if (isOn) palette.accent else palette.raised), Alignment.CenterStart) {
            Box(Modifier.offset(x = place).size(22.dp).clip(Space.inner).background(if (isOn) palette.onAccent else palette.secondary))
        }
    }
}
