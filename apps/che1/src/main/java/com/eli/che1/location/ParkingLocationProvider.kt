package com.eli.che1.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.eli.che1.permissions.CHE1_MINI_APP_ID
import com.yilai.stuff.core.StuffPermissionBroker
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface LocationFetchResult {
    data class Success(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Float? = null,
        val isCachedOrApproximate: Boolean = false
    ) : LocationFetchResult

    data object PermissionDenied : LocationFetchResult
    data object LocationServicesDisabled : LocationFetchResult
    data class Unavailable(val reason: String) : LocationFetchResult
}

interface ParkingLocationProvider {
    suspend fun fetchCurrentLocation(allowSessionOnce: Boolean = false): LocationFetchResult
}

class AndroidParkingLocationProvider(
    context: Context
) : ParkingLocationProvider {

    private val appContext = context.applicationContext

    override suspend fun fetchCurrentLocation(allowSessionOnce: Boolean): LocationFetchResult {
        val osFine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val osCoarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!osFine && !osCoarse) {
            return LocationFetchResult.PermissionDenied
        }

        val effectiveFine = StuffPermissionBroker.hasEffectivePermission(
            appContext,
            CHE1_MINI_APP_ID,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) || (allowSessionOnce && osFine)
        val effectiveCoarse = StuffPermissionBroker.hasEffectivePermission(
            appContext,
            CHE1_MINI_APP_ID,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) || (allowSessionOnce && osCoarse)

        if (!effectiveFine && !effectiveCoarse) {
            return LocationFetchResult.PermissionDenied
        }

        val lm = appContext.getSystemService(LocationManager::class.java)
            ?: return LocationFetchResult.Unavailable("Location service unavailable on device")

        if (!lm.isLocationEnabled) {
            return LocationFetchResult.LocationServicesDisabled
        }

        // Actively poll the platform LocationManager for a current fix. No Play services.
        val platformCurrent = fetchPlatformCurrent(lm, allowGps = effectiveFine && osFine)
        if (platformCurrent != null) {
            return LocationFetchResult.Success(
                latitude = platformCurrent.latitude,
                longitude = platformCurrent.longitude,
                accuracyMeters = if (platformCurrent.hasAccuracy()) platformCurrent.accuracy else null,
                isCachedOrApproximate = !osFine
            )
        }

        val platformLast = fetchPlatformLastKnown(lm, allowGps = effectiveFine && osFine)
        if (platformLast != null) {
            val ageMs = System.currentTimeMillis() - platformLast.time
            return LocationFetchResult.Success(
                latitude = platformLast.latitude,
                longitude = platformLast.longitude,
                accuracyMeters = if (platformLast.hasAccuracy()) platformLast.accuracy else null,
                isCachedOrApproximate = ageMs > STALE_AGE_MS || !osFine
            )
        }

        return LocationFetchResult.Unavailable(
            "Unable to obtain GPS fix (try moving near sky or enter floor/zone manually)"
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchPlatformCurrent(lm: LocationManager, allowGps: Boolean): Location? {
        val candidates = buildList {
            if (allowGps && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        for (provider in candidates) {
            val loc = withTimeoutOrNull(PLATFORM_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(
                            provider,
                            signal,
                            appContext.mainExecutor
                        ) { location ->
                            if (cont.isActive) cont.resume(location)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (loc != null) return loc
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun fetchPlatformLastKnown(lm: LocationManager, allowGps: Boolean): Location? {
        val providers = buildList {
            if (allowGps && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        return providers.firstNotNullOfOrNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }
    }

    companion object {
        private const val PLATFORM_TIMEOUT_MS = 4_000L
        private const val STALE_AGE_MS = 5 * 60_000L
    }
}
