package com.eli.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionGroup
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Modifier

@RunWith(AndroidJUnit4::class)
class CameraActivityTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @get:Rule
    val cameraPermissionRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.UNSET
        )
        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.MICROPHONE,
            InternalPermissionDecision.UNSET
        )
    }

    @After
    fun tearDown() {
        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.UNSET
        )
        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.MICROPHONE,
            InternalPermissionDecision.UNSET
        )
    }

    @Test
    fun mainActivity_remainsOpenClassForHostIsolationSubclassing() {
        assertFalse(Modifier.isFinal(MainActivity::class.java.modifiers))
    }

    @Test
    fun launchWithoutStuffCameraAllow_showsPermissionRationaleSafely() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Camera Access").assertIsDisplayed()
            composeRule.onNodeWithTag("permission_primary_button").assertIsDisplayed()
        }
    }

    @Test
    fun launchWithCameraGrantedAndMicDenied_entersPhotoCameraOnDefault1x() {
        val hasCameraHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        assumeTrue("Device lacks camera hardware", hasCameraHardware)

        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.CAMERA,
            InternalPermissionDecision.ALLOW
        )
        StuffHubPrefs.setPermissionDecision(
            context,
            "camera",
            StuffPermissionGroup.MICROPHONE,
            InternalPermissionDecision.DENY
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("lens_switcher_row").assertIsDisplayed()
            composeRule.onNodeWithTag("lens_pill_WIDE_1X").assertIsSelected()
            composeRule.onNodeWithTag("extension_selector_bar").assertIsDisplayed()
            scenario.onActivity { activity ->
                assertTrue(!activity.isFinishing)
            }
        }
    }
}
