package com.croscor.audiospectrumpro.levels

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf

@Composable
internal fun LoudnessView(env: AppEnvironment, session: LoudnessSession) {
    var lufs by env.settings.levelsTarget
    val target = LoudnessTarget.of(lufs)
    val menu = @Composable { TargetMenu(target) { lufs = it.lufs } }
    WhileListening(env.hub, session::start, session::stop)
    MeterLayout(
        answer = {
            ProgrammeLoudness(session, target, if (isLargeText) null else menu)
            if (isLargeText) menu()
            Column(Modifier.padding(top = Space.s).alpha(if (session.isPaused) 0.5f else 1f), Arrangement.spacedBy(Space.m)) {
                LoudnessBar(textOf(R.string.levels_momentary), { session.reading.momentary }, target)
                LoudnessBar(textOf(R.string.levels_short_term), { session.reading.shortTerm }, target)
            }
            LoudnessRemark(session, env.hub.route.isBuiltInMicrophone)
        },
        details = {
            LoudnessValues(session)
            LoudnessChart({ session.reading.timeline }, -60, textOf(R.string.levels_start), textOf(R.string.levels_now), Modifier.fillsPage(), target.lufs)
        },
        controls = { LoudnessControls(session) },
    )
}

@Composable
private fun ProgrammeLoudness(session: LoudnessSession, target: LoudnessTarget, menu: (@Composable () -> Unit)?) {
    val loudness = session.reading.integrated
    IntegratedReadout(loudness, if (loudness.isNaN()) textOf(R.string.levels_too_quiet) else distanceText(target.distance(loudness)), menu)
}

@Composable
private fun LoudnessRemark(session: LoudnessSession, isPhone: Boolean) {
    if (session.reading.truePeak > LoudnessTarget.PEAK_LIMIT) {
        Notice(textOf(R.string.levels_peak_too_high), tone = Tone.WARNING)
    } else if (isPhone) {
        Notice(textOf(R.string.levels_microphone_loudness))
    }
}

@Composable
private fun LoudnessValues(session: LoudnessSession) {
    val fmt = LocalFmt.current
    val reading = session.reading
    ValueGrid(
        Value(textOf(R.string.levels_range), fmt.tenth(reading.range), textOf(R.string.levels_unit_l_u)),
        Value(textOf(R.string.levels_true_peak), fmt.tenth(reading.truePeak), textOf(R.string.levels_unit_d_b_t_p),
            if (reading.truePeak > LoudnessTarget.PEAK_LIMIT) LocalPalette.current.warning else null),
        Value(textOf(if (session.isPaused) R.string.levels_paused else R.string.levels_time), clock(reading.elapsed)),
    )
}

/**
 * The large number of a programme or a file. [remark] is what it means: below the number, on a phone beside it, because
 * that line of height goes to the chart. [accessory] stands beside the title, where it never meets the number.
 */
@Composable
internal fun IntegratedReadout(loudness: Double, remark: String? = null, accessory: (@Composable () -> Unit)? = null) {
    val room = LocalMeterRoom.current
    val name = textOf(R.string.levels_integrated)
    val unit = textOf(R.string.levels_unit_l_u_f_s)
    val value = LocalFmt.current.tenth(loudness)
    val number = @Composable { modifier: Modifier ->
        Readout(value, modifier.clearAndSetSemantics { contentDescription = "$name: $value $unit" }, unit, room.programme)
    }
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            AppText(name, Modifier.clearAndSetSemantics {}, Type.subheadline, LocalPalette.current.secondary)
            if (accessory != null) Box(Modifier.weight(1f), Alignment.CenterEnd) { accessory() }
        }
        if (remark == null) {
            number(Modifier)
        } else if (room == MeterRoom.LARGE || isLargeText) {
            number(Modifier)
            AppText(remark, Modifier.padding(top = Space.m), Type.title2.medium())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.CenterVertically) {
                number(Modifier)
                AppText(remark, Modifier.weight(1f), Type.title3.medium())
            }
        }
    }
}

