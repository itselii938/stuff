package com.yilai.stuff.core

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class StuffThemeMode {
    SYSTEM, LIGHT, DARK
}

enum class StuffSurfacePalette(val label: String) {
    OBSIDIAN("Obsidian"),
    MIDNIGHT("Midnight"),
    SLATE("Slate"),
    SYSTEM("System")
}

enum class InternalPermissionDecision {
    UNSET, ALLOW, DENY
}

data class StuffHubState(
    val isolatedAppIds: Set<String> = setOf("shallowseek", "particles", "passwords", "authenticator"),
    val vaultIsolationMigrated: Boolean = false,
    val disabledAppIds: Set<String> = emptySet(),
    val permissionDecisions: Map<String, Map<String, InternalPermissionDecision>> = emptyMap(),
    val themeMode: StuffThemeMode = StuffThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val accent: StuffAccent = StuffAccent.PAPER_INK,
    val surfacePalette: StuffSurfacePalette = StuffSurfacePalette.OBSIDIAN,
    val glassDarkness: Float = 0.58f,
    val glassBlurDp: Float = 20f,
    val onboardingDone: Boolean = false,
    val devOptionsUnlocked: Boolean = false,
    val unifiedStatusBarEnabled: Boolean = true,
    val superHubEnabled: Boolean = true,
    val superHubOnLeft: Boolean = false,
    val otaBaseUrl: String = "https://ota-wogongzuo.cloud.run"
)

/**
 * Main-process ContentProvider that acts as the single source of truth for Stuff Hub settings
 * across the main process and any :iso_* isolated processes, preventing multi-process file races.
 */
class StuffHubProvider : ContentProvider() {

