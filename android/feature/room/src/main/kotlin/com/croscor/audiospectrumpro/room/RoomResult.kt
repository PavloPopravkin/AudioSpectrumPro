package com.croscor.audiospectrumpro.room

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppDialog
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.ChoiceMenu
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.Heading
import com.croscor.audiospectrumpro.ui.Instrument
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.LocalReducedMotion
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.QuietButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Segments
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.ValueTile
import com.croscor.audiospectrumpro.ui.isRightToLeft
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf

/** A measured room: the time, what it is good for, the bands. */
@Composable
internal fun RoomResult(env: AppEnvironment, model: RoomModel, measurement: RoomMeasurement) {
    var isNaming by rememberSaveable { mutableStateOf(false) }
    var isTargetOpen by rememberSaveable { mutableStateOf(env.demoState == "target") }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            if (hasTwoColumns) {
                Row(Modifier.padding(Space.edge), Arrangement.spacedBy(Space.xl)) {
                    RoomSummary(measurement, model.opened, Modifier.weight(1f))
                    Details(env, model, measurement, Modifier.weight(1f)) { isTargetOpen = true }
                }
            } else {
                Column(Modifier.widthIn(max = 640.dp + Space.edge * 2).padding(Space.edge), Arrangement.spacedBy(Space.xl)) {
                    RoomSummary(measurement, model.opened)
                    Details(env, model, measurement) { isTargetOpen = true }
                }
            }
        }
        Buttons(model) { isNaming = true }
    }
    if (isNaming) NameDialog(suggestedName(model.store), { isNaming = false }) { isNaming = false; model.save(measurement, it) }
    if (isTargetOpen) TargetSheet(env.settings, measurement.seconds) { isTargetOpen = false }
}

@Composable
private fun suggestedName(store: RoomStore): String {
    val context = LocalContext.current
    return store.freeName { context.textOf(R.string.room_suggested_name, it) }
}

@Composable
private fun Details(env: AppEnvironment, model: RoomModel, measurement: RoomMeasurement, modifier: Modifier = Modifier, onTarget: () -> Unit) {
    val compared = model.compared
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.l)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Heading(textOf(R.string.room_per_band))
            if (compared != null) ComparisonLegend(model.opened?.name, compared.name)
            BandBars(measurement, model.opened?.name, compared)
        }
        BandNotes(measurement)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            val others = model.store.rooms.filter { it.id != model.opened?.id }
            if (others.isNotEmpty()) {
                // Names can be equal, dates tell them apart.
                val title: @Composable (SavedRoom?) -> String = { room ->
                    if (room == null) textOf(R.string.room_compare_none) else "${room.name} · ${LocalFmt.current.date(room.measurement.date)}"
                }
                ChoiceMenu(compared, listOf(null) + others, title, model::compare) { open ->
                    QuietButton(textOf(R.string.room_compare), open, isOn = compared != null, icon = R.drawable.ic_chart_bar)
                }
            }
            QuietButton(textOf(R.string.room_target), onTarget, icon = R.drawable.ic_ruler)
        }
        Decay(measurement, isOpenAtFirst = env.demoState == "saved")
    }
}

