package com.yilai.lock.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class RelockMode(val label: String, val description: String, val graceMs: Long) {
    ON_APP_SWITCH(
        label = "Balanced",
        description = "Keeps the app unlocked for 20 seconds after you leave, so pickers and quick switches don't re-prompt.",
        graceMs = 20_000L
    ),
    ON_APP_SWITCH_IMMEDIATE(
        label = "Strict",
        description = "Re-locks the moment you leave the app.",
        graceMs = 0L
    ),
    ON_SCREEN_OFF_ONLY(
        label = "Only when screen turns off",
        description = "Keeps an unlocked app accessible until the screen turns off.",
        graceMs = Long.MAX_VALUE
    )
}

/**
 * Cross-process-safe preference store backed by an atomic JSON file in `filesDir`,
 * so `:iso_lock` UI and the main-process `AppLockAccessibilityService` stay in sync.
 */
class LockPreferences private constructor(context: Context) {

    private val prefsFile = File(context.applicationContext.filesDir, PREFS_FILE_NAME)

    @Volatile
    private var lastLoadedContent: String? = null

    private val _lockedPackages = MutableStateFlow<Set<String>>(emptySet())
    val lockedPackages: StateFlow<Set<String>> = _lockedPackages.asStateFlow()

    private val _isLockerEnabled = MutableStateFlow(true)
    val isLockerEnabled: StateFlow<Boolean> = _isLockerEnabled.asStateFlow()

    private val _relockMode = MutableStateFlow(RelockMode.ON_APP_SWITCH)
    val relockMode: StateFlow<RelockMode> = _relockMode.asStateFlow()

    private val _useOverlayShield = MutableStateFlow(true)
    val useOverlayShield: StateFlow<Boolean> = _useOverlayShield.asStateFlow()

    private val _protectSettings = MutableStateFlow(true)
    val protectSettings: StateFlow<Boolean> = _protectSettings.asStateFlow()

    /**
     * Increments on every write. The accessibility service lives in a different process
     * (and keeps its own [UnlockSessionManager] state), so it uses this to notice that
     * the user changed something and drop stale unlocks.
     */
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    init {
        reloadIfChanged()
    }

    @Synchronized
    fun reloadIfChanged() {
        if (!prefsFile.exists()) return
        runCatching {
            val raw = prefsFile.readText()
            if (raw == lastLoadedContent) return
            val root = JSONObject(raw)
            val fileRevision = root.optLong(KEY_REVISION, 0L)
            if (lastLoadedContent != null && fileRevision < _revision.value) return
            val pkgArray = root.optJSONArray(KEY_LOCKED_PACKAGES) ?: JSONArray()
            val pkgs = buildSet {
                for (i in 0 until pkgArray.length()) {
                    pkgArray.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            _lockedPackages.value = pkgs
            _isLockerEnabled.value = root.optBoolean(KEY_LOCKER_ENABLED, true)
            val modeName = root.optString(KEY_RELOCK_MODE, RelockMode.ON_APP_SWITCH.name)
            _relockMode.value = RelockMode.entries.firstOrNull { it.name == modeName }
                ?: RelockMode.ON_APP_SWITCH
            _useOverlayShield.value = root.optBoolean(KEY_OVERLAY_SHIELD, true)
            _protectSettings.value = root.optBoolean(KEY_PROTECT_SETTINGS, true)
            _revision.value = fileRevision
            lastLoadedContent = raw
        }
    }

    @Synchronized
    private fun persist() {
        runCatching {
            val parent = prefsFile.parentFile?.apply { mkdirs() }
            val nextRevision = _revision.value + 1L
            val root = JSONObject().apply {
                put(KEY_LOCKED_PACKAGES, JSONArray(_lockedPackages.value.sorted()))
                put(KEY_LOCKER_ENABLED, _isLockerEnabled.value)
                put(KEY_RELOCK_MODE, _relockMode.value.name)
                put(KEY_OVERLAY_SHIELD, _useOverlayShield.value)
                put(KEY_PROTECT_SETTINGS, _protectSettings.value)
                put(KEY_REVISION, nextRevision)
            }
            val serialized = root.toString()
            val tmp = File.createTempFile("$PREFS_FILE_NAME.", ".tmp", parent)
            tmp.writeText(serialized)
            if (!tmp.renameTo(prefsFile)) {
                prefsFile.writeText(serialized)
                tmp.delete()
            }
            _revision.value = nextRevision
            lastLoadedContent = serialized
        }
    }

    fun setPackageLocked(packageName: String, locked: Boolean) {
        reloadIfChanged()
        val updated = _lockedPackages.value.toMutableSet().apply {
            if (locked) add(packageName) else remove(packageName)
        }.toSet()
        _lockedPackages.value = updated
        persist()
        if (locked) {
            UnlockSessionManager.revokeUnlock(packageName)
        }
    }

    fun togglePackage(packageName: String) {
        reloadIfChanged()
        val currentlyLocked = packageName in _lockedPackages.value
        setPackageLocked(packageName, !currentlyLocked)
    }

    fun setLockerEnabled(enabled: Boolean) {
        reloadIfChanged()
        _isLockerEnabled.value = enabled
        persist()
        if (!enabled) {
            UnlockSessionManager.clearAll()
        }
    }

    fun setRelockMode(mode: RelockMode) {
        reloadIfChanged()
        _relockMode.value = mode
        persist()
    }

    fun setUseOverlayShield(enabled: Boolean) {
        reloadIfChanged()
        _useOverlayShield.value = enabled
        persist()
    }

    fun setProtectSettings(enabled: Boolean) {
        reloadIfChanged()
        _protectSettings.value = enabled
        persist()
    }

    companion object {
        private const val PREFS_FILE_NAME = "lock_prefs.json"
        private const val KEY_LOCKED_PACKAGES = "locked_packages"
        private const val KEY_LOCKER_ENABLED = "locker_enabled"
        private const val KEY_RELOCK_MODE = "relock_mode"
        private const val KEY_OVERLAY_SHIELD = "overlay_shield"
        private const val KEY_PROTECT_SETTINGS = "protect_settings"
        private const val KEY_REVISION = "revision"

        @Volatile
        private var instance: LockPreferences? = null

        fun getInstance(context: Context): LockPreferences {
            return instance ?: synchronized(this) {
                instance ?: LockPreferences(context).also { instance = it }
            }
        }
    }
}