    private val lock = Any()
    private val foregroundCountsByProcess = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val stateFile: File
        get() = File(requireNotNull(context).filesDir, "stuff_hub_state.json")

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == METHOD_SET_FOREGROUND_COUNT) {
            val proc = arg ?: ""
            val count = extras?.getInt(KEY_COUNT, 0) ?: 0
            if (count <= 0) {
                foregroundCountsByProcess.remove(proc)
            } else {
                foregroundCountsByProcess[proc] = count
            }
            return Bundle().apply {
                putBoolean(KEY_BOOL, foregroundCountsByProcess.values.any { it > 0 })
            }
        }
        if (method == METHOD_IS_ANY_FOREGROUND) {
            return Bundle().apply {
                putBoolean(KEY_BOOL, foregroundCountsByProcess.values.any { it > 0 })
            }
        }
        synchronized(lock) {
            val current = readFromDisk()
            val updated = when (method) {
                METHOD_GET_STATE -> return Bundle().apply { putString(KEY_JSON, encodeState(current)) }
                METHOD_SET_ISOLATED -> {
                    val appId = arg ?: return Bundle()
                    val isolated = extras?.getBoolean(KEY_BOOL, false) ?: false
                    val nextSet = current.isolatedAppIds.toMutableSet().apply {
                        if (isolated) add(appId) else remove(appId)
                    }
                    current.copy(isolatedAppIds = nextSet)
                }
                METHOD_SET_DISABLED -> {
                    val appId = arg ?: return Bundle()
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    val nextSet = current.disabledAppIds.toMutableSet().apply {
                        if (enabled) remove(appId) else add(appId)
                    }
                    current.copy(disabledAppIds = nextSet)
                }
                METHOD_SET_PERMISSION -> {
                    val appId = arg ?: return Bundle()
                    val groupId = extras?.getString(KEY_GROUP) ?: return Bundle()
                    val decisionName = extras.getString(KEY_DECISION) ?: InternalPermissionDecision.UNSET.name
                    val decision = runCatching { InternalPermissionDecision.valueOf(decisionName) }
                        .getOrDefault(InternalPermissionDecision.UNSET)
                    val nextMap = current.permissionDecisions.toMutableMap()
                    val appMap = (nextMap[appId] ?: emptyMap()).toMutableMap()
                    if (decision == InternalPermissionDecision.UNSET) appMap.remove(groupId)
                    else appMap[groupId] = decision
                    nextMap[appId] = appMap
                    current.copy(permissionDecisions = nextMap)
                }
                METHOD_SET_THEME -> {
                    val modeName = extras?.getString(KEY_THEME_MODE) ?: current.themeMode.name
                    val mode = runCatching { StuffThemeMode.valueOf(modeName) }.getOrDefault(StuffThemeMode.SYSTEM)
                    val dynamic = extras?.getBoolean(KEY_DYNAMIC_COLOR, current.dynamicColor) ?: current.dynamicColor
                    current.copy(themeMode = mode, dynamicColor = dynamic)
                }
                METHOD_SET_ONBOARDING_DONE -> {
                    val done = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(onboardingDone = done)
                }
                METHOD_SET_OTA_URL -> {
                    // Bad input used to persist as-is and brick every later update
                    // check, so anything that is not an http(s) URL is ignored.
                    val requested = arg?.trim().orEmpty().ifBlank { current.otaBaseUrl }
                    val url = StuffOtaUpdater.normaliseBaseUrl(requested, current.otaBaseUrl)
                    current.copy(otaBaseUrl = url)
                }
                METHOD_SET_GLASS -> {
                    val darkness = extras?.getFloat(KEY_GLASS_DARKNESS, current.glassDarkness)
                        ?.coerceIn(0.15f, 0.90f) ?: current.glassDarkness
                    val blur = extras?.getFloat(KEY_GLASS_BLUR, current.glassBlurDp)
                        ?.coerceIn(0f, 30f) ?: current.glassBlurDp
                    current.copy(glassDarkness = darkness, glassBlurDp = blur)
                }
                METHOD_SET_PALETTE -> {
                    val palette = runCatching {
                        StuffSurfacePalette.valueOf(arg ?: current.surfacePalette.name)
                    }.getOrDefault(current.surfacePalette)
                    current.copy(surfacePalette = palette)
                }
                METHOD_SET_ACCENT -> {
                    val accent = runCatching {
                        StuffAccent.valueOf(arg ?: current.accent.name)
                    }.getOrDefault(current.accent)
                    current.copy(accent = accent)
                }
                METHOD_SET_DEV_OPTIONS -> {
                    val unlocked = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(devOptionsUnlocked = unlocked)
                }
                METHOD_SET_UNIFIED_STATUS_BAR -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(unifiedStatusBarEnabled = enabled)
                }
                METHOD_SET_SUPERHUB -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(superHubEnabled = enabled)
                }
                METHOD_SET_SUPERHUB_SIDE -> {
                    val onLeft = extras?.getBoolean(KEY_SUPERHUB_ON_LEFT, false) ?: false
                    current.copy(superHubOnLeft = onLeft)
                }
                else -> current
            }
            writeToDisk(updated)
            StuffHubPrefs.pushLocalState(updated)
            return Bundle().apply { putString(KEY_JSON, encodeState(updated)) }
        }
    }

    private fun readFromDisk(): StuffHubState {
        val file = stateFile
        if (!file.exists()) {
            val defaults = StuffHubState(
                isolatedAppIds = MiniAppRegistry.defaultIsolatedIds()
                    .ifEmpty { setOf("shallowseek", "particles", "passwords", "authenticator") },
                vaultIsolationMigrated = true
            )
            writeToDisk(defaults)
            return defaults
        }
        val decoded = runCatching { decodeState(file.readText()) }.getOrElse { StuffHubState() }
        if (!decoded.vaultIsolationMigrated) {
            val migrated = decoded.copy(
                isolatedAppIds = decoded.isolatedAppIds + setOf("passwords", "authenticator"),
                vaultIsolationMigrated = true
            )
            writeToDisk(migrated)
            return migrated
        }
        return decoded
    }

    private fun writeToDisk(state: StuffHubState) {
        val tmp = File(stateFile.parentFile, "stuff_hub_state.json.tmp")
        tmp.writeText(encodeState(state))
        tmp.renameTo(stateFile)
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0

    companion object {
        const val METHOD_GET_STATE = "get_state"
        const val METHOD_SET_ISOLATED = "set_isolated"
        const val METHOD_SET_DISABLED = "set_disabled"
        const val METHOD_SET_PERMISSION = "set_permission"
        const val METHOD_SET_THEME = "set_theme"
        const val METHOD_SET_ONBOARDING_DONE = "set_onboarding_done"
        const val METHOD_SET_OTA_URL = "set_ota_url"
        const val METHOD_SET_GLASS = "set_glass"
        const val METHOD_SET_PALETTE = "set_palette"
        const val METHOD_SET_ACCENT = "set_accent"
        const val METHOD_SET_DEV_OPTIONS = "set_dev_options"
        const val METHOD_SET_UNIFIED_STATUS_BAR = "set_unified_status_bar"
        const val METHOD_SET_SUPERHUB = "set_superhub"
        const val METHOD_SET_SUPERHUB_SIDE = "set_superhub_side"
        const val KEY_SUPERHUB_ON_LEFT = "superhub_on_left"
        const val METHOD_SET_FOREGROUND_COUNT = "set_foreground_count"
        const val METHOD_IS_ANY_FOREGROUND = "is_any_foreground"
        const val KEY_JSON = "json"
        const val KEY_BOOL = "bool"
        const val KEY_COUNT = "count"
        const val KEY_GROUP = "group"
        const val KEY_DECISION = "decision"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_GLASS_DARKNESS = "glass_darkness"
        const val KEY_GLASS_BLUR = "glass_blur"

        internal fun encodeState(state: StuffHubState): String {
            val root = JSONObject()
            val isoArr = JSONArray()
            state.isolatedAppIds.forEach { isoArr.put(it) }
            root.put("isolated", isoArr)

            val disabledArr = JSONArray()
            state.disabledAppIds.forEach { disabledArr.put(it) }
            root.put("disabled", disabledArr)

            val permsObj = JSONObject()
            state.permissionDecisions.forEach { (appId, groups) ->
                val gObj = JSONObject()
                groups.forEach { (gId, decision) -> gObj.put(gId, decision.name) }
                permsObj.put(appId, gObj)
            }
            root.put("permissions", permsObj)
            root.put("themeMode", state.themeMode.name)
            root.put("dynamicColor", state.dynamicColor)
            root.put("accent", state.accent.name)
            root.put("surfacePalette", state.surfacePalette.name)
            root.put("glassDarkness", state.glassDarkness.toDouble())
            root.put("glassBlurDp", state.glassBlurDp.toDouble())
            root.put("onboardingDone", state.onboardingDone)
            root.put("devOptionsUnlocked", state.devOptionsUnlocked)
            root.put("unifiedStatusBarEnabled", state.unifiedStatusBarEnabled)
            root.put("superHubEnabled", state.superHubEnabled)
            root.put("superHubOnLeft", state.superHubOnLeft)
            root.put("vaultIsolationMigrated", state.vaultIsolationMigrated)
            root.put("otaBaseUrl", state.otaBaseUrl)
            return root.toString()
        }

        internal fun decodeState(raw: String): StuffHubState {
            if (raw.isBlank()) return StuffHubState()
            val root = JSONObject(raw)
            val isoArr = root.optJSONArray("isolated")
            val isoSet = buildSet {
                if (isoArr != null) {
                    for (i in 0 until isoArr.length()) {
                        val s = isoArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                } else {
                    add("shallowseek")
                    add("particles")
                    add("passwords")
                    add("authenticator")
                }
            }
            val disabledArr = root.optJSONArray("disabled")
            val disabledSet = buildSet {
                if (disabledArr != null) {
                    for (i in 0 until disabledArr.length()) {
                        val s = disabledArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val permsObj = root.optJSONObject("permissions") ?: JSONObject()
            val permsMap = buildMap<String, Map<String, InternalPermissionDecision>> {
                val appKeys = permsObj.keys()
                while (appKeys.hasNext()) {
                    val appId = appKeys.next()
                    val gObj = permsObj.optJSONObject(appId) ?: continue
                    val gMap = buildMap<String, InternalPermissionDecision> {
                        val gKeys = gObj.keys()
                        while (gKeys.hasNext()) {
                            val gId = gKeys.next()
                            val d = runCatching { InternalPermissionDecision.valueOf(gObj.optString(gId)) }
                                .getOrDefault(InternalPermissionDecision.UNSET)
                            if (d != InternalPermissionDecision.UNSET) put(gId, d)
                        }
                    }
                    put(appId, gMap)
                }
            }
            val themeMode = runCatching {
                StuffThemeMode.valueOf(root.optString("themeMode", StuffThemeMode.SYSTEM.name))
            }.getOrDefault(StuffThemeMode.SYSTEM)
            val surfacePalette = runCatching {
                StuffSurfacePalette.valueOf(root.optString("surfacePalette", StuffSurfacePalette.OBSIDIAN.name))
            }.getOrDefault(StuffSurfacePalette.OBSIDIAN)
            val accent = runCatching {
                StuffAccent.valueOf(root.optString("accent", StuffAccent.PAPER_INK.name))
            }.getOrDefault(StuffAccent.PAPER_INK)
            return StuffHubState(
                isolatedAppIds = isoSet,
                vaultIsolationMigrated = root.optBoolean("vaultIsolationMigrated", false),
                disabledAppIds = disabledSet,
                permissionDecisions = permsMap,
                themeMode = themeMode,
                dynamicColor = root.optBoolean("dynamicColor", false),
                accent = accent,
                surfacePalette = surfacePalette,
                glassDarkness = root.optDouble("glassDarkness", 0.58).toFloat().coerceIn(0.15f, 0.90f),
                glassBlurDp = root.optDouble("glassBlurDp", 20.0).toFloat().let { if (it == 14f) 20f else it }.coerceIn(0f, 30f),
                onboardingDone = root.optBoolean("onboardingDone", false),
                devOptionsUnlocked = root.optBoolean("devOptionsUnlocked", false),
                unifiedStatusBarEnabled = root.optBoolean("unifiedStatusBarEnabled", true),
                superHubEnabled = root.optBoolean("superHubEnabled", true),
                superHubOnLeft = root.optBoolean("superHubOnLeft", false),
                otaBaseUrl = root.optString("otaBaseUrl", "https://ota-wogongzuo.cloud.run")
            )
        }
    }
}

object StuffHubPrefs {
    private val _state = MutableStateFlow(StuffHubState())
    val stateFlow: StateFlow<StuffHubState> = _state

    internal fun pushLocalState(state: StuffHubState) {
        _state.value = state
    }

    private fun providerUri(context: Context): Uri =
        "content://${context.packageName}.hub.provider".toUri()

    fun refresh(context: Context): StuffHubState {
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_GET_STATE, null, null)
        }.getOrNull()
        val json = bundle?.getString(StuffHubProvider.KEY_JSON).orEmpty()
        val decoded = if (json.isNotBlank()) runCatching { StuffHubProvider.decodeState(json) }.getOrNull() else null
        if (decoded != null) _state.value = decoded
        return _state.value
    }

    fun isIsolated(context: Context, appId: String): Boolean =
        appId in refresh(context).isolatedAppIds

    fun setIsolated(context: Context, appId: String, isolated: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, isolated) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ISOLATED, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun isDisabled(context: Context, appId: String): Boolean =
        appId in refresh(context).disabledAppIds

    fun setDisabled(context: Context, appId: String, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_DISABLED, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun getPermissionDecision(context: Context, appId: String, group: StuffPermissionGroup): InternalPermissionDecision {
        return refresh(context).permissionDecisions[appId]?.get(group.id) ?: InternalPermissionDecision.UNSET
    }

    fun setPermissionDecision(
        context: Context,
        appId: String,
        group: StuffPermissionGroup,
        decision: InternalPermissionDecision
    ) {
        val extras = Bundle().apply {
            putString(StuffHubProvider.KEY_GROUP, group.id)
            putString(StuffHubProvider.KEY_DECISION, decision.name)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PERMISSION, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setTheme(context: Context, mode: StuffThemeMode, dynamicColor: Boolean) {
        val extras = Bundle().apply {
            putString(StuffHubProvider.KEY_THEME_MODE, mode.name)
            putBoolean(StuffHubProvider.KEY_DYNAMIC_COLOR, dynamicColor)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_THEME, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setOnboardingDone(context: Context, done: Boolean = true) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, done) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ONBOARDING_DONE, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setOtaBaseUrl(context: Context, url: String) {
        val clean = url.trim().ifBlank { "https://ota-wogongzuo.cloud.run" }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_OTA_URL, clean, null)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setGlass(context: Context, darkness: Float, blurDp: Float) {
        val extras = Bundle().apply {
            putFloat(StuffHubProvider.KEY_GLASS_DARKNESS, darkness.coerceIn(0.15f, 0.90f))
            putFloat(StuffHubProvider.KEY_GLASS_BLUR, blurDp.coerceIn(0f, 30f))
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_GLASS, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSurfacePalette(context: Context, palette: StuffSurfacePalette) {
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PALETTE, palette.name, null)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setAccent(context: Context, accent: StuffAccent) {
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ACCENT, accent.name, null)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setDevOptionsUnlocked(context: Context, unlocked: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, unlocked) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_DEV_OPTIONS, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setUnifiedStatusBar(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_UNIFIED_STATUS_BAR, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSuperHubEnabled(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_SUPERHUB, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSuperHubOnLeft(context: Context, onLeft: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_SUPERHUB_ON_LEFT, onLeft) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_SUPERHUB_SIDE, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun reportForegroundCount(context: Context, processName: String, count: Int) {
        runCatching {
            context.contentResolver.call(
                providerUri(context),
                StuffHubProvider.METHOD_SET_FOREGROUND_COUNT,
                processName,
                Bundle().apply { putInt(StuffHubProvider.KEY_COUNT, count) }
            )
        }
    }

    fun isAnyProcessForeground(context: Context): Boolean {
        return runCatching {
            context.contentResolver.call(
                providerUri(context),
                StuffHubProvider.METHOD_IS_ANY_FOREGROUND,
                null,
                null
            )?.getBoolean(StuffHubProvider.KEY_BOOL, false) ?: false
        }.getOrDefault(false)
    }
}
