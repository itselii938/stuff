package com.eli.che1

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eli.che1.location.LocationFetchResult
import com.eli.che1.location.ParkingLocationProvider
import com.eli.che1.obd.ObdAvailability
import com.eli.che1.obd.ObdDeviceCandidate
import com.eli.che1.obd.ObdTransportFactory
import com.eli.che1.parking.ParkingPhotoHelper
import com.eli.che1.shared.CarSuiteAnalytics
import com.eli.che1.shared.CarSuiteState
import com.eli.che1.shared.CarSuiteStore
import com.eli.che1.shared.CarSuiteSummary
import com.eli.che1.shared.DtcCode
import com.eli.che1.shared.Elm327Protocol
import com.eli.che1.shared.EnergyEntryType
import com.eli.che1.shared.EnergyLogEntry
import com.eli.che1.shared.MaintenanceReminder
import com.eli.che1.shared.ObdSnapshot
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.ObdTransportMode
import com.eli.che1.shared.ParkingSpot
import com.eli.che1.shared.TripRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class CarSuiteTab(val label: String) {
    PARKING("Parking"),
    OBD("OBD-II"),
    TRIPS_EV("Trips & EV")
}

sealed interface ObdConnectionUiState {
    data object Disconnected : ObdConnectionUiState
    data object PermissionRequired : ObdConnectionUiState
    data object AdapterUnavailable : ObdConnectionUiState
    data object BluetoothDisabled : ObdConnectionUiState
    data object Scanning : ObdConnectionUiState
    data class Connecting(val deviceName: String, val isSimulated: Boolean) : ObdConnectionUiState
    data class Connected(
        val deviceName: String,
        val banner: String,
        val mode: ObdTransportMode,
        val isSimulated: Boolean
    ) : ObdConnectionUiState

    data class Error(val message: String) : ObdConnectionUiState
}

data class CarSuiteUiState(
    val activeTab: CarSuiteTab = CarSuiteTab.PARKING,
    val persistedState: CarSuiteState = CarSuiteState(),
    val summary: CarSuiteSummary = CarSuiteAnalytics.summarize(CarSuiteState()),
    // Parking tab state
    val isFetchingLocation: Boolean = false,
    val locationBannerError: String? = null,
    val locationServicesOff: Boolean = false,
    val locationPermissionNeeded: Boolean = false,
    // OBD-II tab state
    val obdConnectionState: ObdConnectionUiState = ObdConnectionUiState.Disconnected,
    val discoveredDevices: List<ObdDeviceCandidate> = emptyList(),
    val isPollingObd: Boolean = false,
    val busyObdCommand: Boolean = false,
    val showClearDtcConfirm: Boolean = false,
    val obdStatusMessage: String? = null,
    // Shared snackbar feedback
    val snackbarMessage: String? = null
)

