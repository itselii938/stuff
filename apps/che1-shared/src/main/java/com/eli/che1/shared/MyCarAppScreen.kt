package com.eli.che1.shared

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

class MyCarAppScreen @JvmOverloads constructor(
    carContext: CarContext,
    private val repository: CarSuiteStore = CarSuiteRepository.fromContext(carContext),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val locationProvider: (() -> Pair<Double, Double>?)? = null
) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                invalidate()
            }

            override fun onResume(owner: LifecycleOwner) {
                invalidate()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = repository.load()
        val now = clock()
        return CarAppTemplateBuilder.buildDashboardListTemplate(
            state = state,
            nowEpochMs = now,
            onRefresh = { invalidate() },
            onOpenObd = { screenManager.push(ObdDetailScreen(carContext, repository)) },
            onOpenTrips = { screenManager.push(TripsDetailScreen(carContext, repository, clock)) },
            onOpenParking = {
                screenManager.push(
                    ParkingDetailScreen(
                        carContext = carContext,
                        repository = repository,
                        clock = clock,
                        locationProvider = locationProvider
                    )
                )
            },
            onQuickSaveParking = { quickSaveParkingSpot() },
            onNavigateToParkedCar = { navigateToSavedSpot(repository.load().parkingSpot) }
        )
    }

    private fun quickSaveParkingSpot() {
        locationProvider?.let { provider ->
            saveResolvedParkingSpot(provider())
            return
        }
        val hasFine = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val lm = if (hasFine || hasCoarse) carContext.getSystemService(LocationManager::class.java) else null
        val liveProvider = lm?.let {
            listOfNotNull(
                LocationManager.FUSED_PROVIDER.takeIf { p -> it.isProviderEnabled(p) },
                LocationManager.GPS_PROVIDER.takeIf { p -> hasFine && it.isProviderEnabled(p) },
                LocationManager.NETWORK_PROVIDER.takeIf { p -> it.isProviderEnabled(p) }
            ).firstOrNull()
        }
        if (lm != null && liveProvider != null) {
            val signal = android.os.CancellationSignal()
            @SuppressLint("MissingPermission")
            val started = runCatching {
                lm.getCurrentLocation(liveProvider, signal, carContext.mainExecutor) { loc ->
                    val coords = loc?.let { it.latitude to it.longitude }
                        ?: resolveAndroidLastKnownCoordinates(carContext)
                    saveResolvedParkingSpot(coords)
                }
                true
            }.getOrDefault(false)
            if (started) return
        }
        saveResolvedParkingSpot(resolveAndroidLastKnownCoordinates(carContext))
    }

    private fun saveResolvedParkingSpot(coords: Pair<Double, Double>?) {
        val now = clock()
        val spot = if (coords != null) {
            ParkingSpot(
                latitude = coords.first,
                longitude = coords.second,
                hasValidCoordinates = true,
                floorOrZone = "Car Auto Spot",
                note = "Saved from Android Auto",
                savedAtEpochMs = now
            )
        } else {
            ParkingSpot(
                latitude = 0.0,
                longitude = 0.0,
                hasValidCoordinates = false,
                floorOrZone = "Quick Spot (Auto)",
                note = "Saved without GPS fix",
                savedAtEpochMs = now
            )
        }
        repository.saveParkingSpot(spot)
        val toastText = if (spot.hasValidCoordinates) {
            "Parking spot saved (${CarSuiteFormatters.formatCoordinates(spot.latitude, spot.longitude)})"
        } else {
            "Quick parking spot saved"
        }
        CarToast.makeText(carContext, toastText, CarToast.LENGTH_SHORT).show()
        invalidate()
    }

    private fun navigateToSavedSpot(spot: ParkingSpot?) {
        navigateToParkingSpot(carContext, spot)
    }

    companion object {
        internal fun resolveAndroidLastKnownCoordinates(carContext: CarContext): Pair<Double, Double>? {
            val hasFine = ContextCompat.checkSelfPermission(
                carContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                carContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasFine && !hasCoarse) return null

            val lm = carContext.getSystemService(LocationManager::class.java) ?: return null
            if (!lm.isLocationEnabled) return null
            val providers = listOfNotNull(
                LocationManager.FUSED_PROVIDER.takeIf { lm.isProviderEnabled(it) },
                LocationManager.GPS_PROVIDER.takeIf { hasFine && lm.isProviderEnabled(it) },
                LocationManager.NETWORK_PROVIDER.takeIf { lm.isProviderEnabled(it) }
            )
            val best: Location? = providers.firstNotNullOfOrNull { provider ->
                readLastKnownLocationSafe(lm, provider)
            }
            return best?.let { it.latitude to it.longitude }
        }

        @SuppressLint("MissingPermission")
        private fun readLastKnownLocationSafe(lm: LocationManager, provider: String): Location? =
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()

        internal fun navigateToParkingSpot(carContext: CarContext, spot: ParkingSpot?) {
            if (spot == null) {
                CarToast.makeText(carContext, "No parking spot saved", CarToast.LENGTH_SHORT).show()
                return
            }
            if (!spot.hasValidCoordinates) {
                CarToast.makeText(
                    carContext,
                    "Saved spot has no GPS coordinates",
                    CarToast.LENGTH_SHORT
                ).show()
                return
            }
            val label = Uri.encode(spot.floorOrZone.ifBlank { spot.note.ifBlank { "Parked Car" } })
            val geoUri = Uri.parse(
                "geo:${spot.latitude},${spot.longitude}?q=${spot.latitude},${spot.longitude}($label)"
            )
            val navIntent = Intent(CarContext.ACTION_NAVIGATE, geoUri)
            try {
                carContext.startCarApp(navIntent)
            } catch (_: Exception) {
                CarToast.makeText(
                    carContext,
                    "Navigation app unavailable on head unit",
                    CarToast.LENGTH_SHORT
                ).show()
            }
        }
    }
}