@Composable
private fun Decay(measurement: RoomMeasurement, isOpenAtFirst: Boolean) {
    val bands = measurement.bands.filter { it.seconds != null }
    var hz by rememberSaveable { mutableDoubleStateOf(1_000.0) }
    val band = bands.firstOrNull { it.hz == hz } ?: bands.firstOrNull() ?: return
    val fmt = LocalFmt.current
    Disclosure(textOf(R.string.room_decay), isOpenAtFirst) {
        Instrument { Segments(textOf(R.string.room_decay), band.hz, bands.map { it.hz }, { fmt.axis(it) }) { hz = it } }
        DecayChart(band, Modifier.fillMaxWidth().height(200.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
            ValueTile(textOf(R.string.room_decay_from), band.basis?.name ?: Fmt.NONE, Modifier.weight(1f))
            ValueTile(textOf(R.string.room_decay_range), fmt.number(band.range), Modifier.weight(1f), textOf(R.string.app_unit_d_b))
            ValueTile(textOf(R.string.room_decay_bend), fmt.number(band.bend, 1), Modifier.weight(1f), "‰")
        }
    }
}

/** A heading that opens what belongs to it. */
@Composable
private fun Disclosure(title: String, isOpenAtFirst: Boolean, content: @Composable ColumnScope.() -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(isOpenAtFirst) }
    val isReduced = LocalReducedMotion.current
    val turn = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f
    val angle by animateFloatAsState(if (isOpen) turn else 0f, if (isReduced) snap() else tween(200), label = "arrow")
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { isOpen = !isOpen }
                .semantics { if (isOpen) collapse { isOpen = false; true } else expand { isOpen = true; true } }
                .defaultMinSize(minHeight = Space.touch),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(title, Modifier.weight(1f).semantics { heading() }, Type.headline)
            AppIcon(R.drawable.ic_caret_right, null, Modifier.rotate(angle), 20.dp, LocalPalette.current.secondary)
        }
        AnimatedVisibility(
            isOpen, enter = if (isReduced) EnterTransition.None else expandVertically(tween(200)) + fadeIn(tween(200)),
            exit = if (isReduced) ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(200)),
        ) { Column(Modifier.padding(top = Space.m), Arrangement.spacedBy(Space.m), content = content) }
    }
}

// Buttons

@Composable
private fun Buttons(model: RoomModel, onSave: () -> Unit) {
    val isSaved = model.opened != null
    // Under two columns as wide as both.
    val width = if (hasTwoColumns) Modifier else Modifier.widthIn(max = 640.dp + Space.edge * 2)
    Column(width.fillMaxWidth().padding(horizontal = Space.edge, vertical = Space.s), Arrangement.spacedBy(Space.s)) {
        if (model.isSaveFailed && !isSaved) Notice(textOf(R.string.room_save_failed), tone = Tone.BAD)
        val again = textOf(R.string.room_measure_again)
        if (isSaved) TwoButtons(textOf(R.string.room_close), { model.open(null) }, again, model::reset)
        else TwoButtons(again, model::reset, textOf(R.string.room_save), onSave)
    }
}

/** Side by side if both texts fit, otherwise the [main] one above the other. */
@Composable
private fun TwoButtons(quiet: String, onQuiet: () -> Unit, main: String, onMain: () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val measurer = rememberTextMeasurer()
    val needed = measurer.measure(quiet, Type.subheadline.medium()).size.width + measurer.measure(main, Type.headline).size.width
    // The edges inside of both buttons and the space between them.
    if (needed + with(LocalDensity.current) { 80.dp.roundToPx() } <= constraints.maxWidth) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            QuietButton(quiet, onQuiet, Modifier.defaultMinSize(minHeight = 52.dp))
            PrimaryButton(main, onMain, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            PrimaryButton(main, onMain)
            QuietButton(quiet, onQuiet, Modifier.fillMaxWidth())
        }
    }
}

/** A line of text stands at the top of a field that is higher than it. */
internal val inTheMiddle = TextFieldDecorator { line -> Box(contentAlignment = Alignment.CenterStart) { line() } }

@Composable
private fun NameDialog(suggested: String, onCancel: () -> Unit, onSave: (String) -> Unit) {
    val palette = LocalPalette.current
    // Selected, so that typing replaces it.
    val field = rememberTextFieldState(suggested, TextRange(0, suggested.length))
    val focus = remember { FocusRequester() }
    val save = { onSave(field.text.trim().toString().ifEmpty { suggested }) }
    val label = textOf(R.string.room_room_name)
    AppDialog(textOf(R.string.room_save_title), textOf(R.string.room_save), save, onCancel) {
        BasicTextField(
            field, Modifier.fillMaxWidth().background(palette.raised, Space.block).focusRequester(focus).semantics { contentDescription = label }
                .defaultMinSize(minHeight = Space.touch).padding(horizontal = 14.dp, vertical = Space.m),
            textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.accent), lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), onKeyboardAction = { save() },
            decorator = inTheMiddle,
        )
    }
    LaunchedEffect(focus) { focus.requestFocus() }
}

// The parts of a result, on the screen and in a shared picture

