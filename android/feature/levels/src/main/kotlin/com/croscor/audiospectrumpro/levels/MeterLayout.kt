package com.croscor.audiospectrumpro.levels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.ValueTile

/**
 * How much height a meter has. The numbers take their size from it: a number that shrinks on its own does so by luck, in
 * one language and not in the next, and pushes the chart off the page.
 */
internal enum class MeterRoom(
    /** The level, read from two metres. */
    val level: Dp,
    /** The loudness of a programme, which shares the page with two bars and a chart. */
    val programme: Dp,
    /** The value of a bar. */
    val bar: Dp,
) {
    LARGE(156.dp, 96.dp, 28.dp), PHONE(156.dp, 52.dp, 18.dp), LOW(120.dp, 52.dp, 18.dp);

    companion object {
        fun of(height: Dp, isWide: Boolean) = when {
            isWide -> if (height < 480.dp) LOW else LARGE
            height < 580.dp -> LOW
            height < 760.dp -> PHONE
            else -> LARGE
        }
    }
}

internal val LocalMeterRoom = compositionLocalOf { MeterRoom.LARGE }

/** Text so large that things which stood side by side have to stand below each other. */
internal val isLargeText: Boolean @Composable get() = LocalDensity.current.fontScale > 1.4f

/**
 * The answer first, everything about it below; beside it where the window is wider than high. Scrolls when it does not
 * fit. The controls stay at the lower edge, whatever the length of the text above; in a low or enlarged window they end
 * the page. One part of [details] may take the height that is left, see [fillsPage].
 */
@Composable
internal fun MeterLayout(answer: @Composable () -> Unit, details: @Composable () -> Unit, controls: @Composable () -> Unit) {
    val hasLargeText = isLargeText
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= maxOf(640.dp, maxHeight) && !hasLargeText
        val isPinned = !isWide && !hasLargeText && maxHeight >= 320.dp
        val room = MeterRoom.of(maxHeight, isWide)
        CompositionLocalProvider(LocalMeterRoom provides room) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Alignment.TopCenter, propagateMinConstraints = true) {
                    MeterPage(isWide, if (room == MeterRoom.LARGE) Space.l else Space.m, answer) {
                        details()
                        if (!isPinned) controls()
                    }
                }
                if (isPinned) {
                    Box(Modifier.fillMaxWidth().background(LocalPalette.current.background), Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().padding(horizontal = Space.edge, vertical = Space.s)) { controls() }
                    }
                }
            }
        }
    }
}

private val PAGE_WIDTH = 860.dp

@Composable
private fun MeterPage(isWide: Boolean, gap: Dp, answer: @Composable () -> Unit, details: @Composable () -> Unit) {
    Layout(
        contents = listOf({ Column(verticalArrangement = Arrangement.spacedBy(Space.m)) { answer() } }, { FillingColumn(gap, content = details) }),
        modifier = Modifier.padding(horizontal = Space.edge, vertical = Space.m),
    ) { (answers, below), constraints ->
        val between = (if (isWide) Space.xl else gap).roundToPx()
        val widest = if (isWide) constraints.maxWidth else minOf(constraints.maxWidth, PAGE_WIDTH.roundToPx())
        val width = if (isWide) (widest - between) / 2 else widest
        val first = answers.first().measure(Constraints.fixedWidth(width))
        val top = if (isWide) 0 else first.height + between
        val second = below.first().measure(Constraints(width, width, minHeight = (constraints.minHeight - top).coerceAtLeast(0)))
        val left = (constraints.maxWidth - widest) / 2
        layout(constraints.maxWidth, maxOf(constraints.minHeight, first.height, top + second.height)) {
            first.placeRelative(left, 0)
            second.placeRelative(if (isWide) left + width + between else left, top)
        }
    }
}

private const val FILLS_PAGE = "fills page"

/** Takes the height of the page that the other parts leave over, and never less than it needs itself. */
internal fun Modifier.fillsPage() = layoutId(FILLS_PAGE)

/** Outside of a page the same content has the height it needs. */
@Composable
internal fun FillingColumn(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { parts, constraints ->
    val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
    val filler = parts.firstOrNull { it.layoutId == FILLS_PAGE }
    val others = parts.map { if (it === filler) null else it.measure(loose) }
    val gaps = gap.roundToPx() * (parts.size - 1).coerceAtLeast(0)
    val rest = (constraints.minHeight - gaps - others.sumOf { it?.height ?: 0 }).coerceIn(0, 800.dp.roundToPx())
    val placed = parts.mapIndexed { index, part -> others[index] ?: part.measure(loose.copy(minHeight = rest)) }
    val height = placed.sumOf { it.height } + gaps
    layout(constraints.maxWidth, maxOf(height, constraints.minHeight)) {
        var y = 0
        for (part in placed) { part.placeRelative(0, y); y += part.height + gap.roundToPx() }
    }
}

internal class Value(val title: String, val value: String, val unit: String? = null, val color: Color? = null)

/** Values in one row, in two columns at large text sizes. */
@Composable
internal fun ValueGrid(vararg values: Value) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        for (row in values.asList().chunked(if (isLargeText) 2 else values.size)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                for (value in row) ValueTile(value.title, value.value, Modifier.weight(1f), value.unit, value.color ?: LocalPalette.current.ink)
                if (isLargeText && row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
