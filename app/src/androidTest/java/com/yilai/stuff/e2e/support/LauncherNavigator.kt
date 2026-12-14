package com.yilai.stuff.e2e.support

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

object LauncherNavigator {

    const val CAMERA = E2eFixtureData.NAME_CAMERA
    const val CAR = E2eFixtureData.NAME_CHE1
    const val MESSAGES = E2eFixtureData.NAME_SMS
    const val NOTES = E2eFixtureData.NAME_NOTES
    const val SETTINGS = E2eFixtureData.NAME_SETTINGS

    fun launchStuffLauncher(
        context: Context,
        clearTask: Boolean = true,
        dismissOnboarding: Boolean = true
    ) {
        val intent = Intent().apply {
            component = ComponentName(E2eFixtureData.APP_PACKAGE, E2eFixtureData.LAUNCHER_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (clearTask) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        }
        context.startActivity(intent)
        E2eDeviceHelper.waitForPackage(E2eFixtureData.APP_PACKAGE, E2eDeviceHelper.DEFAULT_TIMEOUT_MS)
        E2eDeviceHelper.device.waitForIdle()
        if (dismissOnboarding) {
            dismissOnboardingIfPresent()
        }
    }

    fun dismissOnboardingIfPresent(
        useEnterStuff: Boolean = true,
        timeoutMs: Long = 2_500L
    ): Boolean {
        val device = E2eDeviceHelper.device
        val hasOnboarding = E2eDeviceHelper.findText("Welcome to Stuff", timeoutMs) != null
        if (!hasOnboarding) return false

        // Onboarding has a single exit now: the floating Enter Stuff button.
        val buttonText = if (useEnterStuff) "Enter Stuff" else "Enter Stuff"
        val clicked = E2eDeviceHelper.clickText(buttonText, 2_000L)
        if (clicked) {
            device.wait(Until.gone(By.text("Welcome to Stuff")), 3_000L)
            device.waitForIdle()
        }
        return clicked
    }

    fun openFolder(folderName: String, timeoutMs: Long = 5_000L): Boolean {
        val device = E2eDeviceHelper.device
        if (isAppDrawerOpen()) {
            E2eDeviceHelper.pressBack()
            device.wait(Until.gone(By.desc("Sort Apps A-Z")), 2_000L)
        }
        val clicked = E2eDeviceHelper.clickText(folderName, timeoutMs)
        if (!clicked) return false
        val dialogOpened = device.wait(Until.hasObject(By.text("Rename")), 2_500L) ?: false ||
            device.wait(Until.hasObject(By.text("+ Add")), 1_000L) ?: false
        return dialogOpened
    }

    fun launchMiniAppFromFolder(folderName: String, appLabel: String): Boolean {
        if (!openFolder(folderName)) return false
        val device = E2eDeviceHelper.device
        // Match exact By.text(appLabel) inside FolderDialog; never By.desc which can match covered Dock icons.
        var appNode = device.wait(Until.findObject(By.text(appLabel)), 2_000L)
        if (appNode == null) {
            val size = E2eDeviceHelper.screenSize()
            repeat(2) {
                if (appNode == null) {
                    device.swipe(
                        size.x / 2,
                        (size.y * 0.62f).toInt(),
                        size.x / 2,
                        (size.y * 0.38f).toInt(),
                        10
                    )
                    device.waitForIdle()
                    appNode = device.wait(Until.findObject(By.text(appLabel)), 1_000L)
                }
            }
        }
        val target = appNode ?: return false
        target.click()
        device.waitForIdle()
        return true
    }

    fun openAppDrawer(timeoutMs: Long = 5_000L): Boolean {
        if (isAppDrawerOpen()) return true
        val device = E2eDeviceHelper.device
        val size = E2eDeviceHelper.screenSize()
        val startX = size.x / 2
        val startY = (size.y * 0.72f).toInt()
        val endY = (size.y * 0.20f).toInt()
        val perAttemptWait = (timeoutMs / 2L).coerceAtLeast(1_500L)

        repeat(3) {
            device.swipe(startX, startY, startX, endY, 12)
            device.waitForIdle()
            val opened = (device.wait(Until.hasObject(By.desc("Sort Apps A-Z")), perAttemptWait) ?: false) ||
                (device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 500L) ?: false)
            if (opened) return true
        }
        return isAppDrawerOpen()
    }

    fun searchInAppDrawer(query: String): Boolean {
        if (!openAppDrawer()) return false
        val device = E2eDeviceHelper.device
        device.findObject(By.desc("Clear search"))?.let {
            it.click()
            device.waitForIdle()
        }
        val searchField = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 2_500L)
            ?: E2eDeviceHelper.findText("Search", 1_500L)
            ?: return false
        searchField.click()
        device.waitForIdle()
        searchField.text = query
        // Allow LauncherViewModel 100ms debounce to settle.
        Thread.sleep(250L)
        device.waitForIdle()
        return true
    }

    fun launchMiniAppViaDrawerSearch(appLabel: String): Boolean {
        if (!searchInAppDrawer(appLabel)) return false
        val device = E2eDeviceHelper.device
        // Wait for "Apps" section header and click exact By.text(appLabel) (never textContains,
        // which would hit "Search web for \"<appLabel>\"").
        device.wait(Until.hasObject(By.text("Apps")), 2_500L)
        val appNode = device.wait(Until.findObject(By.text(appLabel)), 2_500L) ?: return false
        appNode.click()
        device.waitForIdle()
        return true
    }

    fun launchMiniApp(appLabel: String, preferredFolder: String? = null): Boolean {
        if (preferredFolder != null && launchMiniAppFromFolder(preferredFolder, appLabel)) {
            return true
        }
        return launchMiniAppViaDrawerSearch(appLabel)
    }

    fun tapSortAppsAZ(): Boolean {
        if (!openAppDrawer()) return false
        val device = E2eDeviceHelper.device
        device.findObject(By.desc("Clear search"))?.let {
            it.click()
            device.waitForIdle()
        }
        return E2eDeviceHelper.clickContentDesc("Sort Apps A-Z", 2_500L)
    }

    fun findInAppDrawer(appLabel: String, maxSwipes: Int = 5): UiObject2? {
        if (!openAppDrawer()) return null
        val device = E2eDeviceHelper.device
        device.findObject(By.text(appLabel))?.let { return it }
        val size = E2eDeviceHelper.screenSize()
        repeat(maxSwipes) {
            device.swipe(
                size.x / 2,
                (size.y * 0.78f).toInt(),
                size.x / 2,
                (size.y * 0.30f).toInt(),
                12
            )
            device.waitForIdle()
            device.findObject(By.text(appLabel))?.let { return it }
        }
        return null
    }

    private fun isAppDrawerOpen(): Boolean {
        val device = E2eDeviceHelper.device
        return device.hasObject(By.desc("Sort Apps A-Z")) ||
            device.hasObject(By.clazz("android.widget.EditText"))
    }
}