class ParkingDetailScreen(
    carContext: CarContext,
    private val repository: CarSuiteStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val locationProvider: (() -> Pair<Double, Double>?)? = null
) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                invalidate()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = repository.load()
        val spot = state.parkingSpot
        return CarAppTemplateBuilder.buildParkingPaneTemplate(
            spot = spot,
            nowEpochMs = clock(),
            onNavigate = { MyCarAppScreen.navigateToParkingSpot(carContext, spot) },
            onClearSpot = {
                repository.clearParkingSpot()
                CarToast.makeText(carContext, "Parking spot cleared", CarToast.LENGTH_SHORT).show()
                invalidate()
            },
            onQuickSave = {
                val coords = locationProvider?.invoke()
                    ?: MyCarAppScreen.resolveAndroidLastKnownCoordinates(carContext)
                val newSpot = if (coords != null) {
                    ParkingSpot(
                        latitude = coords.first,
                        longitude = coords.second,
                        hasValidCoordinates = true,
                        floorOrZone = "Car Auto Spot",
                        note = "Saved from Android Auto",
                        savedAtEpochMs = clock()
                    )
                } else {
                    ParkingSpot(
                        latitude = 0.0,
                        longitude = 0.0,
                        hasValidCoordinates = false,
                        floorOrZone = "Quick Spot (Auto)",
                        note = "Saved without GPS fix",
                        savedAtEpochMs = clock()
                    )
                }
                repository.saveParkingSpot(newSpot)
                CarToast.makeText(carContext, "Parking spot saved", CarToast.LENGTH_SHORT).show()
                invalidate()
            },
            onRefresh = { invalidate() }
        )
    }
}

class ObdDetailScreen(
    carContext: CarContext,
    private val repository: CarSuiteStore
) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                invalidate()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = repository.load()
        return CarAppTemplateBuilder.buildObdListTemplate(
            state = state,
            onRefresh = { invalidate() }
        )
    }
}

class TripsDetailScreen(
    carContext: CarContext,
    private val repository: CarSuiteStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                invalidate()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = repository.load()
        return CarAppTemplateBuilder.buildTripsListTemplate(
            state = state,
            nowEpochMs = clock(),
            onRefresh = { invalidate() }
        )
    }
}