class CarSuiteViewModel(
    private val store: CarSuiteStore,
    private val obdTransportFactory: ObdTransportFactory,
    private val parkingLocationProvider: ParkingLocationProvider,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scopeOverride: CoroutineScope? = null,
    private val deletePhotoFile: (String?) -> Unit = { ParkingPhotoHelper.deleteFileQuietly(it) }
) : ViewModel() {

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val _uiState = MutableStateFlow(CarSuiteUiState())
    val uiState: StateFlow<CarSuiteUiState> = _uiState.asStateFlow()

    private var activeTransport: ObdTransport? = null
    private var scanJob: Job? = null
    private var connectJob: Job? = null
    private var pollJob: Job? = null
    private var lastObdPersistMs: Long = 0L
    private var pendingObdSnapshot: ObdSnapshot? = null

    init {
        scope.launch {
            val loaded = withContext(ioDispatcher) { store.load() }
            _uiState.update { current ->
                current.copy(
                    persistedState = loaded,
                    summary = CarSuiteAnalytics.summarize(loaded, nowEpochMs = clock())
                )
            }
            store.stateFlow.collect { latest ->
                _uiState.update { current ->
                    current.copy(
                        persistedState = latest,
                        summary = CarSuiteAnalytics.summarize(latest, nowEpochMs = clock())
                    )
                }
            }
        }
    }

    fun selectTab(tab: CarSuiteTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun refreshFromStore() {
        scope.launch {
            val loaded = withContext(ioDispatcher) { store.refresh() }
            _uiState.update {
                it.copy(
                    persistedState = loaded,
                    summary = CarSuiteAnalytics.summarize(loaded, nowEpochMs = clock())
                )
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---- Parking ----

    fun saveParkingWithGps(
        floorOrZone: String,
        note: String,
        allowSessionOnceLocation: Boolean
    ) {
        if (_uiState.value.isFetchingLocation) return
        scope.launch {
            _uiState.update {
                it.copy(
                    isFetchingLocation = true,
                    locationBannerError = null,
                    locationServicesOff = false,
                    locationPermissionNeeded = false
                )
            }
            val result = withContext(ioDispatcher) {
                parkingLocationProvider.fetchCurrentLocation(allowSessionOnce = allowSessionOnceLocation)
            }
            when (result) {
                is LocationFetchResult.Success -> {
                    val existing = _uiState.value.persistedState.parkingSpot
                    val spot = ParkingSpot(
                        latitude = result.latitude,
                        longitude = result.longitude,
                        hasValidCoordinates = true,
                        accuracyMeters = result.accuracyMeters,
                        floorOrZone = floorOrZone.trim(),
                        note = note.trim(),
                        photoPath = existing?.photoPath,
                        savedAtEpochMs = clock()
                    )
                    withContext(ioDispatcher) { store.saveParkingSpot(spot) }
                    val msg = if (result.isCachedOrApproximate) {
                        "Parking spot saved (approximate/cached GPS)"
                    } else {
                        "Parking spot saved with GPS"
                    }
                    _uiState.update {
                        it.copy(
                            isFetchingLocation = false,
                            locationBannerError = null,
                            snackbarMessage = msg
                        )
                    }
                }
                LocationFetchResult.PermissionDenied -> {
                    _uiState.update {
                        it.copy(
                            isFetchingLocation = false,
                            locationPermissionNeeded = true,
                            locationBannerError = "Location permission denied. Grant Location or save manually with floor/zone."
                        )
                    }
                }
                LocationFetchResult.LocationServicesDisabled -> {
                    _uiState.update {
                        it.copy(
                            isFetchingLocation = false,
                            locationServicesOff = true,
                            locationBannerError = "Device Location services are turned off. Enable Location or save manually."
                        )
                    }
                }
                is LocationFetchResult.Unavailable -> {
                    _uiState.update {
                        it.copy(
                            isFetchingLocation = false,
                            locationBannerError = result.reason
                        )
                    }
                }
            }
        }
    }

    fun saveManualParkingSpot(
        floorOrZone: String,
        note: String,
        latitudeInput: String = "",
        longitudeInput: String = ""
    ) {
        val trimmedZone = floorOrZone.trim()
        val trimmedNote = note.trim()
        val latText = latitudeInput.trim()
        val lngText = longitudeInput.trim()
        val lat = latText.toDoubleOrNull()
        val lng = lngText.toDoubleOrNull()

        if (latText.isNotEmpty() || lngText.isNotEmpty()) {
            if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                _uiState.update {
                    it.copy(snackbarMessage = "Enter valid coordinates (Lat -90..90, Lng -180..180)")
                }
                return
            }
        } else if (trimmedZone.isBlank() && trimmedNote.isBlank()) {
            _uiState.update {
                it.copy(snackbarMessage = "Enter a floor/zone or coordinates to save manually")
            }
            return
        }

        scope.launch {
            val existing = _uiState.value.persistedState.parkingSpot
            val spot = ParkingSpot(
                latitude = lat ?: 0.0,
                longitude = lng ?: 0.0,
                hasValidCoordinates = lat != null && lng != null,
                floorOrZone = trimmedZone.ifBlank { "Manual Spot" },
                note = trimmedNote,
                photoPath = existing?.photoPath,
                savedAtEpochMs = clock()
            )
            withContext(ioDispatcher) { store.saveParkingSpot(spot) }
            _uiState.update {
                it.copy(
                    locationBannerError = null,
                    locationPermissionNeeded = false,
                    locationServicesOff = false,
                    snackbarMessage = "Manual parking spot saved"
                )
            }
        }
    }

    fun attachParkingPhoto(newPhotoPath: String) {
        scope.launch {
            val previousPath = _uiState.value.persistedState.parkingSpot?.photoPath
            val currentSpot = _uiState.value.persistedState.parkingSpot
            val updatedSpot = if (currentSpot != null) {
                currentSpot.copy(photoPath = newPhotoPath)
            } else {
                ParkingSpot(
                    latitude = 0.0,
                    longitude = 0.0,
                    hasValidCoordinates = false,
                    floorOrZone = "Photo Spot",
                    note = "",
                    photoPath = newPhotoPath,
                    savedAtEpochMs = clock()
                )
            }
            withContext(ioDispatcher) {
                store.saveParkingSpot(updatedSpot)
                if (previousPath != null && previousPath != newPhotoPath) {
                    deletePhotoFile(previousPath)
                }
            }
            _uiState.update { it.copy(snackbarMessage = "Parking photo attached") }
        }
    }

    fun removeParkingPhoto() {
        val currentSpot = _uiState.value.persistedState.parkingSpot ?: return
        val oldPath = currentSpot.photoPath ?: return
        scope.launch {
            withContext(ioDispatcher) {
                store.saveParkingSpot(currentSpot.copy(photoPath = null))
                deletePhotoFile(oldPath)
            }
            _uiState.update { it.copy(snackbarMessage = "Parking photo removed") }
        }
    }

    fun clearParkingSpot() {
        val oldPath = _uiState.value.persistedState.parkingSpot?.photoPath
        scope.launch {
            withContext(ioDispatcher) {
                store.clearParkingSpot()
                deletePhotoFile(oldPath)
            }
            _uiState.update {
                it.copy(
                    locationBannerError = null,
                    snackbarMessage = "Parking spot cleared"
                )
            }
        }
    }

    // ---- OBD-II ----

    fun refreshObdAvailability(allowSessionOnceBt: Boolean) {
        val currentState = _uiState.value.obdConnectionState
        if (currentState is ObdConnectionUiState.Connected ||
            currentState is ObdConnectionUiState.Connecting ||
            currentState is ObdConnectionUiState.Scanning
        ) {
            return
        }
        when (obdTransportFactory.checkAvailability(allowSessionOnceBt)) {
            ObdAvailability.Ready -> {
                val bonded = obdTransportFactory.bondedDevices(allowSessionOnceBt)
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.Disconnected,
                        discoveredDevices = bonded
                    )
                }
            }
            ObdAvailability.PermissionRequired -> {
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.PermissionRequired,
                        discoveredDevices = emptyList()
                    )
                }
            }
            ObdAvailability.AdapterUnavailable -> {
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.AdapterUnavailable,
                        discoveredDevices = emptyList()
                    )
                }
            }
            ObdAvailability.BluetoothDisabled -> {
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.BluetoothDisabled,
                        discoveredDevices = emptyList()
                    )
                }
            }
        }
    }

    fun startObdScan(allowSessionOnceBt: Boolean, scanDurationMs: Long = 10_000L) {
        val availability = obdTransportFactory.checkAvailability(allowSessionOnceBt)
        if (availability != ObdAvailability.Ready) {
            refreshObdAvailability(allowSessionOnceBt)
            return
        }

        scanJob?.cancel()
        val initialBonded = obdTransportFactory.bondedDevices(allowSessionOnceBt)
        _uiState.update {
            it.copy(
                obdConnectionState = ObdConnectionUiState.Scanning,
                discoveredDevices = initialBonded,
                obdStatusMessage = "Scanning for Classic SPP & BLE ELM327 adapters..."
            )
        }

        scanJob = scope.launch {
            val autoStopJob = launch {
                delay(scanDurationMs)
                stopObdScan()
            }
            try {
                obdTransportFactory.scanDevices(allowSessionOnceBt).collect { candidate ->
                    _uiState.update { state ->
                        val merged = (state.discoveredDevices.filterNot {
                            it.address == candidate.address && it.transportMode == candidate.transportMode
                        } + candidate).sortedByDescending { it.isBonded }
                        state.copy(discoveredDevices = merged)
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.Error(
                            e.message ?: "Bluetooth scan failed"
                        ),
                        obdStatusMessage = null
                    )
                }
            } finally {
                autoStopJob.cancel()
            }
        }
    }

    fun stopObdScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { state ->
            if (state.obdConnectionState is ObdConnectionUiState.Scanning) {
                state.copy(
                    obdConnectionState = ObdConnectionUiState.Disconnected,
                    obdStatusMessage = null
                )
            } else {
                state
            }
        }
    }

    fun connectToDevice(candidate: ObdDeviceCandidate, allowSessionOnceBt: Boolean) {
        if (candidate.transportMode == ObdTransportMode.DEMO_SIMULATED) {
            startDemoMode()
            return
        }
        val availability = obdTransportFactory.checkAvailability(allowSessionOnceBt)
        if (availability != ObdAvailability.Ready) {
            refreshObdAvailability(allowSessionOnceBt)
            return
        }

        stopObdScan()
        val transportResult = obdTransportFactory.createTransport(candidate)
        val transport = transportResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    obdConnectionState = ObdConnectionUiState.Error(
                        err.message ?: "Unable to create Bluetooth transport"
                    )
                )
            }
            return
        }
        connectTransportInternal(transport)
    }

    fun startDemoMode() {
        stopObdScan()
        val demoTransport = obdTransportFactory.createDemoTransport()
        connectTransportInternal(demoTransport)
    }

    private fun connectTransportInternal(transport: ObdTransport) {
        connectJob?.cancel()
        connectJob = scope.launch {
            disconnectTransportInternal()
            _uiState.update {
                it.copy(
                    obdConnectionState = ObdConnectionUiState.Connecting(
                        deviceName = transport.name,
                        isSimulated = transport.isSimulated
                    ),
                    obdStatusMessage = if (transport.isSimulated) {
                        "Initializing Demo / Simulated ELM327..."
                    } else {
                        "Connecting to ${transport.name}..."
                    }
                )
            }

            val connectOutcome = withContext(ioDispatcher) {
                runCatching {
                    transport.connect()
                    val banner = Elm327Protocol.initialize(transport).getOrThrow()
                    val initialSnapshot = Elm327Protocol.pollSnapshot(
                        transport = transport,
                        deviceName = transport.name,
                        nowEpochMs = clock()
                    )
                    if (isActive) {
                        store.updateObdSnapshot(initialSnapshot)
                        lastObdPersistMs = clock()
                        pendingObdSnapshot = null
                    }
                    banner
                }
            }

            connectOutcome.onSuccess { banner ->
                if (!isActive) {
                    withContext(ioDispatcher) {
                        runCatching { transport.disconnect() }
                    }
                    return@launch
                }
                activeTransport = transport
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.Connected(
                            deviceName = transport.name,
                            banner = banner,
                            mode = transport.mode,
                            isSimulated = transport.isSimulated
                        ),
                        obdStatusMessage = if (transport.isSimulated) {
                            "DEMO / SIMULATED session active"
                        } else {
                            "Connected: $banner"
                        }
                    )
                }
                startPollingLoop(transport)
            }.onFailure { err ->
                withContext(ioDispatcher) {
                    runCatching { transport.disconnect() }
                }
                if (err is kotlinx.coroutines.CancellationException || !isActive) return@launch
                activeTransport = null
                _uiState.update {
                    it.copy(
                        obdConnectionState = ObdConnectionUiState.Error(
                            err.message ?: "Failed to connect to OBD-II adapter"
                        ),
                        isPollingObd = false,
                        obdStatusMessage = null
                    )
                }
            }
        }
    }

    private fun startPollingLoop(transport: ObdTransport, intervalMs: Long = 750L) {
        pollJob?.cancel()
        pollJob = scope.launch {
            _uiState.update { it.copy(isPollingObd = true) }
            try {
                while (isActive && transport.isConnected) {
                    val snapshotResult = withContext(ioDispatcher) {
                        runCatching {
                            Elm327Protocol.pollSnapshot(
                                transport = transport,
                                deviceName = transport.name,
                                nowEpochMs = clock()
                            )
                        }
                    }
                    snapshotResult.onSuccess { snap ->
                        _uiState.update { current ->
                            current.copy(
                                persistedState = current.persistedState.copy(lastObdSnapshot = snap)
                            )
                        }
                        pendingObdSnapshot = snap
                        val now = clock()
                        if (now - lastObdPersistMs >= OBD_PERSIST_INTERVAL_MS) {
                            withContext(ioDispatcher) {
                                store.updateObdSnapshot(snap)
                            }
                            lastObdPersistMs = now
                            pendingObdSnapshot = null
                        }
                    }.onFailure { err ->
                        flushPendingObdSnapshot()
                        withContext(ioDispatcher) { runCatching { transport.disconnect() } }
                        activeTransport = null
                        _uiState.update {
                            it.copy(
                                obdConnectionState = ObdConnectionUiState.Error(
                                    err.message ?: "OBD-II connection lost"
                                ),
                                isPollingObd = false,
                                obdStatusMessage = null
                            )
                        }
                        return@launch
                    }
                    delay(intervalMs)
                }
            } finally {
                _uiState.update { it.copy(isPollingObd = false) }
            }
        }
    }

    fun readDtcs() {
        val transport = activeTransport ?: return
        if (_uiState.value.busyObdCommand) return
        scope.launch {
            _uiState.update { it.copy(busyObdCommand = true) }
            val result = withContext(ioDispatcher) {
                Elm327Protocol.readDtcs(transport)
            }
            result.onSuccess { dtcs ->
                withContext(ioDispatcher) { store.updateDtcs(dtcs) }
                _uiState.update {
                    it.copy(
                        busyObdCommand = false,
                        snackbarMessage = if (dtcs.isEmpty()) {
                            "No active DTC fault codes found"
                        } else {
                            val word = if (dtcs.size == 1) "code" else "codes"
                            "Found ${dtcs.size} DTC fault $word"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        busyObdCommand = false,
                        snackbarMessage = err.message ?: "Failed to read DTCs"
                    )
                }
            }
        }
    }

    fun requestClearDtcsConfirmation() {
        if (activeTransport == null) return
        _uiState.update { it.copy(showClearDtcConfirm = true) }
    }

    fun dismissClearDtcsConfirmation() {
        _uiState.update { it.copy(showClearDtcConfirm = false) }
    }

    fun confirmClearDtcs() {
        val transport = activeTransport ?: return
        _uiState.update { it.copy(showClearDtcConfirm = false, busyObdCommand = true) }
        scope.launch {
            val result = withContext(ioDispatcher) {
                Elm327Protocol.clearDtcs(transport)
            }
            result.onSuccess {
                val refreshed = withContext(ioDispatcher) {
                    val remaining = Elm327Protocol.readDtcs(transport).getOrDefault(emptyList())
                    store.updateDtcs(remaining)
                    remaining
                }
                _uiState.update {
                    it.copy(
                        busyObdCommand = false,
                        snackbarMessage = if (refreshed.isEmpty()) {
                            "DTC fault codes cleared (Mode 04)"
                        } else {
                            val word = if (refreshed.size == 1) "code remains" else "codes remain"
                            "Clear sent; ${refreshed.size} permanent/pending $word"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        busyObdCommand = false,
                        snackbarMessage = err.message ?: "Failed to clear DTCs"
                    )
                }
            }
        }
    }

    fun disconnectObd() {
        connectJob?.cancel()
        connectJob = null
        scope.launch {
            disconnectTransportInternal()
            _uiState.update {
                it.copy(
                    obdConnectionState = ObdConnectionUiState.Disconnected,
                    isPollingObd = false,
                    busyObdCommand = false,
                    showClearDtcConfirm = false,
                    obdStatusMessage = null,
                    snackbarMessage = "OBD-II disconnected"
                )
            }
        }
    }

    private suspend fun flushPendingObdSnapshot() {
        val pending = pendingObdSnapshot ?: return
        pendingObdSnapshot = null
        lastObdPersistMs = clock()
        withContext(ioDispatcher) {
            runCatching { store.updateObdSnapshot(pending) }
        }
    }

    private suspend fun disconnectTransportInternal() {
        pollJob?.cancel()
        pollJob = null
        flushPendingObdSnapshot()
        val transport = activeTransport
        activeTransport = null
        if (transport != null) {
            withContext(ioDispatcher) {
                runCatching { transport.disconnect() }
            }
        }
    }

    // ---- Trips, Energy & Maintenance ----

    fun upsertTrip(
        existingId: String? = null,
        title: String,
        distanceKm: Double,
        durationMinutes: Int,
        startOdometerKm: Double? = null,
        endOdometerKm: Double? = null,
        notes: String = ""
    ) {
        if (!distanceKm.isFinite() || distanceKm <= 0.0 || durationMinutes < 0) {
            _uiState.update { it.copy(snackbarMessage = "Distance must be > 0 km") }
            return
        }
        if (startOdometerKm != null && (!startOdometerKm.isFinite() || startOdometerKm < 0.0)) {
            _uiState.update { it.copy(snackbarMessage = "Start odometer must be a valid number >= 0") }
            return
        }
        if (endOdometerKm != null && (!endOdometerKm.isFinite() || endOdometerKm < 0.0)) {
            _uiState.update { it.copy(snackbarMessage = "End odometer must be a valid number >= 0") }
            return
        }
        if (startOdometerKm != null && endOdometerKm != null && endOdometerKm < startOdometerKm) {
            _uiState.update { it.copy(snackbarMessage = "End odometer must be >= start odometer") }
            return
        }
        val existing = existingId?.let { id ->
            _uiState.value.persistedState.trips.firstOrNull { it.id == id }
        }
        val record = TripRecord(
            id = existingId ?: UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "Trip" },
            distanceKm = distanceKm,
            startOdometerKm = startOdometerKm,
            endOdometerKm = endOdometerKm,
            durationMinutes = durationMinutes,
            notes = notes.trim(),
            timestampEpochMs = existing?.timestampEpochMs ?: clock()
        )
        scope.launch {
            withContext(ioDispatcher) { store.upsertTrip(record) }
            _uiState.update {
                it.copy(snackbarMessage = if (existingId == null) "Trip added" else "Trip updated")
            }
        }
    }

    fun deleteTrip(id: String) {
        scope.launch {
            withContext(ioDispatcher) { store.deleteTrip(id) }
            _uiState.update { it.copy(snackbarMessage = "Trip deleted") }
        }
    }

    fun upsertEnergyLog(
        existingId: String? = null,
        type: EnergyEntryType,
        amount: Double,
        cost: Double,
        odometerKm: Double? = null,
        stationOrNote: String = ""
    ) {
        if (!amount.isFinite() || amount <= 0.0 || !cost.isFinite() || cost < 0.0) {
            _uiState.update { it.copy(snackbarMessage = "Amount must be > 0 and cost >= 0") }
            return
        }
        if (odometerKm != null && (!odometerKm.isFinite() || odometerKm < 0.0)) {
            _uiState.update { it.copy(snackbarMessage = "Odometer must be a valid number >= 0") }
            return
        }
        val existing = existingId?.let { id ->
            _uiState.value.persistedState.energyLogs.firstOrNull { it.id == id }
        }
        val entry = EnergyLogEntry(
            id = existingId ?: UUID.randomUUID().toString(),
            type = type,
            amount = amount,
            cost = cost,
            odometerKm = odometerKm,
            stationOrNote = stationOrNote.trim(),
            timestampEpochMs = existing?.timestampEpochMs ?: clock()
        )
        scope.launch {
            withContext(ioDispatcher) { store.upsertEnergyLog(entry) }
            _uiState.update {
                it.copy(snackbarMessage = if (existingId == null) "Energy log added" else "Energy log updated")
            }
        }
    }

    fun deleteEnergyLog(id: String) {
        scope.launch {
            withContext(ioDispatcher) { store.deleteEnergyLog(id) }
            _uiState.update { it.copy(snackbarMessage = "Energy log deleted") }
        }
    }

    fun upsertMaintenanceReminder(
        existingId: String? = null,
        title: String,
        intervalKm: Int? = null,
        intervalDays: Int? = null,
        dueOdometerKm: Double? = null,
        dueEpochMs: Long? = null,
        completed: Boolean = false,
        notes: String = ""
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "Reminder title is required") }
            return
        }
        if (dueOdometerKm != null && (!dueOdometerKm.isFinite() || dueOdometerKm < 0.0)) {
            _uiState.update { it.copy(snackbarMessage = "Due odometer must be a valid number >= 0") }
            return
        }
        val existing = existingId?.let { id ->
            _uiState.value.persistedState.maintenanceReminders.firstOrNull { it.id == id }
        }
        val reminder = MaintenanceReminder(
            id = existingId ?: UUID.randomUUID().toString(),
            title = cleanTitle,
            intervalKm = intervalKm?.takeIf { it > 0 },
            intervalDays = intervalDays?.takeIf { it > 0 },
            lastServiceOdometerKm = existing?.lastServiceOdometerKm,
            lastServiceEpochMs = existing?.lastServiceEpochMs,
            dueOdometerKm = dueOdometerKm,
            dueEpochMs = dueEpochMs,
            completed = completed,
            notes = notes.trim()
        )
        scope.launch {
            withContext(ioDispatcher) { store.upsertReminder(reminder) }
            _uiState.update {
                it.copy(snackbarMessage = if (existingId == null) "Reminder added" else "Reminder updated")
            }
        }
    }

    fun toggleReminderCompleted(id: String) {
        scope.launch {
            withContext(ioDispatcher) { store.toggleReminderCompleted(id, clock()) }
        }
    }

    fun scheduleNextMaintenanceCycle(id: String) {
        val reminder = _uiState.value.persistedState.maintenanceReminders.firstOrNull { it.id == id }
            ?: return
        val now = clock()
        val currentOdo = _uiState.value.summary.latestOdometerKm
        val nextDueOdo = reminder.intervalKm?.let { interval ->
            (currentOdo ?: reminder.dueOdometerKm ?: 0.0) + interval
        }
        val nextDueEpoch = reminder.intervalDays?.let { days ->
            now + (days * MILLIS_PER_DAY)
        }
        val updated = reminder.copy(
            completed = false,
            lastServiceEpochMs = now,
            lastServiceOdometerKm = currentOdo ?: reminder.lastServiceOdometerKm,
            dueOdometerKm = nextDueOdo ?: reminder.dueOdometerKm,
            dueEpochMs = nextDueEpoch ?: reminder.dueEpochMs
        )
        scope.launch {
            withContext(ioDispatcher) { store.upsertReminder(updated) }
            _uiState.update { it.copy(snackbarMessage = "Scheduled next cycle for ${reminder.title}") }
        }
    }

    fun deleteMaintenanceReminder(id: String) {
        scope.launch {
            withContext(ioDispatcher) { store.deleteReminder(id) }
            _uiState.update { it.copy(snackbarMessage = "Reminder deleted") }
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        connectJob?.cancel()
        pollJob?.cancel()
        val pending = pendingObdSnapshot
        pendingObdSnapshot = null
        val transport = activeTransport
        activeTransport = null
        if (pending != null || transport != null) {
            // Fire-and-forget cleanup without blocking main thread
            kotlinx.coroutines.CoroutineScope(ioDispatcher).launch {
                if (pending != null) {
                    runCatching { store.updateObdSnapshot(pending) }
                }
                if (transport != null) {
                    runCatching { transport.disconnect() }
                }
            }
        }
        super.onCleared()
    }

    class Factory(
        private val store: CarSuiteStore,
        private val obdTransportFactory: ObdTransportFactory,
        private val parkingLocationProvider: ParkingLocationProvider
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CarSuiteViewModel(
                store = store,
                obdTransportFactory = obdTransportFactory,
                parkingLocationProvider = parkingLocationProvider
            ) as T
        }
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val OBD_PERSIST_INTERVAL_MS = 8_000L
    }
}
