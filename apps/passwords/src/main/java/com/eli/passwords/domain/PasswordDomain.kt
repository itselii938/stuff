package com.eli.passwords.domain

import com.eli.passwords.PasswordEntry
import java.security.SecureRandom

enum class PasswordStrength(val label: String) {
    WEAK("Weak"),
    FAIR("Fair"),
    STRONG("Strong"),
    VERY_STRONG("Very strong")
}

object PasswordDomain {
    val DEFAULT_CATEGORIES = listOf("General", "Work", "Finance", "Social", "Shopping", "Other")

    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%^&*-_=+"

    fun normalizeDomainOrPkg(raw: String): String {
        var s = raw.trim().lowercase()
        if (s.isEmpty()) return ""
        val schemeIdx = s.indexOf("://")
        if (schemeIdx >= 0) {
            s = s.substring(schemeIdx + 3)
        }
        val atIdx = s.indexOf('@')
        if (atIdx >= 0) {
            val slashIdx = s.indexOf('/')
            if (slashIdx < 0 || atIdx < slashIdx) {
                s = s.substring(atIdx + 1)
            }
        }
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringBefore(':')
        s = s.removePrefix("www.").trim('.')
        return s
    }

    fun hostMatches(entryWebsite: String, queryDomainOrPkg: String): Boolean {
        val entryHost = normalizeDomainOrPkg(entryWebsite)
        val queryHost = normalizeDomainOrPkg(queryDomainOrPkg)
        if (entryHost.isEmpty() || queryHost.isEmpty()) return false
        return entryHost == queryHost ||
            entryHost.endsWith(".$queryHost") ||
            queryHost.endsWith(".$entryHost")
    }

    fun findMatches(entries: List<PasswordEntry>, domainOrPkg: String?): List<PasswordEntry> {
        if (domainOrPkg.isNullOrBlank()) return emptyList()
        val queryHost = normalizeDomainOrPkg(domainOrPkg)
        if (queryHost.isEmpty()) return emptyList()
        return entries.filter { entry ->
            entry.website.isNotBlank() && hostMatches(entry.website, queryHost)
        }
    }

    fun findAutofillSaveTarget(
        entries: List<PasswordEntry>,
        domainOrPkg: String,
        username: String
    ): PasswordEntry? {
        val cleanUser = username.trim()
        return entries.firstOrNull { entry ->
            hostMatches(entry.website, domainOrPkg) &&
                (cleanUser.isEmpty() || entry.username.trim().equals(cleanUser, ignoreCase = true))
        }
    }

    fun filterEntries(
        entries: List<PasswordEntry>,
        query: String,
        categoryFilter: String? = null,
        favoritesOnly: Boolean = false
    ): List<PasswordEntry> {
        val q = query.trim().lowercase()
        return entries.filter { entry ->
            if (favoritesOnly && !entry.isFavorite) return@filter false
            if (!categoryFilter.isNullOrBlank() && !entry.category.equals(categoryFilter, ignoreCase = true)) {
                return@filter false
            }
            if (q.isEmpty()) return@filter true
            entry.title.lowercase().contains(q) ||
                entry.username.lowercase().contains(q) ||
                entry.website.lowercase().contains(q) ||
                entry.notes.lowercase().contains(q) ||
                entry.category.lowercase().contains(q) ||
                entry.tags.any { it.lowercase().contains(q) }
        }
    }

    fun generatePassword(
        length: Int = 20,
        includeUpper: Boolean = true,
        includeNumbers: Boolean = true,
        includeSymbols: Boolean = true
    ): String {
        val targetLength = length.coerceIn(8, 40)
        val rng = SecureRandom()
        val sets = buildList {
            add(LOWER)
            if (includeUpper) add(UPPER)
            if (includeNumbers) add(DIGITS)
            if (includeSymbols) add(SYMBOLS)
        }
        val pool = sets.joinToString("")
        val chars = CharArray(targetLength)
        sets.forEachIndexed { idx, set ->
            if (idx < targetLength) {
                chars[idx] = set[rng.nextInt(set.length)]
            }
        }
        for (i in sets.size until targetLength) {
            chars[i] = pool[rng.nextInt(pool.length)]
        }
        for (i in chars.lastIndex downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun classifyStrength(password: String): PasswordStrength {
        if (password.length < 8) return PasswordStrength.WEAK
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++

        return when {
            password.length >= 16 && classes >= 3 -> PasswordStrength.VERY_STRONG
            password.length >= 12 && classes >= 3 -> PasswordStrength.STRONG
            password.length >= 8 && classes >= 2 -> PasswordStrength.FAIR
            else -> PasswordStrength.WEAK
        }
    }

    fun parseCsvRecords(raw: String): List<List<String>> {
        if (raw.isBlank()) return emptyList()
        val records = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '"' && inQuotes && i + 1 < raw.length && raw[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < raw.length && raw[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.clear()
                    if (currentRow.any { it.isNotBlank() }) {
                        records.add(currentRow.toList())
                    }
                    currentRow.clear()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) {
                records.add(currentRow.toList())
            }
        }
        return records
    }
}
