package com.eli.che1

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eli.che1.location.AndroidParkingLocationProvider
import com.eli.che1.obd.AndroidObdTransportFactory
import com.eli.che1.parking.ParkingPhotoHelper
import com.eli.che1.parking.PendingPhotoCapture
import com.eli.che1.permissions.CHE1_MINI_APP_ID
import com.eli.che1.permissions.Che1Permissions
import com.eli.che1.shared.CarSuiteRepository
import com.eli.che1.ui.Che1TestTags
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffNavTab
import com.eli.che1.ui.ObdTab
import com.eli.che1.ui.ParkingTab
import com.eli.che1.ui.TripsEvTab
import com.eli.che1.ui.theme.Che1Theme
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import com.yilai.stuff.core.rememberStuffPermissionLauncher

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            Che1Theme {
                val appContext = applicationContext
                val vm: CarSuiteViewModel = viewModel(
                    factory = remember(appContext) {
                        CarSuiteViewModel.Factory(
                            store = CarSuiteRepository.fromContext(appContext),
                            obdTransportFactory = AndroidObdTransportFactory(appContext),
                            parkingLocationProvider = AndroidParkingLocationProvider(appContext)
                        )
                    }
                )
                CarSuiteRoot(viewModel = vm)
            }
        }
    }
}

