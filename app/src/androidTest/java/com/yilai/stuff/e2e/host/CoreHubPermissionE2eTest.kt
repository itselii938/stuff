package com.yilai.stuff.e2e.host

import android.Manifest
import android.content.Context
import android.os.Bundle
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubProvider
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import com.yilai.stuff.core.rememberStuffPermissionLauncher
import com.yilai.stuff.e2e.support.E2eDeviceHelper
import com.yilai.stuff.e2e.support.E2eFixtureData
import com.yilai.stuff.e2e.support.E2eTier
import com.yilai.stuff.e2e.support.E2eTierRule
import com.yilai.stuff.e2e.support.HubStateHelper
import com.yilai.stuff.e2e.support.HubStateSnapshot
import com.yilai.stuff.e2e.support.PermissionDialogHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class CoreHubPermissionE2eTest {

    @get:Rule(order = 0)
    val tierRule = E2eTierRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var device: UiDevice
    private lateinit var snapshot: HubStateSnapshot

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        device = UiDevice.getInstance(instrumentation)
        snapshot = HubStateHelper.captureSnapshot(context)
        HubStateHelper.ensureOnboardingDone(context, true)
    }

    @After
    fun tearDown() {
        listOf(
            E2eFixtureData.APP_ID_CAMERA,
            E2eFixtureData.APP_ID_CHE1,
            E2eFixtureData.APP_ID_SMS,
            E2eFixtureData.APP_ID_SETTINGS
        ).forEach { appId ->
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }
        HubStateHelper.restoreSnapshot(context, snapshot)
        E2eDeviceHelper.restoreNaturalOrientation()
        E2eDeviceHelper.pressHome()
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f02_01_hubProviderGetStateReturnsValidJson() {
        val json = HubStateHelper.readRawStateJson(context)
        assertTrue("Missing 'isolated' key", json.has("isolated"))
        assertTrue("Missing 'permissions' key", json.has("permissions"))
        assertTrue("Missing 'themeMode' key", json.has("themeMode"))
        assertTrue("Missing 'dynamicColor' key", json.has("dynamicColor"))
        assertTrue("Missing 'onboardingDone' key", json.has("onboardingDone"))
        assertFalse("Update settings must not live in hub state", json.has("otaBaseUrl"))
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f02_02_phoneSmsGroupIncludesReceivePermissions() {
        val actualPerms = StuffPermissionGroup.PHONE_SMS.androidPermissions
        assertEquals(E2eFixtureData.EXPECTED_PHONE_SMS_PERMISSIONS, actualPerms)
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission(Manifest.permission.RECEIVE_SMS)
        )
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission(Manifest.permission.RECEIVE_MMS)
        )
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission(Manifest.permission.RECEIVE_WAP_PUSH)
        )
        val smsSpec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_SMS)
        assertNotNull("Missing MiniAppRegistry entry for sms", smsSpec)
        assertTrue(
            smsSpec!!.permissionGroups.containsAll(
                listOf(
                    StuffPermissionGroup.PHONE_SMS,
                    StuffPermissionGroup.CONTACTS_CALENDAR,
                    StuffPermissionGroup.NOTIFICATIONS
                )
            )
        )
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f02_03_multiGroupAllowPersistsAllGroups() {
        HubStateHelper.grantOsPermissionsViaShell(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_SCAN
        )
        HubStateHelper.resetPermissionsForApp(context, E2eFixtureData.APP_ID_CHE1)

        val firstResult = AtomicReference<Map<String, Boolean>?>(null)
        val firstLatch = AtomicReference(CountDownLatch(1))

        composeRule.setContent {
            val launcher = rememberStuffMultiplePermissionsLauncher(E2eFixtureData.APP_ID_CHE1) { res ->
                firstResult.set(res)
                firstLatch.get().countDown()
            }
            Button(onClick = {
                launcher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.BLUETOOTH_SCAN
                    )
                )
            }) {
                Text("Trigger Multi")
            }
        }

        composeRule.onNodeWithText("Trigger Multi").performClick()
        PermissionDialogHelper.waitForStuffDialog(device, E2eFixtureData.NAME_CHE1, 5_000L)
        E2eDeviceHelper.requireText(
            "Allow ${E2eFixtureData.NAME_CHE1} to use Location, Nearby & Bluetooth?",
            2_000L
        )
        PermissionDialogHelper.clickStuffAllow(device)

        assertTrue(
            "Timed out waiting for permission callback",
            firstLatch.get().await(5, TimeUnit.SECONDS)
        )
        val resultMap = firstResult.get()
        assertNotNull(resultMap)
        assertEquals(true, resultMap!![Manifest.permission.ACCESS_FINE_LOCATION])
        assertEquals(true, resultMap[Manifest.permission.BLUETOOTH_SCAN])

        val rawPerms = HubStateHelper.readRawStateJson(context)
            .getJSONObject("permissions")
            .getJSONObject(E2eFixtureData.APP_ID_CHE1)
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            rawPerms.getString(StuffPermissionGroup.LOCATION.id)
        )
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            rawPerms.getString(StuffPermissionGroup.NEARBY_BLUETOOTH.id)
        )

        // Second launch should complete immediately without showing Stuff dialog.
        firstResult.set(null)
        firstLatch.set(CountDownLatch(1))
        composeRule.onNodeWithText("Trigger Multi").performClick()
        assertTrue(
            "Second launch did not complete immediately",
            firstLatch.get().await(5, TimeUnit.SECONDS)
        )
        assertFalse(
            "Stuff dialog should not reappear after ALLOW",
            PermissionDialogHelper.isStuffDialogShowing(device, E2eFixtureData.NAME_CHE1)
        )
        assertEquals(true, firstResult.get()?.get(Manifest.permission.ACCESS_FINE_LOCATION))
        assertEquals(true, firstResult.get()?.get(Manifest.permission.BLUETOOTH_SCAN))
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f02_04_hubSettingsExpandAndToggleAllowAskAllow() {
        PermissionDialogHelper.openHubSettings(context, device)

        // Camera: Allow -> Ask -> Allow
        PermissionDialogHelper.expandPermissionAppCard(device, E2eFixtureData.NAME_CAMERA)
        PermissionDialogHelper.selectPermissionChip(
            device,
            chipLabel = "Allow",
            groupLabel = StuffPermissionGroup.CAMERA.label
        )
        assertEquals(
            InternalPermissionDecision.ALLOW,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )

        PermissionDialogHelper.selectPermissionChip(
            device,
            chipLabel = "Ask",
            groupLabel = StuffPermissionGroup.CAMERA.label
        )
        assertEquals(
            InternalPermissionDecision.UNSET,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )

        PermissionDialogHelper.selectPermissionChip(
            device,
            chipLabel = "Allow",
            groupLabel = StuffPermissionGroup.CAMERA.label
        )
        assertEquals(
            InternalPermissionDecision.ALLOW,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )

        // Che1 ("车"): toggle Location -> Allow
        PermissionDialogHelper.expandPermissionAppCard(device, E2eFixtureData.NAME_CHE1)
        PermissionDialogHelper.selectPermissionChip(
            device,
            chipLabel = "Allow",
            groupLabel = StuffPermissionGroup.LOCATION.label
        )
        assertEquals(
            InternalPermissionDecision.ALLOW,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CHE1, StuffPermissionGroup.LOCATION)
        )

        // Messages ("sms"): toggle Phone & SMS -> Allow
        PermissionDialogHelper.expandPermissionAppCard(device, E2eFixtureData.NAME_SMS)
        PermissionDialogHelper.selectPermissionChip(
            device,
            chipLabel = "Allow",
            groupLabel = StuffPermissionGroup.PHONE_SMS.label
        )
        assertEquals(
            InternalPermissionDecision.ALLOW,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_SMS, StuffPermissionGroup.PHONE_SMS)
        )

        // Reopen Settings and confirm persisted Camera Allow decision in both provider & chip UI.
        MiniAppWindowLauncher.closeMiniAppTask(context, E2eFixtureData.APP_ID_SETTINGS)
        PermissionDialogHelper.openHubSettings(context, device)
        PermissionDialogHelper.expandPermissionAppCard(device, E2eFixtureData.NAME_CAMERA)

        val rawCameraPerms = HubStateHelper.readRawStateJson(context)
            .getJSONObject("permissions")
            .getJSONObject(E2eFixtureData.APP_ID_CAMERA)
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            rawCameraPerms.getString(StuffPermissionGroup.CAMERA.id)
        )
        val cameraGroupTop = E2eDeviceHelper.requireText(StuffPermissionGroup.CAMERA.label, 3_000L)
            .visibleBounds.top
        val allowChip = device.findObjects(By.text("Allow"))
            .filter { it.visibleBounds.top >= cameraGroupTop }
            .minByOrNull { it.visibleBounds.top }
        assertNotNull("Expected Allow chip after reopening Settings", allowChip)
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f02_05_onceProceedsWithoutPersistingAllow() {
        HubStateHelper.grantOsPermissionsViaShell(context, Manifest.permission.CAMERA)
        HubStateHelper.resetPermissionsForApp(context, E2eFixtureData.APP_ID_CAMERA)

        val granted = AtomicBoolean(false)
        val latch = AtomicReference(CountDownLatch(1))

        composeRule.setContent {
            val launcher = rememberStuffPermissionLauncher(E2eFixtureData.APP_ID_CAMERA) { result ->
                granted.set(result)
                latch.get().countDown()
            }
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                Text("Trigger Camera Once")
            }
        }

        composeRule.onNodeWithText("Trigger Camera Once").performClick()
        PermissionDialogHelper.waitForStuffDialog(device, E2eFixtureData.NAME_CAMERA, 5_000L)
        PermissionDialogHelper.clickStuffOnce(device)

        assertTrue("Timed out waiting for Once callback", latch.get().await(5, TimeUnit.SECONDS))
        assertTrue("Expected Once callback to return granted=true when OS perm granted", granted.get())

        assertEquals(
            InternalPermissionDecision.UNSET,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )
        assertFalse(
            StuffPermissionBroker.hasEffectivePermission(
                context,
                E2eFixtureData.APP_ID_CAMERA,
                Manifest.permission.CAMERA
            )
        )
        val rawCamera = HubStateHelper.readRawStateJson(context)
            .getJSONObject("permissions")
            .optJSONObject(E2eFixtureData.APP_ID_CAMERA)
        assertFalse(
            "Once must not persist ALLOW",
            rawCamera?.optString(StuffPermissionGroup.CAMERA.id) == InternalPermissionDecision.ALLOW.name
        )

        // Second launch must prompt again because decision remained UNSET.
        latch.set(CountDownLatch(1))
        composeRule.onNodeWithText("Trigger Camera Once").performClick()
        PermissionDialogHelper.waitForStuffDialog(device, E2eFixtureData.NAME_CAMERA, 5_000L)
        PermissionDialogHelper.dismissStuffDialogWithBack(device)
        assertTrue(latch.get().await(5, TimeUnit.SECONDS))
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_01_denyPersistsDenyAndKeepsFallbackUi() {
        HubStateHelper.grantOsPermissionsViaShell(
            context,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        HubStateHelper.resetPermissionsForApp(context, E2eFixtureData.APP_ID_CAMERA)

        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_CAMERA))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))

        if (!PermissionDialogHelper.isStuffDialogShowing(device, E2eFixtureData.NAME_CAMERA)) {
            PermissionDialogHelper.findGrantOrRationaleButton(device, 3_000L)?.click()
        }
        PermissionDialogHelper.waitForStuffDialog(device, E2eFixtureData.NAME_CAMERA, 5_000L)
        PermissionDialogHelper.clickStuffDeny(device)

        assertEquals(
            InternalPermissionDecision.DENY,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )
        Thread.sleep(600L)
        assertFalse(
            "Stuff permission dialog must not re-open in an infinite loop after Deny",
            PermissionDialogHelper.isStuffDialogShowing(device, E2eFixtureData.NAME_CAMERA)
        )
        assertTrue(
            "Camera must stay alive in fallback/rationale UI",
            E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 3_000L)
        )
        assertFalse(
            "Camera crashed after Deny",
            device.hasObject(By.textContains("keeps stopping"))
        )
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_02_hubAllowOsRevokedCamera_whenOsCameraRevoked() {
        Assume.assumeFalse(
            "Requires OS CAMERA permission revoked externally beforehand (executed via e2e_permissions_and_roles.sh)",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        )
        PermissionAndRoleHooks.verifyHubAllowOsRevokedCameraFlow(context, device)
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_03_multiGroupAllowPersistsAllMatchedGroups() {
        HubStateHelper.grantOsPermissionsViaShell(
            context,
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        HubStateHelper.resetPermissionsForApp(context, E2eFixtureData.APP_ID_SMS)
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.PHONE_SMS,
            InternalPermissionDecision.ALLOW
        )

        val resultRef = AtomicReference<Map<String, Boolean>?>(null)
        val latch = CountDownLatch(1)

        composeRule.setContent {
            val launcher = rememberStuffMultiplePermissionsLauncher(E2eFixtureData.APP_ID_SMS) { res ->
                resultRef.set(res)
                latch.countDown()
            }
            Button(onClick = {
                launcher.launch(
                    arrayOf(
                        Manifest.permission.READ_SMS,
                        Manifest.permission.RECEIVE_SMS,
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                )
            }) {
                Text("Trigger SMS Multi")
            }
        }

        composeRule.onNodeWithText("Trigger SMS Multi").performClick()
        PermissionDialogHelper.waitForStuffDialog(device, E2eFixtureData.NAME_SMS, 5_000L)
        PermissionDialogHelper.clickStuffAllow(device)

        assertTrue("Timed out waiting for multi-group callback", latch.await(5, TimeUnit.SECONDS))
        val res = resultRef.get()!!
        assertEquals(true, res[Manifest.permission.READ_SMS])
        assertEquals(true, res[Manifest.permission.RECEIVE_SMS])
        assertEquals(true, res[Manifest.permission.READ_CONTACTS])
        assertEquals(true, res[Manifest.permission.POST_NOTIFICATIONS])

        val smsPermsJson = HubStateHelper.readRawStateJson(context)
            .getJSONObject("permissions")
            .getJSONObject(E2eFixtureData.APP_ID_SMS)
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            smsPermsJson.getString(StuffPermissionGroup.PHONE_SMS.id)
        )
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            smsPermsJson.getString(StuffPermissionGroup.CONTACTS_CALENDAR.id)
        )
        assertEquals(
            InternalPermissionDecision.ALLOW.name,
            smsPermsJson.getString(StuffPermissionGroup.NOTIFICATIONS.id)
        )
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_04_backDismissReturnsDeniedWithoutPersisting() {
        HubStateHelper.grantOsPermissionsViaShell(context, Manifest.permission.CAMERA)
        HubStateHelper.resetPermissionsForApp(context, E2eFixtureData.APP_ID_CAMERA)

        val granted = AtomicBoolean(true)
        val latch = CountDownLatch(1)

        composeRule.setContent {
            val launcher = rememberStuffPermissionLauncher(E2eFixtureData.APP_ID_CAMERA) { result ->
                granted.set(result)
                latch.countDown()
            }
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                Text("Trigger Camera Dismiss")
            }
        }

        composeRule.onNodeWithText("Trigger Camera Dismiss").performClick()
        PermissionDialogHelper.dismissStuffDialogWithBack(device, 5_000L)

        assertTrue("Timed out waiting for Back-dismiss callback", latch.await(5, TimeUnit.SECONDS))
        assertFalse("Expected Back dismissal to return false", granted.get())
        assertEquals(
            InternalPermissionDecision.UNSET,
            HubStateHelper.getGroupDecision(context, E2eFixtureData.APP_ID_CAMERA, StuffPermissionGroup.CAMERA)
        )
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_05_providerUnknownMethodAndNullArgsSafeFallback() {
        val baseline = HubStateHelper.readRawStateJson(context)

        val unknownBundle = HubStateHelper.callProvider(context, "unknown_method", null, null)
        assertNotNull(unknownBundle)
        assertTrue(unknownBundle!!.containsKey(StuffHubProvider.KEY_JSON))
        val unknownJson = org.json.JSONObject(unknownBundle.getString(StuffHubProvider.KEY_JSON)!!)
        assertEquals(baseline.getString("themeMode"), unknownJson.getString("themeMode"))
        assertEquals(baseline.getBoolean("onboardingDone"), unknownJson.getBoolean("onboardingDone"))

        val nullIsoBundle = HubStateHelper.callProvider(
            context,
            StuffHubProvider.METHOD_SET_ISOLATED,
            null,
            null
        )
        assertNotNull(nullIsoBundle)
        assertFalse(nullIsoBundle!!.containsKey(StuffHubProvider.KEY_JSON))

        val nullPermBundle = HubStateHelper.callProvider(
            context,
            StuffHubProvider.METHOD_SET_PERMISSION,
            null,
            null
        )
        assertNotNull(nullPermBundle)
        assertFalse(nullPermBundle!!.containsKey(StuffHubProvider.KEY_JSON))

        val bogusThemeExtras = Bundle().apply {
            putString(StuffHubProvider.KEY_THEME_MODE, "BOGUS_THEME_XYZ")
        }
        val themeBundle = HubStateHelper.callProvider(
            context,
            StuffHubProvider.METHOD_SET_THEME,
            null,
            bogusThemeExtras
        )
        assertNotNull(themeBundle)
        val themeJson = org.json.JSONObject(themeBundle!!.getString(StuffHubProvider.KEY_JSON)!!)
        assertEquals("SYSTEM", themeJson.getString("themeMode"))
    }
}
