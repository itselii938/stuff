package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffImmersionEngineTest {

    private val state = StuffImmersionState(
        enabled = true,
        targetLang = "zh",
        intensity = 1.0f,
        learnedWordsByLang = mapOf(
            "zh" to mapOf(
                "files" to "文件",
                "notes" to "笔记",
                "search" to "搜索"
            )
        )
    )

    @Test
    fun `disabled or empty dictionary leaves text untouched`() {
        assertEquals("Search files", StuffImmersionEngine.apply("Search files", state.copy(enabled = false)))
        assertEquals("Search files", StuffImmersionEngine.apply("Search files", state.copy(intensity = 0f)))
        assertEquals("Search files", StuffImmersionEngine.apply("Search files", state.copy(learnedWordsByLang = emptyMap())))
    }

    @Test
    fun `replaces whole learned words at full intensity`() {
        val out = StuffImmersionEngine.apply("Search your files and notes", state)
        assertTrue(out.contains("搜索"))
        assertTrue(out.contains("文件"))
        assertTrue(out.contains("笔记"))
    }

    @Test
    fun `excludes pins paths urls emails and sensitive labels`() {
        assertEquals("1234", StuffImmersionEngine.apply("1234", state))
        assertEquals("https://example.com/files", StuffImmersionEngine.apply("https://example.com/files", state))
        assertEquals("/data/files/notes", StuffImmersionEngine.apply("/data/files/notes", state))
        assertEquals("user@example.com", StuffImmersionEngine.apply("user@example.com", state))
        assertEquals("Enter password for files", StuffImmersionEngine.apply("Enter password for files", state))
        assertEquals("Vault search", StuffImmersionEngine.apply("Vault search", state))
    }

    @Test
    fun `mutedWords skips muted tokens`() {
        val out = StuffImmersionEngine.apply(
            "Search files and notes",
            state.copy(mutedWords = setOf("files"))
        )
        assertTrue(out.contains("files"))
        assertTrue(out.contains("搜索"))
        assertTrue(out.contains("笔记"))
    }
}
