package com.yilai.stuff.core.profiles

import org.json.JSONArray
import org.json.JSONObject

/** Role inside Stuff's own user model, mirroring macOS Admin / Standard / Guest accounts. */
enum class StuffProfileRole {
    ADMIN,
    STANDARD,
    GUEST;

    companion object {
        fun parse(raw: String?): StuffProfileRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDARD
    }
}

/** What happens after the inactivity timer expires for a profile. */
enum class StuffInactivityAction {
    OFF,
    LOCK,
    LOG_OUT;

    companion object {
        fun parse(raw: String?): StuffInactivityAction =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OFF
    }
}

/** Whether inactivity counts only while Stuff is in the background, or also while foreground idle. */
enum class StuffInactivityScope {
    BACKGROUND_ONLY,
    ANY_IDLE;

    companion object {
        fun parse(raw: String?): StuffInactivityScope =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BACKGROUND_ONLY
    }
}

enum class StuffSessionState {
    LOGGED_OUT,
    ACTIVE,
    LOCKED;

    companion object {
        fun parse(raw: String?): StuffSessionState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LOGGED_OUT
    }
}

data class StuffProfile(
    val id: String,
    val name: String,
    val role: StuffProfileRole,
    val avatarSeed: Int = 0,
    val hasPin: Boolean = false,
    val pinSaltB64: String? = null,
    val pinHashB64: String? = null,
    val wrappedDekB64: String? = null,
    val biometricEnabled: Boolean = false,
    val allowDeviceSharedData: Boolean = role == StuffProfileRole.ADMIN,
    val inactivityAction: StuffInactivityAction = StuffInactivityAction.OFF,
    val inactivityTimeoutMs: Long = 300_000L,
    val inactivityScope: StuffInactivityScope = StuffInactivityScope.BACKGROUND_ONLY,
    val createdAtMs: Long = 0L,
) {
    val isAdmin: Boolean get() = role == StuffProfileRole.ADMIN
    val isGuest: Boolean get() = role == StuffProfileRole.GUEST

    fun initials(): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts[0].first()}${parts[1].first()}".uppercase()
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("role", role.name)
        put("avatarSeed", avatarSeed)
        put("hasPin", hasPin)
        if (!pinSaltB64.isNullOrBlank()) put("pinSaltB64", pinSaltB64)
        if (!pinHashB64.isNullOrBlank()) put("pinHashB64", pinHashB64)
        if (!wrappedDekB64.isNullOrBlank()) put("wrappedDekB64", wrappedDekB64)
        put("biometricEnabled", biometricEnabled)
        put("allowDeviceSharedData", if (isGuest) false else allowDeviceSharedData)
        put("inactivityAction", inactivityAction.name)
        put("inactivityTimeoutMs", inactivityTimeoutMs)
        put("inactivityScope", inactivityScope.name)
        put("createdAtMs", createdAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): StuffProfile {
            val role = StuffProfileRole.parse(obj.optString("role"))
            val isGuest = role == StuffProfileRole.GUEST
            return StuffProfile(
                id = obj.optString("id").ifBlank { StuffProfileIds.DEFAULT },
                name = obj.optString("name").ifBlank { "Owner" },
                role = role,
                avatarSeed = obj.optInt("avatarSeed", 0),
                hasPin = if (isGuest) false else obj.optBoolean("hasPin", false),
                pinSaltB64 = if (isGuest) null else obj.optString("pinSaltB64").takeIf { it.isNotBlank() },
                pinHashB64 = if (isGuest) null else obj.optString("pinHashB64").takeIf { it.isNotBlank() },
                wrappedDekB64 = if (isGuest) null else obj.optString("wrappedDekB64").takeIf { it.isNotBlank() },
                biometricEnabled = if (isGuest) false else obj.optBoolean("biometricEnabled", false),
                allowDeviceSharedData = if (isGuest) {
                    false
                } else {
                    obj.optBoolean("allowDeviceSharedData", role == StuffProfileRole.ADMIN)
                },
                inactivityAction = StuffInactivityAction.parse(obj.optString("inactivityAction")),
                inactivityTimeoutMs = obj.optLong("inactivityTimeoutMs", 300_000L).coerceAtLeast(0L),
                inactivityScope = StuffInactivityScope.parse(obj.optString("inactivityScope")),
                createdAtMs = obj.optLong("createdAtMs", 0L),
            )
        }
    }
}

