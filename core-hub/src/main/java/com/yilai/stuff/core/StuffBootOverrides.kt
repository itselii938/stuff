package com.yilai.stuff.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the gate told miniOS to do without, for this run.
 *
 * The gate decides and this is the decision; applying it is miniOS's job, because only miniOS knows
 * what an island or a path tracer is. That split is what keeps the BIOS free of the code it is
 * supposed to survive, and it is why the gate can be tested without a device.
 */
data class StuffBootOverrides(
    val islandGeometryReset: Boolean = false,
    val islandOff: Boolean = false,
    val pathTracerOff: Boolean = false,
    val unifiedStatusBarOff: Boolean = false,
    val resumeOff: Boolean = false,
    val glassOff: Boolean = false,
    val preloadOff: Boolean = false,
    val widgetsOff: Boolean = false,
    val pushOff: Boolean = false,
    val connectivityOff: Boolean = false,
) {
    companion object {
        fun of(tier: Int): StuffBootOverrides = StuffBootOverrides(
            islandGeometryReset = tier >= 1,
            islandOff = tier >= 2,
            pathTracerOff = tier >= 2,
            unifiedStatusBarOff = tier >= 2,
            resumeOff = tier >= 2,
            glassOff = tier >= 2,
            preloadOff = tier >= 3,
            widgetsOff = tier >= 3,
            pushOff = tier >= 3,
            connectivityOff = tier >= 3,
        )
    }
}

/**
 * miniOS honouring the gate, and remembering what that cost.
 *
 * The repair tiers are settings changes, and a settings change made to get the app running is still
 * a settings change: without a way back, one recovery leaves the island off and the glass flat for
 * good, with nothing on screen saying why. So the first time the recovery touches one of these, the
 * values it is about to overwrite are written down here, and the shell offers to put them back.
 *
 * The snapshot lives in its own preferences file, which the gate keeps when it clears every other
 * settings store on the last rung: that rung means the ladder ran out, not that the user asked for
 * defaults, so the offer to put their own settings back still means something there.
 */
object StuffBootRecovery {

    private const val PREFS = "stuff_boot_recovery"
    private const val KEY_SNAPSHOT = "snapshot"

    private const val G_ISLAND = "island"
    private const val G_GLASS = "glass"
    private const val G_PATH = "path"
    private const val G_STATUS = "status"
    private const val G_RESUME = "resume"

    fun apply(context: Context, overrides: StuffBootOverrides) {
        if (overrides == StuffBootOverrides()) return
        runCatching {
            // The snapshot has to read the user's values, not the defaults a process that has not
            // loaded the hub yet would hand back.
            StuffHubPrefs.refresh(context)
            // Past the last tier every store was cleared by the gate before this activity existed,
            // so there is nothing left to put back and offering to would be a lie.
            if (StuffBootGate.tier(context) < StuffBootGate.TIER_MAX) remember(context, overrides)
            if (overrides.islandGeometryReset) {
                StuffHubPrefs.setDynamicIslandGeometry(
                    context,
                    StuffIslandGeometry.DEFAULT.offsetY,
                    StuffIslandGeometry.DEFAULT.widthScale,
                    StuffIslandGeometry.DEFAULT.heightDp
                )
            }
            if (overrides.islandOff) {
                StuffHubPrefs.setDynamicIslandIdlePill(context, true)
                StuffHubPrefs.setDynamicIsland(context, false)
            }
            if (overrides.pathTracerOff) StuffHubPrefs.setPathTracedUi(context, false)
            if (overrides.unifiedStatusBarOff) StuffHubPrefs.setUnifiedStatusBar(context, false)
            if (overrides.resumeOff) StuffHubPrefs.setResumeWhereYouLeftOff(context, false)
            if (overrides.glassOff) StuffHubPrefs.setGlass(context, 0.58f, 0f)
        }
    }

    /** True when the recovery has changed something the user can get back. */
    fun undoAvailable(context: Context): Boolean = snapshot(context) != null

    /** What the recovery changed, in words the shell can show. Empty when nothing was changed. */
    fun undoSummary(context: Context): String {
        val saved = snapshot(context) ?: return ""
        val groups = saved.optJSONArray("changed") ?: return ""
        val names = (0 until groups.length()).mapNotNull { i ->
            when (groups.optString(i)) {
                G_ISLAND -> "the island"
                G_GLASS -> "the glass effect"
                G_PATH -> "the path tracer"
                G_STATUS -> "the status bar"
                G_RESUME -> "resume where you left off"
                else -> null
            }
        }
        return names.joinToString(", ")
    }