@Composable
fun CarSuiteRoot(
    viewModel: CarSuiteViewModel
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var sessionOnceGranted by remember { mutableStateOf<Set<StuffPermissionGroup>>(emptySet()) }
    var attemptedOsGroups by remember { mutableStateOf<Set<StuffPermissionGroup>>(emptySet()) }
    var permissionsState by remember {
        mutableStateOf(Che1Permissions.inspect(context, sessionOnceGranted, attemptedOsGroups))
    }

    fun refreshPermissionsAndAvailability() {
        StuffHubPrefs.refresh(context)
        permissionsState = Che1Permissions.inspect(context, sessionOnceGranted, attemptedOsGroups)
        viewModel.refreshObdAvailability(
            allowSessionOnceBt = StuffPermissionGroup.NEARBY_BLUETOOTH in sessionOnceGranted
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshPermissionsAndAvailability()
        viewModel.refreshFromStore()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    var pendingFloorZone by remember { mutableStateOf("") }
    var pendingNote by remember { mutableStateOf("") }
    var pendingCaptureTarget by remember { mutableStateOf<PendingPhotoCapture?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingCaptureTarget
        pendingCaptureTarget = null
        if (capture != null) {
            if (success && capture.file.exists() && capture.file.length() > 0L) {
                viewModel.attachParkingPhoto(capture.file.absolutePath)
            } else {
                ParkingPhotoHelper.deleteFileQuietly(capture.file.absolutePath)
            }
        }
    }

    var localBannerMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(localBannerMessage) {
        val msg = localBannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        localBannerMessage = null
    }

    fun launchCameraCapture() {
        val captureResult = ParkingPhotoHelper.createCaptureTarget(context)
        captureResult.onSuccess { capture ->
            pendingCaptureTarget = capture
            val launched = runCatching {
                takePictureLauncher.launch(capture.contentUri)
                true
            }.getOrDefault(false)
            if (!launched) {
                pendingCaptureTarget = null
                ParkingPhotoHelper.deleteFileQuietly(capture.file.absolutePath)
                localBannerMessage = "No camera app available to take photo"
            }
        }.onFailure { err ->
            pendingCaptureTarget = null
            localBannerMessage = err.message ?: "Unable to prepare camera capture"
        }
    }

    val locationLauncher = rememberStuffMultiplePermissionsLauncher(CHE1_MINI_APP_ID) { results ->
        attemptedOsGroups = attemptedOsGroups + StuffPermissionGroup.LOCATION
        val grantedAny = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (grantedAny) {
            val persisted = StuffPermissionBroker.hasEffectivePermission(
                context,
                CHE1_MINI_APP_ID,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) || StuffPermissionBroker.hasEffectivePermission(
                context,
                CHE1_MINI_APP_ID,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (!persisted) {
                sessionOnceGranted = sessionOnceGranted + StuffPermissionGroup.LOCATION
            }
            refreshPermissionsAndAvailability()
            viewModel.saveParkingWithGps(
                floorOrZone = pendingFloorZone,
                note = pendingNote,
                allowSessionOnceLocation = StuffPermissionGroup.LOCATION in sessionOnceGranted
            )
        } else {
            refreshPermissionsAndAvailability()
        }
    }

    val bluetoothLauncher = rememberStuffMultiplePermissionsLauncher(CHE1_MINI_APP_ID) { results ->
        attemptedOsGroups = attemptedOsGroups + StuffPermissionGroup.NEARBY_BLUETOOTH
        val grantedAll = Che1Permissions.BLUETOOTH_PERMISSIONS.all { results[it] == true }
        if (grantedAll) {
            val persisted = Che1Permissions.BLUETOOTH_PERMISSIONS.all {
                StuffPermissionBroker.hasEffectivePermission(context, CHE1_MINI_APP_ID, it)
            }
            if (!persisted) {
                sessionOnceGranted = sessionOnceGranted + StuffPermissionGroup.NEARBY_BLUETOOTH
            }
        }
        refreshPermissionsAndAvailability()
    }

    val cameraLauncher = rememberStuffPermissionLauncher(CHE1_MINI_APP_ID) { granted ->
        attemptedOsGroups = attemptedOsGroups + StuffPermissionGroup.CAMERA
        if (granted) {
            if (!StuffPermissionBroker.hasEffectivePermission(
                    context,
                    CHE1_MINI_APP_ID,
                    Che1Permissions.CAMERA_PERMISSION
                )
            ) {
                sessionOnceGranted = sessionOnceGranted + StuffPermissionGroup.CAMERA
            }
            refreshPermissionsAndAvailability()
            launchCameraCapture()
        } else {
            refreshPermissionsAndAvailability()
        }
    }

    val notificationsLauncher = rememberStuffPermissionLauncher(CHE1_MINI_APP_ID) { granted ->
        attemptedOsGroups = attemptedOsGroups + StuffPermissionGroup.NOTIFICATIONS
        if (granted && !StuffPermissionBroker.hasEffectivePermission(
                context,
                CHE1_MINI_APP_ID,
                Che1Permissions.NOTIFICATIONS_PERMISSION
            )
        ) {
            sessionOnceGranted = sessionOnceGranted + StuffPermissionGroup.NOTIFICATIONS
        }
        refreshPermissionsAndAvailability()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionsAndAvailability()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                StuffFloatingNavBar(
                    tabs = listOf(
                        StuffNavTab("parking", "Parking", Icons.Default.LocalParking, Che1TestTags.TAB_PARKING),
                        StuffNavTab("obd", "OBD-II", Icons.Default.Speed, Che1TestTags.TAB_OBD),
                        StuffNavTab("trips", "Trips & EV", Icons.Default.DirectionsCar, Che1TestTags.TAB_TRIPS_EV)
                    ),
                    selectedId = when (uiState.activeTab) {
                        CarSuiteTab.PARKING -> "parking"
                        CarSuiteTab.OBD -> "obd"
                        CarSuiteTab.TRIPS_EV -> "trips"
                    },
                    onSelect = { id ->
                        viewModel.selectTab(
                            when (id) {
                                "parking" -> CarSuiteTab.PARKING
                                "obd" -> CarSuiteTab.OBD
                                else -> CarSuiteTab.TRIPS_EV
                            }
                        )
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
                val contentModifier = Modifier
        when (uiState.activeTab) {
            CarSuiteTab.PARKING -> {
                ParkingTab(
                    uiState = uiState,
                    permissionsState = permissionsState,
                    hasCameraHardware = ParkingPhotoHelper.hasCameraHardware(context),
                    onRequestLocationPermission = {
                        locationLauncher.launch(Che1Permissions.LOCATION_PERMISSIONS)
                    },
                    onRequestCameraPermission = {
                        cameraLauncher.launch(Che1Permissions.CAMERA_PERMISSION)
                    },
                    onRequestNotificationPermission = {
                        notificationsLauncher.launch(Che1Permissions.NOTIFICATIONS_PERMISSION)
                    },
                    onSaveWithGps = { floorZone, note ->
                        pendingFloorZone = floorZone
                        pendingNote = note
                        if (!permissionsState.locationGranted) {
                            locationLauncher.launch(Che1Permissions.LOCATION_PERMISSIONS)
                        } else {
                            viewModel.saveParkingWithGps(
                                floorOrZone = floorZone,
                                note = note,
                                allowSessionOnceLocation = StuffPermissionGroup.LOCATION in sessionOnceGranted
                            )
                        }
                    },
                    onSaveManual = { floorZone, note, lat, lng ->
                        viewModel.saveManualParkingSpot(floorZone, note, lat, lng)
                    },
                    onTakePhoto = { launchCameraCapture() },
                    onRemovePhoto = { viewModel.removeParkingPhoto() },
                    onClearSpot = { viewModel.clearParkingSpot() },
                    onShowMessage = { localBannerMessage = it },
                    modifier = contentModifier
                )
            }

            CarSuiteTab.OBD -> {
                val allowOnceBt = StuffPermissionGroup.NEARBY_BLUETOOTH in sessionOnceGranted
                ObdTab(
                    uiState = uiState,
                    permissionsState = permissionsState,
                    onRequestBluetoothPermission = {
                        bluetoothLauncher.launch(Che1Permissions.BLUETOOTH_PERMISSIONS)
                    },
                    onRequestEnableBluetooth = {
                        val launched = runCatching {
                            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                            true
                        }.getOrDefault(false)
                        if (!launched) {
                            localBannerMessage = "Unable to open Bluetooth enable prompt"
                        }
                    },
                    onStartScan = { viewModel.startObdScan(allowOnceBt) },
                    onStopScan = { viewModel.stopObdScan() },
                    onConnectDevice = { candidate -> viewModel.connectToDevice(candidate, allowOnceBt) },
                    onStartDemoMode = { viewModel.startDemoMode() },
                    onDisconnect = { viewModel.disconnectObd() },
                    onReadDtcs = { viewModel.readDtcs() },
                    onRequestClearDtcs = { viewModel.requestClearDtcsConfirmation() },
                    onConfirmClearDtcs = { viewModel.confirmClearDtcs() },
                    onDismissClearDtcs = { viewModel.dismissClearDtcsConfirmation() },
                    modifier = contentModifier
                )
            }

            CarSuiteTab.TRIPS_EV -> {
                TripsEvTab(
                    uiState = uiState,
                    onUpsertTrip = { id, title, dist, dur, sOdo, eOdo, notes ->
                        viewModel.upsertTrip(id, title, dist, dur, sOdo, eOdo, notes)
                    },
                    onDeleteTrip = { viewModel.deleteTrip(it) },
                    onUpsertEnergyLog = { id, type, amount, cost, odo, note ->
                        viewModel.upsertEnergyLog(id, type, amount, cost, odo, note)
                    },
                    onDeleteEnergyLog = { viewModel.deleteEnergyLog(it) },
                    onUpsertReminder = { id, title, intKm, intDays, dueOdo, dueEpoch, completed, notes ->
                        viewModel.upsertMaintenanceReminder(
                            existingId = id,
                            title = title,
                            intervalKm = intKm,
                            intervalDays = intDays,
                            dueOdometerKm = dueOdo,
                            dueEpochMs = dueEpoch,
                            completed = completed,
                            notes = notes
                        )
                    },
                    onToggleReminder = { viewModel.toggleReminderCompleted(it) },
                    onNextMaintenanceCycle = { viewModel.scheduleNextMaintenanceCycle(it) },
                    onDeleteReminder = { viewModel.deleteMaintenanceReminder(it) },
                    modifier = contentModifier
                )
            }
                }
            }
        }
    }
}
