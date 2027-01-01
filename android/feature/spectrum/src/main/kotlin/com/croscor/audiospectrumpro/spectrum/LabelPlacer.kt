package com.croscor.audiospectrumpro.spectrum

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max

/** Finds room for the names of the peaks. Everything is in dp. */
internal object LabelPlacer {
    class Label(val point: Offset, val size: Size)

    /**
     * [labels] come in order of importance: a point on the curve and the size of its text. The answer has the same order;
     * null where no place is left. No label leaves [bounds], covers another one, lies on a named point or on the upright
     * line at [cursor].
     */
    fun place(labels: List<Label>, bounds: Rect, cursor: Float? = null): List<Rect?> {
        val taken = ArrayList<Rect>()
        return labels.map { label ->
            places(label, bounds).firstOrNull { frame ->
                val zone = Rect(frame.left - 6, frame.top - 4, frame.right + 6, frame.bottom + 4)
                (cursor == null || cursor <= frame.left - 4 || cursor >= frame.right + 4) &&
                    frame.left >= bounds.left && frame.right <= bounds.right && frame.bottom <= bounds.bottom &&
                    taken.none(zone::overlaps) && labels.none { it.point in zone }
            }?.also { taken += it }
        }
    }

    /** Over the point, then beside it, then higher. */
    private fun places(label: Label, bounds: Rect) = sequence {
        val (width, height) = label.size
        val side = width / 2 + 10
        for (row in 0..3) {
            for (shift in floatArrayOf(0f, side, -side)) {
                val left = (label.point.x - width / 2 + shift).coerceAtMost(bounds.right - width).coerceAtLeast(bounds.left)
                val top = max(label.point.y - 12 - height - row * height * 0.6f, bounds.top)
                yield(Rect(left, top, left + width, top + height))
            }
        }
    }
}
