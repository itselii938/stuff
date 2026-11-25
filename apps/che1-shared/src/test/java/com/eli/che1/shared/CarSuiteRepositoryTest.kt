package com.eli.che1.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CarSuiteRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun crossInstanceReload_persistsParkingObdAndTripsAcrossSimulatedProcesses() {
        val stateFile = File(tempFolder.root, "che1/car_suite_state.json")
        val writerRepo = CarSuiteRepository(stateFile)
        val readerRepo = CarSuiteRepository(stateFile)

        val spot = ParkingSpot(
            latitude = -36.8485,
            longitude = 174.7633,
            floorOrZone = "Level B2 • Bay 19",
            note = "Near elevator",
            savedAtEpochMs = 1_700_000_000_000L
        )
        writerRepo.saveParkingSpot(spot)
        writerRepo.updateObdSnapshot(
            ObdSnapshot(
                rpm = 1850,
                speedKmh = 54,
                coolantTempC = 88,
                batteryVoltage = 14.1,
                deviceName = "Veepeak BLE",
                isSimulated = false,
                updatedAtEpochMs = 1_700_000_010_000L
            )
        )
        writerRepo.upsertTrip(
            TripRecord(
                id = "t1",
                title = "Morning Commute",
                distanceKm = 25.0,
                durationMinutes = 35,
                timestampEpochMs = 1_700_000_020_000L
            )
        )

        val reloaded = readerRepo.load()
        assertEquals(spot, reloaded.parkingSpot)
        assertEquals(1850, reloaded.lastObdSnapshot?.rpm)
        assertEquals(1, reloaded.trips.size)
        assertEquals("Morning Commute", reloaded.trips.first().title)
        assertEquals(3L, reloaded.revision)
    }

    @Test
    fun corruptJson_recoversGracefullyToDefaultState() {
        val stateFile = File(tempFolder.root, "che1/car_suite_state.json")
        stateFile.parentFile?.mkdirs()
        stateFile.writeText("{ invalid json !!!")

        val repo = CarSuiteRepository(stateFile)
        val loaded = repo.load()
        assertNull(loaded.parkingSpot)
        assertTrue(loaded.trips.isEmpty())
        assertEquals(0L, loaded.revision)

        repo.saveParkingSpot(ParkingSpot(latitude = 1.0, longitude = 2.0, savedAtEpochMs = 500L))
        assertNotNull(repo.load().parkingSpot)
    }

    @Test
    fun concurrentMutationsAcrossRepositories_neverLoseUpdates() {
        val stateFile = File(tempFolder.root, "che1/car_suite_state.json")
        val threads = 8
        val perThread = 10
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)

        repeat(threads) { tIdx ->
            pool.submit {
                try {
                    val repo = CarSuiteRepository(stateFile)
                    repeat(perThread) { i ->
                        repo.upsertTrip(
                            TripRecord(
                                id = "trip_${tIdx}_$i",
                                title = "Trip $tIdx-$i",
                                distanceKm = 1.0,
                                timestampEpochMs = (tIdx * 100L + i)
                            )
                        )
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(15, TimeUnit.SECONDS))
        pool.shutdown()

        val finalState = CarSuiteRepository(stateFile).load()
        assertEquals(threads * perThread, finalState.trips.size)
        assertEquals((threads * perThread).toLong(), finalState.revision)
    }

    @Test
    fun analyticsAndCrudOperations_handleZeroDistanceAndReminders() {
        val stateFile = File(tempFolder.root, "che1/car_suite_state.json")
        val repo = CarSuiteRepository(stateFile)

        // Energy log without trips -> efficiency must be null (no division by zero)
        repo.upsertEnergyLog(
            EnergyLogEntry(
                id = "e1",
                type = EnergyEntryType.EV_CHARGE,
                amount = 40.0,
                cost = 12.0,
                odometerKm = 10_500.0,
                timestampEpochMs = 1_000L
            )
        )
        val zeroDistSummary = CarSuiteAnalytics.summarize(repo.load(), nowEpochMs = 2_000L)
        assertNull(zeroDistSummary.kwhPer100Km)
        assertNull(zeroDistSummary.costPerKm)
        assertEquals(40.0, zeroDistSummary.totalEvKwh, 0.001)

        // Add trips -> efficiency computed accurately
        repo.upsertTrip(
            TripRecord(
                id = "t1",
                title = "Highway",
                distanceKm = 200.0,
                endOdometerKm = 10_700.0,
                durationMinutes = 120,
                timestampEpochMs = 2_000L
            )
        )
        repo.upsertReminder(
            MaintenanceReminder(
                id = "r1",
                title = "Tire Rotation",
                intervalKm = 10_000,
                dueOdometerKm = 10_600.0,
                completed = false
            )
        )
        val summary = CarSuiteAnalytics.summarize(repo.load(), nowEpochMs = 3_000L)
        assertEquals(20.0, summary.kwhPer100Km ?: 0.0, 0.001)
        assertEquals(0.06, summary.costPerKm ?: 0.0, 0.001)
        assertEquals(1, summary.dueRemindersCount)

        repo.toggleReminderCompleted("r1", nowEpochMs = 4_000L)
        val afterToggle = CarSuiteAnalytics.summarize(repo.load(), nowEpochMs = 4_000L)
        assertEquals(0, afterToggle.dueRemindersCount)
        assertTrue(repo.load().maintenanceReminders.first().completed)

        repo.deleteTrip("t1")
        repo.deleteEnergyLog("e1")
        repo.deleteReminder("r1")
        val empty = repo.load()
        assertFalse(empty.trips.any())
        assertFalse(empty.energyLogs.any())
        assertFalse(empty.maintenanceReminders.any())
    }
}
