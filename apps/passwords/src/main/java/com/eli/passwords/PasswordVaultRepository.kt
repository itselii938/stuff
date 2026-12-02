package com.eli.passwords

import android.content.Context
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.SecureRandom
import java.util.UUID

@Serializable
data class PasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val username: String,
    val password: String,
    val website: String = "",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

class PasswordVaultRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val vaultFile: File get() = File(context.filesDir, "passwords.enc")

    fun loadAll(): List<PasswordEntry> {
        if (!vaultFile.exists()) return emptyList()
        return runCatching {
            val plain = VaultCrypto.decrypt(vaultFile.readBytes()).toString(Charsets.UTF_8)
            json.decodeFromString<List<PasswordEntry>>(plain)
        }.getOrDefault(emptyList())
    }

    fun saveAll(entries: List<PasswordEntry>) {
        val raw = json.encodeToString(entries).toByteArray(Charsets.UTF_8)
        vaultFile.writeBytes(VaultCrypto.encrypt(raw))
    }

    fun upsert(entry: PasswordEntry): List<PasswordEntry> {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        if (idx >= 0) current[idx] = updated else current.add(0, updated)
        saveAll(current)
        return current
    }

    fun delete(id: String): List<PasswordEntry> {
        val next = loadAll().filterNot { it.id == id }
        saveAll(next)
        return next
    }

    fun findMatches(domainOrPkg: String?): List<PasswordEntry> {
        val all = loadAll()
        if (domainOrPkg.isNullOrBlank()) return all.take(5)
        val needle = domainOrPkg.lowercase().removePrefix("www.")
        val exact = all.filter { entry ->
            val site = entry.website.lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.")
            val title = entry.title.lowercase()
            (site.isNotBlank() && (site.contains(needle) || needle.contains(site.substringBefore("/")))) ||
                (title.isNotBlank() && (title.contains(needle) || needle.contains(title)))
        }
        return exact.ifEmpty { all.take(5) }
    }

    fun exportStuffVault(masterPassword: String): ByteArray {
        val raw = json.encodeToString(loadAll()).toByteArray(Charsets.UTF_8)
        return VaultCrypto.encryptWithPassword(raw, masterPassword)
    }

    fun importStuffVault(blob: ByteArray, masterPassword: String): Int {
        val plain = VaultCrypto.decryptWithPassword(blob, masterPassword).toString(Charsets.UTF_8)
        val incoming = json.decodeFromString<List<PasswordEntry>>(plain)
        return mergeEntries(incoming)
    }

    fun importCsvOrJson(rawText: String): Int {
        val trimmed = rawText.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return importJson(trimmed)
        }
        return importCsv(trimmed)
    }

    private fun importJson(raw: String): Int {
        val root = json.parseToJsonElement(raw)
        val items = when {
            root is kotlinx.serialization.json.JsonArray -> root
            root is kotlinx.serialization.json.JsonObject && root["items"] != null -> root["items"]!!.jsonArray
            else -> return 0
        }
        val parsed = items.mapNotNull { el ->
            val obj = el.jsonObject
            val login = obj["login"]?.jsonObject
            val title = obj["name"]?.jsonPrimitive?.content ?: obj["title"]?.jsonPrimitive?.content ?: ""
            val user = login?.get("username")?.jsonPrimitive?.content ?: obj["username"]?.jsonPrimitive?.content ?: ""
            val pass = login?.get("password")?.jsonPrimitive?.content ?: obj["password"]?.jsonPrimitive?.content ?: ""
            val uri = login?.get("uris")?.jsonArray?.firstOrNull()?.jsonObject?.get("uri")?.jsonPrimitive?.content
                ?: obj["website"]?.jsonPrimitive?.content ?: obj["url"]?.jsonPrimitive?.content ?: ""
            if (title.isBlank() && user.isBlank() && pass.isBlank()) null
            else PasswordEntry(title = title.ifBlank { uri.ifBlank { "Imported" } }, username = user, password = pass, website = uri)
        }
        return mergeEntries(parsed)
    }

    private fun importCsv(raw: String): Int {
        val lines = raw.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return 0
        val header = parseCsvLine(lines.first()).map { it.lowercase().trim() }
        val nameIdx = header.indexOfFirst { it in listOf("name", "title", "login_name") }
        val urlIdx = header.indexOfFirst { it in listOf("url", "website", "login_uri", "uri") }
        val userIdx = header.indexOfFirst { it in listOf("username", "user", "login_username", "email") }
        val passIdx = header.indexOfFirst { it in listOf("password", "login_password") }
        val noteIdx = header.indexOfFirst { it in listOf("notes", "note") }
        if (passIdx < 0) return 0

        val parsed = lines.drop(1).mapNotNull { line ->
            val cols = parseCsvLine(line)
            val pass = cols.getOrNull(passIdx) ?: ""
            if (pass.isBlank()) return@mapNotNull null
            val url = urlIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty()
            val title = nameIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }?.ifBlank { null }
                ?: url.removePrefix("https://").removePrefix("http://").substringBefore("/").ifBlank { "Imported" }
            PasswordEntry(
                title = title,
                username = userIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty(),
                password = pass,
                website = url,
                notes = noteIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty()
            )
        }
        return mergeEntries(parsed)
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> { out.add(sb.toString()); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    private fun mergeEntries(incoming: List<PasswordEntry>): Int {
        val existing = loadAll().toMutableList()
        var added = 0
        for (item in incoming) {
            val dup = existing.any {
                it.title.equals(item.title, ignoreCase = true) &&
                    it.username.equals(item.username, ignoreCase = true)
            }
            if (!dup) {
                existing.add(item.copy(id = UUID.randomUUID().toString()))
                added++
            }
        }
        saveAll(existing)
        return added
    }

    companion object {
        fun generatePassword(length: Int = 20, symbols: Boolean = true): String {
            val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
            val lower = "abcdefghijkmnopqrstuvwxyz"
            val digits = "23456789"
            val sym = "!@#$%^&*-_=+"
            val pool = upper + lower + digits + if (symbols) sym else ""
            val rng = SecureRandom()
            return buildString(length) {
                repeat(length) { append(pool[rng.nextInt(pool.length)]) }
            }
        }
    }
}
