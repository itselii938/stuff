package com.yilai.stuff.e2e.support

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.util.regex.Pattern

object PermissionDialogHelper {

    private val OS_PERMISSION_PKG_PATTERN: Pattern =
        Pattern.compile("com\\.(google\\.)?android\\.permissioncontroller")
    private val STUFF_TITLE_ANY_PATTERN: Pattern =
        Pattern.compile("^Allow .+ to use .+\\?$")
    private val GRANT_CTA_PATTERN: Pattern =
        Pattern.compile(
            "^(Grant Permissions|Grant Camera Permission|Grant.*Permission.*|Grant|Allow Access|Open Settings)$",
            Pattern.CASE_INSENSITIVE
        )
    private val OS_ALLOW_TEXT_PATTERN: Pattern =
        Pattern.compile("^(While using the app|Only this time|Allow all|Allow|ALLOW)$")
    private val OS_ONE_TIME_TEXT_PATTERN: Pattern =
        Pattern.compile("^(Only this time|Allow)$")
    private val OS_DENY_TEXT_PATTERN: Pattern =
        Pattern.compile("^(Don't allow|Don\u2019t allow|Deny|DENY)$")
    private val ROLE_DIALOG_PATTERN: Pattern =
        Pattern.compile(".*(default SMS|Set as default).*", Pattern.CASE_INSENSITIVE)
    private val ROLE_ACCEPT_PATTERN: Pattern =
        Pattern.compile("^(Set as default|OK|Allow)$", Pattern.CASE_INSENSITIVE)
    private val ROLE_CANCEL_PATTERN: Pattern =
        Pattern.compile("^(Cancel|Don't set|Don\u2019t set|Skip)$", Pattern.CASE_INSENSITIVE)
    private val ISOLATION_SUBTITLE_PATTERN: Pattern =
        Pattern.compile("^(Shared main process|Isolated \\(:iso_.*\\))$")

    private val OS_ALLOW_RES_IDS = listOf(
        "com.android.permissioncontroller:id/permission_allow_foreground_only_button",
        "com.android.permissioncontroller:id/permission_allow_button",
        "com.android.permissioncontroller:id/permission_allow_all_button",
        "com.android.permissioncontroller:id/permission_allow_one_time_button"
    )
    private val OS_ONE_TIME_RES_IDS = listOf(
        "com.android.permissioncontroller:id/permission_allow_one_time_button",
        "com.android.permissioncontroller:id/permission_allow_button"
    )
    private val OS_DENY_RES_IDS = listOf(
        "com.android.permissioncontroller:id/permission_deny_button",
        "com.android.permissioncontroller:id/permission_deny_and_dont_ask_again_button"
    )

    private fun stuffTitlePattern(appName: String): Pattern =
        Pattern.compile("^Allow ${Pattern.quote(appName)} to use .+\\?$")

    fun dismissOnboardingIfPresent(device: UiDevice, timeoutMs: Long = 3_000L): Boolean {
        val welcome = device.wait(Until.findObject(By.text("Welcome to Stuff")), timeoutMs)
            ?: return false
        if (welcome.text == "Welcome to Stuff") {
            val btn = device.findObject(By.text("Enter Stuff"))
                ?: device.findObject(By.text("Enter Stuff Beta"))
                ?: return false
            btn.click()
            device.wait(Until.gone(By.text("Welcome to Stuff")), 3_000L)
            device.waitForIdle()
            return true
        }
        return false
    }

    fun isStuffDialogShowing(device: UiDevice, appDisplayName: String? = null): Boolean {
        val pattern = if (appDisplayName != null) {
            stuffTitlePattern(appDisplayName)
        } else {
            STUFF_TITLE_ANY_PATTERN
        }
        return device.hasObject(By.text(pattern)) &&
            device.hasObject(By.text("Allow")) &&
            device.hasObject(By.text("Deny"))
    }

