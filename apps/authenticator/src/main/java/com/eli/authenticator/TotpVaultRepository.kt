package com.eli.authenticator

import android.content.Context
import com.yilai.stuff.vault.TotpAccount
import com.yilai.stuff.vault.TotpEngine
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
private data class StoredTotp(
    val id: String,
    val issuer: String,
    val accountName: String,
    val secretBase32: String,
    val digits: Int = 6,
    val periodSec: Int = 30,
    val algorithm: String = "SHA1"
) {
    fun toDomain() = TotpAccount(id, issuer, accountName, secretBase32, digits, periodSec, algorithm)
}

private fun TotpAccount.toStored() =
    StoredTotp(id, issuer, accountName, secretBase32, digits, periodSec, algorithm)

class TotpVaultDecryptionException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

class TotpVaultRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file: File get() = File(context.filesDir, "totp.enc")

    @Volatile
    var lastLoadFailed: Boolean = false
        private set

    fun loadAllResult(): Result<List<TotpAccount>> {
        if (!file.exists()) {
            lastLoadFailed = false
            return Result.success(emptyList())
        }
        return runCatching {
            val raw = VaultCrypto.decrypt(file.readBytes()).toString(Charsets.UTF_8)
            val decoded = json.decodeFromString<List<StoredTotp>>(raw).map { it.toDomain() }
            lastLoadFailed = false
            decoded
        }.onFailure {
            lastLoadFailed = true
        }.recoverCatching { cause ->
            throw TotpVaultDecryptionException("Could not decrypt authenticator vault", cause)
        }
    }

    fun loadAll(): List<TotpAccount> = loadAllResult().getOrThrow()

    fun saveAll(accounts: List<TotpAccount>) {
        if (lastLoadFailed) {
            throw TotpVaultDecryptionException("Refusing to overwrite authenticator vault while existing data cannot be decrypted")
        }
        if (file.exists() && loadAllResult().isFailure) {
            throw TotpVaultDecryptionException("Refusing to overwrite unreadable authenticator vault")
        }
        val raw = json.encodeToString(accounts.map { it.toStored() }).toByteArray(Charsets.UTF_8)
        val encrypted = VaultCrypto.encrypt(raw)
        val tmp = File.createTempFile("totp-", ".enc.tmp", context.filesDir)
        try {
            tmp.writeBytes(encrypted)
            if (!tmp.renameTo(file)) {
                file.writeBytes(encrypted)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        lastLoadFailed = false
    }

    fun addOrUpdate(account: TotpAccount): List<TotpAccount> {
        val list = loadAll().toMutableList()
        val idx = list.indexOfFirst { it.id == account.id }
        if (idx >= 0) list[idx] = account else list.add(account)
        saveAll(list)
        return list
    }

    fun importOtpAuthUri(uri: String): TotpAccount? {
        val parsed = TotpEngine.parseOtpAuthUri(uri, UUID.randomUUID().toString()) ?: return null
        addOrUpdate(parsed)
        return parsed
    }

    fun delete(id: String): List<TotpAccount> {
        val next = loadAll().filterNot { it.id == id }
        saveAll(next)
        return next
    }

    fun exportStuffVault(password: String): ByteArray {
        val raw = json.encodeToString(loadAll().map { it.toStored() }).toByteArray(Charsets.UTF_8)
        return VaultCrypto.encryptWithPassword(raw, password)
    }

    fun importStuffVault(blob: ByteArray, password: String): Int {
        val plain = VaultCrypto.decryptWithPassword(blob, password).toString(Charsets.UTF_8)
        val incoming = json.decodeFromString<List<StoredTotp>>(plain).map { it.toDomain() }
        val existing = loadAll().toMutableList()
        var added = 0
        for (item in incoming) {
            if (existing.none { it.secretBase32 == item.secretBase32 && it.accountName == item.accountName }) {
                existing.add(item.copy(id = UUID.randomUUID().toString()))
                added++
            }
        }
        saveAll(existing)
        return added
    }
}
