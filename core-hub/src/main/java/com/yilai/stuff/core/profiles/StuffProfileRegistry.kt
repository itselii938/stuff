package com.yilai.stuff.core.profiles

import android.content.Context
import android.os.Process
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin PIN authentication and profile DEK wrapping (PBKDF2WithHmacSHA256 + AES-256-GCM).
 * Runs identically on JVM unit tests and Android.
 */
object StuffProfileAuth {
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_LEN = 16
    private const val DEK_LEN = 32
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val AES_GCM = "AES/GCM/NoPadding"

    private val rng = SecureRandom()

    data class PinMaterial(
        val saltB64: String,
        val hashB64: String,
        val wrappedDekB64: String,
        val rawDek: ByteArray,
    )

    fun createPinMaterial(pin: String, existingDek: ByteArray? = null): PinMaterial {
        require(pin.length in 4..32) { "PIN must be 4 to 32 characters" }
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val kek = deriveKey(pin, salt, "wrap")
        val verifier = deriveKey(pin, salt, "verify")
        val dek = existingDek?.copyOf() ?: ByteArray(DEK_LEN).also { rng.nextBytes(it) }
        val wrapped = wrapDek(dek, kek)
        kek.fill(0)
        return PinMaterial(
            saltB64 = Base64.getEncoder().encodeToString(salt),
            hashB64 = Base64.getEncoder().encodeToString(verifier),
            wrappedDekB64 = Base64.getEncoder().encodeToString(wrapped),
            rawDek = dek,
        )
    }

    /**
     * Verifies [pin] in constant time and unwraps the profile DEK if present.
     * Returns null when verification fails or the wrapped DEK is missing or unreadable; a PIN
     * profile without a usable wrapped DEK cannot unlock. Caller zeroes the returned ByteArray.
     */
    fun verifyAndUnwrap(profile: StuffProfile, pin: String): ByteArray? {
        if (!profile.hasPin) return ByteArray(0)
        val saltB64 = profile.pinSaltB64 ?: return null
        val hashB64 = profile.pinHashB64 ?: return null
        val salt = runCatching { Base64.getDecoder().decode(saltB64) }.getOrNull() ?: return null
        val expected = runCatching { Base64.getDecoder().decode(hashB64) }.getOrNull() ?: return null
        val actual = deriveKey(pin, salt, "verify")
        val match = MessageDigest.isEqual(expected, actual)
        actual.fill(0)
        if (!match) return null

        val wrappedB64 = profile.wrappedDekB64?.takeIf { it.isNotBlank() } ?: return null
        val wrapped = runCatching { Base64.getDecoder().decode(wrappedB64) }.getOrNull() ?: return null
        val kek = deriveKey(pin, salt, "wrap")
        return try {
            unwrapDek(wrapped, kek)
        } catch (_: Exception) {
            null
        } finally {
            kek.fill(0)
        }
    }

    fun verifyOnly(profile: StuffProfile, pin: String): Boolean {
        val dek = verifyAndUnwrap(profile, pin) ?: return false
        dek.fill(0)
        return true
    }