    fun waitForStuffDialog(
        device: UiDevice,
        appDisplayName: String? = null,
        timeoutMs: Long = 5_000L
    ): UiObject2 {
        val pattern = if (appDisplayName != null) {
            stuffTitlePattern(appDisplayName)
        } else {
            STUFF_TITLE_ANY_PATTERN
        }
        val title = device.wait(Until.findObject(By.text(pattern)), timeoutMs)
        assertNotNull(
            "Expected Stuff internal permission dialog (${pattern.pattern()}) within ${timeoutMs}ms",
            title
        )
        assertNotNull("Expected 'Allow' button on Stuff dialog", device.findObject(By.text("Allow")))
        assertNotNull("Expected 'Once' button on Stuff dialog", device.findObject(By.text("Once")))
        assertNotNull("Expected 'Deny' button on Stuff dialog", device.findObject(By.text("Deny")))
        return title!!
    }

    fun clickStuffAllow(device: UiDevice, timeoutMs: Long = 5_000L) {
        waitForStuffDialog(device, null, timeoutMs)
        val allowBtn = device.findObject(By.text("Allow"))
        assertNotNull("Stuff dialog 'Allow' button missing", allowBtn)
        allowBtn!!.click()
        assertTrue(
            "Stuff permission dialog did not dismiss after clicking 'Allow'",
            device.wait(Until.gone(By.text(STUFF_TITLE_ANY_PATTERN)), timeoutMs)
        )
        device.waitForIdle()
    }

    fun clickStuffOnce(device: UiDevice, timeoutMs: Long = 5_000L) {
        waitForStuffDialog(device, null, timeoutMs)
        val onceBtn = device.findObject(By.text("Once"))
        assertNotNull("Stuff dialog 'Once' button missing", onceBtn)
        onceBtn!!.click()
        assertTrue(
            "Stuff permission dialog did not dismiss after clicking 'Once'",
            device.wait(Until.gone(By.text(STUFF_TITLE_ANY_PATTERN)), timeoutMs)
        )
        device.waitForIdle()
    }

    fun clickStuffDeny(device: UiDevice, timeoutMs: Long = 5_000L) {
        waitForStuffDialog(device, null, timeoutMs)
        val denyBtn = device.findObject(By.text("Deny"))
        assertNotNull("Stuff dialog 'Deny' button missing", denyBtn)
        denyBtn!!.click()
        assertTrue(
            "Stuff permission dialog did not dismiss after clicking 'Deny'",
            device.wait(Until.gone(By.text(STUFF_TITLE_ANY_PATTERN)), timeoutMs)
        )
        device.waitForIdle()
    }

    fun dismissStuffDialogWithBack(device: UiDevice, timeoutMs: Long = 5_000L) {
        waitForStuffDialog(device, null, timeoutMs)
        device.pressBack()
        assertTrue(
            "Stuff permission dialog did not dismiss on Back press",
            device.wait(Until.gone(By.text(STUFF_TITLE_ANY_PATTERN)), timeoutMs)
        )
        device.waitForIdle()
    }

    fun waitForOsPermissionDialog(device: UiDevice, timeoutMs: Long = 4_000L): Boolean {
        val pkgShown = device.wait(Until.hasObject(By.pkg(OS_PERMISSION_PKG_PATTERN)), timeoutMs) ?: false
        if (pkgShown) return true
        return OS_ALLOW_RES_IDS.any { device.hasObject(By.res(it)) } ||
            device.hasObject(By.res(OS_DENY_RES_IDS.first()))
    }

    fun grantOsPermissionDialogIfShown(
        device: UiDevice,
        timeoutMs: Long = 2_500L,
        oneTime: Boolean = false
    ): Boolean {
        var clickedAny = false
        val resIds = if (oneTime) OS_ONE_TIME_RES_IDS else OS_ALLOW_RES_IDS
        val textPattern = if (oneTime) OS_ONE_TIME_TEXT_PATTERN else OS_ALLOW_TEXT_PATTERN

        repeat(4) { attempt ->
            val waitMs = if (attempt == 0) timeoutMs else 800L
            if (!waitForOsPermissionDialog(device, waitMs)) {
                return clickedAny
            }
            val button = resIds.firstNotNullOfOrNull { device.findObject(By.res(it)) }
                ?: device.findObject(By.pkg(OS_PERMISSION_PKG_PATTERN).text(textPattern))
                ?: device.findObject(By.text(textPattern))
                ?: return clickedAny
            button.click()
            clickedAny = true
            device.waitForIdle()
        }
        return clickedAny
    }

