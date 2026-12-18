package com.yilai.stuff.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption backed by Android Keystore for local vault storage (with per-profile
 * Keystore aliases and optional PIN-wrapped session DEK envelope), plus PBKDF2WithHmacSHA256 +
 * AES-256-GCM for portable `.stuffvault` backups.
 */
object VaultCrypto {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val LEGACY_DEFAULT_ALIAS = "stuff_vault_master_v1"
    private const val PROFILE_ALIAS_PREFIX = "stuff_vault_v1_"
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_LEN = 16
    private val BACKUP_MAGIC = byteArrayOf('S'.code.toByte(), 'V'.code.toByte(), '0'.code.toByte(), '1'.code.toByte())
    private val DEK_MAGIC = byteArrayOf('S'.code.toByte(), 'D'.code.toByte(), '0'.code.toByte(), '1'.code.toByte())

    /** Installed by StuffApplication to resolve the active profile id without coupling core-vault to core-hub. */
    @Volatile
    var profileIdProvider: (() -> String)? = null

    /** Optional provider returning a copy of the active profile's PIN-unlocked DEK (zeroed after use). */
    @Volatile
    var sessionDekProvider: (() -> ByteArray?)? = null

    fun keyAliasFor(profileId: String): String =
        if (profileId.isBlank() || profileId == "default") LEGACY_DEFAULT_ALIAS
        else "$PROFILE_ALIAS_PREFIX$profileId"

    fun deleteProfileKey(profileId: String) {
        if (profileId.isBlank() || profileId == "default") return
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val alias = keyAliasFor(profileId)
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    private fun activeAlias(): String = keyAliasFor(profileIdProvider?.invoke().orEmpty())

    private fun getOrCreateKey(alias: String = activeAlias()): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        kg.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val dek = sessionDekProvider?.invoke()
        if (dek != null && dek.size == 32) {
            return try {
                encryptWithRawKey(plaintext, dek)
            } finally {
                dek.fill(0)
            }
        }
        dek?.fill(0)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    fun decrypt(blob: ByteArray): ByteArray {
        if (hasDekMagic(blob)) {
            val dek = sessionDekProvider?.invoke()
                ?: throw IllegalStateException("Profile is locked; PIN key unavailable")
            return try {
                decryptWithRawKey(blob, dek)
            } finally {
                dek.fill(0)
            }
        }
        require(blob.size > GCM_IV_LEN) { "Corrupted encrypted blob" }
        val iv = blob.copyOfRange(0, GCM_IV_LEN)
        val ciphertext = blob.copyOfRange(GCM_IV_LEN, blob.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptWithRawKey(plaintext: ByteArray, rawKey: ByteArray): ByteArray {
        val iv = ByteArray(GCM_IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(rawKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plaintext)
        return ByteArray(DEK_MAGIC.size + iv.size + ct.size).apply {
            var pos = 0
            System.arraycopy(DEK_MAGIC, 0, this, pos, DEK_MAGIC.size); pos += DEK_MAGIC.size
            System.arraycopy(iv, 0, this, pos, iv.size); pos += iv.size
            System.arraycopy(ct, 0, this, pos, ct.size)
        }
    }

    fun decryptWithRawKey(blob: ByteArray, rawKey: ByteArray): ByteArray {
        val headerLen = DEK_MAGIC.size + GCM_IV_LEN
        require(blob.size > headerLen && hasDekMagic(blob)) { "Invalid DEK-sealed vault blob" }
        val iv = blob.copyOfRange(DEK_MAGIC.size, headerLen)
        val ct = blob.copyOfRange(headerLen, blob.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(rawKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }

    fun encryptWithKeystore(plaintext: ByteArray, profileId: String): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAliasFor(profileId)))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    fun isDekSealed(blob: ByteArray): Boolean = hasDekMagic(blob)

    private fun hasDekMagic(blob: ByteArray): Boolean {
        if (blob.size <= DEK_MAGIC.size + GCM_IV_LEN) return false
        for (i in DEK_MAGIC.indices) {
            if (blob[i] != DEK_MAGIC[i]) return false
        }
        return true
    }

    fun encryptString(plaintext: String): String =
        Base64.encodeToString(encrypt(plaintext.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    fun decryptString(encoded: String): String =
        decrypt(Base64.decode(encoded, Base64.NO_WRAP)).toString(Charsets.UTF_8)

    fun encryptWithPassword(plaintext: ByteArray, password: String): ByteArray {
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(GCM_IV_LEN).also { rng.nextBytes(it) }
        val key = derivePasswordKey(password, salt)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(BACKUP_MAGIC.size + SALT_LEN + GCM_IV_LEN + ciphertext.size).apply {
            var pos = 0
            System.arraycopy(BACKUP_MAGIC, 0, this, pos, BACKUP_MAGIC.size); pos += BACKUP_MAGIC.size
            System.arraycopy(salt, 0, this, pos, SALT_LEN); pos += SALT_LEN
            System.arraycopy(iv, 0, this, pos, GCM_IV_LEN); pos += GCM_IV_LEN
            System.arraycopy(ciphertext, 0, this, pos, ciphertext.size)
        }
    }

    fun decryptWithPassword(blob: ByteArray, password: String): ByteArray {
        val headerLen = BACKUP_MAGIC.size + SALT_LEN + GCM_IV_LEN
        require(blob.size > headerLen) { "Invalid .stuffvault file" }
        for (i in BACKUP_MAGIC.indices) {
            require(blob[i] == BACKUP_MAGIC[i]) { "Unsupported .stuffvault header" }
        }
        var pos = BACKUP_MAGIC.size
        val salt = blob.copyOfRange(pos, pos + SALT_LEN); pos += SALT_LEN
        val iv = blob.copyOfRange(pos, pos + GCM_IV_LEN); pos += GCM_IV_LEN
        val ciphertext = blob.copyOfRange(pos, blob.size)
        val key = derivePasswordKey(password, salt)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun derivePasswordKey(password: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
