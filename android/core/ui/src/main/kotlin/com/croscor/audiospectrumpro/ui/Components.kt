package com.croscor.audiospectrumpro.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * A measured number: tall narrow digits that stay in place while they change, and a small unit.
 *
 * Sizes in use: 96 for the one number a screen is about, 44 for its companion, 28 in a row of values.
 * It gets smaller, down to half, where the line is too short for it.
 */
@Composable
fun Readout(value: String, modifier: Modifier = Modifier, unit: String? = null, size: Dp = 44.dp, color: Color = LocalPalette.current.ink) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val isRightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Large text sizes grow big numbers less: they are readable already and must not push the chart away.
    val points = size * (1 + (density.fontScale - 1) * minOf(1f, 24.dp / size))
    val unitSize = maxOf(13.dp * density.fontScale, points * 0.32f)
    val text = buildAnnotatedString {
        append(value)
        if (unit != null) {
            // Right to left the unit stands on the left, after a negative number too.
            if (isRightToLeft) append("\u200F")
            // One text for both, so that they shrink together. The space between them is a very small letter.
            withStyle(SpanStyle(fontSize = 0.25.em)) { append("\u00A0") }
            withStyle(SpanStyle(palette.secondary, (unitSize / points).em, FontWeight.Medium, fontFamily = Type.condensed)) { append(unit) }
        }
    }
    val fontSize = with(density) { points.toSp() }
    BasicText(
        text, modifier,
        TextStyle(color, fontSize, FontWeight.SemiBold, fontFamily = Type.number),
        maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(fontSize * 0.5f, fontSize, fontSize * 0.04f),
    )
}

/** A small value with its name above, for rows like Min / Average / Max. Give it `Modifier.weight(1f)` in a row. */
@Composable
fun ValueTile(title: String, value: String, modifier: Modifier = Modifier, unit: String? = null, color: Color = LocalPalette.current.ink) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        AppText(title, style = Type.footnote, color = LocalPalette.current.secondary, maxLines = 1, shrinkTo = 0.7f)
        Readout(value, unit = unit, size = 28.dp, color = color)
    }
}

/** Content set apart by a quiet fill: no outline, no shadow. Never put one inside another. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 16.dp, spacing: Dp = Space.m, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(LocalPalette.current.surface, Space.block).padding(padding), Arrangement.spacedBy(spacing), content = content)
}

/** The name of a group on a screen. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = AppText(text, modifier.semantics { heading() }, Type.headline)

enum class Tone { INFO, WARNING, BAD }

/** One line that explains a limit or a problem, with a symbol so that it does not depend on colour. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.INFO) {
    val palette = LocalPalette.current
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        AppIcon(
            if (tone == Tone.INFO) R.drawable.ic_info else R.drawable.ic_warning, null, Modifier.padding(top = 1.dp), 16.dp,
            when (tone) { Tone.INFO -> palette.secondary; Tone.WARNING -> palette.warning; Tone.BAD -> palette.bad },
        )
        AppText(text, Modifier.weight(1f), Type.footnote, palette.secondary)
    }
}

/** A full-screen message with at most one action: no permission, nothing measured yet, a failure. */
@Composable
fun Message(@DrawableRes icon: Int, title: String, text: String, modifier: Modifier = Modifier, action: Pair<String, () -> Unit>? = null) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).widthIn(max = 420.dp).padding(Space.xl),
            Arrangement.spacedBy(Space.m), Alignment.CenterHorizontally,
        ) {
            AppIcon(icon, null, Modifier.padding(bottom = Space.s), 48.dp, palette.accent)
            AppText(title, Modifier.semantics { heading() }, Type.title2, align = TextAlign.Center)
            AppText(text, color = palette.secondary, align = TextAlign.Center)
            if (action != null) {
                Spacer(Modifier.height(Space.s))
                PrimaryButton(action.first, action.second)
            }
        }
    }
}
