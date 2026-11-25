package com.eli.che1.shared

import androidx.car.app.CarContext
import androidx.car.app.OnDoneCallback
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MyCarAppScreenTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val noOpCallback = object : OnDoneCallback {}

    @Test
    fun dashboard_rendersEmptyStateAndQuickSaveParkingWithoutGps() {
        val testCarContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        val repo = CarSuiteRepository(File(tempFolder.root, "state.json"))
        val screen = MyCarAppScreen(
            carContext = testCarContext,
            repository = repo,
            clock = { 1_700_000_000_000L },
            locationProvider = { null }
        )

        val controller = ScreenController(screen)
        controller.moveToState(Lifecycle.State.STARTED)

        val template = controller.templatesReturned.last() as ListTemplate
        assertEquals("车 • Car Suite", template.title?.toString())
        val rows = template.singleList!!.items.filterIsInstance<Row>()
        assertEquals(5, rows.size)
        assertTrue(rows[0].title.toString().contains("No live telemetry"))
        assertTrue(rows[2].title.toString().contains("No active spot"))

        // Click "Save Parking Spot" (index 3)
        rows[3].onClickDelegate!!.sendClick(noOpCallback)
        val savedSpot = repo.load().parkingSpot
        assertNotNull(savedSpot)
        assertEquals("Quick Spot (Auto)", savedSpot!!.floorOrZone)
    }

    @Test
    fun dashboard_rendersPopulatedState_navigatesGeoIntent_andDrillsDownToParkingPane() {
        val testCarContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        val repo = CarSuiteRepository(File(tempFolder.root, "state.json"))
        val baseTime = 1_700_000_000_000L
        repo.saveParkingSpot(
            ParkingSpot(
                latitude = -36.8485,
                longitude = 174.7633,
                hasValidCoordinates = true,
                floorOrZone = "Level B1",
                note = "Bay 42",
                savedAtEpochMs = baseTime - 125_000L
            )
        )
        repo.updateObdSnapshot(
            ObdSnapshot(
                rpm = 1600,
                speedKmh = 48,
                coolantTempC = 86,
                batteryVoltage = 14.0,
                deviceName = "ELM327 BT",
                isSimulated = false,
                updatedAtEpochMs = baseTime
            )
        )
        repo.updateDtcs(
            listOf(DtcCode("P0420", DtcCategory.POWERTRAIN, "Catalyst Efficiency"))
        )

        val screen = MyCarAppScreen(
            carContext = testCarContext,
            repository = repo,
            clock = { baseTime },
            locationProvider = { -36.8485 to 174.7633 }
        )
        val controller = ScreenController(screen)
        controller.moveToState(Lifecycle.State.STARTED)

        val dashboard = controller.templatesReturned.last() as ListTemplate
        val rows = dashboard.singleList!!.items.filterIsInstance<Row>()
        assertTrue(rows[0].title.toString().contains("1600 RPM"))
        assertTrue(rows[0].texts.first().toString().contains("P0420"))
        assertTrue(rows[2].title.toString().contains("Level B1"))
        assertTrue(rows[2].title.toString().contains("02:05"))

        // Click "Navigate to Parked Car" (index 4)
        rows[4].onClickDelegate!!.sendClick(noOpCallback)
        val intents = testCarContext.startCarAppIntents
        assertEquals(1, intents.size)
        assertEquals(CarContext.ACTION_NAVIGATE, intents.first().action)
        assertTrue(intents.first().dataString!!.startsWith("geo:-36.8485,174.7633"))

        // Click "Saved Parking Spot" (index 2) to push ParkingDetailScreen
        rows[2].onClickDelegate!!.sendClick(noOpCallback)
        val screenManager = testCarContext.getCarService(TestScreenManager::class.java)
        val pushed = screenManager.screensPushed.lastOrNull()
        assertTrue(pushed is ParkingDetailScreen)

        val detailController = ScreenController(pushed!!)
        detailController.moveToState(Lifecycle.State.STARTED)
        val paneTemplate = detailController.templatesReturned.last() as PaneTemplate
        assertEquals("Parking Spot", paneTemplate.title?.toString())
        val paneRows = paneTemplate.pane.rows
        assertEquals(2, paneRows.size)
        assertTrue(paneRows[0].title.toString().contains("02:05"))
        // Verify Pane rows have no click listener (ROW_CONSTRAINTS_PANE compliance)
        assertNull(paneRows[0].onClickDelegate)

        val paneActions = paneTemplate.pane.actions
        assertEquals(2, paneActions.size)
        assertEquals("Navigate", paneActions[0].title.toString())
        assertEquals("Clear Spot", paneActions[1].title.toString())

        // Clear Spot via Pane action
        paneActions[1].onClickDelegate!!.sendClick(noOpCallback)
        assertNull(repo.load().parkingSpot)
    }
}