data class StuffProfileRegistryState(
    val profiles: List<StuffProfile>,
    val guestEnabled: Boolean = false,
    val lastProfileId: String = StuffProfileIds.DEFAULT,
    val schemaVersion: Int = 1,
) {
    fun byId(profileId: String?): StuffProfile? {
        if (profileId.isNullOrBlank()) return null
        if (profileId == StuffProfileIds.GUEST && guestEnabled) return guestProfile()
        return profiles.firstOrNull { it.id == profileId }
    }

    fun guestProfile(): StuffProfile = StuffProfile(
        id = StuffProfileIds.GUEST,
        name = "Guest",
        role = StuffProfileRole.GUEST,
        avatarSeed = 99,
        hasPin = false,
        allowDeviceSharedData = false,
        inactivityAction = StuffInactivityAction.LOG_OUT,
        inactivityTimeoutMs = 900_000L,
        inactivityScope = StuffInactivityScope.BACKGROUND_ONLY,
    )

    fun shouldAutoBoot(): StuffProfile? {
        if (guestEnabled) return null
        if (profiles.size != 1) return null
        val only = profiles.first()
        return if (!only.hasPin) only else null
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("schemaVersion", schemaVersion)
        put("guestEnabled", guestEnabled)
        put("lastProfileId", lastProfileId)
        put("profiles", JSONArray().apply {
            profiles.forEach { put(it.toJson()) }
        })
    }

    companion object {
        fun defaultState(ownerName: String = "Owner", nowMs: Long = System.currentTimeMillis()): StuffProfileRegistryState =
            StuffProfileRegistryState(
                profiles = listOf(
                    StuffProfile(
                        id = StuffProfileIds.DEFAULT,
                        name = ownerName.trim().ifBlank { "Owner" },
                        role = StuffProfileRole.ADMIN,
                        allowDeviceSharedData = true,
                        createdAtMs = nowMs,
                    )
                ),
                guestEnabled = false,
                lastProfileId = StuffProfileIds.DEFAULT,
            )

        fun fromJson(obj: JSONObject): StuffProfileRegistryState {
            val arr = obj.optJSONArray("profiles")
            val parsed = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val p = StuffProfile.fromJson(item)
                        if (!p.isGuest) add(p)
                    }
                }
            }
            val list = if (parsed.isEmpty()) defaultState().profiles else parsed
            val ensuredAdmin = if (list.any { it.isAdmin }) {
                list
            } else {
                list.mapIndexed { idx, p ->
                    if (idx == 0) p.copy(role = StuffProfileRole.ADMIN, allowDeviceSharedData = true) else p
                }
            }
            val last = obj.optString("lastProfileId").ifBlank { ensuredAdmin.first().id }
            return StuffProfileRegistryState(
                profiles = ensuredAdmin,
                guestEnabled = obj.optBoolean("guestEnabled", false),
                lastProfileId = last,
                schemaVersion = obj.optInt("schemaVersion", 1),
            )
        }
    }
}

data class StuffActiveSession(
    val activeProfileId: String? = null,
    val sessionId: String = "",
    val state: StuffSessionState = StuffSessionState.LOGGED_OUT,
    val startedAtMs: Long = 0L,
    val unlockedAtMs: Long = 0L,
    val lastActivityMs: Long = 0L,
    val backgroundedAtMs: Long = 0L,
) {
    val isLoggedIn: Boolean get() = activeProfileId != null && state != StuffSessionState.LOGGED_OUT
    val isUnlocked: Boolean get() = activeProfileId != null && state == StuffSessionState.ACTIVE
    val isLocked: Boolean get() = activeProfileId != null && state == StuffSessionState.LOCKED

    fun toJson(): JSONObject = JSONObject().apply {
        if (activeProfileId != null) put("activeProfileId", activeProfileId)
        put("sessionId", sessionId)
        put("state", state.name)
        put("startedAtMs", startedAtMs)
        put("unlockedAtMs", unlockedAtMs)
        put("lastActivityMs", lastActivityMs)
        put("backgroundedAtMs", backgroundedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): StuffActiveSession {
            val id = obj.optString("activeProfileId").takeIf { it.isNotBlank() }
            val state = StuffSessionState.parse(obj.optString("state"))
            val started = obj.optLong("startedAtMs", 0L)
            return StuffActiveSession(
                activeProfileId = if (state == StuffSessionState.LOGGED_OUT) null else id,
                sessionId = obj.optString("sessionId"),
                state = if (id == null) StuffSessionState.LOGGED_OUT else state,
                startedAtMs = started,
                unlockedAtMs = obj.optLong("unlockedAtMs", started),
                lastActivityMs = obj.optLong("lastActivityMs", 0L),
                backgroundedAtMs = obj.optLong("backgroundedAtMs", 0L),
            )
        }
    }
}

object StuffProfileIds {
    const val DEFAULT = "default"
    const val GUEST = "guest"
    const val SYSTEM_DIR = "stuff_system"
    const val PROFILES_DIR = "profiles"
    const val BOOT_PROCESS_SUFFIX = ":boot"
    const val RECOVERY_PROCESS_SUFFIX = ":recovery"

    private val SAFE_ID = Regex("^[a-z0-9_]{1,32}$")

    fun isValid(id: String?): Boolean = !id.isNullOrBlank() && SAFE_ID.matches(id)
}
