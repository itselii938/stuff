package com.eli.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SmsStateAndSearchTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun searchHandlesEmptyWhitespaceAndSpecialCharactersSafely() {
        val convos = listOf(
            ConversationSummary(
                threadId = 1L,
                addresses = listOf("+15550101"),
                displayName = "Alice [Work]",
                snippet = "C++ 100% done (check_it)?",
                timestampMs = 1000L
            ),
            ConversationSummary(
                threadId = 2L,
                addresses = listOf("+15550102"),
                displayName = "Bob",
                snippet = "Lunch tomorrow",
                timestampMs = 2000L
            )
        )

        // Empty and whitespace return full list sorted by timestampMs DESC
        assertEquals(
            listOf(2L, 1L),
            SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, "").map { it.threadId }
        )
        assertEquals(
            listOf(2L, 1L),
            SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, "   ").map { it.threadId }
        )

        // Special characters match literally without PatternSyntaxException
        for (query in listOf("%", "_", "[Work]", "(check_it)", "C++", "?", "100%")) {
            val filtered = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, query)
            assertEquals("Failed for query: $query", listOf(1L), filtered.map { it.threadId })
        }

        // SQL LIKE escaping
        assertEquals("100\\%\\_\\\\test", SmsStateLogic.escapeSqlLike("100%_\\test"))
    }

    @Test
    fun filterAndSortRespectsPinnedArchivedAndUnread() {
        val convos = listOf(
            ConversationSummary(threadId = 1L, snippet = "old pinned", timestampMs = 100L, isPinned = true, unreadCount = 0),
            ConversationSummary(threadId = 2L, snippet = "newest unread", timestampMs = 500L, isPinned = false, unreadCount = 2),
            ConversationSummary(threadId = 3L, snippet = "archived unread", timestampMs = 900L, isArchived = true, unreadCount = 1),
            ConversationSummary(threadId = 4L, snippet = "read", timestampMs = 300L, unreadCount = 0)
        )

        val all = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, "")
        assertEquals(listOf(1L, 2L, 4L), all.map { it.threadId })

        val unread = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.UNREAD, "")
        assertEquals(listOf(2L), unread.map { it.threadId })

        val archived = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ARCHIVED, "")
        assertEquals(listOf(3L), archived.map { it.threadId })
    }

    @Test
    fun localStateStorePersistsPinsArchivesBlockedAndDraftsAtomically() {
        val stateFile = File(tempFolder.root, "sms_local_state.json")
        val store = SmsLocalStateStore(stateFile)

        assertTrue(store.togglePin(10L))
        store.setArchived(20L, true)
        store.setBlocked("+1 (555) 019-9999", true)
        store.setDraft(SmsStateLogic.draftKeyForThread(10L), "On my way")

        // Reload from disk via a fresh instance
        val reloaded = SmsLocalStateStore(stateFile)
        assertTrue(reloaded.isPinned(10L))
        assertTrue(reloaded.isArchived(20L))
        assertTrue(reloaded.isBlocked("15550199999"))
        assertEquals("On my way", reloaded.getDraft(SmsStateLogic.draftKeyForThread(10L)))

        // Blank draft clears entry
        reloaded.setDraft(SmsStateLogic.draftKeyForThread(10L), "   ")
        assertNull(SmsLocalStateStore(stateFile).getDraft(SmsStateLogic.draftKeyForThread(10L)))

        val (snippet, isDraft) = SmsStateLogic.formatConversationSnippet("Last msg", "Draft msg")
        assertTrue(isDraft)
        assertEquals("Draft: Draft msg", snippet)
    }

    @Test
    fun roleGuardAndOutgoingValidationRejectInvalidStates() {
        val roleFail = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp = false, actionLabel = "delete message")
        assertTrue(roleFail.isFailure)
        assertTrue(roleFail.exceptionOrNull()?.message?.contains("default SMS app") == true)

        assertTrue(SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp = true, actionLabel = "send").isSuccess)

        assertFalse(SmsStateLogic.validateOutgoingMessage(emptyList(), "Hi", hasAttachments = false).isSuccess)
        assertFalse(SmsStateLogic.validateOutgoingMessage(listOf("5550100"), "   ", hasAttachments = false).isSuccess)
        assertTrue(SmsStateLogic.validateOutgoingMessage(listOf("5550100"), "", hasAttachments = true).isSuccess)
        assertTrue(SmsStateLogic.validateOutgoingMessage(listOf("+15550100"), "Hello", hasAttachments = false).isSuccess)
    }
}
