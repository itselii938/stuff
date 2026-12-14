package com.yilai.stuff.core

import android.content.Context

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

/** miniOS honouring the gate. Called once, before the shell composes anything. */
object StuffBootRecovery {

    fun apply(context: Context, overrides: StuffBootOverrides) {
        if (overrides == StuffBootOverrides()) return
        runCatching {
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

    /** The way back: everything the gate switched off, switched on again by hand. */
    fun restoreVisuals(context: Context) {
        runCatching {
            StuffHubPrefs.setDynamicIslandGeometry(
                context,
                StuffIslandGeometry.DEFAULT.offsetY,
                StuffIslandGeometry.DEFAULT.widthScale,
                StuffIslandGeometry.DEFAULT.heightDp
            )
            StuffHubPrefs.setDynamicIslandIdlePill(context, true)
            StuffHubPrefs.setDynamicIsland(context, true)
            StuffHubPrefs.setPathTracedUi(context, false)
            StuffHubPrefs.setUnifiedStatusBar(context, true)
            StuffHubPrefs.setResumeWhereYouLeftOff(context, false)
        }
    }
}