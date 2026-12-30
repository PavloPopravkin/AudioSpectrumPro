package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppEnvironment
import com.croscor.audiospectrumpro.ui.AppSheet
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.Fmt
import com.croscor.audiospectrumpro.ui.LocalCloseSheet
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Notice
import com.croscor.audiospectrumpro.ui.Panel
import com.croscor.audiospectrumpro.ui.PrimaryButton
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.StepButtons
import com.croscor.audiospectrumpro.ui.Tone
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.textOf

/** Compares the phone with another sound level meter: the person enters what the meter shows, the phone follows at once. */
@Composable
internal fun CalibrationSheet(env: AppEnvironment, session: LevelSession) =
    AppSheet(textOf(R.string.levels_calibrate_title), { session.isCalibrating = false }, isFullHeight = true, canCancel = true) {
        val comparison = session.comparison
        val calibration = session.calibration
        val close = LocalCloseSheet.current
        Steps()
        Panel(spacing = Space.l) {
            PhoneLevel(session)
            Entry(comparison)
            if (comparison.isTooFar) Notice(textOf(R.string.levels_calibrate_too_far), tone = Tone.WARNING)
        }
        PrimaryButton(textOf(R.string.levels_save), {
            comparison.offset?.let {
                calibration.save(it)
                env.analytics.event("levels_calibrate")
                close()
            }
        }, isEnabled = comparison.offset != null && !comparison.isTooFar)
        Notice(textOf(R.string.levels_calibrate_note))
        if (calibration.current != null) {
            Box(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { calibration.remove(); close() }.defaultMinSize(minHeight = Space.touch),
                Alignment.Center,
            ) { AppText(textOf(R.string.levels_remove_calibration), color = LocalPalette.current.bad) }
        }
    }

@Composable
private fun Steps() {
    val steps = listOf(R.string.levels_calibrate_step_place, R.string.levels_calibrate_step_noise, R.string.levels_calibrate_step_settings)
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        steps.forEachIndexed { index, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                AppText(LocalFmt.current.number(index + 1.0), Modifier.alignByBaseline(), Type.headline)
                AppText(textOf(text), Modifier.weight(1f).alignByBaseline(), color = LocalPalette.current.secondary)
            }
        }
    }
}

@Composable
private fun PhoneLevel(session: LevelSession) = Column {
    val level = session.reading[Weighting.A]?.trace(TimeWeighting.SLOW)?.now ?: Double.NaN
    AppText(textOf(R.string.levels_phone_shows), style = Type.subheadline, color = LocalPalette.current.secondary)
    Readout(LocalFmt.current.tenth(level + session.comparison.shownOffset), unit = "${unitOf(Weighting.A)} ${textOf(R.string.levels_slow)}")
}

@Composable
private fun Entry(comparison: Comparison) = Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val density = LocalDensity.current
    val name = textOf(R.string.levels_meter_shows)
    val size = with(density) { minOf(40.dp * fontScale, 64.dp).toSp() }
    val style = TextStyle(palette.ink, size, FontWeight.SemiBold, fontFamily = Type.number)
    AppText(name, style = Type.subheadline, color = palette.secondary)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            comparison.typed, comparison::type, Modifier.weight(1f).semantics { contentDescription = name }, textStyle = style, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), cursorBrush = SolidColor(palette.accent),
        ) { field ->
            Box(Modifier.background(palette.raised, Space.block).defaultMinSize(minHeight = 56.dp).padding(horizontal = Space.m), Alignment.CenterStart) {
                if (comparison.typed.isEmpty()) AppText(Fmt.NONE, style = style, color = palette.tertiary)
                field()
            }
        }
        StepButtons(name, comparison.typed) { comparison.step(0.1 * it, fmt) }
    }
}
