package com.yilai.stuff.e2e.support

import android.content.Context
import android.graphics.Point
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

object E2eDeviceHelper {

    const val DEFAULT_TIMEOUT_MS = 5_000L

    val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    val appContext: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    fun waitForPackage(
        packageName: String = E2eFixtureData.APP_PACKAGE,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): Boolean = device.wait(Until.hasObject(By.pkg(packageName).depth(0)), timeoutMs) ?: false

    fun findText(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? =
        device.wait(Until.findObject(By.text(text)), timeoutMs)

    fun findTextContains(substring: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? =
        device.wait(Until.findObject(By.textContains(substring)), timeoutMs)

    fun findByContentDesc(desc: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? =
        device.wait(Until.findObject(By.desc(desc)), timeoutMs)

    fun findByRes(resId: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? =
        device.wait(Until.findObject(By.res(resId)), timeoutMs)

    fun clickText(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        val node = findText(text, timeoutMs) ?: return false
        node.click()
        device.waitForIdle()
        return true
    }

    fun clickTextContains(substring: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        val node = findTextContains(substring, timeoutMs) ?: return false
        node.click()
        device.waitForIdle()
        return true
    }

    fun clickContentDesc(desc: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        val node = findByContentDesc(desc, timeoutMs) ?: return false
        node.click()
        device.waitForIdle()
        return true
    }

    fun requireText(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2 {
        return findText(text, timeoutMs) ?: throw AssertionError(
            "Expected UI text '$text' within ${timeoutMs}ms, but it was not found.\n" +
                "Hierarchy snippet:\n${dumpWindowHierarchy().take(3_000)}"
        )
    }

    fun pressHome() {
        device.pressHome()
        device.waitForIdle()
    }

    fun pressBack() {
        device.pressBack()
        device.waitForIdle()
    }

    fun rotateLandscape() {
        device.setOrientationLeft()
        val deadline = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline && device.displayWidth <= device.displayHeight) {
            Thread.sleep(100L)
        }
        device.waitForIdle()
    }

    fun rotatePortrait() {
        device.setOrientationNatural()
        val deadline = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline && device.displayHeight < device.displayWidth) {
            Thread.sleep(100L)
        }
        device.waitForIdle()
    }

    fun restoreNaturalOrientation() {
        runCatching {
            device.setOrientationNatural()
            device.unfreezeRotation()
            device.waitForIdle()
        }
    }

    fun screenSize(): Point = Point(device.displayWidth, device.displayHeight)

    fun dumpWindowHierarchy(): String {
        return runCatching {
            val baos = ByteArrayOutputStream()
            device.dumpWindowHierarchy(baos)
            baos.toString(StandardCharsets.UTF_8.name())
        }.getOrElse { e -> "<dumpWindowHierarchy failed: ${e.message}>" }
    }
}
