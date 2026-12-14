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

class TotpVaultRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file: File get() = File(context.filesDir, "totp.enc")

    fun loadAll(): List<TotpAccount> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = VaultCrypto.decrypt(file.readBytes()).toString(Charsets.UTF_8)
            json.decodeFromString<List<StoredTotp>>(raw).map { it.toDomain() }
        }.getOrDefault(emptyList())
    }

    fun saveAll(accounts: List<TotpAccount>) {
        val raw = json.encodeToString(accounts.map { it.toStored() }).toByteArray(Charsets.UTF_8)
        file.writeBytes(VaultCrypto.encrypt(raw))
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
