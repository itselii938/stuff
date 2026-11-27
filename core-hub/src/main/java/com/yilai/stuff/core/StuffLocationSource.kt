package com.yilai.stuff.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Location without Play services. Uses the platform LocationManager only, so it behaves
 * the same on AOSP, microG and a full Google image.
 */
object StuffLocationSource {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPrecisePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(
        context: Context,
        wantPrecise: Boolean = true,
        timeoutMs: Long = 8_000L
    ): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        if (!lm.isLocationEnabled) return null
        val precise = wantPrecise && hasPrecisePermission(context)

        val providers = buildList {
            if (precise && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (isEmpty() &&
                runCatching { lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) }.getOrDefault(false)
            ) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }

        for (provider in providers) {
            val loc = withTimeoutOrNull(timeoutMs) { awaitCurrent(context, lm, provider) }
            if (loc != null) return loc
        }

        return providers
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitCurrent(context: Context, lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = android.os.CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            runCatching {
                lm.getCurrentLocation(
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context)
                ) { loc -> if (cont.isActive) cont.resume(loc) }
            }.onFailure { if (cont.isActive) cont.resume(null) }
        }

    @SuppressLint("MissingPermission")
    fun updates(
        context: Context,
        intervalMs: Long = 1_000L,
        minDistanceM: Float = 0f,
        wantPrecise: Boolean = true
    ): Flow<Location> = callbackFlow {
        if (!hasPermission(context)) {
            awaitClose { }
            return@callbackFlow
        }
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null || !lm.isLocationEnabled) {
            awaitClose { }
            return@callbackFlow
        }
        val precise = wantPrecise && hasPrecisePermission(context)
        val providers = buildList {
            if (precise && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (isEmpty() &&
                runCatching { lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) }.getOrDefault(false)
            ) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }

        val listener = LocationListener { loc -> trySend(loc) }
        providers.forEach { provider ->
            runCatching {
                lm.requestLocationUpdates(provider, intervalMs, minDistanceM, listener, Looper.getMainLooper())
                lm.getLastKnownLocation(provider)?.let { trySend(it) }
            }
        }

        awaitClose {
            runCatching { lm.removeUpdates(listener) }
        }
    }
}
