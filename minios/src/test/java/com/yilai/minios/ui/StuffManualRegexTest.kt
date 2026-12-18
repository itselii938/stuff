package com.yilai.minios.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class StuffManualRegexTest {

    @Test
    fun `parseManual parses headings with anchors and links cleanly`() {
        val sample = """
            # About Stuff {#about-stuff}
            1. Open [Settings](stuff://settings/APPEARANCE) and `check`.
            ## Recovery {#recovery}
            Pull down for the shade.
        """.trimIndent()
        val blocks = parseManual(sample)
        val headings = blocks.filterIsInstance<ManualBlock.Heading>()
        assertEquals(2, headings.size)
        assertEquals("about-stuff", headings[0].anchor)
        assertEquals("recovery", headings[1].anchor)
    }
}
