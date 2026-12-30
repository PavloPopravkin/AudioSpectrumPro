package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.audio.WhileListening
import com.croscor.audiospectrumpro.data.choice
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.semibold
import com.croscor.audiospectrumpro.ui.textOf

/** Seven times a second a new reading comes in. Each part reads it on its own, so that nothing else is made again. */
@Composable
internal fun SoundLevelView(env: AppEnvironment, session: LevelSession) {
    var weighting by env.settings.levelsWeighting.choice<Weighting>()
    var speed by env.settings.levelsSpeed.choice<TimeWeighting>()
    WhileListening(env.hub, session::start, session::stop)
    MeterLayout(
        answer = {
            LevelNumber(session, weighting, speed)
            Likeness(session)
            CalibrationRow(session)
            // Keeps its place, so that a remark does not push the chart.
            Box(Modifier.fillMaxWidth().heightIn(min = 36.dp)) { Remark(session, weighting) }
        },
        details = {
            LevelValues(session, weighting, speed)
            HistoryChart(session, weighting, speed)
        },
        controls = { LevelControls(weighting, { weighting = it }, speed, { speed = it }, session::startOver) },
    )
    if (session.isCalibrating) CalibrationSheet(env, session)
}

/** Larger than any other number in the app: it has to be read from two metres. */
@Composable
private fun LevelNumber(session: LevelSession, weighting: Weighting, speed: TimeWeighting) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val level = session.reading[weighting]?.trace(speed)?.now?.plus(session.calibration.offset)
    val name = textOf(R.string.levels_mode_level)
    val unit = unitOf(weighting)
    val speedName = nameOf(speed)
    Row(
        Modifier.tight(Space.m).clearAndSetSemantics {
            contentDescription = if (level == null) name else "$name: ${fmt.number(level)} $unit $speedName"
        },
        Arrangement.spacedBy(Space.m),
    ) {
        // Nothing for the first half second: a dash of this size would flash like an error.
        Readout(
            if (level == null) "00.0" else fmt.tenth(level),
            Modifier.weight(1f, fill = false).alignByBaseline().alpha(if (level == null) 0f else 1f), size = LocalMeterRoom.current.level,
        )
        Column(Modifier.alignByBaseline()) {
            AppText(unit, style = Type.largeTitle.semibold().copy(fontFamily = Type.condensed), maxLines = 1)
            AppText(speedName, style = Type.title3, color = palette.secondary, maxLines = 1)
        }
    }
}

/** Takes away the empty strip that a large font has above and below its digits. */
private fun Modifier.tight(vertical: Dp) = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    val strip = vertical.roundToPx()
    layout(content.width, (content.height - 2 * strip).coerceAtLeast(0)) { content.placeRelative(0, -strip) }
}

@Composable
private fun Likeness(session: LevelSession) =
    AppText(session.steadyLevel?.let { textOf(Surroundings.at(it).text) } ?: " ", style = Type.title2.medium())

@Composable
private fun CalibrationRow(session: LevelSession) {
    val current = session.calibration.current
    val state = @Composable { modifier: Modifier ->
        Row(modifier, Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            val palette = LocalPalette.current
            AppIcon(if (current == null) R.drawable.ic_plus_minus else R.drawable.ic_check_circle, null, size = 18.dp, tint = palette.secondary)
            AppText(
                if (current == null) textOf(R.string.levels_estimate) else textOf(R.string.levels_calibrated_on, LocalFmt.current.day(current.date)),
                style = Type.subheadline, color = palette.secondary,
            )
        }
    }
    val button = @Composable { QuietButton(textOf(R.string.levels_calibrate), session::calibrate) }
    if (isLargeText) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) { state(Modifier); button() }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) { state(Modifier.weight(1f)); button() }
    }
}

