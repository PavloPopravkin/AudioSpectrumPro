@file:OptIn(ExperimentalTextApi::class)

package com.croscor.audiospectrumpro.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Spacing steps. Tight inside a group, generous between groups. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 20.dp
    val xl = 32.dp

    /** Distance from the edge of the screen. */
    val edge = 20.dp

    /** The least height and width of everything that can be pressed. */
    val touch = 48.dp

    /** Edges are straight: just enough of a corner for a clean drawing. */
    val block = RoundedCornerShape(3.dp)

    /** Inside a block, and for small marks. */
    val inner = RoundedCornerShape(2.dp)
}

/** Text styles, named after those of the iPhone app. They grow with the text size of the phone. */
object Type {
    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

    val largeTitle = style(32, 40, FontWeight.Bold)
    val title2 = style(22, 28, FontWeight.SemiBold)
    val title3 = style(20, 26)
    val headline = style(17, 22, FontWeight.SemiBold)
    val body = style(16, 23)
    val subheadline = style(15, 20)
    val footnote = style(13, 18)
    val caption = style(11, 14)

    /** Tall narrow digits that stay in place while they change. */
    val number = FontFamily(
        Font(R.font.roboto_flex, FontWeight.Medium, variationSettings = narrow(500, 45f)),
        Font(R.font.roboto_flex, FontWeight.SemiBold, variationSettings = narrow(600, 45f)),
    )

    /** The unit beside such a number, and small numbers in a chart. */
    val condensed = FontFamily(
        Font(R.font.roboto_flex, FontWeight.Medium, variationSettings = narrow(500, 75f)),
        Font(R.font.roboto_flex, FontWeight.SemiBold, variationSettings = narrow(600, 75f)),
    )

    private fun narrow(weight: Int, width: Float) = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width))
}

fun TextStyle.medium() = copy(fontWeight = FontWeight.Medium)
fun TextStyle.semibold() = copy(fontWeight = FontWeight.SemiBold)

/** Every text of the app. With [shrinkTo] below 1 a line that is too long gets smaller, down to that share, before it is cut. */
@Composable
fun AppText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.body,
    color: Color = LocalPalette.current.ink,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    shrinkTo: Float = 1f,
) {
    val lineBreak = when {
        maxLines == 1 -> LineBreak.Simple
        // Lines of equal length: a single word on the last one looks lost in the middle.
        align == TextAlign.Center || style == Type.largeTitle -> LineBreak.Heading
        else -> LineBreak.Paragraph
    }
    val full = style.copy(color = color, textAlign = align, lineBreak = lineBreak)
    val autoSize = if (shrinkTo < 1) {
        TextAutoSize.StepBased(minFontSize = style.fontSize * shrinkTo, maxFontSize = style.fontSize, stepSize = 0.5.sp)
    } else null
    BasicText(text, modifier, full, overflow = TextOverflow.Ellipsis, maxLines = maxLines, autoSize = autoSize)
}

/** For words that share one line with others: they grow with the text size of the phone, but not without end. */
@Composable
fun CappedText(maxScale: Float = 1.25f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= maxScale) return content()
    CompositionLocalProvider(LocalDensity provides Density(density.density, maxScale), content)
}
