package com.eli.che1.shared

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

interface CarSuiteStore {
    val stateFlow: StateFlow<CarSuiteState>
    fun load(): CarSuiteState
    fun refresh(): CarSuiteState
    fun mutate(transform: (CarSuiteState) -> CarSuiteState): CarSuiteState
    fun saveParkingSpot(spot: ParkingSpot): CarSuiteState
    fun clearParkingSpot(): CarSuiteState
    fun updateObdSnapshot(snapshot: ObdSnapshot): CarSuiteState
    fun updateDtcs(codes: List<DtcCode>): CarSuiteState
    fun clearDtcs(): CarSuiteState
    fun upsertTrip(trip: TripRecord): CarSuiteState
    fun deleteTrip(id: String): CarSuiteState
    fun upsertEnergyLog(entry: EnergyLogEntry): CarSuiteState
    fun deleteEnergyLog(id: String): CarSuiteState
    fun upsertReminder(reminder: MaintenanceReminder): CarSuiteState
    fun deleteReminder(id: String): CarSuiteState
    fun toggleReminderCompleted(id: String, nowEpochMs: Long = System.currentTimeMillis()): CarSuiteState
}

/**
 * Cross-process-safe JSON repository shared between `:iso_che1` (or main UI) and main-process `MyCarAppService`.
 * Uses a static per-canonical-path [ReentrantLock] for intra-process thread safety + OS [FileChannel.lock]
 * on a sidecar `.lock` file for inter-process mutual exclusion + atomic `.tmp` write with `fd.sync()`.
 */
