package com.yilai.stuff.e2e.support

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffHubProvider
import com.yilai.stuff.core.StuffHubState
import com.yilai.stuff.core.StuffPermissionGroup
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue

data class HubStateSnapshot(val state: StuffHubState)

object HubStateHelper {

    fun providerUri(context: Context): Uri =
        "content://${context.packageName}.hub.provider".toUri()

    fun callProvider(
        context: Context,
        method: String,
        arg: String? = null,
        extras: Bundle? = null
    ): Bundle? = context.contentResolver.call(providerUri(context), method, arg, extras)

    fun readRawStateJson(context: Context): JSONObject {
        val bundle = callProvider(context, StuffHubProvider.METHOD_GET_STATE)
        assertNotNull("StuffHubProvider get_state returned null Bundle", bundle)
        val raw = bundle!!.getString(StuffHubProvider.KEY_JSON).orEmpty()
        assertFalse("StuffHubProvider KEY_JSON was blank", raw.isBlank())
        return JSONObject(raw)
    }

    fun captureSnapshot(context: Context): HubStateSnapshot =
        HubStateSnapshot(StuffHubPrefs.refresh(context))

    fun restoreSnapshot(context: Context, snapshot: HubStateSnapshot) {
        val target = snapshot.state
        val current = StuffHubPrefs.refresh(context)

        if (current.onboardingDone != target.onboardingDone) {
            StuffHubPrefs.setOnboardingDone(context, target.onboardingDone)
        }
        if (current.themeMode != target.themeMode || current.dynamicColor != target.dynamicColor) {
            StuffHubPrefs.setTheme(context, target.themeMode, target.dynamicColor)
        }
        val allIsoApps = current.isolatedAppIds union target.isolatedAppIds
        for (appId in allIsoApps) {
            val wantIso = appId in target.isolatedAppIds
            if ((appId in current.isolatedAppIds) != wantIso) {
                MiniAppWindowLauncher.closeMiniAppTask(context, appId)
                StuffHubPrefs.setIsolated(context, appId, wantIso)
            }
        }
        val allPermApps = current.permissionDecisions.keys union target.permissionDecisions.keys
        for (appId in allPermApps) {
            val curGroups = current.permissionDecisions[appId].orEmpty()
            val targetGroups = target.permissionDecisions[appId].orEmpty()
            val allGroupIds = curGroups.keys union targetGroups.keys
            for (groupId in allGroupIds) {
                val group = StuffPermissionGroup.byId(groupId) ?: continue
                val wantDecision = targetGroups[groupId] ?: InternalPermissionDecision.UNSET
                if (curGroups[groupId] != wantDecision) {
                    StuffHubPrefs.setPermissionDecision(context, appId, group, wantDecision)
                }
            }
        }
        if (current.otaBaseUrl != target.otaBaseUrl) {
            callProvider(context, StuffHubProvider.METHOD_SET_OTA_URL, target.otaBaseUrl)
        }
        StuffHubPrefs.refresh(context)
    }

    fun ensureOnboardingDone(context: Context, done: Boolean = true) {
        if (StuffHubPrefs.refresh(context).onboardingDone != done) {
            StuffHubPrefs.setOnboardingDone(context, done)
        }
    }

    fun resetPermissionsForApp(context: Context, appId: String) {
        val registeredGroups = MiniAppRegistry.byId(appId)?.permissionGroups.orEmpty()
        val persistedGroups = StuffHubPrefs.refresh(context).permissionDecisions[appId]
            ?.keys
            ?.mapNotNull { StuffPermissionGroup.byId(it) }
            .orEmpty()
        (registeredGroups + persistedGroups).distinct().forEach { group ->
            StuffHubPrefs.setPermissionDecision(context, appId, group, InternalPermissionDecision.UNSET)
        }
    }

    fun setGroupDecision(
        context: Context,
        appId: String,
        group: StuffPermissionGroup,
        decision: InternalPermissionDecision
    ) {
        StuffHubPrefs.setPermissionDecision(context, appId, group, decision)
    }

    fun getGroupDecision(
        context: Context,
        appId: String,
        group: StuffPermissionGroup
    ): InternalPermissionDecision = StuffHubPrefs.getPermissionDecision(context, appId, group)

    fun grantOsPermissionsViaShell(context: Context, vararg permissions: String) {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        permissions.forEach { perm ->
            if (ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED) {
                uiAutomation.grantRuntimePermission(context.packageName, perm)
            }
            assertTrue(
                "Expected OS permission $perm to be granted via UiAutomation",
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            )
        }
    }
}
