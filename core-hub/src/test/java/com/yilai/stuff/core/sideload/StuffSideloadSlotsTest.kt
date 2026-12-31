package com.yilai.stuff.core.sideload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffSideloadSlotsTest {

    @Test
    fun `names round trip through slots`() {
        for (slot in 0 until StuffSideloadSlots.COUNT) {
            val name = StuffSideloadSlots.className(slot)
            assertEquals(slot, StuffSideloadSlots.slotOf(name))
            assertTrue(StuffSideloadSlots.isHostClass(name))
        }
        assertNull(StuffSideloadSlots.slotOf("com.eli.appstore.MainActivity"))
        assertNull(StuffSideloadSlots.slotOf("${StuffSideloadSlots.CLASS_PREFIX}4"))
        assertNull(StuffSideloadSlots.slotOf(StuffSideloadSlots.POOLED_CLASS))
    }

    @Test
    fun `an empty pool starts at slot zero`() {
        assertEquals(0, StuffSideloadSlots.chooseSlot("a", emptyList()))
    }

    @Test
    fun `a busy slot is skipped`() {
        assertEquals(1, StuffSideloadSlots.chooseSlot("b", listOf(0 to "a")))
    }

    @Test
    fun `an app that is already open keeps its own slot`() {
        val live = listOf(0 to "a", 1 to "b", 2 to "c")
        assertEquals(1, StuffSideloadSlots.chooseSlot("b", live))
    }

    @Test
    fun `three open apps leave the fourth slot free`() {
        val live = listOf(0 to "a", 1 to "b", 3 to "c")
        assertEquals(2, StuffSideloadSlots.chooseSlot("d", live))
    }

    @Test
    fun `a fifth app shares the oldest task's process instead of touching a busy one`() {
        val live = listOf(0 to "a", 1 to "b", 2 to "c", 3 to "d")
        assertEquals(0, StuffSideloadSlots.chooseSlot("e", live))
    }

    @Test
    fun `a slot whose task has no recorded app id counts as busy`() {
        assertEquals(1, StuffSideloadSlots.chooseSlot("a", listOf(0 to null)))
    }

    @Test
    fun `picking never collides for five different apps opened in order`() {
        val live = mutableListOf<Pair<Int, String?>>()
        listOf("a", "b", "c", "d").forEach { id ->
            val slot = StuffSideloadSlots.chooseSlot(id, live)
            assertFalse("$id collided", live.any { it.first == slot })
            live += slot to id
        }
        val fifth = StuffSideloadSlots.chooseSlot("e", live)
        assertEquals(0, fifth)
    }
}
