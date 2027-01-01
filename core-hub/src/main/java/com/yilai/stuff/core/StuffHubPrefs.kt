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

/** Current app id for the assistant mini-app. */
private const val FIND_APP_ID = "shallowfind"

/** Previous app id, kept only so saved state can be repaired on load. */
private const val LEGACY_FIND_APP_ID = "shallowseek"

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
    val isolatedAppIds: Set<String> = setOf("shallowfind", "particles", "passwords", "authenticator"),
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
    val lastSeenMinor: String = "",
    val devOptionsUnlocked: Boolean = false,
    val animDurationScale: Float = 1f,
    val openLinksInBrowser: Boolean = false,
    val pathTracedUi: Boolean = false,
    val pathLightX: Float = 0.62f,
    val pathLightY: Float = 0.18f,
    val pathLightZ: Float = 0.40f,
    val dynamicIslandEnabled: Boolean = true,
    val dynamicIslandOffsetY: Float = 0f,
    val dynamicIslandWidthScale: Float = 1f,
    val dynamicIslandHeightDp: Float = 34f,
    val dynamicIslandIdlePill: Boolean = false,
    val resumeWhereYouLeftOff: Boolean = false,
    val unifiedStatusBarEnabled: Boolean = true,
    val superHubEnabled: Boolean = true,
    val superHubOnLeft: Boolean = false,
    val aiFeaturesEnabled: Boolean = true,
    val aiDisabledAppIds: Set<String> = emptySet(),
    val aiWeeklyUsageByApp: Map<String, Int> = emptyMap(),
    val aiUsageWeekStartMs: Long = 0L,
    val aiFiveHourTokens: Int = 0,
    val aiFiveHourLimit: Int = 0,
    val aiFiveHourResetIn: Double = 0.0,
    val aiWeekTokens: Int = 0,
    val aiWeekLimit: Int = 0,
    val aiWeekResetIn: Double = 0.0,
    val aiSessionToken: String = "",
    val aiWorkerBaseUrl: String = "https://stuff-shallowfind-worker.elicampbell938.workers.dev",
    val searchSectionOrder: List<String> = DEFAULT_SEARCH_SECTION_ORDER,
    val aiAccountUsername: String = "",
    val accountDisplayName: String = "",
    val pushEnabled: Boolean = true,
    val profileSyncEnabled: Boolean = true
) {
    companion object {
        val DEFAULT_SEARCH_SECTION_ORDER = listOf(
            "apps", "superhub", "files", "notes", "settings", "math", "ask_ai", "web"
        )
    }
}

/**
 * Main-process ContentProvider that acts as the single source of truth for Stuff Hub settings
 * across the main process and any :iso_* isolated processes, preventing multi-process file races.
 */
/**
 * coerceIn() lets NaN and infinities through, and either one becomes a size the Compose layout
 * cannot resolve, which takes the home screen down on the next launch. Anything unusable falls
 * back to the documented default instead.
 */
internal fun Float.sanitized(def: Float, min: Float, max: Float): Float =
    if (isFinite()) coerceIn(min, max) else def

class StuffHubProvider : ContentProvider() {

    private val lock = Any()
    private val foregroundCountsByProcess = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Writes that change the look and should therefore reach the account profile blob. */
    private val APPEARANCE_METHODS = setOf(
        METHOD_SET_THEME, METHOD_SET_PALETTE, METHOD_SET_ACCENT, METHOD_SET_GLASS
    )
    private val stateFile: File
        get() {
            val ctx = requireNotNull(context)
            val profileId = com.yilai.stuff.core.profiles.StuffSessionStore.activeProfileId(ctx)
                ?: com.yilai.stuff.core.profiles.StuffProfileIds.DEFAULT
            val filesDir = File(com.yilai.stuff.core.profiles.StuffSystemContext.profileDir(ctx, profileId), "files")
            filesDir.mkdirs()
            return File(filesDir, "stuff_hub_state.json")
        }

