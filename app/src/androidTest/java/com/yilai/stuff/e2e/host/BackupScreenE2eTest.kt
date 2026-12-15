package com.yilai.stuff.e2e.host

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.yilai.stuff.e2e.support.E2eDeviceHelper
import com.yilai.stuff.e2e.support.LauncherNavigator
import com.yilai.stuff.e2e.support.PermissionDialogHelper
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The screen itself: Settings has a way in, and the way in shows the apps.
 *
 * The registry is tested elsewhere; this is only here to catch the failure a registry test cannot see,
 * which is a section that throws when it is composed.
 */
@RunWith(AndroidJUnit4::class)
class BackupScreenE2eTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val device = E2eDeviceHelper.device

    @Before
    fun grantWhatTheListAsksAbout() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        listOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALENDAR
        ).forEach { runCatching { automation.grantRuntimePermission(context.packageName, it) } }
    }

    private fun scrollTo(text: String, swipes: Int = 10): UiObject2? {
        device.findObject(By.text(text))?.let { return it }
        val size = E2eDeviceHelper.screenSize()
        repeat(swipes) {
            device.swipe(
                size.x / 2,
                (size.y * 0.78f).toInt(),
                size.x / 2,
                (size.y * 0.30f).toInt(),
                12
            )
            device.waitForIdle()
            device.findObject(By.text(text))?.let { return it }
        }
        return null
    }

    @Test
    fun exportThroughTheSystemPickerWritesARealFile() {
        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        PermissionDialogHelper.openHubSettings(context, device)
        val storage = scrollTo("Storage") ?: error("no Storage section")
        storage.click()
        device.waitForIdle()
        val entry = scrollTo("Backup") ?: error("no way into the backup screen")
        entry.click()
        device.waitForIdle()

        val export = scrollTo("Export to a file") ?: error("no Export button")
        export.click()
        // The system file picker, not ours. It lands in Downloads or wherever it was last used.
        val save = device.wait(Until.findObject(By.text("SAVE")), 8_000L)
            ?: device.wait(Until.findObject(By.text("Save")), 8_000L)
            ?: error("the file picker never opened")
        save.click()
        device.waitForIdle()
        Thread.sleep(3_000)

        val listing = device.executeShellCommand("ls -1 /sdcard/Download /sdcard/Downloads 2>/dev/null")
        val name = listing.lines().firstOrNull { it.startsWith("stuff-backup-") && it.endsWith(".json") }
        assertNotNull("no backup file was written: $listing", name)
        val head = device.executeShellCommand("head -c 300 /sdcard/Download/$name /sdcard/Downloads/$name 2>/dev/null")
        assertTrue("the file is not a backup: $head", head.contains("\"stuff_backup\""))
        assertTrue("no apps in the file: $head", head.contains("apps"))
    }

    @Test
    fun theBackupSectionListsAppsAndOffersBothDirections() {
        LauncherNavigator.launchStuffLauncher(context, clearTask = true, dismissOnboarding = true)
        PermissionDialogHelper.openHubSettings(context, device)

        val storage = scrollTo("Storage")
        assertNotNull("Settings has no Storage section", storage)
        storage!!.click()
        device.waitForIdle()
        val entry = scrollTo("Backup")
        assertNotNull("Storage has no way into backup", entry)
        entry!!.click()
        device.waitForIdle()

        val notes = device.wait(Until.findObject(By.text("Notes")), 5_000L)
        assertNotNull(
            "the list of apps does not render: " + try {
                device.findObjects(By.clazz("android.widget.TextView"))
                    .joinToString("|") { runCatching { it.text ?: "" }.getOrDefault("") }
            } catch (e: Throwable) { e.toString() },
            notes
        )
        assertNotNull("the phone's own stores are missing from the list", scrollTo("Messages"))
        assertNotNull("there is no way to restore", scrollTo("Restore"))
        assertNotNull("there is no way to export", scrollTo("Export to a file"))
        assertTrue(
            "the phone's data should say where it comes from",
            device.hasObject(By.textContains("Saved on the phone"))
        )
        assertTrue("a crash screen was shown", !device.hasObject(By.textContains("Something went wrong")))
    }
}