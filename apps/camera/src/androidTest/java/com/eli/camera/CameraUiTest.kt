package com.eli.camera

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lensSwitcherPills_showsUnavailableFeedbackForUnsupported06xAndSwitches1x2x() {
        val a16Back = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f
        )
        val options = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, a16Back, listOf(a16Back))
        var activePreset by mutableStateOf<LensPreset?>(LensPreset.WIDE_1X)
        var lastFeedback by mutableStateOf<String?>(null)

        composeRule.setContent {
            MaterialTheme {
                LensSwitcherPills(
                    options = options,
                    activePreset = activePreset,
                    onSelectPreset = { opt ->
                        val res = CameraPolicy.resolvePresetSelection(
                            requestedPreset = opt.preset,
                            currentPreset = activePreset ?: LensPreset.WIDE_1X,
                            currentLensTarget = LensTarget.DefaultBack,
                            currentZoomRatio = 1.0f,
                            facing = LensFacing.BACK,
                            defaultCamera = a16Back,
                            candidates = listOf(a16Back)
                        )
                        if (res.applied) {
                            activePreset = res.selectedPreset
                        } else {
                            lastFeedback = res.feedbackMessage
                        }
                    }
                )
            }
        }

        composeRule.onNodeWithText("0.6x").assertIsDisplayed()
        composeRule.onNodeWithText("1x").assertIsDisplayed()
        composeRule.onNodeWithText("2x").assertIsDisplayed()
        composeRule.onNodeWithTag("lens_pill_WIDE_1X").assertIsSelected()

        // Tapping unsupported 0.6x must NOT select 0.6x and must emit feedback cleanly
        composeRule.onNodeWithTag("lens_pill_ULTRA_WIDE").performClick()
        composeRule.waitForIdle()
        assertEquals(LensPreset.WIDE_1X, activePreset)
        assertTrue(!lastFeedback.isNullOrBlank())

        // Tapping 2x selects 2x
        composeRule.onNodeWithTag("lens_pill_ZOOM_2X").performClick()
        composeRule.waitForIdle()
        assertEquals(LensPreset.ZOOM_2X, activePreset)
        composeRule.onNodeWithTag("lens_pill_ZOOM_2X").assertIsSelected()
        composeRule.onNodeWithTag("lens_pill_WIDE_1X").assertIsNotSelected()
    }

    @Test
    fun extensionSelectorBar_showsActiveModeAndVideoModeFallback() {
        var cameraMode by mutableStateOf(CameraMode.PHOTO)
        var requested by mutableStateOf(CameraExtensionOption.AUTO)
        val supported = setOf(CameraExtensionOption.AUTO, CameraExtensionOption.HDR)

        composeRule.setContent {
            MaterialTheme {
                val res = CameraPolicy.resolveExtension(requested, cameraMode, supported)
                ExtensionSelectorBar(
                    requestedOption = requested,
                    resolution = res,
                    supportedOptions = supported,
                    cameraMode = cameraMode,
                    onSelectOption = { requested = it }
                )
            }
        }

        composeRule.onNodeWithText("Ext: Auto").assertIsDisplayed()
        composeRule.onNodeWithTag("ext_chip_AUTO").assertIsSelected()

        // Tap HDR -> switches active extension to HDR
        composeRule.onNodeWithTag("ext_chip_HDR").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ext: HDR").assertIsDisplayed()

        // Tap unsupported NIGHT -> falls back gracefully to Standard
        composeRule.onNodeWithTag("ext_chip_NIGHT").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Night N/A • Standard").assertIsDisplayed()
        composeRule.onNodeWithTag("ext_chip_OFF").assertIsSelected()

        // Switch to VIDEO mode while user prefers AUTO -> forces Off (Video)
        requested = CameraExtensionOption.AUTO
        cameraMode = CameraMode.VIDEO
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ext: Off (Video)").assertIsDisplayed()
        composeRule.onNodeWithTag("ext_chip_OFF").assertIsSelected()
    }

    @Test
    fun permissionRationale_rendersRequestAndOpenSettingsActions() {
        var requestedCount = 0
        var settingsCount = 0
        var eval by mutableStateOf(
            CameraPolicy.evaluateCameraPermissionState(
                hasCameraAccess = false,
                isOsGranted = false,
                shouldShowRationale = true,
                isStuffDenied = false,
                hasAttemptedOsRequest = true
            )
        )

        composeRule.setContent {
            MaterialTheme {
                PermissionRationale(
                    evaluation = eval,
                    onRequestPermission = { requestedCount++ },
                    onOpenSettings = { settingsCount++ }
                )
            }
        }

        composeRule.onNodeWithText("Grant Camera Permission").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_primary_button").performClick()
        assertEquals(1, requestedCount)

        // Transition to OS permanent denial -> Open Settings primary + Retry secondary
        eval = CameraPolicy.evaluateCameraPermissionState(
            hasCameraAccess = false,
            isOsGranted = false,
            shouldShowRationale = false,
            isStuffDenied = false,
            hasAttemptedOsRequest = true
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Open Settings").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_primary_button").performClick()
        composeRule.onNodeWithTag("permission_retry_button").performClick()
        assertEquals(1, settingsCount)
        assertEquals(2, requestedCount)
    }

    @Test
    fun micStatusPill_showsMutedAndAudioOnStates() {
        var hasMic by mutableStateOf(false)
        var clicked = 0

        composeRule.setContent {
            MaterialTheme {
                MicStatusPill(
                    hasMicAccess = hasMic,
                    enabled = true,
                    onClick = { clicked++ }
                )
            }
        }

        composeRule.onNodeWithText("Muted • Tap to enable mic").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_status_pill").performClick()
        assertEquals(1, clicked)

        hasMic = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Audio On").assertIsDisplayed()
    }
}
