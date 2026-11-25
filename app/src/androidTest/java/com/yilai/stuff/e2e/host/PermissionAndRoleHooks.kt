package com.yilai.stuff.e2e.host

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.e2e.support.E2eDeviceHelper
import com.yilai.stuff.e2e.support.E2eFixtureData
import com.yilai.stuff.e2e.support.E2eTier
import com.yilai.stuff.e2e.support.E2eTierRule
import com.yilai.stuff.e2e.support.HubStateHelper
import com.yilai.stuff.e2e.support.HubStateSnapshot
import com.yilai.stuff.e2e.support.PermissionDialogHelper
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class PermissionAndRoleHooks {

    @get:Rule(order = 0)
    val tierRule = E2eTierRule()

    private lateinit var context: Context
    private lateinit var device: UiDevice
    private var snapshot: HubStateSnapshot? = null

    @Before
    fun setUp() {
        assumeExplicitHookInvocation()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        device = UiDevice.getInstance(instrumentation)
        snapshot = HubStateHelper.captureSnapshot(context)
        HubStateHelper.ensureOnboardingDone(context, true)
    }

    @After
    fun tearDown() {
        val captured = snapshot ?: return
        listOf(
            E2eFixtureData.APP_ID_CAMERA,
            E2eFixtureData.APP_ID_CHE1,
            E2eFixtureData.APP_ID_SMS
        ).forEach { appId ->
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }
        // Restore Hub state only; e2e_permissions_and_roles.sh owns OS permission/role restoration.
        HubStateHelper.restoreSnapshot(context, captured)
        E2eDeviceHelper.restoreNaturalOrientation()
        E2eDeviceHelper.pressHome()
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f15_03_verifyDefaultSmsBannerHidden() {
        val roleManager = context.getSystemService(RoleManager::class.java)
        assertTrue(
            "Expected com.yilai.stuff to hold ROLE_SMS",
            roleManager.isRoleHeld(RoleManager.ROLE_SMS)
        )
        grantSmsHubPermissions()
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()

        assertFalse(
            "Non-default SMS banner must be hidden when ROLE_SMS is held",
            device.hasObject(By.text(NON_DEFAULT_SMS_BANNER_PATTERN))
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f15_03_verifyNonDefaultBannerReappears() {
        val roleManager = context.getSystemService(RoleManager::class.java)
        assertFalse(
            "Expected ROLE_SMS NOT held after external removal",
            roleManager.isRoleHeld(RoleManager.ROLE_SMS)
        )
        grantSmsHubPermissions()
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()

        val banner = E2eDeviceHelper.device.wait(
            androidx.test.uiautomator.Until.findObject(By.text(NON_DEFAULT_SMS_BANNER_PATTERN)),
            5_000L
        )
        assertTrue(
            "Expected non-default SMS banner/CTA when ROLE_SMS is not held",
            banner != null
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f02_02_hubAllowOsRevokedCamera() {
        verifyHubAllowOsRevokedCameraFlow(context, device)
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f09_01_cameraDeniedShowsRationale() {
        assertFalse(
            "Precondition failed: OS CAMERA should be revoked",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.ALLOW
        )
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_CAMERA))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()

        PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 2_500L)
        assertTrue(
            "Camera should render rationale/settings CTA when CAMERA is denied",
            PermissionDialogHelper.findGrantOrRationaleButton(device, 4_000L) != null ||
                device.hasObject(By.textContains("Camera"))
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f09_05_openCameraAndBackground() {
        assertTrue(
            "Precondition failed: OS CAMERA must be granted",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.MICROPHONE,
            InternalPermissionDecision.ALLOW
        )
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_CAMERA))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()
        assertNoCrashDialogVisible()

        E2eDeviceHelper.pressHome()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f09_05_resumeAndVerifyRationale() {
        assertFalse(
            "Precondition failed: OS CAMERA must be revoked while backgrounded",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.ALLOW
        )
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_CAMERA))
        device.waitForIdle()

        val osPrompt = PermissionDialogHelper.waitForOsPermissionDialog(device, 2_500L)
        if (osPrompt) {
            PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 1_500L)
        }
        assertTrue(
            "Camera should recover to rationale UI or Stuff window without crashing",
            E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 4_000L)
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f16_01_smsGrantedContactsDenied() {
        assertTrue(
            "Precondition failed: READ_SMS must be granted",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.READ_SMS)
        )
        assertFalse(
            "Precondition failed: READ_CONTACTS must be revoked",
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.READ_CONTACTS)
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.PHONE_SMS,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.CONTACTS_CALENDAR,
            InternalPermissionDecision.DENY
        )

        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 2_000L)
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 4_000L))
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f18_02_incomingSmsPostNotificationsDenied() {
        assertTrue(StuffPermissionBroker.isOsGranted(context, Manifest.permission.READ_SMS))
        assertTrue(StuffPermissionBroker.isOsGranted(context, Manifest.permission.RECEIVE_SMS))
        assertFalse(StuffPermissionBroker.isOsGranted(context, Manifest.permission.POST_NOTIFICATIONS))

        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.PHONE_SMS,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.NOTIFICATIONS,
            InternalPermissionDecision.DENY
        )

        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_3)
    @Test
    fun t3_pw_14_smsDeliverNotificationMatrix() {
        assertTrue(StuffPermissionBroker.isOsGranted(context, Manifest.permission.READ_SMS))
        assertTrue(StuffPermissionBroker.isOsGranted(context, Manifest.permission.RECEIVE_SMS))
        assertFalse(StuffPermissionBroker.isOsGranted(context, Manifest.permission.POST_NOTIFICATIONS))

        grantSmsHubPermissions()
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 1_500L)
        assertNoCrashDialogVisible()

        // Transition POST_NOTIFICATIONS to granted and confirm broker reflects recovery cleanly.
        HubStateHelper.grantOsPermissionsViaShell(context, Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(
            StuffPermissionBroker.hasEffectivePermission(
                context,
                E2eFixtureData.APP_ID_SMS,
                Manifest.permission.POST_NOTIFICATIONS
            )
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_4)
    @Test
    fun t4_rw_08_permissionDenialAndRecovery() {
        val targetOsPerms = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.READ_SMS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        targetOsPerms.forEach { perm ->
            assertFalse(
                "Expected $perm revoked initially in t4_rw_08",
                StuffPermissionBroker.isOsGranted(context, perm)
            )
        }

        // Phase 1: Hub DENY + OS revoked across Camera, Che1, and SMS -> all stay crash-free.
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.DENY
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CHE1,
            StuffPermissionGroup.LOCATION,
            InternalPermissionDecision.DENY
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CHE1,
            StuffPermissionGroup.NEARBY_BLUETOOTH,
            InternalPermissionDecision.DENY
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.PHONE_SMS,
            InternalPermissionDecision.DENY
        )

        listOf(
            E2eFixtureData.APP_ID_CAMERA,
            E2eFixtureData.APP_ID_CHE1,
            E2eFixtureData.APP_ID_SMS
        ).forEach { appId ->
            assertTrue(MiniAppWindowLauncher.launch(context, appId))
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 1_500L)
            assertNoCrashDialogVisible()
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }

        // Phase 2: Grant all OS permissions + set Hub ALLOW and verify immediate recovery.
        HubStateHelper.grantOsPermissionsViaShell(context, *targetOsPerms)
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CAMERA,
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CHE1,
            StuffPermissionGroup.LOCATION,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_CHE1,
            StuffPermissionGroup.NEARBY_BLUETOOTH,
            InternalPermissionDecision.ALLOW
        )
        grantSmsHubPermissions()

        assertTrue(
            StuffPermissionBroker.hasEffectivePermission(
                context,
                E2eFixtureData.APP_ID_CAMERA,
                Manifest.permission.CAMERA
            )
        )
        assertTrue(
            StuffPermissionBroker.hasEffectivePermission(
                context,
                E2eFixtureData.APP_ID_CHE1,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        )
        assertTrue(
            StuffPermissionBroker.hasEffectivePermission(
                context,
                E2eFixtureData.APP_ID_SMS,
                Manifest.permission.READ_SMS
            )
        )

        listOf(
            E2eFixtureData.APP_ID_CAMERA,
            E2eFixtureData.APP_ID_CHE1,
            E2eFixtureData.APP_ID_SMS
        ).forEach { appId ->
            assertTrue(MiniAppWindowLauncher.launch(context, appId))
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            assertNoCrashDialogVisible()
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }
    }

    private fun grantSmsHubPermissions() {
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.PHONE_SMS,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.CONTACTS_CALENDAR,
            InternalPermissionDecision.ALLOW
        )
        HubStateHelper.setGroupDecision(
            context,
            E2eFixtureData.APP_ID_SMS,
            StuffPermissionGroup.NOTIFICATIONS,
            InternalPermissionDecision.ALLOW
        )
    }

    private fun assumeExplicitHookInvocation() {
        val targetClass = InstrumentationRegistry.getArguments().getString("class").orEmpty()
        Assume.assumeTrue(
            "PermissionAndRoleHooks skipped during bulk run; invoke via -e class PermissionAndRoleHooks#<method>",
            targetClass.contains("PermissionAndRoleHooks")
        )
    }

    private fun assertNoCrashDialogVisible() {
        assertFalse(
            "System crash/ANR dialog detected",
            device.hasObject(By.textContains("keeps stopping")) ||
                device.hasObject(By.textContains("isn't responding"))
        )
    }

    companion object {
        private val NON_DEFAULT_SMS_BANNER_PATTERN: Pattern =
            Pattern.compile(".*(default SMS|Set as default).*", Pattern.CASE_INSENSITIVE)

        fun verifyHubAllowOsRevokedCameraFlow(context: Context, device: UiDevice) {
            assertFalse(
                "Expected OS CAMERA permission to be revoked before verifying Hub ALLOW + OS revoked flow",
                StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
            )
            HubStateHelper.setGroupDecision(
                context,
                E2eFixtureData.APP_ID_CAMERA,
                StuffPermissionGroup.CAMERA,
                InternalPermissionDecision.ALLOW
            )
            HubStateHelper.setGroupDecision(
                context,
                E2eFixtureData.APP_ID_CAMERA,
                StuffPermissionGroup.MICROPHONE,
                InternalPermissionDecision.ALLOW
            )

            assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_CAMERA))
            if (!PermissionDialogHelper.waitForOsPermissionDialog(device, 2_500L)) {
                PermissionDialogHelper.findGrantOrRationaleButton(device, 2_500L)?.click()
                device.waitForIdle()
            }
            assertFalse(
                "Stuff internal permission dialog must NOT show when Hub decision is already ALLOW",
                PermissionDialogHelper.isStuffDialogShowing(device, E2eFixtureData.NAME_CAMERA)
            )
            val osPromptOrRationale = PermissionDialogHelper.waitForOsPermissionDialog(device, 2_500L) ||
                PermissionDialogHelper.findGrantOrRationaleButton(device, 2_000L) != null ||
                E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 2_000L)
            assertTrue("Expected OS prompt or rationale fallback UI", osPromptOrRationale)

            // Dismiss OS dialog cleanly so ADB script finishes without leaving a system dialog open.
            PermissionDialogHelper.denyOsPermissionDialogIfShown(device, 1_000L)
            assertFalse(
                "Camera crashed with SecurityException/fatal error",
                device.hasObject(By.textContains("keeps stopping"))
            )
        }
    }
}