/** A moving meter from −60 to 0 LUFS with a mark at the target. */
@Composable
private fun LoudnessBar(title: String, loudness: () -> Double, target: LoudnessTarget) {
    val palette = LocalPalette.current
    val value = loudness()
    // As long as the pause between two readings: the bar never stops on the way.
    val length = animateFloatAsState(barShare(if (value.isNaN()) -60.0 else value), tween(150, easing = LinearEasing), label = title)
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(title, Modifier.weight(1f), Type.subheadline, palette.secondary)
            Readout(LocalFmt.current.tenth(value), size = LocalMeterRoom.current.bar)
        }
        Instrument {
            Canvas(Modifier.fillMaxWidth().height(26.dp)) {
                val top = 6.dp.toPx()
                val thickness = size.height - 2 * top
                drawRect(palette.raised, Offset(0f, top), Size(size.width, thickness))
                drawRect(palette.ink, Offset(0f, top), Size(size.width * length.value, thickness))
                val mark = size.width * barShare(target.lufs.toDouble())
                drawRect(palette.background, Offset(mark - 4.dp.toPx(), 0f), Size(8.dp.toPx(), size.height))
                drawRect(palette.ink, Offset(mark - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
            }
        }
    }
}

private fun barShare(loudness: Double) = ((loudness + 60) / 60).coerceIn(0.0, 1.0).toFloat()

/** [timeline] is read in the drawing. [bottom] is the lower end of the scale, whose upper end is 0 LUFS. */
@Composable
internal fun LoudnessChart(
    timeline: () -> DoubleArray, bottom: Int, leading: String, trailing: String, modifier: Modifier = Modifier, target: Int? = null, minHeight: Dp = 76.dp,
) {
    val curve = remember(bottom, timeline) { TimelineCurve(bottom, timeline) }
    val fmt = LocalFmt.current
    val name = textOf(R.string.levels_loudness_chart)
    val loudest = textOf(R.string.levels_loudest_short_term)
    val unit = textOf(R.string.levels_unit_l_u_f_s)
    LevelChart(curve, leading, trailing, target = target, modifier = modifier, minHeight = minHeight, spoken = {
        val highest = timeline().filterNot { it.isNaN() }.maxOrNull()
        if (highest == null) name else "$name. $loudest ${fmt.tenth(highest)} $unit"
    })
}

private class TimelineCurve(bottom: Int, private val timeline: () -> DoubleArray) : Curve(bottom, if (bottom < -40) 20 else 10, 0) {
    private var points = DoubleArray(0)
    override val size get() = points.size
    override fun update() { points = timeline() }
    override fun line(index: Int) = points[index]
}

@Composable
private fun TargetMenu(target: LoudnessTarget, onSelect: (LoudnessTarget) -> Unit) {
    val name = textOf(R.string.levels_target)
    ChoiceMenu(target, LoudnessTarget.entries, { labelOf(it) }, onSelect) { open ->
        val label = labelOf(target)
        QuietButton(label, open, Modifier.semantics { contentDescription = "$name: $label" }, icon = R.drawable.ic_target)
    }
}

@Composable
private fun labelOf(target: LoudnessTarget): String {
    val fmt = LocalFmt.current
    return "${textOf(target.title)} ${fmt.join(fmt.number(target.lufs.toDouble()), textOf(R.string.levels_unit_l_u_f_s))}"
}

@Composable
private fun LoudnessControls(session: LoudnessSession) = Actions {
    QuietButton(
        textOf(if (session.isPaused) R.string.levels_resume else R.string.levels_pause), session::togglePause, isOn = session.isPaused,
        icon = if (session.isPaused) R.drawable.ic_play_fill else R.drawable.ic_pause_fill,
    )
    QuietButton(textOf(R.string.levels_start_over), session::startOver, icon = R.drawable.ic_arrow_counter_clockwise)
}

/** Buttons in a row, below each other where they do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Actions(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) { content() }
