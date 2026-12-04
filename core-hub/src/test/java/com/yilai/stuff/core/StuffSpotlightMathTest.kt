package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StuffSpotlightMathTest {

    @Test
    fun `evaluates basic arithmetic and parentheses`() {
        assertEquals("4", StuffSpotlightMath.evaluate("2 + 2"))
        assertEquals("25", StuffSpotlightMath.evaluate("(12.5 * 4) / 2"))
        assertEquals("62.5", StuffSpotlightMath.evaluate("100 - 37.5"))
        assertEquals("100", StuffSpotlightMath.evaluate("12*8+4"))
        assertEquals("8", StuffSpotlightMath.evaluate("2^3"))
    }

    @Test
    fun `returns null for plain text, bare numbers, or divide by zero`() {
        assertNull(StuffSpotlightMath.evaluate("hello"))
        assertNull(StuffSpotlightMath.evaluate("123"))
        assertNull(StuffSpotlightMath.evaluate("10 / 0"))
        assertNull(StuffSpotlightMath.evaluate("2 +"))
    }
}