    fun denyOsPermissionDialogIfShown(device: UiDevice, timeoutMs: Long = 2_500L): Boolean {
        var clickedAny = false
        repeat(4) { attempt ->
            val waitMs = if (attempt == 0) timeoutMs else 800L
            if (!waitForOsPermissionDialog(device, waitMs)) {
                return clickedAny
            }
            val button = OS_DENY_RES_IDS.firstNotNullOfOrNull { device.findObject(By.res(it)) }
                ?: device.findObject(By.pkg(OS_PERMISSION_PKG_PATTERN).text(OS_DENY_TEXT_PATTERN))
                ?: device.findObject(By.text(OS_DENY_TEXT_PATTERN))
                ?: return clickedAny
            button.click()
            clickedAny = true
            device.waitForIdle()
        }
        return clickedAny
    }

    fun waitForRoleChooserDialog(device: UiDevice, timeoutMs: Long = 4_000L): Boolean {
        val hasController = device.wait(Until.hasObject(By.pkg(OS_PERMISSION_PKG_PATTERN)), timeoutMs) ?: false
        if (!hasController) return false
        return device.hasObject(By.text(ROLE_DIALOG_PATTERN))
    }

    fun acceptDefaultSmsRoleDialogIfShown(device: UiDevice, timeoutMs: Long = 4_000L): Boolean {
        if (!waitForRoleChooserDialog(device, timeoutMs)) return false
        val candidate = device.findObject(By.text("Stuff"))
            ?: device.findObject(By.text(E2eFixtureData.NAME_SMS))
        if (candidate != null && candidate.isClickable) {
            candidate.click()
            device.waitForIdle()
        }
        val confirmBtn = device.findObject(By.text(ROLE_ACCEPT_PATTERN)) ?: return false
        confirmBtn.click()
        device.waitForIdle()
        return true
    }

    fun cancelDefaultSmsRoleDialogIfShown(device: UiDevice, timeoutMs: Long = 4_000L): Boolean {
        if (!waitForRoleChooserDialog(device, timeoutMs)) return false
        val cancelBtn = device.findObject(By.text(ROLE_CANCEL_PATTERN))
        if (cancelBtn != null) {
            cancelBtn.click()
        } else {
            device.pressBack()
        }
        device.waitForIdle()
        return true
    }

    fun findGrantOrRationaleButton(device: UiDevice, timeoutMs: Long = 3_000L): UiObject2? =
        device.wait(Until.findObject(By.text(GRANT_CTA_PATTERN)), timeoutMs)

