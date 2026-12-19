package com.eli.feedback

import com.eli.feedback.domain.FeedbackKind
import com.eli.feedback.domain.FeedbackLogic
import com.eli.feedback.domain.FeedbackSubmissionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackLogicTest {

    @Test
    fun validateForm_rejectsBlankFieldsAndAcceptsValidInput() {
        assertNotNull(FeedbackLogic.validateForm("   ", "Some details"))
        assertNotNull(FeedbackLogic.validateForm("Summary", "   "))
        assertNull(FeedbackLogic.validateForm("Summary", "Steps to reproduce"))
    }

    @Test
    fun composeDetailsWithDiagnostics_respectsWorkerLimit() {
        val longDetails = "a".repeat(3900)
        val diag = "b".repeat(500)
        val combined = FeedbackLogic.composeDetailsWithDiagnostics(longDetails, diag)
        assertTrue(combined.length <= FeedbackLogic.MAX_DETAILS_CHARS)
        assertTrue(combined.startsWith(longDetails))
    }

    @Test
    fun parsePollsAndVoteResponse_parsesRealWorkerPayloads() {
        val pollsJson = """
            {
              "polls": [
                {
                  "id": "p1",
                  "title": "Next focus?",
                  "description": "Community vote",
                  "options": [
                    {"id": "o1", "label": "Maps", "votes": 4},
                    {"id": "o2", "label": "Notes", "votes": 7}
                  ]
                }
              ]
            }
        """.trimIndent()
        val polls = FeedbackLogic.parsePollsJson(pollsJson)
        assertEquals(1, polls.size)
        assertEquals(11, polls[0].totalVotes)

        val voteJson = """
            {
              "poll": {
                "id": "p1",
                "title": "Next focus?",
                "description": "Community vote",
                "options": [
                  {"id": "o1", "label": "Maps", "votes": 5},
                  {"id": "o2", "label": "Notes", "votes": 7}
                ]
              }
            }
        """.trimIndent()
        val updated = FeedbackLogic.parseSinglePollJson(voteJson)
        assertNotNull(updated)
        assertEquals(12, updated?.totalVotes)
        assertEquals(5, updated?.options?.first()?.votes)
    }

    @Test
    fun historyJson_roundTripsCleanly() {
        val records = listOf(
            FeedbackSubmissionRecord(
                id = "sub-1",
                kind = FeedbackKind.BUG,
                title = "Crash on launch",
                details = "Opened Notes and it crashed.",
                includedDiagnostics = true,
                createdAtMs = 1730000000000L
            )
        )
        val encoded = FeedbackLogic.encodeHistoryJson(records)
        val decoded = FeedbackLogic.parseHistoryJson(encoded)
        assertEquals(records, decoded)
    }
}