    private fun deriveKey(pin: String, salt: ByteArray, domain: String): ByteArray {
        val domainSalt = salt + domain.toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(pin.toCharArray(), domainSalt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        return factory.generateSecret(spec).encoded
    }

    private fun wrapDek(dek: ByteArray, kek: ByteArray): ByteArray {
        val iv = ByteArray(GCM_IV_LEN).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(dek)
        return iv + ct
    }

    private fun unwrapDek(wrapped: ByteArray, kek: ByteArray): ByteArray {
        require(wrapped.size > GCM_IV_LEN) { "Corrupted wrapped key" }
        val iv = wrapped.copyOfRange(0, GCM_IV_LEN)
        val ct = wrapped.copyOfRange(GCM_IV_LEN, wrapped.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }
}

/**
 * Pure state-transition rules for the profile registry (unit-testable on JVM).
 */
object StuffProfilePolicy {

    fun createProfile(
        state: StuffProfileRegistryState,
        name: String,
        role: StuffProfileRole,
        pin: String? = null,
        allowDeviceSharedData: Boolean = role == StuffProfileRole.ADMIN,
        nowMs: Long = System.currentTimeMillis(),
        idOverride: String? = null,
    ): Pair<StuffProfileRegistryState, StuffProfile> {
        require(role != StuffProfileRole.GUEST) { "Guest is toggled via setGuestEnabled" }
        val cleanName = name.trim().ifBlank { "Profile ${state.profiles.size + 1}" }
        val id = idOverride ?: "p_${UUID.randomUUID().toString().replace("-", "").take(8)}"
        require(StuffProfileIds.isValid(id)) { "Invalid profile id: $id" }
        require(state.profiles.none { it.id == id }) { "Duplicate profile id: $id" }
        val pinMat = pin?.takeIf { it.isNotBlank() }?.let { StuffProfileAuth.createPinMaterial(it) }
        pinMat?.rawDek?.fill(0)
        val created = StuffProfile(
            id = id,
            name = cleanName,
            role = role,
            avatarSeed = state.profiles.size + 1,
            hasPin = pinMat != null,
            pinSaltB64 = pinMat?.saltB64,
            pinHashB64 = pinMat?.hashB64,
            wrappedDekB64 = pinMat?.wrappedDekB64,
            allowDeviceSharedData = if (role == StuffProfileRole.ADMIN) true else allowDeviceSharedData,
            createdAtMs = nowMs,
        )
        return state.copy(profiles = state.profiles + created) to created
    }

    fun renameProfile(state: StuffProfileRegistryState, profileId: String, name: String): StuffProfileRegistryState {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Name cannot be blank" }
        return state.copy(
            profiles = state.profiles.map { if (it.id == profileId) it.copy(name = clean) else it }
        )
    }

    fun setRole(state: StuffProfileRegistryState, profileId: String, role: StuffProfileRole): StuffProfileRegistryState {
        require(role != StuffProfileRole.GUEST) { "Cannot assign GUEST role to persistent profile" }
        val target = state.profiles.firstOrNull { it.id == profileId }
            ?: throw IllegalArgumentException("Unknown profile: $profileId")
        if (target.isAdmin && role != StuffProfileRole.ADMIN) {
            val adminCount = state.profiles.count { it.isAdmin }
            require(adminCount > 1) { "Cannot demote the last Admin profile" }
        }
        return state.copy(
            profiles = state.profiles.map {
                if (it.id == profileId) {
                    it.copy(
                        role = role,
                        allowDeviceSharedData = if (role == StuffProfileRole.ADMIN) true else it.allowDeviceSharedData,
                    )
                } else {
                    it
                }
            }
        )
    }

    fun setAllowDeviceSharedData(
        state: StuffProfileRegistryState,
        profileId: String,
        allowed: Boolean,
    ): StuffProfileRegistryState = state.copy(
        profiles = state.profiles.map {
            if (it.id == profileId && !it.isGuest) it.copy(allowDeviceSharedData = allowed) else it
        }
    )

    fun setInactivityPolicy(
        state: StuffProfileRegistryState,
        profileId: String,
        action: StuffInactivityAction,
        timeoutMs: Long,
        scope: StuffInactivityScope,
    ): StuffProfileRegistryState = state.copy(
        profiles = state.profiles.map {
            if (it.id == profileId) {
                it.copy(
                    inactivityAction = action,
                    inactivityTimeoutMs = timeoutMs.coerceAtLeast(0L),
                    inactivityScope = scope,
                )
            } else {
                it
            }
        }
    )

    fun setPin(
        state: StuffProfileRegistryState,
        profileId: String,
        newPin: String,
        existingDek: ByteArray? = null,
    ): Pair<StuffProfileRegistryState, ByteArray> {
        val mat = StuffProfileAuth.createPinMaterial(newPin, existingDek)
        val updated = state.copy(
            profiles = state.profiles.map {
                if (it.id == profileId && !it.isGuest) {
                    it.copy(
                        hasPin = true,
                        pinSaltB64 = mat.saltB64,
                        pinHashB64 = mat.hashB64,
                        wrappedDekB64 = mat.wrappedDekB64,
                    )
                } else {
                    it
                }
            }
        )
        return updated to mat.rawDek
    }

    fun clearPin(state: StuffProfileRegistryState, profileId: String): StuffProfileRegistryState =
        state.copy(
            profiles = state.profiles.map {
                if (it.id == profileId) {
                    it.copy(
                        hasPin = false,
                        pinSaltB64 = null,
                        pinHashB64 = null,
                        wrappedDekB64 = null,
                        biometricEnabled = false,
                    )
                } else {
                    it
                }
            }
        )

    fun setBiometricEnabled(
        state: StuffProfileRegistryState,
        profileId: String,
        enabled: Boolean,
    ): StuffProfileRegistryState = state.copy(
        profiles = state.profiles.map {
            if (it.id == profileId && it.hasPin) it.copy(biometricEnabled = enabled) else it
        }
    )

    fun deleteProfile(state: StuffProfileRegistryState, profileId: String): StuffProfileRegistryState {
        val target = state.profiles.firstOrNull { it.id == profileId }
            ?: throw IllegalArgumentException("Unknown profile: $profileId")
        if (target.isAdmin) {
            val adminCount = state.profiles.count { it.isAdmin }
            require(adminCount > 1) { "Cannot delete the last Admin profile" }
        }
        val remaining = state.profiles.filterNot { it.id == profileId }
        val nextLast = if (state.lastProfileId == profileId) remaining.first().id else state.lastProfileId
        return state.copy(profiles = remaining, lastProfileId = nextLast)
    }

    fun verifyAnyAdminPin(state: StuffProfileRegistryState, pin: String): StuffProfile? =
        state.profiles.firstOrNull { it.isAdmin && it.hasPin && StuffProfileAuth.verifyOnly(it, pin) }
}

/**
 * Persistent system-wide profile registry stored in `<rawDataDir>/stuff_system/profiles.json`.
 * Always reads/writes through [StuffSystemContext] so it is shared cleanly across `:boot`, main,
 * and `:recovery`.
 */
object StuffProfileRegistry {

    private const val FILE_NAME = "profiles.json"
    private const val LOCK_FILE_NAME = "profiles.lock"

    /** Hook registered by `:app` to delete Android Keystore entries when a profile is deleted. */
    @Volatile
    var onDeleteProfileKey: ((String) -> Unit)? = null

    /** Hook registered by `:app` to re-seal DEK-protected vault blobs when removing a PIN. */
    @Volatile
    var onReSealVaults: ((Context, String, ByteArray, ByteArray?) -> Unit)? = null

    fun file(context: Context): File = File(StuffSystemContext.systemDir(context), FILE_NAME)

    private fun lockFile(context: Context): File = File(StuffSystemContext.systemDir(context), LOCK_FILE_NAME)

    private fun loadUnlocked(f: File): StuffProfileRegistryState {
        if (!f.exists()) {
            val def = StuffProfileRegistryState.defaultState()
            saveLocked(f, def)
            return def
        }
        return runCatching {
            StuffProfileRegistryState.fromJson(JSONObject(f.readText()))
        }.getOrElse { err ->
            val quarantine = File(f.parentFile, "profiles.bad.json")
            if (!f.renameTo(quarantine)) {
                runCatching { f.copyTo(quarantine, overwrite = true) }
            }
            throw IllegalStateException("Profile registry is corrupt; quarantined to ${quarantine.name}", err)
        }
    }

    fun load(context: Context): StuffProfileRegistryState = StuffFileLock.withLock(lockFile(context)) {
        loadUnlocked(file(context))
    }

    fun save(context: Context, state: StuffProfileRegistryState) = StuffFileLock.withLock(lockFile(context)) {
        saveLocked(file(context), state)
    }

    fun update(context: Context, transform: (StuffProfileRegistryState) -> StuffProfileRegistryState): StuffProfileRegistryState =
        StuffFileLock.withLock(lockFile(context)) {
            val f = file(context)
            val current = loadUnlocked(f)
            val next = transform(current)
            saveLocked(f, next)
            next
        }

    fun createProfile(
        context: Context,
        name: String,
        role: StuffProfileRole,
        pin: String? = null,
        allowDeviceSharedData: Boolean = role == StuffProfileRole.ADMIN,
    ): StuffProfile = StuffFileLock.withLock(lockFile(context)) {
        val f = file(context)
        val current = loadUnlocked(f)
        val (next, created) = StuffProfilePolicy.createProfile(
            state = current,
            name = name,
            role = role,
            pin = pin,
            allowDeviceSharedData = allowDeviceSharedData,
        )
        saveLocked(f, next)
        created
    }

    fun deleteProfile(context: Context, profileId: String) = StuffFileLock.withLock(lockFile(context)) {
        val f = file(context)
        val current = loadUnlocked(f)
        val next = StuffProfilePolicy.deleteProfile(current, profileId)
        saveLocked(f, next)
        StuffStorage.deleteProfileStorage(context, profileId)
        if (StuffSessionStore.activeProfileId(context) == profileId) {
            StuffSessionBiometricStore.clear(context)
        }
        runCatching { onDeleteProfileKey?.invoke(profileId) }
    }

    fun setPin(context: Context, profileId: String, newPin: String): ByteArray {
        val isActive = StuffSessionStore.activeProfileId(context) == profileId
        val existingDek = if (isActive) StuffSessionKeyHolder.copyDek() else null
        return StuffFileLock.withLock(lockFile(context)) {
            val f = file(context)
            val current = loadUnlocked(f)
            val (next, dek) = StuffProfilePolicy.setPin(current, profileId, newPin, existingDek)
            existingDek?.fill(0)
            saveLocked(f, next)
            dek
        }
    }

    fun clearPin(context: Context, profileId: String) {
        val isActive = StuffSessionStore.activeProfileId(context) == profileId
        val target = load(context).byId(profileId)
            ?: throw IllegalArgumentException("Unknown profile: $profileId")
        val hasWrappedDek = !target.wrappedDekB64.isNullOrBlank()
        val oldDek = if (isActive) StuffSessionKeyHolder.copyDek() else null
        if (hasWrappedDek) {
            check(oldDek != null && oldDek.isNotEmpty()) {
                "Unlock this profile before removing its PIN so encrypted vaults can be re-sealed"
            }
            val reSealer = onReSealVaults
                ?: throw IllegalStateException("Vault re-sealer is not registered; refusing to clear PIN")
            try {
                reSealer(context, profileId, oldDek, null)
            } finally {
                oldDek.fill(0)
            }
        } else if (oldDek != null && oldDek.isNotEmpty()) {
            try {
                onReSealVaults?.invoke(context, profileId, oldDek, null)
            } finally {
                oldDek.fill(0)
            }
        }
        update(context) { StuffProfilePolicy.clearPin(it, profileId) }
        if (isActive) {
            StuffSessionBiometricStore.clear(context)
        }
    }

    fun verifyPin(context: Context, profileId: String, pin: String): ByteArray? {
        val profile = load(context).byId(profileId) ?: return null
        return StuffProfileAuth.verifyAndUnwrap(profile, pin)
    }

    fun verifyAnyAdminPin(context: Context, pin: String): StuffProfile? =
        StuffProfilePolicy.verifyAnyAdminPin(load(context), pin)

    fun hasAnyAdminPin(context: Context): Boolean =
        load(context).profiles.any { it.isAdmin && it.hasPin }

    fun activeProfile(context: Context): StuffProfile? {
        val activeId = StuffSessionStore.activeProfileId(context) ?: return null
        return load(context).byId(activeId)
    }

    private fun saveLocked(target: File, state: StuffProfileRegistryState) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "$FILE_NAME.${Process.myPid()}.tmp")
        tmp.writeText(state.toJson().toString())
        if (!tmp.renameTo(target)) {
            target.writeText(state.toJson().toString())
            tmp.delete()
        }
    }
}
