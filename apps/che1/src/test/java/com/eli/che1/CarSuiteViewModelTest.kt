package com.eli.che1

import com.eli.che1.location.LocationFetchResult
import com.eli.che1.location.ParkingLocationProvider
import com.eli.che1.obd.ObdAvailability
import com.eli.che1.obd.ObdDeviceCandidate
import com.eli.che1.obd.ObdTransportFactory
import com.eli.che1.shared.CarSuiteRepository
import com.eli.che1.shared.EnergyEntryType
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.ObdTransportMode
import com.eli.che1.shared.SimulatedObdTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class CarSuiteViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private class FakeLocationProvider(
        var nextResult: LocationFetchResult = LocationFetchResult.Success(-36.8485, 174.7633, 8.0f)
    ) : ParkingLocationProvider {
        override suspend fun fetchCurrentLocation(allowSessionOnce: Boolean): LocationFetchResult = nextResult
    }

    private class FakeObdTransport(
        override val name: String = "Fake ELM327 BT",
        override val isSimulated: Boolean = false,
        override val mode: ObdTransportMode = ObdTransportMode.CLASSIC_RFCOMM,
        var failOnConnect: Boolean = false,
        var failOnCommand: Boolean = false
    ) : ObdTransport {
        private var connected = false
        var disconnectedCalled = false
        private var cleared = false

        override val isConnected: Boolean
            get() = connected

        override suspend fun connect() {
            if (failOnConnect) throw IOException("RFCOMM socket connection refused")
            connected = true
        }

        override suspend fun sendCommand(command: String, timeoutMs: Long): String {
            if (failOnCommand) throw IOException("Socket broken pipe")
            return when (command.trim().uppercase()) {
                "ATZ" -> "ELM327 v2.1\r>"
                "ATE0", "ATL0", "ATS0", "ATSP0" -> "OK\r>"
                "010C" -> "41 0C 1A F8\r>" // 1726 RPM
                "010D" -> "41 0D 3C\r>" // 60 km/h
                "0105" -> "41 05 7A\r>" // 82 C
                "ATRV" -> "14.1V\r>"
                "03" -> if (cleared) "43 00\r>" else "43 01 01 71\r>" // P0171
                "04" -> {
                    cleared = true
                    "44\r>"
                }
                else -> "NO DATA\r>"
            }
        }

        override suspend fun disconnect() {
            connected = false
            disconnectedCalled = true
        }
    }

    private class FakeObdTransportFactory(
        var availability: ObdAvailability = ObdAvailability.Ready,
        var realTransport: ObdTransport = FakeObdTransport()
    ) : ObdTransportFactory {
        override fun checkAvailability(allowSessionOnce: Boolean): ObdAvailability = availability

        override fun bondedDevices(allowSessionOnce: Boolean): List<ObdDeviceCandidate> =
            if (availability == ObdAvailability.Ready) {
                listOf(
                    ObdDeviceCandidate(
                        name = realTransport.name,
                        address = "00:11:22:33:44:55",
                        transportMode = realTransport.mode,
                        isBonded = true
                    )
                )
            } else {
                emptyList()
            }

        override fun scanDevices(allowSessionOnce: Boolean): Flow<ObdDeviceCandidate> = emptyFlow()

        override fun createTransport(candidate: ObdDeviceCandidate): Result<ObdTransport> =
            Result.success(realTransport)

        override fun createDemoTransport(): ObdTransport = SimulatedObdTransport()
    }

    private fun createVm(
        stateFile: File = File(tempFolder.root, "state.json"),
        locationProvider: FakeLocationProvider = FakeLocationProvider(),
        obdFactory: FakeObdTransportFactory = FakeObdTransportFactory(),
        deletedPhotos: MutableList<String?> = mutableListOf()
    ): Pair<CarSuiteViewModel, CarSuiteRepository> {
        val repo = CarSuiteRepository(stateFile)
        val vm = CarSuiteViewModel(
            store = repo,
            obdTransportFactory = obdFactory,
            parkingLocationProvider = locationProvider,
            clock = { 1_700_000_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
            scopeOverride = testScope,
            deletePhotoFile = { deletedPhotos.add(it) }
        )
        return vm to repo
    }

    @Test
    fun parking_savesGps_handlesPermissionAndServicesErrors_manualSaveAndClear() {
        val locProvider = FakeLocationProvider()
        val deletedPhotos = mutableListOf<String?>()
        val (vm, repo) = createVm(locationProvider = locProvider, deletedPhotos = deletedPhotos)

        // 1. Permission denied -> error banner, no saved spot
        locProvider.nextResult = LocationFetchResult.PermissionDenied
        vm.saveParkingWithGps("B1", "Near exit", allowSessionOnceLocation = false)
        assertTrue(vm.uiState.value.locationPermissionNeeded)
        assertNull(repo.load().parkingSpot)

        // 2. Location services disabled -> locationServicesOff flag
        locProvider.nextResult = LocationFetchResult.LocationServicesDisabled
        vm.saveParkingWithGps("B1", "Near exit", allowSessionOnceLocation = false)
        assertTrue(vm.uiState.value.locationServicesOff)
        assertNull(repo.load().parkingSpot)

        // 3. GPS success -> persisted
        locProvider.nextResult = LocationFetchResult.Success(-36.8485, 174.7633, 6.0f)
        vm.saveParkingWithGps("B2 • Bay 8", "Column C", allowSessionOnceLocation = false)
        val saved = repo.load().parkingSpot
        assertNotNull(saved)
        assertEquals("B2 • Bay 8", saved!!.floorOrZone)
        assertTrue(saved.hasValidCoordinates)

        // 4. Attach photo + clear removes photo via deletePhotoFile
        vm.attachParkingPhoto("/tmp/fake_photo.jpg")
        assertEquals("/tmp/fake_photo.jpg", repo.load().parkingSpot?.photoPath)
        vm.clearParkingSpot()
        assertNull(repo.load().parkingSpot)
        assertTrue(deletedPhotos.contains("/tmp/fake_photo.jpg"))

        // 5. Manual save without GPS works for underground parking
        vm.saveManualParkingSpot("Underground L3", "Slot 22")
        val manual = repo.load().parkingSpot
        assertNotNull(manual)
        assertFalse(manual!!.hasValidCoordinates)
        assertEquals("Underground L3", manual.floorOrZone)
    }

    @Test
    fun obd_keepsRealErrorsIsolatedFromDemoMode_andParsesRealAndDemoTelemetry() {
        val fakeFactory = FakeObdTransportFactory(availability = ObdAvailability.BluetoothDisabled)
        val (vm, repo) = createVm(obdFactory = fakeFactory)

        // Bluetooth off -> must surface BluetoothDisabled, never Demo Mode
        vm.refreshObdAvailability(allowSessionOnceBt = true)
        assertEquals(ObdConnectionUiState.BluetoothDisabled, vm.uiState.value.obdConnectionState)

        // Real BT connect failure -> Error state, never Demo Mode
        fakeFactory.availability = ObdAvailability.Ready
        val failingTransport = FakeObdTransport(failOnConnect = true)
        fakeFactory.realTransport = failingTransport
        vm.connectToDevice(
            ObdDeviceCandidate("ELM327", "00:11:22:33:44:55", ObdTransportMode.CLASSIC_RFCOMM, true),
            allowSessionOnceBt = true
        )
        val errState = vm.uiState.value.obdConnectionState
        assertTrue(errState is ObdConnectionUiState.Error)
        assertTrue(failingTransport.disconnectedCalled)
        assertNull(repo.load().lastObdSnapshot)

        // Real BT success -> parses RPM/speed/coolant/voltage, reads & clears DTCs
        val workingTransport = FakeObdTransport(isSimulated = false)
        fakeFactory.realTransport = workingTransport
        vm.connectToDevice(
            ObdDeviceCandidate("ELM327", "00:11:22:33:44:55", ObdTransportMode.CLASSIC_RFCOMM, true),
            allowSessionOnceBt = true
        )
        val connected = vm.uiState.value.obdConnectionState as ObdConnectionUiState.Connected
        assertFalse(connected.isSimulated)
        val snap = repo.load().lastObdSnapshot
        assertEquals(1726, snap?.rpm)
        assertEquals(60, snap?.speedKmh)
        assertEquals(82, snap?.coolantTempC)
        assertEquals(14.1, snap?.batteryVoltage ?: 0.0, 0.01)

        vm.readDtcs()
        assertEquals(listOf("P0171"), repo.load().dtcCodes.map { it.code })

        vm.requestClearDtcsConfirmation()
        assertTrue(vm.uiState.value.showClearDtcConfirm)
        vm.confirmClearDtcs()
        assertFalse(vm.uiState.value.showClearDtcConfirm)
        assertTrue(repo.load().dtcCodes.isEmpty())

        vm.disconnectObd()
        assertEquals(ObdConnectionUiState.Disconnected, vm.uiState.value.obdConnectionState)

        // Explicit Demo Mode -> explicitly marked isSimulated = true
        vm.startDemoMode()
        val demoState = vm.uiState.value.obdConnectionState as ObdConnectionUiState.Connected
        assertTrue(demoState.isSimulated)
        assertEquals(ObdTransportMode.DEMO_SIMULATED, demoState.mode)
        assertTrue(repo.load().lastObdSnapshot?.isSimulated == true)

        vm.readDtcs()
        assertEquals(listOf("P0300", "P0420"), repo.load().dtcCodes.map { it.code })
        vm.confirmClearDtcs()
        assertTrue(repo.load().dtcCodes.isEmpty())
        vm.disconnectObd()
    }

    @Test
    fun tripsEvAndMaintenance_crudPersistsAcrossRepositoryReloads() {
        val stateFile = File(tempFolder.root, "persisted.json")
        val (vm, _) = createVm(stateFile = stateFile)

        vm.upsertTrip(
            title = "City Loop",
            distanceKm = 50.0,
            durationMinutes = 45,
            endOdometerKm = 12_050.0
        )
        vm.upsertEnergyLog(
            type = EnergyEntryType.EV_CHARGE,
            amount = 10.0,
            cost = 3.5,
            odometerKm = 12_050.0,
            stationOrNote = "Home Wallbox"
        )
        vm.upsertMaintenanceReminder(
            title = "Cabin Filter",
            intervalKm = 15_000,
            dueOdometerKm = 12_000.0
        )

        val summary = vm.uiState.value.summary
        assertEquals(50.0, summary.totalDistanceKm, 0.01)
        assertEquals(10.0, summary.totalEvKwh, 0.01)
        assertEquals(20.0, summary.kwhPer100Km ?: 0.0, 0.01)
        assertEquals(1, summary.dueRemindersCount)

        // Reload via fresh repository instance (simulating process restart)
        val reloaded = CarSuiteRepository(stateFile).load()
        assertEquals(1, reloaded.trips.size)
        assertEquals(1, reloaded.energyLogs.size)
        assertEquals(1, reloaded.maintenanceReminders.size)

        val reminderId = reloaded.maintenanceReminders.first().id
        vm.scheduleNextMaintenanceCycle(reminderId)
        val afterNextCycle = CarSuiteRepository(stateFile).load().maintenanceReminders.first()
        assertFalse(afterNextCycle.completed)
        assertEquals(27_050.0, afterNextCycle.dueOdometerKm ?: 0.0, 0.01)

        vm.deleteTrip(reloaded.trips.first().id)
        vm.deleteEnergyLog(reloaded.energyLogs.first().id)
        vm.deleteMaintenanceReminder(reminderId)
        val empty = CarSuiteRepository(stateFile).load()
        assertTrue(empty.trips.isEmpty())
        assertTrue(empty.energyLogs.isEmpty())
        assertTrue(empty.maintenanceReminders.isEmpty())
    }
}
