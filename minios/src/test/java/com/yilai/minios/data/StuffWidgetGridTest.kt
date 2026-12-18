package com.yilai.minios.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffWidgetGridTest {

    @Test
    fun `effectiveSpan clamps third-party columns to 1-2 and rows to 1-4`() {
        assertEquals(1 to 1, StuffWidgetGridPolicy.effectiveSpan(WidgetPosition("aw:1", 0, 0, 0, colSpan = 0, rowSpan = 0)))
        assertEquals(2 to 4, StuffWidgetGridPolicy.effectiveSpan(WidgetPosition("aw:2", 0, 0, 0, colSpan = 5, rowSpan = 9)))
        assertEquals(1 to 1, StuffWidgetGridPolicy.effectiveSpan(WidgetPosition("weather", 0, 0, 0, colSpan = 2, rowSpan = 2)))
    }

    @Test
    fun `iconCellsForWidget maps widget spans to home 4-col icon grid`() {
        val cells = StuffWidgetGridPolicy.iconCellsForWidget(
            id = "aw:10",
            col = 1,
            row = 2,
            colSpan = 1,
            rowSpan = 2,
            widgetColumns = 2,
            iconColumns = 4
        )
        assertEquals(setOf(2 to 2, 3 to 2, 2 to 3, 3 to 3), cells)
    }

    @Test
    fun `iconCellsForWidget detects pinned icon collision and non-overlapping bands`() {
        val cells = StuffWidgetGridPolicy.iconCellsForWidget(
            id = "aw:11",
            col = 0,
            row = 0,
            colSpan = 2,
            rowSpan = 2
        )
        assertTrue((1 to 1) in cells)
        assertFalse((1 to 4) in cells)
    }

    @Test
    fun `iconCellsForWidget detects overlap between two widgets`() {
        val a = StuffWidgetGridPolicy.iconCellsForWidget("aw:1", col = 0, row = 0, colSpan = 1, rowSpan = 2)
        val b = StuffWidgetGridPolicy.iconCellsForWidget("aw:2", col = 1, row = 0, colSpan = 1, rowSpan = 2)
        val c = StuffWidgetGridPolicy.iconCellsForWidget("aw:3", col = 0, row = 1, colSpan = 2, rowSpan = 1)

        assertTrue(a.intersect(b).isEmpty())
        assertTrue(a.intersect(c).isNotEmpty())
    }
}
