package com.yilai.stuff.e2e.host

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.e2e.support.E2eDeviceHelper
import com.yilai.stuff.e2e.support.E2eFixtureData
import com.yilai.stuff.e2e.support.E2eTier
import com.yilai.stuff.e2e.support.E2eTierRule
import com.yilai.stuff.e2e.support.HubStateHelper
import com.yilai.stuff.e2e.support.HubStateSnapshot
import com.yilai.stuff.e2e.support.LauncherNavigator
import com.yilai.stuff.e2e.support.PermissionDialogHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModuleScaffoldingE2eTest {

    @get:Rule(order = 0)
    val tierRule = E2eTierRule()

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
            E2eFixtureData.APP_ID_SMS,
            E2eFixtureData.APP_ID_NOTES,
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
    fun t1_f04_01_smsMainActivityLaunchesWithValidLabelAndComposeRoot() {
        StuffHubPrefs.setIsolated(context, E2eFixtureData.APP_ID_SMS, false)
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()

        val pm = context.packageManager
        val activityInfo = pm.getActivityInfo(
            ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.SMS_MAIN_ACTIVITY),
            PackageManager.ComponentInfoFlags.of(0L)
        )
        assertEquals(E2eFixtureData.NAME_SMS, activityInfo.loadLabel(pm).toString())
        assertTrue(
            "Expected com.eli.sms.MainActivity in foreground task",
            waitForTaskTopActivity(E2eFixtureData.SMS_MAIN_ACTIVITY, 5_000L)
        )
        assertTrue(
            "Expected non-empty Compose/UI hierarchy for Messages",
            device.hasObject(By.pkg(E2eFixtureData.APP_PACKAGE))
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f04_02_notesMainActivityLaunchesWithValidLabelAndComposeRoot() {
        StuffHubPrefs.setIsolated(context, E2eFixtureData.APP_ID_NOTES, false)
        assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_NOTES))
        assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
        device.waitForIdle()

        val pm = context.packageManager
        val activityInfo = pm.getActivityInfo(
            ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.NOTES_MAIN_ACTIVITY),
            PackageManager.ComponentInfoFlags.of(0L)
        )
        assertEquals(E2eFixtureData.NAME_NOTES, activityInfo.loadLabel(pm).toString())
        assertTrue(
            "Expected com.eli.notes.MainActivity in foreground task",
            waitForTaskTopActivity(E2eFixtureData.NOTES_MAIN_ACTIVITY, 5_000L)
        )
        assertTrue(
            "Expected non-empty Compose/UI hierarchy for Notes",
            device.hasObject(By.pkg(E2eFixtureData.APP_PACKAGE))
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f04_04_miniAppRegistrySmsNotesChe1Metadata() {
        val smsSpec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_SMS)
        assertNotNull(smsSpec)
        assertEquals(E2eFixtureData.NAME_SMS, smsSpec!!.name)
        assertFalse("sms defaultIsolated must be false", smsSpec.defaultIsolated)
        assertTrue("sms usesLocalDatabase must be true", smsSpec.usesLocalDatabase)
        assertTrue(
            smsSpec.permissionGroups.containsAll(
                listOf(
                    StuffPermissionGroup.PHONE_SMS,
                    StuffPermissionGroup.CONTACTS_CALENDAR,
                    StuffPermissionGroup.NOTIFICATIONS
                )
            )
        )

        val notesSpec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_NOTES)
        assertNotNull(notesSpec)
        assertEquals(E2eFixtureData.NAME_NOTES, notesSpec!!.name)
        assertFalse("notes defaultIsolated must be false", notesSpec.defaultIsolated)
        assertTrue("notes usesLocalDatabase must be true", notesSpec.usesLocalDatabase)
        assertTrue("notes permissionGroups expected empty", notesSpec.permissionGroups.isEmpty())

        val che1Spec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_CHE1)
        assertNotNull(che1Spec)
        assertTrue("che1 usesLocalDatabase must be true", che1Spec!!.usesLocalDatabase)

        val defaultIsolatedIds = MiniAppRegistry.defaultIsolatedIds()
        assertFalse(E2eFixtureData.APP_ID_SMS in defaultIsolatedIds)
        assertFalse(E2eFixtureData.APP_ID_NOTES in defaultIsolatedIds)
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f04_05_smsAndNotesIconsAndNamesRenderInDrawerAndSettings() {
        val smsSpec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_SMS)!!
        val notesSpec = MiniAppRegistry.byId(E2eFixtureData.APP_ID_NOTES)!!
        assertNotNull(ContextCompat.getDrawable(context, smsSpec.iconRes))
        assertNotNull(ContextCompat.getDrawable(context, notesSpec.iconRes))

        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        assertNotNull(
            "Expected 'Messages' in AppDrawer",
            LauncherNavigator.findInAppDrawer(E2eFixtureData.NAME_SMS, maxSwipes = 5)
        )
        assertNotNull(
            "Expected 'Notes' in AppDrawer",
            LauncherNavigator.findInAppDrawer(E2eFixtureData.NAME_NOTES, maxSwipes = 5)
        )

        PermissionDialogHelper.openHubSettings(context, device)
        val size = E2eDeviceHelper.screenSize()
        var foundMessages = device.hasObject(By.text(E2eFixtureData.NAME_SMS))
        var foundNotes = device.hasObject(By.text(E2eFixtureData.NAME_NOTES))
        repeat(8) {
            if (!foundMessages || !foundNotes) {
                device.swipe(
                    size.x / 2,
                    (size.y * 0.78f).toInt(),
                    size.x / 2,
                    (size.y * 0.30f).toInt(),
                    12
                )
                device.waitForIdle()
                if (device.hasObject(By.text(E2eFixtureData.NAME_SMS))) foundMessages = true
                if (device.hasObject(By.text(E2eFixtureData.NAME_NOTES))) foundNotes = true
            }
        }
        assertTrue("Expected 'Messages' in StuffSettingsActivity", foundMessages)
        assertTrue("Expected 'Notes' in StuffSettingsActivity", foundNotes)
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f04_01_smsMainActivityBareIntentLaunchNoNpe() {
        val bareIntent = Intent().setComponent(
            ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.SMS_MAIN_ACTIVITY)
        )
        ActivityScenario.launch<ComponentActivity>(bareIntent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f04_02_notesMainActivityMalformedExtrasFallback() {
        val emptySendIntent = Intent(Intent.ACTION_SEND).apply {
            component = ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.NOTES_MAIN_ACTIVITY)
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "")
        }
        ActivityScenario.launch<ComponentActivity>(emptySendIntent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }

        val malformedViewIntent = Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.NOTES_MAIN_ACTIVITY)
            data = Uri.parse("invalid://malformed/%%%")
            putExtra("unexpected_extra_key", 12345)
        }
        ActivityScenario.launch<ComponentActivity>(malformedViewIntent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f04_03_smsIsolatedActivityDoesNotAdvertiseSendTo() {
        val pm = context.packageManager
        val pkg = E2eFixtureData.APP_PACKAGE
        val schemes = listOf("sms", "smsto", "mms", "mmsto")
        val resolveFlags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())

        for (scheme in schemes) {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("$scheme:+15551234567"))
            val resolvedClasses = pm.queryIntentActivities(intent, resolveFlags)
                .filter { it.activityInfo.packageName == pkg }
                .map { it.activityInfo.name }
            assertTrue(
                "Expected ${E2eFixtureData.SMS_MAIN_ACTIVITY} for $scheme: SENDTO, got $resolvedClasses",
                E2eFixtureData.SMS_MAIN_ACTIVITY in resolvedClasses
            )
            assertFalse(
                "SmsIsolatedActivity must NOT handle $scheme: SENDTO",
                E2eFixtureData.SMS_ISOLATED_ACTIVITY in resolvedClasses
            )
        }

        val compFlags = PackageManager.ComponentInfoFlags.of(
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        )
        val smsIsoInfo = pm.getActivityInfo(
            ComponentName(pkg, E2eFixtureData.SMS_ISOLATED_ACTIVITY),
            compFlags
        )
        assertFalse("SmsIsolatedActivity must be exported=false", smsIsoInfo.exported)
        assertEquals("$pkg:iso_sms", smsIsoInfo.processName)

        val notesIsoInfo = pm.getActivityInfo(
            ComponentName(pkg, E2eFixtureData.NOTES_ISOLATED_ACTIVITY),
            compFlags
        )
        assertFalse("NotesIsolatedActivity must be exported=false", notesIsoInfo.exported)
        assertEquals("$pkg:iso_notes", notesIsoInfo.processName)
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f04_04_unknownMiniAppIdLookupReturnsFalseSafely() {
        assertNull(MiniAppRegistry.byId("nonexistent_app"))
        assertNull(MiniAppRegistry.byActivityClass("com.nonexistent.FakeActivity"))
        assertFalse(MiniAppWindowLauncher.launch(context, "nonexistent_app"))
        assertFalse(MiniAppWindowLauncher.launch(context, ""))
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f04_05_orientationChangeDuringColdOpenSmsAndNotes() {
        try {
            assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_SMS))
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            E2eDeviceHelper.rotateLandscape()
            E2eDeviceHelper.rotatePortrait()
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            assertNoCrashDialogVisible()
            MiniAppWindowLauncher.closeMiniAppTask(context, E2eFixtureData.APP_ID_SMS)

            assertTrue(MiniAppWindowLauncher.launch(context, E2eFixtureData.APP_ID_NOTES))
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            E2eDeviceHelper.rotateLandscape()
            E2eDeviceHelper.rotatePortrait()
            assertTrue(E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L))
            assertNoCrashDialogVisible()
        } finally {
            E2eDeviceHelper.restoreNaturalOrientation()
        }
    }

    private fun waitForTaskTopActivity(expectedClass: String, timeoutMs: Long): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val found = am.appTasks.any { task ->
                val info = runCatching { task.taskInfo }.getOrNull() ?: return@any false
                info.topActivity?.className == expectedClass ||
                    info.baseIntent.component?.className == expectedClass
            }
            if (found) return true
            Thread.sleep(100L)
        }
        return false
    }

    private fun assertNoCrashDialogVisible() {
        assertFalse(
            "System crash/ANR dialog detected",
            device.hasObject(By.textContains("keeps stopping")) ||
                device.hasObject(By.textContains("isn't responding"))
        )
    }
}
