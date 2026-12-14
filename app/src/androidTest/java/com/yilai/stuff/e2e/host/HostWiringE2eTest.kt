package com.yilai.stuff.e2e.host

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.e2e.support.E2eDeviceHelper
import com.yilai.stuff.e2e.support.E2eFixtureData
import com.yilai.stuff.e2e.support.E2eTier
import com.yilai.stuff.e2e.support.E2eTierRule
import com.yilai.stuff.e2e.support.HubStateHelper
import com.yilai.stuff.e2e.support.HubStateSnapshot
import com.yilai.stuff.e2e.support.LauncherNavigator
import com.yilai.stuff.e2e.support.PermissionDialogHelper
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileNotFoundException

@RunWith(AndroidJUnit4::class)
class HostWiringE2eTest {

    @get:Rule(order = 0)
    val tierRule = E2eTierRule()

    private lateinit var context: Context
    private lateinit var device: UiDevice
    private lateinit var snapshot: HubStateSnapshot
    private val tempFiles = mutableListOf<File>()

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
            E2eFixtureData.APP_ID_NOTES,
            E2eFixtureData.APP_ID_SETTINGS
        ).forEach { appId ->
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }
        tempFiles.forEach { file -> runCatching { file.delete() } }
        tempFiles.clear()
        HubStateHelper.restoreSnapshot(context, snapshot)
        E2eDeviceHelper.restoreNaturalOrientation()
        E2eDeviceHelper.pressHome()
    }

    // --- F01: Gradle & Test Catalog Wiring ---

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f01_01_minAndTargetSdkAndLaunch() {
        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(
            E2eFixtureData.APP_PACKAGE,
            PackageManager.ApplicationInfoFlags.of(0L)
        )
        assertEquals("Expected minSdkVersion == 33", 33, appInfo.minSdkVersion)
        assertEquals("Expected targetSdkVersion == 37", 37, appInfo.targetSdkVersion)

        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        assertTrue(
            "Expected StuffLauncherActivity window under ${E2eFixtureData.APP_PACKAGE}",
            E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L)
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f01_02_runnerAndUiDeviceBinding() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assertTrue(
            "Expected AndroidJUnitRunner instance, got ${instrumentation::class.java.name}",
            instrumentation is AndroidJUnitRunner
        )
        assertEquals(E2eFixtureData.APP_PACKAGE, instrumentation.targetContext.packageName)
        val boundDevice = UiDevice.getInstance(instrumentation)
        assertTrue("Expected positive displayWidth from UiDevice", boundDevice.displayWidth > 0)
        assertTrue("Expected positive displayHeight from UiDevice", boundDevice.displayHeight > 0)
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f01_03_singleApkComponentResolution() {
        val pm = context.packageManager
        val pkg = E2eFixtureData.APP_PACKAGE
        val activityFlags = PackageManager.ComponentInfoFlags.of(
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        )
        val serviceFlags = PackageManager.ComponentInfoFlags.of(
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        )

        val expectedMainActivities = listOf(
            E2eFixtureData.CAMERA_MAIN_ACTIVITY,
            E2eFixtureData.CHE1_MAIN_ACTIVITY,
            E2eFixtureData.SMS_MAIN_ACTIVITY,
            E2eFixtureData.NOTES_MAIN_ACTIVITY
        )
        expectedMainActivities.forEach { className ->
            val info = pm.getActivityInfo(ComponentName(pkg, className), activityFlags)
            assertEquals(pkg, info.packageName)
        }

        val expectedIsolatedActivities = listOf(
            E2eFixtureData.CAMERA_ISOLATED_ACTIVITY to ":iso_camera",
            E2eFixtureData.CHE1_ISOLATED_ACTIVITY to ":iso_che1",
            E2eFixtureData.SMS_ISOLATED_ACTIVITY to ":iso_sms",
            E2eFixtureData.NOTES_ISOLATED_ACTIVITY to ":iso_notes"
        )
        expectedIsolatedActivities.forEach { (className, processSuffix) ->
            val info = pm.getActivityInfo(ComponentName(pkg, className), activityFlags)
            assertFalse("Isolated activity $className must have exported=false", info.exported)
            assertEquals(
                "Expected isolated process suffix $processSuffix for $className",
                "$pkg$processSuffix",
                info.processName
            )
        }

        val carServiceInfo = pm.getServiceInfo(
            ComponentName(pkg, E2eFixtureData.CAR_APP_SERVICE),
            serviceFlags
        )
        assertTrue("MyCarAppService must be exported=true", carServiceInfo.exported)
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f01_04_freshOnboardingRendersWithoutCrash() {
        HubStateHelper.ensureOnboardingDone(context, false)
        try {
            LauncherNavigator.launchStuffLauncher(
                context = context,
                clearTask = true,
                dismissOnboarding = false
            )
            E2eDeviceHelper.requireText("Welcome to Stuff", 5_000L)
            val enter = E2eDeviceHelper.findText("Enter Stuff", 2_000L) != null ||
                E2eDeviceHelper.findText("Enter Stuff Beta", 2_000L) != null
            assertTrue("Onboarding needs an Enter Stuff button", enter)
            assertNoCrashDialogVisible()
        } finally {
            HubStateHelper.ensureOnboardingDone(context, snapshot.state.onboardingDone)
        }
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f01_04_rapidLaunchAndImmediateBackPress() {
        HubStateHelper.ensureOnboardingDone(context, true)
        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        device.pressBack()
        device.waitForIdle()
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f01_05_allManifestComponentsResolveWithoutClassNotFound() {
        val pm = context.packageManager
        val flagsMask = (
            PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.MATCH_DISABLED_COMPONENTS
            ).toLong()
        val pkgInfo = pm.getPackageInfo(
            E2eFixtureData.APP_PACKAGE,
            PackageManager.PackageInfoFlags.of(flagsMask)
        )

        val components = buildList {
            pkgInfo.activities?.forEach { add("activity" to (it.targetActivity ?: it.name)) }
            pkgInfo.services?.forEach { add("service" to it.name) }
            pkgInfo.receivers?.forEach { add("receiver" to it.name) }
            pkgInfo.providers?.forEach { add("provider" to it.name) }
        }
        assertTrue("Expected manifest components in ${E2eFixtureData.APP_PACKAGE}", components.isNotEmpty())

        val missing = mutableListOf<String>()
        val loader = context.classLoader
        for ((type, className) in components) {
            try {
                Class.forName(className, false, loader)
            } catch (t: Throwable) {
                missing += "$type:$className (${t::class.java.simpleName}: ${t.message})"
            }
        }
        assertTrue(
            "Unresolvable manifest components detected: ${missing.joinToString("; ")}",
            missing.isEmpty()
        )
    }

    // --- F03: Host App Wiring (:app) ---

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f03_01_launcherDrawerDiscoversTargetMiniApps() {
        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        assertTrue("AppDrawer failed to open", LauncherNavigator.openAppDrawer())

        val expectedLabels = listOf(
            E2eFixtureData.NAME_CAMERA,
            E2eFixtureData.NAME_CHE1,
            E2eFixtureData.NAME_SMS,
            E2eFixtureData.NAME_NOTES,
            E2eFixtureData.NAME_SETTINGS
        )
        expectedLabels.forEach { label ->
            val found = LauncherNavigator.findInAppDrawer(label, maxSwipes = 5)
            assertNotNull("Expected '$label' in StuffLauncherActivity AppDrawer", found)
        }
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f03_02_launcherDrawerLaunchesEachMiniAppToForeground() {
        val targets = listOf(
            E2eFixtureData.APP_ID_CAMERA to E2eFixtureData.NAME_CAMERA,
            E2eFixtureData.APP_ID_CHE1 to E2eFixtureData.NAME_CHE1,
            E2eFixtureData.APP_ID_SMS to E2eFixtureData.NAME_SMS,
            E2eFixtureData.APP_ID_NOTES to E2eFixtureData.NAME_NOTES
        )
        for ((appId, label) in targets) {
            val spec = MiniAppRegistry.byId(appId)
            assertNotNull("Missing MiniAppRegistry entry for '$appId'", spec)
            val expectedClass = if (StuffHubPrefs.isIsolated(context, appId)) {
                spec!!.isolatedActivityClass
            } else {
                spec!!.mainActivityClass
            }

            LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
            assertTrue(
                "Failed to launch '$label' from AppDrawer search",
                LauncherNavigator.launchMiniAppViaDrawerSearch(label)
            )
            // Dismiss any Stuff permission dialog that appears on first launch of a mini-app
            // so the underlying Activity task settles cleanly.
            if (PermissionDialogHelper.isStuffDialogShowing(device, label)) {
                PermissionDialogHelper.dismissStuffDialogWithBack(device)
            }
            assertTrue(
                "Expected foreground topActivity '$expectedClass' for mini-app '$appId'",
                waitForAppTaskTopActivity(expectedClass, 5_000L)
            )
            assertNoCrashDialogVisible()
            MiniAppWindowLauncher.closeMiniAppTask(context, appId)
        }
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f03_04_unifiedFileProviderRoundTripReadable() {
        val pm = context.packageManager
        val providerInfo = pm.resolveContentProvider(
            E2eFixtureData.FILE_PROVIDER_AUTHORITY,
            PackageManager.ComponentInfoFlags.of(0L)
        )
        assertNotNull("Unified FileProvider authority not registered", providerInfo)
        assertEquals("androidx.core.content.FileProvider", providerInfo!!.name)
        assertFalse("FileProvider must have exported=false", providerInfo.exported)

        val pkgInfo = pm.getPackageInfo(
            E2eFixtureData.APP_PACKAGE,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PROVIDERS.toLong())
        )
        val fileProviders = pkgInfo.providers.orEmpty()
            .filter { it.authority == E2eFixtureData.FILE_PROVIDER_AUTHORITY }
        assertEquals("Expected exactly 1 unified FileProvider registration", 1, fileProviders.size)

        val cachePayload = "cache-roundtrip-payload-123".toByteArray()
        val cacheFile = E2eFixtureData.createSampleCacheFile(context, "f03_04_cache.txt")
            .also {
                it.writeBytes(cachePayload)
                tempFiles += it
            }
        val filesPayload = "files-roundtrip-payload-456".toByteArray()
        val filesFile = E2eFixtureData.createSampleFilesFile(context, "f03_04_files.txt")
            .also {
                it.writeBytes(filesPayload)
                tempFiles += it
            }

        listOf(cacheFile to cachePayload, filesFile to filesPayload).forEach { (file, expectedBytes) ->
            val uri = FileProvider.getUriForFile(context, E2eFixtureData.FILE_PROVIDER_AUTHORITY, file)
            assertEquals("content", uri.scheme)
            assertEquals(E2eFixtureData.FILE_PROVIDER_AUTHORITY, uri.authority)
            val actualBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            assertNotNull("openInputStream returned null for $uri", actualBytes)
            assertArrayEquals("Round-trip payload mismatch for $uri", expectedBytes, actualBytes)
        }
    }

    @E2eTier(E2eTier.TIER_1)
    @Test
    fun t1_f03_05_defaultSmsComponentsExportedAndEnabled() {
        val pm = context.packageManager
        val pkg = E2eFixtureData.APP_PACKAGE
        val flags = PackageManager.ComponentInfoFlags.of(
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        )

        val smsMain = pm.getActivityInfo(ComponentName(pkg, E2eFixtureData.SMS_MAIN_ACTIVITY), flags)
        assertTrue("com.eli.sms.MainActivity must be exported", smsMain.exported)
        assertTrue("com.eli.sms.MainActivity must be enabled", smsMain.isEnabled)

        val smsReceiver = pm.getReceiverInfo(ComponentName(pkg, E2eFixtureData.SMS_RECEIVER), flags)
        assertTrue("SmsReceiver must be exported", smsReceiver.exported)
        assertTrue("SmsReceiver must be enabled", smsReceiver.isEnabled)
        assertEquals(E2eFixtureData.PERM_BROADCAST_SMS, smsReceiver.permission)

        val mmsReceiver = pm.getReceiverInfo(ComponentName(pkg, E2eFixtureData.MMS_RECEIVER), flags)
        assertTrue("MmsReceiver must be exported", mmsReceiver.exported)
        assertTrue("MmsReceiver must be enabled", mmsReceiver.isEnabled)
        assertEquals(E2eFixtureData.PERM_BROADCAST_WAP_PUSH, mmsReceiver.permission)

        val headlessService = pm.getServiceInfo(
            ComponentName(pkg, E2eFixtureData.HEADLESS_SMS_SERVICE),
            flags
        )
        assertTrue("HeadlessSmsSendService must be exported", headlessService.exported)
        assertTrue("HeadlessSmsSendService must be enabled", headlessService.isEnabled)
        assertEquals(E2eFixtureData.PERM_SEND_RESPOND_VIA_MESSAGE, headlessService.permission)
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f03_03_drawerSearchSpecialCharsShowsWebSearchCard() {
        val specialQuery = "!@#$%^&*()"
        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        assertTrue("Failed to type special query in AppDrawer", LauncherNavigator.searchInAppDrawer(specialQuery))

        val expectedCardText = "Search web for \"$specialQuery\""
        E2eDeviceHelper.requireText(expectedCardText, 4_000L)
        assertFalse(
            "Expected no 'Apps' results header for special-char query '$specialQuery'",
            device.hasObject(By.text("Apps"))
        )
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f03_04_rapidSequentialMiniAppSwitchingAndBranding() {
        val sequence = listOf(
            E2eFixtureData.APP_ID_CAMERA to E2eFixtureData.NAME_CAMERA,
            E2eFixtureData.APP_ID_CHE1 to E2eFixtureData.NAME_CHE1,
            E2eFixtureData.APP_ID_SMS to E2eFixtureData.NAME_SMS,
            E2eFixtureData.APP_ID_NOTES to E2eFixtureData.NAME_NOTES
        )
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

        for ((appId, expectedLabel) in sequence) {
            assertTrue(
                "MiniAppWindowLauncher.launch failed for $appId",
                MiniAppWindowLauncher.launch(context, appId)
            )
            assertTrue(
                "Package ${E2eFixtureData.APP_PACKAGE} did not come to foreground for $appId",
                E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, 5_000L)
            )
            device.waitForIdle()

            val spec = MiniAppRegistry.byId(appId)!!
            val targetClasses = setOf(spec.mainActivityClass, spec.isolatedActivityClass)
            val deadline = System.currentTimeMillis() + 3_000L
            var matchedTaskLabel: String? = null
            while (System.currentTimeMillis() < deadline && matchedTaskLabel != expectedLabel) {
                val matchingTask = am.appTasks.firstOrNull { task ->
                    val baseCls = runCatching { task.taskInfo?.baseIntent?.component?.className }.getOrNull()
                    val topCls = runCatching { task.taskInfo?.topActivity?.className }.getOrNull()
                    baseCls in targetClasses || topCls in targetClasses
                }
                matchedTaskLabel = runCatching {
                    matchingTask?.taskInfo?.taskDescription?.label
                }.getOrNull()
                if (matchedTaskLabel != expectedLabel) {
                    Thread.sleep(100L)
                }
            }
            assertEquals(
                "Recents TaskDescription label mismatch for $appId",
                expectedLabel,
                matchedTaskLabel
            )
            E2eDeviceHelper.pressHome()
        }
        assertNoCrashDialogVisible()
    }

    @E2eTier(E2eTier.TIER_2)
    @Test
    fun t2_f03_05_fileProviderInvalidAndValidPathBehavior() {
        val validCache = E2eFixtureData.createSampleCacheFile(context, "f03_05_valid.txt")
            .also { tempFiles += it }
        val validUri = FileProvider.getUriForFile(
            context,
            E2eFixtureData.FILE_PROVIDER_AUTHORITY,
            validCache
        )
        assertNotNull(validUri)

        var invalidAuthorityThrew = false
        try {
            FileProvider.getUriForFile(context, "com.yilai.stuff.invalid.fileprovider", validCache)
        } catch (_: IllegalArgumentException) {
            invalidAuthorityThrew = true
        }
        assertTrue(
            "Expected IllegalArgumentException for invalid FileProvider authority",
            invalidAuthorityThrew
        )

        val outsideMissingFile = File("/nonexistent_e2e_outside_dir/missing_file.txt")
        val uriOrException = runCatching {
            FileProvider.getUriForFile(
                context,
                E2eFixtureData.FILE_PROVIDER_AUTHORITY,
                outsideMissingFile
            )
        }
        if (uriOrException.isFailure) {
            assertTrue(
                "Expected IllegalArgumentException for unconfigured path, got ${uriOrException.exceptionOrNull()}",
                uriOrException.exceptionOrNull() is IllegalArgumentException
            )
        } else {
            val outsideUri = uriOrException.getOrThrow()
            var streamFailedPredictably = false
            try {
                context.contentResolver.openInputStream(outsideUri)?.close()
                fail("Expected FileNotFoundException when opening missing external file $outsideUri")
            } catch (_: FileNotFoundException) {
                streamFailedPredictably = true
            }
            assertTrue(streamFailedPredictably)
        }
    }

    private fun waitForAppTaskTopActivity(expectedClass: String, timeoutMs: Long): Boolean {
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
