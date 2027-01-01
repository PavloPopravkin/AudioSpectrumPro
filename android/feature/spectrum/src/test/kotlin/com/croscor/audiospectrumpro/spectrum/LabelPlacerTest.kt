package com.croscor.audiospectrumpro.spectrum

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelPlacerTest {
    private val bounds = Rect(Offset(8f, 2f), Size(360f, 300f))
    private val size = Size(60f, 30f)

    @Test fun labelsKeepApartAndInside() {
        // Neighbours, both edges and a point at the very top.
        val points = listOf(Offset(100f, 120f), Offset(118f, 125f), Offset(2f, 150f), Offset(374f, 90f), Offset(220f, 6f))
        val frames = LabelPlacer.place(points.map { LabelPlacer.Label(it, size) }, bounds)
        assertEquals(points.size, frames.size)
        val placed = frames.filterNotNull()
        assertTrue("${placed.size}", placed.size >= 4)
        for ((index, frame) in placed.withIndex()) {
            assertTrue("$frame", frame.left >= bounds.left && frame.top >= bounds.top && frame.right <= bounds.right && frame.bottom <= bounds.bottom)
            assertFalse(placed.drop(index + 1).any(frame::overlaps))
            assertFalse(points.any { it in frame })
        }
    }

    @Test fun aLabelStandsBesideTheCursor() {
        val frame = LabelPlacer.place(listOf(LabelPlacer.Label(Offset(100f, 120f), size)), bounds, cursor = 100f).single()!!
        assertFalse("$frame", 100f in frame.left..frame.right)
    }
}