    /**
     * Put back exactly the settings the recovery changed, and nothing else.
     *
     * Restoring every field would also undo whatever the user changed since, so each group is only
     * written when the snapshot says the recovery is the reason it moved.
     */
    fun undo(context: Context): Boolean {
        val saved = snapshot(context) ?: return false
        val groups = saved.optJSONArray("changed") ?: JSONArray()
        val changed = (0 until groups.length()).map { groups.optString(it) }.toSet()
        val ok = runCatching {
            if (G_ISLAND in changed) {
                val v = saved.optJSONArray(G_ISLAND)
                if (v != null && v.length() >= 5) {
                    StuffHubPrefs.setDynamicIsland(context, v.optBoolean(0, true))
                    StuffHubPrefs.setDynamicIslandIdlePill(context, v.optBoolean(1, true))
                    StuffHubPrefs.setDynamicIslandGeometry(
                        context,
                        v.optDouble(2, 0.0).toFloat(),
                        v.optDouble(3, 1.0).toFloat(),
                        v.optDouble(4, 34.0).toFloat()
                    )
                }
            }
            if (G_GLASS in changed) {
                val v = saved.optJSONArray(G_GLASS)
                if (v != null && v.length() >= 2) {
                    StuffHubPrefs.setGlass(
                        context,
                        v.optDouble(0, 0.58).toFloat(),
                        v.optDouble(1, 20.0).toFloat()
                    )
                }
            }
            if (G_PATH in changed) StuffHubPrefs.setPathTracedUi(context, saved.optBoolean(G_PATH))
            if (G_STATUS in changed) StuffHubPrefs.setUnifiedStatusBar(context, saved.optBoolean(G_STATUS, true))
            if (G_RESUME in changed) StuffHubPrefs.setResumeWhereYouLeftOff(context, saved.optBoolean(G_RESUME))
            true
        }.getOrDefault(false)
        if (ok) forget(context)
        return ok
    }

    /** Drop the offer without touching anything. Used when the user says they want to keep it off. */
    fun forget(context: Context, profileId: String? = null) {
        runCatching {
            val p = if (profileId != null) {
                com.yilai.stuff.core.profiles.StuffSystemContext.systemPrefs(context, "p_${profileId}__$PREFS")
            } else {
                prefs(context)
            }
            p?.edit()?.remove(KEY_SNAPSHOT)?.commit()
        }
    }

    // --- snapshot --------------------------------------------------------------------------------

    /**
     * Write down the values about to be overwritten, once. Later tiers overwrite more, and the
     * first snapshot is still the right answer: it holds what the user had before any of this.
     */
    private fun remember(context: Context, overrides: StuffBootOverrides) {
        val p = prefs(context) ?: return
        val merged = runCatching { p.getString(KEY_SNAPSHOT, "") ?: "" }
            .getOrDefault("")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: JSONObject()
        val state = StuffHubPrefs.stateFlow.value
        val changed = merged.optJSONArray("changed") ?: JSONArray()
        val recorded = (0 until changed.length()).map { changed.optString(it) }.toMutableSet()

        fun note(group: String, body: JSONObject.() -> Unit) {
            if (recorded.add(group)) merged.body()
        }

        if (overrides.islandGeometryReset || overrides.islandOff) {
            note(G_ISLAND) {
                put(
                    G_ISLAND,
                    JSONArray()
                        .put(state.dynamicIslandEnabled)
                        .put(state.dynamicIslandIdlePill)
                        .put(state.dynamicIslandOffsetY.toDouble())
                        .put(state.dynamicIslandWidthScale.toDouble())
                        .put(state.dynamicIslandHeightDp.toDouble())
                )
            }
        }
        if (overrides.glassOff) {
            note(G_GLASS) {
                put(
                    G_GLASS,
                    JSONArray().put(state.glassDarkness.toDouble()).put(state.glassBlurDp.toDouble())
                )
            }
        }
        if (overrides.pathTracerOff) note(G_PATH) { put(G_PATH, state.pathTracedUi) }
        if (overrides.unifiedStatusBarOff) note(G_STATUS) { put(G_STATUS, state.unifiedStatusBarEnabled) }
        if (overrides.resumeOff) note(G_RESUME) { put(G_RESUME, state.resumeWhereYouLeftOff) }

        merged.put("changed", JSONArray().apply { recorded.forEach { put(it) } })
        runCatching { p.edit().putString(KEY_SNAPSHOT, merged.toString()).commit() }
    }

    private fun snapshot(context: Context): JSONObject? {
        val raw = runCatching { prefs(context)?.getString(KEY_SNAPSHOT, "") }.getOrNull()
        if (raw.isNullOrBlank()) return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
}
