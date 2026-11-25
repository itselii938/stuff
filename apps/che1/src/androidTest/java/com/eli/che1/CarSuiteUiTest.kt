package com.eli.che1

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eli.che1.location.LocationFetchResult
import com.eli.che1.location.ParkingLocationProvider
import com.eli.che1.obd.ObdAvailability
import com.eli.che1.obd.ObdDeviceCandidate
import com.eli.che1.obd.ObdTransportFactory
import com.eli.che1.shared.CarSuiteRepository
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.SimulatedObdTransport
import com.eli.che1.ui.Che1TestTags
import com.eli.che1.ui.theme.Che1Theme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CarSuiteUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class StubLocationProvider : ParkingLocationProvider {
        override suspend fun fetchCurrentLocation(allowSessionOnce: Boolean): LocationFetchResult =
            LocationFetchResult.Success(-36.8485, 174.7633, 5.0f)
    }

    private class StubObdTransportFactory(
        var availability: ObdAvailability = ObdAvailability.BluetoothDisabled
    ) : ObdTransportFactory {
        override fun checkAvailability(allowSessionOnce: Boolean): ObdAvailability = availability
        override fun bondedDevices(allowSessionOnce: Boolean): List<ObdDeviceCandidate> = emptyList()
        override fun scanDevices(allowSessionOnce: Boolean): Flow<ObdDeviceCandidate> = emptyFlow()
        override fun createTransport(candidate: ObdDeviceCandidate): Result<ObdTransport> =
            Result.failure(IllegalStateException("No hardware in test"))

        override fun createDemoTransport(): ObdTransport = SimulatedObdTransport()
    }

    @Test
    fun parkingManualSaveAndClear_obdDemoAndRealErrorSeparation_andTripsCrud() {
        val stateFile = File(tempFolder.root, "ui_state.json")
        val repo = CarSuiteRepository(stateFile)
        val obdFactory = StubObdTransportFactory(availability = ObdAvailability.BluetoothDisabled)
        val vm = CarSuiteViewModel(
            store = repo,
            obdTransportFactory = obdFactory,
            parkingLocationProvider = StubLocationProvider()
        )

        composeRule.setContent {
            Che1Theme(dynamicColor = false) {
                CarSuiteRoot(viewModel = vm)
            }
        }

        // 1. Parking: manual save -> active card + timer -> clear
        composeRule.onNodeWithTag(Che1TestTags.PARKING_FLOOR_INPUT).performTextInput("Level B2")
        composeRule.onNodeWithTag(Che1TestTags.PARKING_MANUAL_TOGGLE).performClick()
        composeRule.onNodeWithTag(Che1TestTags.PARKING_SAVE_MANUAL_BTN).performClick()
        composeRule.onNodeWithTag(Che1TestTags.PARKING_ACTIVE_CARD).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.PARKING_TIMER_TEXT).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.PARKING_CLEAR_BTN).performClick()
        composeRule.onNodeWithText("No Active Parking Spot").assertIsDisplayed()

        // 2. OBD-II: real BT disabled error NEVER shows DEMO / SIMULATED
        composeRule.onNodeWithTag(Che1TestTags.TAB_OBD).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(Che1TestTags.OBD_DEMO_BADGE).assertDoesNotExist()

        // Explicitly start Demo Mode -> badge + live gauges + DTC read/clear dialog
        composeRule.onNodeWithTag(Che1TestTags.OBD_DEMO_BTN).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("DEMO / SIMULATED").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(Che1TestTags.OBD_DEMO_BADGE).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.OBD_GAUGE_RPM).assertIsDisplayed()

        composeRule.onNodeWithTag(Che1TestTags.OBD_READ_DTCS_BTN).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("P0300", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(Che1TestTags.OBD_CLEAR_DTCS_BTN).performClick()
        composeRule.onNodeWithTag(Che1TestTags.OBD_CLEAR_CONFIRM_BTN).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("No active fault codes stored.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(Che1TestTags.OBD_DTC_EMPTY).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.OBD_DISCONNECT_BTN).performClick()

        // 3. Trips & EV: add trip + verify persisted in repository
        composeRule.onNodeWithTag(Che1TestTags.TAB_TRIPS_EV).performClick()
        composeRule.onNodeWithTag(Che1TestTags.TRIPS_ADD_BTN).performClick()
        composeRule.onNodeWithText("Trip Title").performTextInput("Evening Run")
        composeRule.onNodeWithText("Distance (km)").performTextInput("42.5")
        composeRule.onNodeWithTag(Che1TestTags.DIALOG_SAVE_BTN).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            repo.load().trips.isNotEmpty()
        }
        val persisted = CarSuiteRepository(stateFile).load()
        assertEquals(1, persisted.trips.size)
        assertEquals("Evening Run", persisted.trips.first().title)
        assertTrue(persisted.trips.first().distanceKm == 42.5)
    }
}
