package com.eli.passwords

import com.eli.passwords.domain.PasswordDomain
import com.eli.passwords.domain.PasswordStrength
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordsLogicTest {

    private val entries = listOf(
        PasswordEntry(
            id = "1",
            title = "GitHub",
            username = "dev@example.com",
            password = "Strong#Password1",
            website = "https://www.github.com/login",
            category = "Work",
            isFavorite = true,
            tags = listOf("code", "ssh")
        ),
        PasswordEntry(
            id = "2",
            title = "Bank",
            username = "alice",
            password = "Another#Password2",
            website = "https://auth.mybank.co.nz:8443/portal",
            category = "Finance"
        )
    )

    @Test
    fun findMatches_returnsEmptyOnBlankOrNoMatchAndMatchesExactOrSubdomain() {
        assertTrue(PasswordDomain.findMatches(entries, null).isEmpty())
        assertTrue(PasswordDomain.findMatches(entries, "   ").isEmpty())
        assertTrue(PasswordDomain.findMatches(entries, "evil.com").isEmpty())
        // Must not match unrelated domain containing "bank" as substring
        assertTrue(PasswordDomain.findMatches(entries, "notmybank.com").isEmpty())

        assertEquals(listOf("1"), PasswordDomain.findMatches(entries, "github.com").map { it.id })
        assertEquals(listOf("1"), PasswordDomain.findMatches(entries, "gist.github.com").map { it.id })
        assertEquals(listOf("2"), PasswordDomain.findMatches(entries, "mybank.co.nz").map { it.id })
    }

    @Test
    fun generatePassword_respectsLengthAndCharacterClasses() {
        val pw = PasswordDomain.generatePassword(
            length = 24,
            includeUpper = true,
            includeNumbers = true,
            includeSymbols = true
        )
        assertEquals(24, pw.length)
        assertTrue(pw.any { it.isLowerCase() })
        assertTrue(pw.any { it.isUpperCase() })
        assertTrue(pw.any { it.isDigit() })
        assertTrue(pw.any { !it.isLetterOrDigit() })
        assertEquals(PasswordStrength.VERY_STRONG, PasswordDomain.classifyStrength(pw))
        assertEquals(PasswordStrength.WEAK, PasswordDomain.classifyStrength("short"))
    }

    @Test
    fun parseCsvRecords_handlesQuotedMultilineFields() {
        val csv = "name,url,username,password,notes\n\"Mail\",\"https://mail.example.com\",\"u1\",\"p1\",\"line1\nline2, \"\"quoted\"\"\""
        val rows = PasswordDomain.parseCsvRecords(csv)
        assertEquals(2, rows.size)
        assertEquals("Mail", rows[1][0])
        assertTrue(rows[1][4].contains("line2"))
    }

    @Test
    fun legacyEntryJson_decodesWithDefaultCategoryFavoriteTags() {
        val raw = "[{\"id\":\"x\",\"title\":\"Test\",\"username\":\"u\",\"password\":\"p\",\"website\":\"test.com\",\"notes\":\"\",\"updatedAt\":123}]"
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<List<PasswordEntry>>(raw)
        assertEquals("General", decoded.first().category)
        assertEquals(false, decoded.first().isFavorite)
        assertTrue(decoded.first().tags.isEmpty())
    }
}