class CarSuiteRepository(
    private val stateFile: File,
    private val json: Json = DefaultJson
) : CarSuiteStore {

    private val lockFile: File = File(stateFile.parentFile ?: File("."), "${stateFile.name}.lock")
    private val _stateFlow = MutableStateFlow(CarSuiteState())
    override val stateFlow: StateFlow<CarSuiteState> = _stateFlow.asStateFlow()

    init {
        _stateFlow.value = readFromDiskLocked()
    }

    override fun load(): CarSuiteState {
        val loaded = withProcessLock {
            readFromDiskUnsafe()
        }
        _stateFlow.value = loaded
        return loaded
    }

    override fun refresh(): CarSuiteState = load()

    override fun mutate(transform: (CarSuiteState) -> CarSuiteState): CarSuiteState {
        val updated = withProcessLock {
            val current = readFromDiskUnsafe()
            val candidate = transform(current)
            val committed = candidate.copy(revision = current.revision + 1L)
            writeToDiskUnsafe(committed)
            committed
        }
        _stateFlow.value = updated
        return updated
    }

    override fun saveParkingSpot(spot: ParkingSpot): CarSuiteState = mutate { state ->
        state.copy(parkingSpot = spot)
    }

    override fun clearParkingSpot(): CarSuiteState = mutate { state ->
        state.copy(parkingSpot = null)
    }

    override fun updateObdSnapshot(snapshot: ObdSnapshot): CarSuiteState = mutate { state ->
        state.copy(lastObdSnapshot = snapshot)
    }

    override fun updateDtcs(codes: List<DtcCode>): CarSuiteState = mutate { state ->
        state.copy(dtcCodes = codes)
    }

    override fun clearDtcs(): CarSuiteState = mutate { state ->
        state.copy(dtcCodes = emptyList())
    }

    override fun upsertTrip(trip: TripRecord): CarSuiteState = mutate { state ->
        val next = state.trips.filterNot { it.id == trip.id } + trip
        state.copy(trips = next.sortedByDescending { it.timestampEpochMs })
    }

    override fun deleteTrip(id: String): CarSuiteState = mutate { state ->
        state.copy(trips = state.trips.filterNot { it.id == id })
    }

    override fun upsertEnergyLog(entry: EnergyLogEntry): CarSuiteState = mutate { state ->
        val next = state.energyLogs.filterNot { it.id == entry.id } + entry
        state.copy(energyLogs = next.sortedByDescending { it.timestampEpochMs })
    }

    override fun deleteEnergyLog(id: String): CarSuiteState = mutate { state ->
        state.copy(energyLogs = state.energyLogs.filterNot { it.id == id })
    }

    override fun upsertReminder(reminder: MaintenanceReminder): CarSuiteState = mutate { state ->
        val next = state.maintenanceReminders.filterNot { it.id == reminder.id } + reminder
        state.copy(
            maintenanceReminders = next.sortedWith(
                compareBy<MaintenanceReminder> { it.completed }
                    .thenBy { it.dueEpochMs ?: Long.MAX_VALUE }
                    .thenBy { it.dueOdometerKm ?: Double.MAX_VALUE }
                    .thenBy { it.title }
            )
        )
    }

    override fun deleteReminder(id: String): CarSuiteState = mutate { state ->
        state.copy(maintenanceReminders = state.maintenanceReminders.filterNot { it.id == id })
    }

    override fun toggleReminderCompleted(id: String, nowEpochMs: Long): CarSuiteState = mutate { state ->
        val next = state.maintenanceReminders.map { reminder ->
            if (reminder.id == id) {
                val nextCompleted = !reminder.completed
                reminder.copy(
                    completed = nextCompleted,
                    lastServiceEpochMs = if (nextCompleted) nowEpochMs else reminder.lastServiceEpochMs
                )
            } else {
                reminder
            }
        }
        state.copy(maintenanceReminders = next)
    }

    private fun readFromDiskLocked(): CarSuiteState = withProcessLock {
        readFromDiskUnsafe()
    }

    private fun <T> withProcessLock(block: () -> T): T {
        val parent = stateFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val canonicalKey = runCatching { lockFile.canonicalPath }.getOrElse { lockFile.absolutePath }
        val inProcessLock = processLocks.computeIfAbsent(canonicalKey) { ReentrantLock() }
        return inProcessLock.withLock {
            FileChannel.open(
                lockFile.toPath(),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE
            ).use { channel ->
                channel.lock().use {
                    block()
                }
            }
        }
    }

    private fun readFromDiskUnsafe(): CarSuiteState {
        if (!stateFile.exists()) return CarSuiteState()
        val raw = runCatching { stateFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return CarSuiteState()
        return runCatching { json.decodeFromString<CarSuiteState>(raw) }.getOrElse {
            backupCorruptStateFile()
            CarSuiteState()
        }
    }

    private fun backupCorruptStateFile() {
        runCatching {
            val parent = stateFile.parentFile ?: File(".")
            val backup = File(parent, "${stateFile.name}.corrupt")
            stateFile.copyTo(backup, overwrite = true)
        }
    }

    private fun writeToDiskUnsafe(state: CarSuiteState) {
        val parent = stateFile.parentFile ?: File(".")
        if (!parent.exists()) {
            parent.mkdirs()
        }
        val encoded = json.encodeToString(CarSuiteState.serializer(), state)
        val tmpFile = File(parent, "${stateFile.name}.tmp")
        FileOutputStream(tmpFile, false).use { fos ->
            fos.write(encoded.toByteArray(Charsets.UTF_8))
            fos.flush()
            fos.fd.sync()
        }
        try {
            Files.move(
                tmpFile.toPath(),
                stateFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            try {
                Files.move(
                    tmpFile.toPath(),
                    stateFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                if (!tmpFile.renameTo(stateFile)) {
                    stateFile.writeText(encoded, Charsets.UTF_8)
                    tmpFile.delete()
                }
            }
        }
    }

    companion object {
        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

        private val processLocks = ConcurrentHashMap<String, ReentrantLock>()

        fun stateFileForContext(context: Context): File =
            File(context.applicationContext.filesDir, "che1/car_suite_state.json")

        fun fromContext(context: Context): CarSuiteRepository =
            CarSuiteRepository(stateFileForContext(context))
    }
}
