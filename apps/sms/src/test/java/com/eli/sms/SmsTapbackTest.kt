package com.eli.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsTapbackTest {

    @Test
    fun parsesLovedWithStraightQuotes() {
        val tb = SmsFormatting.parseTapback("Loved \"nice one\"")
        requireNotNull(tb)
        assertEquals("❤️", tb.emoji)
        assertEquals("nice one", tb.quotedText)
        assertFalse(tb.removed)
    }

    @Test
    fun parsesCurlyQuotesAndAllVerbs() {
        assertEquals("\uD83D\uDC4D", SmsFormatting.parseTapback("Liked “yes”")?.emoji)
        assertEquals("\uD83D\uDC4E", SmsFormatting.parseTapback("Disliked “no”")?.emoji)
        assertEquals("\uD83D\uDE02", SmsFormatting.parseTapback("Laughed at “haha”")?.emoji)
        assertEquals("‼️", SmsFormatting.parseTapback("Emphasized “wow”")?.emoji)
        assertEquals("❓", SmsFormatting.parseTapback("Questioned “really?”")?.emoji)
    }

    @Test
    fun parsesRemoval() {
        val tb = SmsFormatting.parseTapback("Removed a heart from “nice one”")
        requireNotNull(tb)
        assertEquals("❤️", tb.emoji)
        assertEquals("nice one", tb.quotedText)
        assertTrue(tb.removed)
    }

    @Test
    fun parsesMultilineQuotedText() {
        val tb = SmsFormatting.parseTapback("Loved “line one\nline two”")
        requireNotNull(tb)
        assertEquals("line one\nline two", tb.quotedText)
    }

    @Test
    fun ignoresNormalMessages() {
        assertNull(SmsFormatting.parseTapback("Hey, are you free tonight?"))
        assertNull(SmsFormatting.parseTapback("I loved that movie"))
        assertNull(SmsFormatting.parseTapback("Liked"))
        assertNull(SmsFormatting.parseTapback(""))
    }
}