/** The one number and what it means. */
@Composable
internal fun RoomSummary(measurement: RoomMeasurement, room: SavedRoom?, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        if (room != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AppText(room.name, Modifier.semantics { heading() }, Type.title2)
                AppText(fmt.date(measurement.date), style = Type.subheadline, color = palette.secondary)
            }
        }
        val seconds = measurement.seconds
        if (seconds != null) {
            // The mark keeps the sign in front of the number in a line from right to left.
            val sign = if (measurement.isReliable) "" else if (fmt.locale.isRightToLeft) "\u200E≈" else "≈"
            Readout(sign + fmt.number(seconds, 2), unit = textOf(R.string.app_unit_seconds), size = 96.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // In the middle of the first line, whatever the size of the text.
                val drop = with(LocalDensity.current) { ((Type.subheadline.lineHeight.toDp() - 18.dp) / 2).coerceAtLeast(0.dp) }
                val tolerance = fmt.seconds(maxOf(0.01, measurement.deviation ?: 0.0))
                AppIcon(if (measurement.isReliable) R.drawable.ic_check_circle_fill else R.drawable.ic_warning_fill, null, Modifier.padding(top = drop), 18.dp,
                    if (measurement.isReliable) palette.good else palette.warning)
                AppText(textOf(if (measurement.isReliable) R.string.room_reliable else R.string.room_rough, tolerance), style = Type.subheadline.medium(), color = palette.secondary)
            }
            AppText(textOf(RoomCharacter.of(seconds).text), Modifier.padding(top = Space.xs), Type.title3)
        }
        val ratio = measurement.bassRatio
        if (ratio != null && ratio >= 1.4) AppText(textOf(R.string.room_bass_heavy, fmt.number(ratio, 1)), color = palette.secondary)
    }
}

private val RoomCharacter.text get() = when (this) {
    RoomCharacter.STUDIO -> R.string.room_good_studio
    RoomCharacter.SPEECH -> R.string.room_good_speech
    RoomCharacter.STAGE -> R.string.room_good_stage
    RoomCharacter.MUSIC -> R.string.room_good_music
    RoomCharacter.CONCERT -> R.string.room_good_concert
    RoomCharacter.BOOMY -> R.string.room_good_boomy
}

/** Says in words which bars are missing or uncertain, and why. */
@Composable
private fun BandNotes(measurement: RoomMeasurement) {
    val failed = measurement.bands.filter { it.flaw != null }
    val isRough = measurement.bands.any { it.seconds != null && it.isRough }
    if (!measurement.isOverloaded && failed.isEmpty() && !isRough) return
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        if (measurement.isOverloaded) Notice(textOf(R.string.room_overloaded), tone = Tone.WARNING)
        for (band in failed) Notice(reasonOf(band), tone = Tone.WARNING)
        if (failed.any { it.flaw == BandDecay.Flaw.TOO_QUIET }) Notice(adviceFor(measurement.method))
        if (isRough) Notice(textOf(R.string.room_rough_bands))
    }
}

/** [name] is null for a room without one. */
@Composable
private fun ComparisonLegend(name: String?, other: String) {
    val ink = LocalPalette.current.ink
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((text, strength) in listOf((name ?: textOf(R.string.room_this_room)) to 1f, other to 0.4f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).alpha(strength).background(ink))
                AppText(text, style = Type.footnote, color = if (strength == 1f) ink else LocalPalette.current.secondary)
            }
        }
    }
}

@Composable
internal fun reasonOf(band: BandDecay): String {
    val name = bandName(band.hz)
    if (band.flaw != BandDecay.Flaw.TOO_QUIET) return textOf(R.string.room_band_not_straight, name)
    val fmt = LocalFmt.current
    return textOf(R.string.room_band_too_quiet, name, fmt.db(band.range, 0), fmt.db(DecayAnalysis.RANGE_T10, 0))
}

@Composable
internal fun adviceFor(method: RoomMeasurement.Method) =
    textOf(if (method == RoomMeasurement.Method.SWEEP) R.string.room_advice_sweep else R.string.room_advice_clap)

/** What goes into a shared picture. */
@Composable
internal fun RoomPicture(measurement: RoomMeasurement, room: SavedRoom?, compared: SavedRoom?) = Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
    RoomSummary(measurement, room)
    if (compared != null) ComparisonLegend(room?.name, compared.name)
    BandBars(measurement, room?.name, compared)
    BandNotes(measurement)
}