    fun openHubSettings(context: Context, device: UiDevice, timeoutMs: Long = 5_000L) {
        val intent = Intent().apply {
            component = ComponentName(context.packageName, E2eFixtureData.SETTINGS_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(intent)
        val settingsHeader = device.wait(Until.findObject(By.text(E2eFixtureData.NAME_SETTINGS)), timeoutMs)
        assertNotNull("StuffHubSettingsScreen did not open within ${timeoutMs}ms", settingsHeader)
        device.waitForIdle()
    }

    fun scrollToMiniAppPermissionsSection(device: UiDevice) {
        val scrollable = UiScrollable(UiSelector().scrollable(true))
        if (scrollable.exists()) {
            runCatching {
                scrollable.scrollIntoView(UiSelector().text("Mini-App Permissions"))
            }
            if (!device.hasObject(By.text("Mini-App Permissions"))) {
                val size = E2eDeviceHelper.screenSize()
                repeat(4) {
                    if (!device.hasObject(By.text("Mini-App Permissions"))) {
                        device.swipe(
                            size.x / 2,
                            (size.y * 0.78f).toInt(),
                            size.x / 2,
                            (size.y * 0.28f).toInt(),
                            12
                        )
                        device.waitForIdle()
                    }
                }
            }
        }
        device.waitForIdle()
    }

    fun expandPermissionAppCard(
        device: UiDevice,
        appDisplayName: String,
        timeoutMs: Long = 5_000L
    ) {
        scrollToMiniAppPermissionsSection(device)
        val deadline = System.currentTimeMillis() + timeoutMs
        val size = E2eDeviceHelper.screenSize()

        var targetCard: UiObject2? = findPermissionCardCandidate(device, appDisplayName)
        var steps = 0
        while (targetCard == null && steps < 8 && System.currentTimeMillis() < deadline) {
            device.swipe(
                size.x / 2,
                (size.y * 0.78f).toInt(),
                size.x / 2,
                (size.y * 0.34f).toInt(),
                12
            )
            device.waitForIdle()
            steps++
            targetCard = findPermissionCardCandidate(device, appDisplayName)
        }
        assertNotNull(
            "Could not find Mini-App Permissions card for '$appDisplayName'",
            targetCard
        )
        targetCard!!.click()
        device.waitForIdle()
    }

    fun selectPermissionChip(
        device: UiDevice,
        chipLabel: String,
        groupLabel: String? = null,
        timeoutMs: Long = 4_000L
    ) {
        if (groupLabel != null) {
            var groupNode = device.wait(Until.findObject(By.text(groupLabel)), timeoutMs)
            if (groupNode == null) {
                val size = E2eDeviceHelper.screenSize()
                repeat(3) {
                    if (groupNode == null) {
                        device.swipe(
                            size.x / 2,
                            (size.y * 0.75f).toInt(),
                            size.x / 2,
                            (size.y * 0.40f).toInt(),
                            12
                        )
                        device.waitForIdle()
                        groupNode = device.findObject(By.text(groupLabel))
                    }
                }
            }
            assertNotNull("Permission group label '$groupLabel' not found", groupNode)
            val groupTop = groupNode!!.visibleBounds.top

            var chips = device.findObjects(By.text(chipLabel))
                .filter { it.visibleBounds.top >= groupTop }
            if (chips.isEmpty()) {
                val size = E2eDeviceHelper.screenSize()
                device.swipe(
                    size.x / 2,
                    (size.y * 0.70f).toInt(),
                    size.x / 2,
                    (size.y * 0.45f).toInt(),
                    10
                )
                device.waitForIdle()
                val refreshedGroupTop = device.findObject(By.text(groupLabel))?.visibleBounds?.top ?: 0
                chips = device.findObjects(By.text(chipLabel))
                    .filter { it.visibleBounds.top >= refreshedGroupTop }
            }
            val chip = chips.minByOrNull { it.visibleBounds.top }
            assertNotNull("Permission chip '$chipLabel' under group '$groupLabel' not found", chip)
            chip!!.click()
            device.waitForIdle()
            return
        }

        val chip = device.wait(Until.findObject(By.text(chipLabel)), timeoutMs)
        assertNotNull("Permission chip '$chipLabel' not found", chip)
        chip!!.click()
        device.waitForIdle()
    }

    private fun findPermissionCardCandidate(device: UiDevice, appDisplayName: String): UiObject2? {
        val headerBottom = device.findObject(By.text("Mini-App Permissions"))?.visibleBounds?.bottom
        val candidates = device.findObjects(By.text(appDisplayName))
        return candidates.firstOrNull { candidate ->
            if (headerBottom != null && candidate.visibleBounds.top < headerBottom) {
                return@firstOrNull false
            }
            !hasSiblingIsolationSubtitle(candidate)
        }
    }

    private fun hasSiblingIsolationSubtitle(node: UiObject2): Boolean {
        val parent = node.parent
        val grandParent = parent?.parent
        val parentHasIso = parent?.hasObject(By.text(ISOLATION_SUBTITLE_PATTERN)) == true
        val grandParentHasIso = grandParent?.hasObject(By.text(ISOLATION_SUBTITLE_PATTERN)) == true
        return parentHasIso || grandParentHasIso
    }
}