@Composable
private fun Remark(session: LevelSession, weighting: Weighting) {
    val level = session.steadyLevel
    when {
        session.reading.isClipping -> Notice(textOf(R.string.levels_clipping), tone = Tone.BAD)
        level == null -> Unit
        level < 35 -> Notice(textOf(R.string.levels_below_microphone))
        weighting == Weighting.A && level >= Exposure.CONCERN -> Notice(
            textOf(R.string.levels_safe_time, LocalFmt.current.spokenTime(Exposure.spoken(Exposure.safeTime(level)))),
            tone = if (level >= Exposure.DANGER) Tone.BAD else if (level >= Exposure.LIMIT) Tone.WARNING else Tone.INFO,
        )
    }
}

@Composable
private fun LevelValues(session: LevelSession, weighting: Weighting, speed: TimeWeighting) {
    val fmt = LocalFmt.current
    val channel = session.reading[weighting]
    val trace = channel?.trace(speed)
    val offset = session.calibration.offset
    fun text(dBFS: Double?) = fmt.tenth((dBFS ?: Double.NaN) + offset)
    ValueGrid(
        Value(textOf(R.string.levels_minimum), text(trace?.min)),
        Value(textOf(R.string.levels_average), text(channel?.average)),
        Value(textOf(R.string.levels_maximum), text(trace?.max)),
        Value(textOf(R.string.levels_time), clock(session.reading.elapsed)),
    )
}

@Composable
private fun HistoryChart(session: LevelSession, weighting: Weighting, speed: TimeWeighting) {
    val curve = remember(session, weighting, speed) { LevelCurve(session, weighting, speed) }
    val fmt = LocalFmt.current
    val name = textOf(R.string.levels_level_chart)
    val average = textOf(R.string.levels_average)
    val unit = unitOf(weighting)
    LevelChart(
        curve, textOf(R.string.levels_last_minutes, 3), textOf(R.string.levels_now), places = SoundLevelMeter.SLOT_COUNT, modifier = Modifier.fillsPage(),
        spoken = {
            val level = session.reading[weighting]?.average?.plus(session.calibration.offset)
            if (level == null) name else "$name. $average ${fmt.number(level)} $unit"
        },
    )
}

/** Average of every half second with the extremes around it. */
private class LevelCurve(private val session: LevelSession, private val weighting: Weighting, private val speed: TimeWeighting) : Curve(30, 20, 130) {
    private var history: List<LevelReading.Slot?> = emptyList()
    private var offset = 0.0
    override var top = 110
        private set
    override val size get() = history.size

    override fun update() {
        history = session.reading[weighting]?.history ?: emptyList()
        offset = session.calibration.offset
        top = 110
        for (index in history.indices) if (high(index) > 110) top = highestTop
    }

    override fun line(index: Int) = history[index]?.average?.plus(offset) ?: Double.NaN
    override fun low(index: Int) = history[index]?.span(speed)?.low?.plus(offset) ?: Double.NaN
    override fun high(index: Int) = history[index]?.span(speed)?.high?.plus(offset) ?: Double.NaN
}

@Composable
private fun LevelControls(
    weighting: Weighting, onWeighting: (Weighting) -> Unit, speed: TimeWeighting, onSpeed: (TimeWeighting) -> Unit, startOver: () -> Unit,
) = BoxWithConstraints {
    val weightings = @Composable { modifier: Modifier -> Segments(textOf(R.string.levels_frequency_weighting), weighting, Weighting.entries, { it.name }, modifier, onWeighting) }
    val speeds = @Composable { modifier: Modifier -> Segments(textOf(R.string.levels_time_weighting), speed, TimeWeighting.entries, { nameOf(it) }, modifier, onSpeed) }
    val restart = textOf(R.string.levels_start_over)
    if (maxWidth >= 320.dp && !isLargeText) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            weightings(Modifier.weight(1f))
            speeds(Modifier.weight(1.1f))
            QuietButton(R.drawable.ic_arrow_counter_clockwise, restart, startOver)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            weightings(Modifier)
            speeds(Modifier)
            QuietButton(restart, startOver, icon = R.drawable.ic_arrow_counter_clockwise)
        }
    }
}
