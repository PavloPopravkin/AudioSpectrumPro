package com.croscor.audiospectrumpro.room

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.croscor.audiospectrumpro.room.RoomMeasurement.Method
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf
import kotlin.math.max

/** Before and during a measurement. Both are one page, so that the row of bars stays where it is and starts to move. */
@Composable
internal fun RoomMeasure(model: RoomModel) {
    val strip = @Composable { modifier: Modifier ->
        Instrument { LevelStrip(model.trace, model.sweep, if (model.isMeasuring) model.method else Method.SWEEP, model.isMeasuring, modifier) }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val height = maxHeight
        if (hasTwoColumns) {
            Row(Modifier.fillMaxSize().padding(horizontal = Space.edge), Arrangement.spacedBy(Space.xl)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height).padding(vertical = Space.s),
                    Arrangement.spacedBy(Space.m),
                ) {
                    Header(model)
                    Notes(model)
                    Spacer(Modifier.weight(1f))
                    Buttons(model)
                }
                strip(Modifier.weight(1f).fillMaxHeight().padding(vertical = Space.m))
            }
        } else {
            Page(height, { Header(model) }, { strip(Modifier.fillMaxSize()) }) {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
                    Notes(model)
                    // As high as both buttons, for the row of bars not to jump.
                    Box(Modifier.heightIn(min = 108.dp), Alignment.BottomCenter) { Buttons(model) }
                }
            }
        }
    }
}

/** The strip takes the height that the texts leave. On a small phone both ways to measure stay in sight, with large text it scrolls. */
@Composable
private fun Page(height: Dp, header: @Composable () -> Unit, strip: @Composable () -> Unit, foot: @Composable () -> Unit) {
    Layout(
        listOf(header, strip, foot),
        Modifier.verticalScroll(rememberScrollState()).widthIn(max = 640.dp + Space.edge * 2).padding(horizontal = Space.edge, vertical = Space.m),
    ) { (headers, strips, feet), constraints ->
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val head = headers.first().measure(loose)
        val low = feet.first().measure(loose)
        val room = (height - Space.m * 2).roundToPx()
        fun isRoomy(headerHeight: Dp, stripHeight: Dp, gap: Dp) =
            max(head.height, headerHeight.roundToPx()) + stripHeight.roundToPx() + 2 * gap.roundToPx() + low.height <= room
        val isTight = !isRoomy(170.dp, 140.dp, Space.l)
        val gap = (if (isTight) Space.m else Space.l).roundToPx()
        val headHeight = max(head.height, (if (isTight) 140.dp else 170.dp).roundToPx())
        val left = room - headHeight - low.height - 2 * gap
        val bars = strips.first().measure(Constraints.fixed(width, left.coerceIn((if (isTight) 80.dp else 140.dp).roundToPx(), 280.dp.roundToPx())))
        val extra = max(0, left - bars.height)
        val whole = headHeight + bars.height + low.height + 2 * gap + extra
        layout(width, whole) {
            head.placeRelative(0, 0)
            bars.placeRelative(0, headHeight + gap + extra / 2)
            low.placeRelative(0, whole - low.height)
        }
    }
}

@Composable
private fun Header(model: RoomModel) {
    val palette = LocalPalette.current
    Crossfade(model.isMeasuring, Modifier.fillMaxWidth(), if (LocalReducedMotion.current) snap() else tween(250), "header") { isMeasuring ->
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
            if (isMeasuring) {
                val (step, seconds) = model.progress
                if (seconds != null) {
                    val spoken = textOf(R.string.room_seconds_left, seconds)
                    Readout(LocalFmt.current.number(seconds.toDouble()), Modifier.clearAndSetSemantics { contentDescription = spoken }, textOf(R.string.app_unit_seconds), 96.dp)
                }
                AppText(textOf(step.text), Modifier.semantics { heading() }, Type.title2)
                if (step == RoomStep.ARMED) AppText(textOf(R.string.room_armed_note), color = palette.secondary)
            } else {
                val route = model.hub.route
                AppText(textOf(R.string.room_ready_title), Modifier.semantics { heading() }, titleStyle)
                AppText(
                    if (route.isBuiltInSpeaker || route.isWirelessOutput) textOf(R.string.room_ready_text) else textOf(R.string.room_ready_text_output, route.output),
                    color = palette.secondary,
                )
            }
        }
    }
}

/** The headline of the page, as large as on the iPhone. */
private val titleStyle = Type.title2.copy(fontSize = 28.sp, lineHeight = 34.sp)

private val RoomStep.text get() = when (this) {
    RoomStep.SILENCE -> R.string.room_step_silence
    RoomStep.SWEEP -> R.string.room_step_sweep
    RoomStep.ARMED -> R.string.room_step_armed
    RoomStep.FADE -> R.string.room_step_fade
    RoomStep.COMPUTING -> R.string.room_step_computing
}

/** Only what is not ready. */
@Composable
private fun Notes(model: RoomModel) {
    if (model.isMeasuring) return
    val route = model.hub.route
    val isQuiet = !route.isWirelessOutput && model.volume < RoomModel.ENOUGH_VOLUME
    val isLoud = model.isLoud && model.hub.playing == null
    if (model.interruption == null && !model.isOccupied && !route.isWirelessOutput && !isQuiet && !isLoud) return
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
        when (model.interruption) {
            RoomModel.Interruption.LEFT_TAB -> Notice(textOf(R.string.room_stopped_left_tab))
            RoomModel.Interruption.SOUND -> Notice(textOf(R.string.room_stopped_sound), tone = Tone.WARNING)
            RoomModel.Interruption.ROUTE -> Notice(textOf(R.string.room_stopped_route), tone = Tone.WARNING)
            null -> {}
        }
        if (model.isOccupied) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                Notice(textOf(R.string.room_generator_on), Modifier.weight(1f), Tone.WARNING)
                QuietButton(textOf(R.string.room_stop), model.hub::stopPlaying)
            }
        }
        if (route.isWirelessOutput) Notice(textOf(R.string.room_wireless, route.output), tone = Tone.WARNING)
        if (isQuiet) Notice(textOf(R.string.room_volume_low, LocalFmt.current.percent(model.volume)), tone = Tone.WARNING)
        if (isLoud) Notice(textOf(R.string.room_loud_here), tone = Tone.WARNING)
    }
}

@Composable
private fun Buttons(model: RoomModel) {
    if (model.isMeasuring) return QuietButton(textOf(R.string.app_cancel), model::cancel, Modifier.fillMaxWidth())
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        PrimaryButton(textOf(R.string.room_measure), { model.measure(Method.SWEEP) }, isEnabled = !model.isOccupied && !model.hub.route.isWirelessOutput)
        QuietButton(textOf(R.string.room_use_clap), { model.measure(Method.CLAP) }, Modifier.fillMaxWidth(), isEnabled = !model.isOccupied)
    }
}
