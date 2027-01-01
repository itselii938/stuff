package com.eli.passwords

import android.content.Context
import com.eli.passwords.domain.PasswordDomain
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.UUID

@Serializable
data class PasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val username: String,
    val password: String,
    val website: String = "",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val category: String = "General",
    val isFavorite: Boolean = false,
    val tags: List<String> = emptyList()
)

class VaultDecryptionException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

class PasswordVaultRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val vaultFile: File get() = File(context.filesDir, "passwords.enc")

    @Volatile
    var lastLoadFailed: Boolean = false
        private set

    fun loadAllResult(): Result<List<PasswordEntry>> {
        if (!vaultFile.exists()) {
            lastLoadFailed = false
            return Result.success(emptyList())
        }
        return runCatching {
            val plain = VaultCrypto.decrypt(vaultFile.readBytes()).toString(Charsets.UTF_8)
            val decoded = json.decodeFromString<List<PasswordEntry>>(plain)
            lastLoadFailed = false
            decoded
        }.onFailure {
            lastLoadFailed = true
        }.recoverCatching { cause ->
            throw VaultDecryptionException("Could not decrypt password vault", cause)
        }
    }

    fun loadAll(): List<PasswordEntry> = loadAllResult().getOrThrow()

    fun saveAll(entries: List<PasswordEntry>) {
        if (lastLoadFailed) {
            throw VaultDecryptionException("Refusing to overwrite password vault while existing data cannot be decrypted")
        }
        if (vaultFile.exists() && loadAllResult().isFailure) {
            throw VaultDecryptionException("Refusing to overwrite unreadable password vault")
        }
        val raw = json.encodeToString(entries).toByteArray(Charsets.UTF_8)
        val encrypted = VaultCrypto.encrypt(raw)
        val tmp = File.createTempFile("passwords-", ".enc.tmp", context.filesDir)
        try {
            tmp.writeBytes(encrypted)
            if (!tmp.renameTo(vaultFile)) {
                vaultFile.writeBytes(encrypted)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        lastLoadFailed = false
    }

    fun upsert(entry: PasswordEntry): List<PasswordEntry> {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        if (idx >= 0) current[idx] = updated else current.add(0, updated)
        saveAll(current)
        return current
    }

    fun upsertAutofillSave(domainOrPkg: String, username: String, password: String): List<PasswordEntry> {
        val current = loadAll()
        val existing = PasswordDomain.findAutofillSaveTarget(current, domainOrPkg, username)
        val entry = if (existing != null) {
            existing.copy(
                username = username.ifBlank { existing.username },
                password = password,
                website = existing.website.ifBlank { domainOrPkg }
            )
        } else {
            PasswordEntry(
                title = PasswordDomain.normalizeDomainOrPkg(domainOrPkg).ifBlank { domainOrPkg },
                username = username.trim(),
                password = password,
                website = domainOrPkg.trim()
            )
        }
        return upsert(entry)
    }

    fun delete(id: String): List<PasswordEntry> {
        val next = loadAll().filterNot { it.id == id }
        saveAll(next)
        return next
    }

    fun findMatches(domainOrPkg: String?): List<PasswordEntry> =
        PasswordDomain.findMatches(loadAll(), domainOrPkg)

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
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Import file is empty")
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return importJson(trimmed)
        }
        return importCsv(trimmed)
    }

    private fun JsonElement?.stringOrEmpty(): String {
        val prim = this as? JsonPrimitive ?: return ""
        return if (prim is JsonNull) "" else prim.content
    }

    private fun importJson(raw: String): Int {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            throw IllegalArgumentException("Invalid JSON import file", it)
        }
        val items = when {
            root is JsonArray -> root
            root is JsonObject && root["items"] is JsonArray -> root["items"] as JsonArray
            else -> throw IllegalArgumentException("Unsupported JSON format")
        }
        val parsed = items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val login = obj["login"] as? JsonObject
            val title = obj["name"].stringOrEmpty().ifBlank { obj["title"].stringOrEmpty() }
            val user = login?.get("username").stringOrEmpty().ifBlank { obj["username"].stringOrEmpty() }
            val pass = login?.get("password").stringOrEmpty().ifBlank { obj["password"].stringOrEmpty() }
            val uris = login?.get("uris") as? JsonArray
            val firstUriObj = uris?.firstOrNull() as? JsonObject
            val uri = firstUriObj?.get("uri").stringOrEmpty()
                .ifBlank { obj["website"].stringOrEmpty() }
                .ifBlank { obj["url"].stringOrEmpty() }
            val notes = obj["notes"].stringOrEmpty()
            val category = obj["category"].stringOrEmpty().ifBlank { "General" }
            if (title.isBlank() && user.isBlank() && pass.isBlank()) null
            else PasswordEntry(
                title = title.ifBlank { uri.ifBlank { "Imported" } },
                username = user,
                password = pass,
                website = uri,
                notes = notes,
                category = category
            )
        }
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("No valid logins found in JSON file")
        }
        return mergeEntries(parsed)
    }

    private fun importCsv(raw: String): Int {
        val rows = PasswordDomain.parseCsvRecords(raw)
        if (rows.size < 2) {
            throw IllegalArgumentException("CSV file has no data rows")
        }
        val header = rows.first().map { it.lowercase().trim() }
        val nameIdx = header.indexOfFirst { it in listOf("name", "title", "login_name") }
        val urlIdx = header.indexOfFirst { it in listOf("url", "website", "login_uri", "uri") }
        val userIdx = header.indexOfFirst { it in listOf("username", "user", "login_username", "email") }
        val passIdx = header.indexOfFirst { it in listOf("password", "login_password") }
        val noteIdx = header.indexOfFirst { it in listOf("notes", "note") }
        if (passIdx < 0) {
            throw IllegalArgumentException("CSV file is missing a password column")
        }

        val parsed = rows.drop(1).mapNotNull { cols ->
            val pass = cols.getOrNull(passIdx) ?: ""
            if (pass.isBlank()) return@mapNotNull null
            val url = urlIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty()
            val title = nameIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }?.ifBlank { null }
                ?: PasswordDomain.normalizeDomainOrPkg(url).ifBlank { "Imported" }
            PasswordEntry(
                title = title,
                username = userIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty(),
                password = pass,
                website = url,
                notes = noteIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it) }.orEmpty()
            )
        }
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("No valid logins found in CSV file")
        }
        return mergeEntries(parsed)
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
        fun generatePassword(
            length: Int = 20,
            includeUpper: Boolean = true,
            includeNumbers: Boolean = true,
            symbols: Boolean = true
        ): String = PasswordDomain.generatePassword(
            length = length,
            includeUpper = includeUpper,
            includeNumbers = includeNumbers,
            includeSymbols = symbols
        )
    }
}
