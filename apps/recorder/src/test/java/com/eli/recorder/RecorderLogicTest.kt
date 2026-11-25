package com.eli.recorder

import org.junit.Assert.assertEquals
import org.junit.Test

class RecorderLogicTest {

    @Test
    fun formatElapsed_andSanitizeFilename_work() {
        assertEquals("00:00.0", RecorderLogic.formatElapsed(-10L))
        assertEquals("01:05.3", RecorderLogic.formatElapsed(65_340L))
        assertEquals("Meeting_1", RecorderLogic.sanitizeFilename("Meeting/1"))
        assertEquals("Recording", RecorderLogic.sanitizeFilename("   "))
    }
}