    private val bgHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val bgLock = Any()
    private var pendingBackgroundRunnable: Runnable? = null

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == METHOD_SET_FOREGROUND_COUNT) {
            val proc = arg ?: ""
            val count = extras?.getInt(KEY_COUNT, 0) ?: 0
            val ctx = context?.applicationContext
            var shouldRecordForeground = false
            var nowForeground = false
            synchronized(bgLock) {
                val wasForeground = foregroundCountsByProcess.values.any { it > 0 }
                if (count <= 0) {
                    foregroundCountsByProcess.remove(proc)
                } else {
                    foregroundCountsByProcess[proc] = count
                }
                nowForeground = foregroundCountsByProcess.values.any { it > 0 }
                if (nowForeground) {
                    pendingBackgroundRunnable?.let { bgHandler.removeCallbacks(it) }
                    pendingBackgroundRunnable = null
                    shouldRecordForeground = !wasForeground
                } else if (wasForeground && ctx != null) {
                    pendingBackgroundRunnable?.let { bgHandler.removeCallbacks(it) }
                    val runnable = Runnable {
                        val stillBackgrounded = synchronized(bgLock) {
                            pendingBackgroundRunnable = null
                            foregroundCountsByProcess.values.none { it > 0 }
                        }
                        if (stillBackgrounded) {
                            com.yilai.stuff.core.profiles.StuffSessionStore.recordBackground(ctx)
                        }
                    }
                    pendingBackgroundRunnable = runnable
                    bgHandler.postDelayed(runnable, BACKGROUND_DEBOUNCE_MS)
                }
            }
            if (shouldRecordForeground && ctx != null) {
                com.yilai.stuff.core.profiles.StuffSessionStore.recordForeground(ctx)
            }
            return Bundle().apply {
                putBoolean(KEY_BOOL, nowForeground)
            }
        }
        if (method == METHOD_IS_ANY_FOREGROUND) {
            return Bundle().apply {
                putBoolean(KEY_BOOL, foregroundCountsByProcess.values.any { it > 0 })
            }
        }
        val ctx = context ?: return Bundle()
        if (com.yilai.stuff.core.profiles.StuffSessionStore.activeProfileId(ctx) == null) {
            // Logged out: refuse profile mutations and return default state for read queries.
            return if (method == METHOD_GET_STATE) {
                Bundle().apply { putString(KEY_JSON, encodeState(StuffHubState())) }
            } else {
                Bundle()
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
                METHOD_SET_LAST_SEEN_MINOR -> {
                    val minor = extras?.getString(KEY_MINOR).orEmpty()
                    current.copy(lastSeenMinor = minor)
                }
                METHOD_SET_GLASS -> {
                    val darkness = extras?.getFloat(KEY_GLASS_DARKNESS, current.glassDarkness)
                        ?.sanitized(current.glassDarkness, 0.15f, 0.90f) ?: current.glassDarkness
                    val blur = extras?.getFloat(KEY_GLASS_BLUR, current.glassBlurDp)
                        ?.sanitized(current.glassBlurDp, 0f, 30f) ?: current.glassBlurDp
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
                METHOD_SET_ANIM_SCALE -> {
                    val scale = extras?.getFloat(KEY_FLOAT, 1f) ?: 1f
                    current.copy(animDurationScale = scale.coerceIn(0.25f, 2f))
                }
                METHOD_SET_OPEN_LINKS_BROWSER -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, false) ?: false
                    current.copy(openLinksInBrowser = enabled)
                }
                METHOD_SET_PATH_TRACED_UI -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, false) ?: false
                    current.copy(pathTracedUi = enabled)
                }
                METHOD_SET_PATH_LIGHT -> {
                    val x = extras?.getFloat(KEY_LIGHT_X, current.pathLightX) ?: current.pathLightX
                    val y = extras?.getFloat(KEY_LIGHT_Y, current.pathLightY) ?: current.pathLightY
                    val z = extras?.getFloat(KEY_LIGHT_Z, current.pathLightZ) ?: current.pathLightZ
                    current.copy(
                        pathLightX = x.coerceIn(0f, 1f),
                        pathLightY = y.coerceIn(0f, 1f),
                        pathLightZ = z.coerceIn(0.12f, 0.85f)
                    )
                }
                METHOD_SET_RESUME_RESTORE -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, false) ?: false
                    current.copy(resumeWhereYouLeftOff = enabled)
                }
                METHOD_SET_DYNAMIC_ISLAND -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(dynamicIslandEnabled = enabled)
                }
                METHOD_SET_DYNAMIC_ISLAND_IDLE_PILL -> {
                    val pill = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(dynamicIslandIdlePill = pill)
                }
                METHOD_SET_DYNAMIC_ISLAND_GEOMETRY -> {
                    val dy = extras?.getFloat("island_offset_y", current.dynamicIslandOffsetY)
                        ?: current.dynamicIslandOffsetY
                    val ws = extras?.getFloat("island_width_scale", current.dynamicIslandWidthScale)
                        ?: current.dynamicIslandWidthScale
                    val hs = extras?.getFloat("island_height_dp", current.dynamicIslandHeightDp)
                        ?: current.dynamicIslandHeightDp
                    val geo = StuffIslandGeometry.resolve(dy, ws, hs)
                    current.copy(
                        dynamicIslandOffsetY = geo.offsetY,
                        dynamicIslandWidthScale = geo.widthScale,
                        dynamicIslandHeightDp = geo.heightDp
                    )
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
                METHOD_SET_PUSH_ENABLED -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(pushEnabled = enabled)
                }
                METHOD_SET_PROFILE_SYNC -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(profileSyncEnabled = enabled)
                }
                METHOD_SET_AI_ENABLED -> {
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    current.copy(aiFeaturesEnabled = enabled)
                }
                METHOD_SET_AI_APP_ENABLED -> {
                    val appId = arg ?: return Bundle()
                    val enabled = extras?.getBoolean(KEY_BOOL, true) ?: true
                    val nextSet = current.aiDisabledAppIds.toMutableSet().apply {
                        if (enabled) remove(appId) else add(appId)
                    }
                    current.copy(aiDisabledAppIds = nextSet)
                }
                METHOD_RECORD_AI_USAGE -> {
                    val appId = arg?.takeIf { it.isNotBlank() } ?: "unknown"
                    val tokens = (extras?.getInt(KEY_COUNT, 0) ?: 0).coerceAtLeast(1)
                    val now = System.currentTimeMillis()
                    val weekMs = 7L * 24L * 60L * 60L * 1000L
                    val resetWeek = current.aiUsageWeekStartMs == 0L || (now - current.aiUsageWeekStartMs) > weekMs
                    val baseMap = if (resetWeek) emptyMap() else current.aiWeeklyUsageByApp
                    val nextMap = baseMap.toMutableMap().apply {
                        put(appId, (get(appId) ?: 0) + tokens)
                    }
                    current.copy(
                        aiWeeklyUsageByApp = nextMap,
                        aiUsageWeekStartMs = if (resetWeek) now else current.aiUsageWeekStartMs
                    )
                }
                METHOD_SET_AI_QUOTA -> {
                    current.copy(
                        aiFiveHourTokens = extras?.getInt(KEY_FIVE_HOUR_TOKENS, current.aiFiveHourTokens) ?: current.aiFiveHourTokens,
                        aiFiveHourLimit = extras?.getInt(KEY_FIVE_HOUR_LIMIT, current.aiFiveHourLimit) ?: current.aiFiveHourLimit,
                        aiFiveHourResetIn = extras?.getDouble(KEY_FIVE_HOUR_RESET, current.aiFiveHourResetIn) ?: current.aiFiveHourResetIn,
                        aiWeekTokens = extras?.getInt(KEY_WEEK_TOKENS, current.aiWeekTokens) ?: current.aiWeekTokens,
                        aiWeekLimit = extras?.getInt(KEY_WEEK_LIMIT, current.aiWeekLimit) ?: current.aiWeekLimit,
                        aiWeekResetIn = extras?.getDouble(KEY_WEEK_RESET, current.aiWeekResetIn) ?: current.aiWeekResetIn
                    )
                }
                METHOD_SYNC_AI_CREDS -> {
                    val baseUrl = extras?.getString(KEY_AI_BASE_URL)?.takeIf { it.isNotBlank() } ?: current.aiWorkerBaseUrl
                    val token = extras?.getString(KEY_AI_TOKEN) ?: ""
                    current.copy(aiWorkerBaseUrl = baseUrl, aiSessionToken = token)
                }
                METHOD_SET_SEARCH_ORDER -> {
                    val csv = extras?.getString(KEY_SEARCH_ORDER).orEmpty()
                    val parsed = csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    val full = (parsed + StuffHubState.DEFAULT_SEARCH_SECTION_ORDER).distinct()
                    current.copy(searchSectionOrder = full)
                }
                METHOD_SET_ACCOUNT_PROFILE -> {
                    val hasUser = extras?.containsKey(KEY_ACCOUNT_USERNAME) == true
                    val hasName = extras?.containsKey(KEY_ACCOUNT_DISPLAY_NAME) == true
                    current.copy(
                        aiAccountUsername = if (hasUser) extras?.getString(KEY_ACCOUNT_USERNAME).orEmpty() else current.aiAccountUsername,
                        accountDisplayName = if (hasName) extras?.getString(KEY_ACCOUNT_DISPLAY_NAME).orEmpty() else current.accountDisplayName
                    )
                }
                else -> current
            }
            writeToDisk(updated)
            StuffHubPrefs.pushLocalState(updated)
            if (method in APPEARANCE_METHODS) {
                val ctx = context
                val skipSync = extras?.getBoolean(KEY_SKIP_SYNC, false) == true
                if (ctx != null && !skipSync && !StuffProfileSync.isApplyingRemote()) {
                    StuffProfileSync.pushAsync(ctx)
                }
            }
            return Bundle().apply { putString(KEY_JSON, encodeState(updated)) }
        }
    }

    private fun readFromDisk(): StuffHubState {
        val file = stateFile
        if (!file.exists()) {
            val defaults = StuffHubState(
                isolatedAppIds = MiniAppRegistry.defaultIsolatedIds()
                    .ifEmpty { setOf("shallowfind", "particles", "passwords", "authenticator") },
                vaultIsolationMigrated = true
            )
            writeToDisk(defaults)
            return defaults
        }
        var decoded = runCatching { decodeState(file.readText()) }.getOrElse { StuffHubState() }
        if (!decoded.vaultIsolationMigrated) {
            decoded = decoded.copy(
                isolatedAppIds = decoded.isolatedAppIds + setOf("passwords", "authenticator"),
                vaultIsolationMigrated = true
            )
            writeToDisk(decoded)
        }
        val renamed = decoded.withCurrentAppIds()
        if (renamed != decoded) {
            writeToDisk(renamed)
            return renamed
        }
        return decoded
    }

    /**
     * One-time repair for the ShallowSeek to ShallowFind app id rename. Older state files still hold
     * the previous id in isolation, disable, permission and usage records; without this the app
     * would keep an orphan toggle and lose its per-app AI history.
     */
    private fun StuffHubState.withCurrentAppIds(): StuffHubState {
        fun Set<String>.renamed(): Set<String> =
            if (LEGACY_FIND_APP_ID in this) (this - LEGACY_FIND_APP_ID) + FIND_APP_ID else this

        val decisions = if (LEGACY_FIND_APP_ID in permissionDecisions) {
            permissionDecisions.toMutableMap().apply {
                val merged = (this[FIND_APP_ID].orEmpty()) + this.getValue(LEGACY_FIND_APP_ID)
                this[FIND_APP_ID] = merged
                remove(LEGACY_FIND_APP_ID)
            }
        } else {
            permissionDecisions
        }
        val usage = if (LEGACY_FIND_APP_ID in aiWeeklyUsageByApp) {
            aiWeeklyUsageByApp.toMutableMap().apply {
                val merged = (this[FIND_APP_ID] ?: 0) + getValue(LEGACY_FIND_APP_ID)
                this[FIND_APP_ID] = merged
                remove(LEGACY_FIND_APP_ID)
            }
        } else {
            aiWeeklyUsageByApp
        }
        return copy(
            isolatedAppIds = isolatedAppIds.renamed(),
            disabledAppIds = disabledAppIds.renamed(),
            aiDisabledAppIds = aiDisabledAppIds.renamed(),
            permissionDecisions = decisions,
            aiWeeklyUsageByApp = usage
        )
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
        const val METHOD_SET_LAST_SEEN_MINOR = "set_last_seen_minor"
        const val KEY_MINOR = "minor"
        const val METHOD_SET_GLASS = "set_glass"
        const val METHOD_SET_PALETTE = "set_palette"
        const val METHOD_SET_ACCENT = "set_accent"
        const val METHOD_SET_DEV_OPTIONS = "set_dev_options"
        const val METHOD_SET_ANIM_SCALE = "set_anim_scale"
        const val METHOD_SET_OPEN_LINKS_BROWSER = "set_open_links_browser"
        const val METHOD_SET_PATH_TRACED_UI = "set_path_traced_ui"
        const val METHOD_SET_PATH_LIGHT = "set_path_light"
        const val METHOD_SET_RESUME_RESTORE = "set_resume_restore"
        const val METHOD_SET_DYNAMIC_ISLAND = "set_dynamic_island"
        const val METHOD_SET_DYNAMIC_ISLAND_IDLE_PILL = "set_dynamic_island_idle_pill"
        const val METHOD_SET_DYNAMIC_ISLAND_GEOMETRY = "set_dynamic_island_geometry"
        const val METHOD_SET_UNIFIED_STATUS_BAR = "set_unified_status_bar"
        const val METHOD_SET_SUPERHUB = "set_superhub"
        const val METHOD_SET_SUPERHUB_SIDE = "set_superhub_side"
        const val METHOD_SET_PUSH_ENABLED = "set_push_enabled"
        const val METHOD_SET_PROFILE_SYNC = "set_profile_sync_enabled"
        const val KEY_SUPERHUB_ON_LEFT = "superhub_on_left"
        const val METHOD_SET_AI_ENABLED = "set_ai_enabled"
        const val METHOD_SET_AI_APP_ENABLED = "set_ai_app_enabled"
        const val METHOD_RECORD_AI_USAGE = "record_ai_usage"
        const val METHOD_SET_AI_QUOTA = "set_ai_quota"
        const val METHOD_SYNC_AI_CREDS = "sync_ai_creds"
        const val METHOD_SET_SEARCH_ORDER = "set_search_order"
        const val KEY_FIVE_HOUR_TOKENS = "five_hour_tokens"
        const val KEY_FIVE_HOUR_LIMIT = "five_hour_limit"
        const val KEY_FIVE_HOUR_RESET = "five_hour_reset"
        const val KEY_WEEK_TOKENS = "week_tokens"
        const val KEY_WEEK_LIMIT = "week_limit"
        const val KEY_WEEK_RESET = "week_reset"
        const val KEY_AI_BASE_URL = "ai_base_url"
        const val KEY_AI_TOKEN = "ai_token"
        const val KEY_SEARCH_ORDER = "search_order"
        const val METHOD_SET_ACCOUNT_PROFILE = "set_account_profile"
        const val KEY_ACCOUNT_USERNAME = "account_username"
        const val KEY_ACCOUNT_DISPLAY_NAME = "account_display_name"
        const val METHOD_SET_FOREGROUND_COUNT = "set_foreground_count"
        const val METHOD_IS_ANY_FOREGROUND = "is_any_foreground"
        private const val BACKGROUND_DEBOUNCE_MS = 1_200L
        const val KEY_JSON = "json"
        const val KEY_BOOL = "bool"
        const val KEY_FLOAT = "float"
        const val KEY_COUNT = "count"
        const val KEY_GROUP = "group"
        const val KEY_DECISION = "decision"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_GLASS_DARKNESS = "glass_darkness"
        const val KEY_LIGHT_X = "light_x"
        const val KEY_LIGHT_Y = "light_y"
        const val KEY_LIGHT_Z = "light_z"
        const val KEY_GLASS_BLUR = "glass_blur"
        const val KEY_SKIP_SYNC = "skip_sync"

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
            root.put("lastSeenMinor", state.lastSeenMinor)
            root.put("devOptionsUnlocked", state.devOptionsUnlocked)
            root.put("animDurationScale", state.animDurationScale.toDouble())
            root.put("openLinksInBrowser", state.openLinksInBrowser)
            root.put("pathTracedUi", state.pathTracedUi)
            root.put("pathLightX", state.pathLightX.toDouble())
            root.put("pathLightY", state.pathLightY.toDouble())
            root.put("pathLightZ", state.pathLightZ.toDouble())
            root.put("dynamicIslandEnabled", state.dynamicIslandEnabled)
            root.put("dynamicIslandIdlePill", state.dynamicIslandIdlePill)
            root.put("dynamicIslandOffsetY", state.dynamicIslandOffsetY.toDouble())
            root.put("dynamicIslandWidthScale", state.dynamicIslandWidthScale.toDouble())
            root.put("dynamicIslandHeightDp", state.dynamicIslandHeightDp.toDouble())
            root.put("resumeWhereYouLeftOff", state.resumeWhereYouLeftOff)
            root.put("unifiedStatusBarEnabled", state.unifiedStatusBarEnabled)
            root.put("superHubEnabled", state.superHubEnabled)
            root.put("superHubOnLeft", state.superHubOnLeft)
            root.put("vaultIsolationMigrated", state.vaultIsolationMigrated)
            root.put("aiFeaturesEnabled", state.aiFeaturesEnabled)
            val aiDisabledArr = JSONArray()
            state.aiDisabledAppIds.forEach { aiDisabledArr.put(it) }
            root.put("aiDisabledAppIds", aiDisabledArr)
            val aiUsageObj = JSONObject()
            state.aiWeeklyUsageByApp.forEach { (appId, tokens) -> aiUsageObj.put(appId, tokens) }
            root.put("aiWeeklyUsageByApp", aiUsageObj)
            root.put("aiUsageWeekStartMs", state.aiUsageWeekStartMs)
            root.put("aiFiveHourTokens", state.aiFiveHourTokens)
            root.put("aiFiveHourLimit", state.aiFiveHourLimit)
            root.put("aiFiveHourResetIn", state.aiFiveHourResetIn)
            root.put("aiWeekTokens", state.aiWeekTokens)
            root.put("aiWeekLimit", state.aiWeekLimit)
            root.put("aiWeekResetIn", state.aiWeekResetIn)
            root.put("aiSessionToken", state.aiSessionToken)
            root.put("aiWorkerBaseUrl", state.aiWorkerBaseUrl)
            val searchOrderArr = JSONArray()
            state.searchSectionOrder.forEach { searchOrderArr.put(it) }
            root.put("searchSectionOrder", searchOrderArr)
            root.put("aiAccountUsername", state.aiAccountUsername)
            root.put("accountDisplayName", state.accountDisplayName)
            root.put("pushEnabled", state.pushEnabled)
            root.put("profileSyncEnabled", state.profileSyncEnabled)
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
                    add("shallowfind")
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
            val aiDisabledArr = root.optJSONArray("aiDisabledAppIds")
            val aiDisabledSet = buildSet {
                if (aiDisabledArr != null) {
                    for (i in 0 until aiDisabledArr.length()) {
                        val s = aiDisabledArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val aiUsageObj = root.optJSONObject("aiWeeklyUsageByApp") ?: JSONObject()
            val aiUsageMap = buildMap<String, Int> {
                val keys = aiUsageObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, aiUsageObj.optInt(k, 0))
                }
            }
            val searchOrderArr = root.optJSONArray("searchSectionOrder")
            val parsedOrder = buildList {
                if (searchOrderArr != null) {
                    for (i in 0 until searchOrderArr.length()) {
                        val s = searchOrderArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val fullOrder = (parsedOrder + StuffHubState.DEFAULT_SEARCH_SECTION_ORDER).distinct()
            return StuffHubState(
                isolatedAppIds = isoSet,
                vaultIsolationMigrated = root.optBoolean("vaultIsolationMigrated", false),
                disabledAppIds = disabledSet,
                permissionDecisions = permsMap,
                themeMode = themeMode,
                dynamicColor = root.optBoolean("dynamicColor", false),
                accent = accent,
                surfacePalette = surfacePalette,
                glassDarkness = root.optDouble("glassDarkness", 0.58).toFloat().sanitized(0.58f, 0.15f, 0.90f),
                glassBlurDp = root.optDouble("glassBlurDp", 20.0).toFloat().let { if (it == 14f) 20f else it }.sanitized(20f, 0f, 30f),
                onboardingDone = root.optBoolean("onboardingDone", false),
                lastSeenMinor = root.optString("lastSeenMinor", ""),
                devOptionsUnlocked = root.optBoolean("devOptionsUnlocked", false),
                animDurationScale = root.optDouble("animDurationScale", 1.0).toFloat().coerceIn(0.25f, 2f),
                openLinksInBrowser = root.optBoolean("openLinksInBrowser", false),
                pathTracedUi = root.optBoolean("pathTracedUi", false),
                pathLightX = root.optDouble("pathLightX", 0.62).toFloat().coerceIn(0f, 1f),
                pathLightY = root.optDouble("pathLightY", 0.18).toFloat().coerceIn(0f, 1f),
                pathLightZ = root.optDouble("pathLightZ", 0.40).toFloat().coerceIn(0.12f, 0.85f),
                dynamicIslandEnabled = root.optBoolean("dynamicIslandEnabled", true),
                dynamicIslandIdlePill = root.optBoolean("dynamicIslandIdlePill", false),
                dynamicIslandOffsetY = root.optDouble("dynamicIslandOffsetY", 0.0).toFloat()
                    .sanitized(0f, StuffIslandGeometry.OFFSET_RANGE.start, StuffIslandGeometry.OFFSET_RANGE.endInclusive),
                dynamicIslandWidthScale = root.optDouble("dynamicIslandWidthScale", 1.0).toFloat()
                    .sanitized(1f, StuffIslandGeometry.WIDTH_RANGE.start, StuffIslandGeometry.WIDTH_RANGE.endInclusive),
                dynamicIslandHeightDp = root.optDouble("dynamicIslandHeightDp", 34.0).toFloat()
                    .sanitized(34f, StuffIslandGeometry.HEIGHT_RANGE.start, StuffIslandGeometry.HEIGHT_RANGE.endInclusive),
                resumeWhereYouLeftOff = root.optBoolean("resumeWhereYouLeftOff", false),
                unifiedStatusBarEnabled = root.optBoolean("unifiedStatusBarEnabled", true),
                superHubEnabled = root.optBoolean("superHubEnabled", true),
                superHubOnLeft = root.optBoolean("superHubOnLeft", false),
                aiFeaturesEnabled = root.optBoolean("aiFeaturesEnabled", true),
                aiDisabledAppIds = aiDisabledSet,
                aiWeeklyUsageByApp = aiUsageMap,
                aiUsageWeekStartMs = root.optLong("aiUsageWeekStartMs", 0L),
                aiFiveHourTokens = root.optInt("aiFiveHourTokens", 0),
                aiFiveHourLimit = root.optInt("aiFiveHourLimit", 0),
                aiFiveHourResetIn = root.optDouble("aiFiveHourResetIn", 0.0),
                aiWeekTokens = root.optInt("aiWeekTokens", 0),
                aiWeekLimit = root.optInt("aiWeekLimit", 0),
                aiWeekResetIn = root.optDouble("aiWeekResetIn", 0.0),
                aiSessionToken = root.optString("aiSessionToken", ""),
                aiWorkerBaseUrl = root.optString("aiWorkerBaseUrl", "https://stuff-shallowfind-worker.elicampbell938.workers.dev"),
                searchSectionOrder = fullOrder,
                aiAccountUsername = root.optString("aiAccountUsername", ""),
                accountDisplayName = root.optString("accountDisplayName", ""),
                pushEnabled = root.optBoolean("pushEnabled", true),
                profileSyncEnabled = root.optBoolean("profileSyncEnabled", true)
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

    /**
     * The same map as a permission group, addressed by key instead of by group.
     *
     * Capabilities share it on purpose: one store that the reset clears, that the provider owns, and
     * that every process can read. Capability keys are namespaced by [StuffCapabilities.key], so a
     * group and a capability can never collide.
     */
    internal fun getDecisionByKey(context: Context, appId: String, key: String): InternalPermissionDecision =
        refresh(context).permissionDecisions[appId]?.get(key) ?: InternalPermissionDecision.UNSET

    internal fun setDecisionByKey(context: Context, appId: String, key: String, decision: InternalPermissionDecision) {
        val extras = Bundle().apply {
            putString(StuffHubProvider.KEY_GROUP, key)
            putString(StuffHubProvider.KEY_DECISION, decision.name)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PERMISSION, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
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

    /**
     * The one rule this file enforces: miniOS state is written by the shell, or by the app that
     * carries [MiniAppSpec.controlsMiniOs]. Everything else may read it and nothing else may move
     * it. A refused write changes nothing and returns the state as it was, so a rogue caller cannot
     * tell the difference between "applied" and "ignored" beyond the value staying put.
     */
    private fun allowedToChangeMiniOs(): Boolean {
        val proc = runCatching { android.app.Application.getProcessName() }.getOrDefault("")
        if (proc.contains(":iso_sideload_")) return false
        return StuffMiniOsPolicy.canChangeHere()
    }

    fun setTheme(context: Context, mode: StuffThemeMode, dynamicColor: Boolean, skipSync: Boolean = false) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply {
            putString(StuffHubProvider.KEY_THEME_MODE, mode.name)
            putBoolean(StuffHubProvider.KEY_DYNAMIC_COLOR, dynamicColor)
            if (skipSync) putBoolean(StuffHubProvider.KEY_SKIP_SYNC, true)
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

    fun setGlass(context: Context, darkness: Float, blurDp: Float, skipSync: Boolean = false) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply {
            putFloat(StuffHubProvider.KEY_GLASS_DARKNESS, darkness.coerceIn(0.15f, 0.90f))
            putFloat(StuffHubProvider.KEY_GLASS_BLUR, blurDp.coerceIn(0f, 30f))
            if (skipSync) putBoolean(StuffHubProvider.KEY_SKIP_SYNC, true)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_GLASS, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSurfacePalette(context: Context, palette: StuffSurfacePalette, skipSync: Boolean = false) {
        if (!allowedToChangeMiniOs()) return
        val extras = if (skipSync) Bundle().apply { putBoolean(StuffHubProvider.KEY_SKIP_SYNC, true) } else null
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PALETTE, palette.name, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setAccent(context: Context, accent: StuffAccent, skipSync: Boolean = false) {
        if (!allowedToChangeMiniOs()) return
        val extras = if (skipSync) Bundle().apply { putBoolean(StuffHubProvider.KEY_SKIP_SYNC, true) } else null
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ACCENT, accent.name, extras)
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

    fun setAnimDurationScale(context: Context, scale: Float) {
        val extras = Bundle().apply { putFloat(StuffHubProvider.KEY_FLOAT, scale) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ANIM_SCALE, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setOpenLinksInBrowser(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_OPEN_LINKS_BROWSER, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setPathTracedUi(context: Context, enabled: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PATH_TRACED_UI, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setPathLight(context: Context, x: Float, y: Float, z: Float, skipSync: Boolean = false) {
        val extras = Bundle().apply {
            putFloat(StuffHubProvider.KEY_LIGHT_X, x)
            putFloat(StuffHubProvider.KEY_LIGHT_Y, y)
            putFloat(StuffHubProvider.KEY_LIGHT_Z, z)
            if (skipSync) putBoolean(StuffHubProvider.KEY_SKIP_SYNC, true)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PATH_LIGHT, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setResumeWhereYouLeftOff(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(
                providerUri(context), StuffHubProvider.METHOD_SET_RESUME_RESTORE, null, extras
            )
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setLastSeenMinor(context: Context, minor: String) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putString(StuffHubProvider.KEY_MINOR, minor) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_LAST_SEEN_MINOR, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setDynamicIsland(context: Context, enabled: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_DYNAMIC_ISLAND, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setDynamicIslandIdlePill(context: Context, pill: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, pill) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_DYNAMIC_ISLAND_IDLE_PILL, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setDynamicIslandGeometry(
        context: Context,
        offsetY: Float,
        widthScale: Float,
        heightDp: Float = _state.value.dynamicIslandHeightDp
    ) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply {
            putFloat("island_offset_y", offsetY)
            putFloat("island_width_scale", widthScale)
            putFloat("island_height_dp", heightDp)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_DYNAMIC_ISLAND_GEOMETRY, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setUnifiedStatusBar(context: Context, enabled: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_UNIFIED_STATUS_BAR, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSuperHubEnabled(context: Context, enabled: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_SUPERHUB, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setPushEnabled(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PUSH_ENABLED, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setProfileSyncEnabled(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_PROFILE_SYNC, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSuperHubOnLeft(context: Context, onLeft: Boolean) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_SUPERHUB_ON_LEFT, onLeft) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_SUPERHUB_SIDE, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setAiFeaturesEnabled(context: Context, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_AI_ENABLED, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
        // Off means the process goes with it. Turning AI back on brings it up on the next start
        // instead of here, because this call can come from a process that has no right to start it.
        if (!enabled) StuffAiRuntime.shutdown()
    }

    fun setAiAppEnabled(context: Context, appId: String, enabled: Boolean) {
        val extras = Bundle().apply { putBoolean(StuffHubProvider.KEY_BOOL, enabled) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_AI_APP_ENABLED, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun isAiAllowed(context: Context, appId: String): Boolean {
        val s = refresh(context)
        return s.aiFeaturesEnabled && appId !in s.aiDisabledAppIds
    }

    fun recordAiUsage(context: Context, appId: String, tokens: Int) {
        val extras = Bundle().apply { putInt(StuffHubProvider.KEY_COUNT, tokens.coerceAtLeast(1)) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_RECORD_AI_USAGE, appId, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun updateAiQuotaSnapshot(
        context: Context,
        fiveHourTokens: Int,
        fiveHourLimit: Int,
        fiveHourResetIn: Double,
        weekTokens: Int,
        weekLimit: Int,
        weekResetIn: Double
    ) {
        val extras = Bundle().apply {
            putInt(StuffHubProvider.KEY_FIVE_HOUR_TOKENS, fiveHourTokens)
            putInt(StuffHubProvider.KEY_FIVE_HOUR_LIMIT, fiveHourLimit)
            putDouble(StuffHubProvider.KEY_FIVE_HOUR_RESET, fiveHourResetIn)
            putInt(StuffHubProvider.KEY_WEEK_TOKENS, weekTokens)
            putInt(StuffHubProvider.KEY_WEEK_LIMIT, weekLimit)
            putDouble(StuffHubProvider.KEY_WEEK_RESET, weekResetIn)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_AI_QUOTA, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun syncAiCredentials(context: Context, baseUrl: String, token: String?) {
        val extras = Bundle().apply {
            putString(StuffHubProvider.KEY_AI_BASE_URL, baseUrl)
            putString(StuffHubProvider.KEY_AI_TOKEN, token.orEmpty())
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SYNC_AI_CREDS, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setSearchSectionOrder(context: Context, order: List<String>) {
        if (!allowedToChangeMiniOs()) return
        val extras = Bundle().apply { putString(StuffHubProvider.KEY_SEARCH_ORDER, order.joinToString(",")) }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_SEARCH_ORDER, null, extras)
        }.getOrNull()
        bundle?.getString(StuffHubProvider.KEY_JSON)?.let {
            runCatching { StuffHubProvider.decodeState(it) }.getOrNull()?.let { s -> _state.value = s }
        }
    }

    fun setAccountProfile(context: Context, username: String? = null, displayName: String? = null) {
        val extras = Bundle().apply {
            if (username != null) putString(StuffHubProvider.KEY_ACCOUNT_USERNAME, username)
            if (displayName != null) putString(StuffHubProvider.KEY_ACCOUNT_DISPLAY_NAME, displayName)
        }
        val bundle = runCatching {
            context.contentResolver.call(providerUri(context), StuffHubProvider.METHOD_SET_ACCOUNT_PROFILE, null, extras)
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
