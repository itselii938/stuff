package com.yilai.stuff.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Polls an active fresh location fix from [LocationManager] right when requested instead of
 * relying on stale cached fixes. Falls back to [LocationManager.getLastKnownLocation] only when
 * live location providers fail or time out.
 */
object StuffLocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getFreshLocation(
        context: Context,
        timeoutMs: Long = 6_000L,
        allowCachedFallback: Boolean = true,
    ): Location? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        if (candidates.isNotEmpty()) {
            val winner = CompletableDeferred<Location?>()
            val signals = mutableListOf<CancellationSignal>()
            val lock = Any()
            var remaining = candidates.size
            val oldestAcceptableMillis = System.currentTimeMillis() - 3 * 60_000L

            val live = try {
                withTimeoutOrNull(timeoutMs) {
                    candidates.forEach { provider ->
                        val signal = CancellationSignal()
                        signals.add(signal)
                        val callback = java.util.function.Consumer<Location> { loc ->
                            if (loc != null && loc.time >= oldestAcceptableMillis && !winner.isCompleted) {
                                winner.complete(loc)
                            } else {
                                val done = synchronized(lock) {
                                    remaining -= 1
                                    remaining <= 0
                                }
                                if (done && !winner.isCompleted) winner.complete(null)
                            }
                        }
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val quality = if (hasFine) {
                                    LocationRequest.QUALITY_HIGH_ACCURACY
                                } else {
                                    LocationRequest.QUALITY_BALANCED_POWER_ACCURACY
                                }
                                val req = LocationRequest.Builder(0L)
                                    .setQuality(quality)
                                    .setMaxUpdates(1)
                                    .build()
                                lm.getCurrentLocation(provider, req, signal, context.mainExecutor, callback)
                            } else {
                                lm.getCurrentLocation(provider, signal, context.mainExecutor, callback)
                            }
                        } catch (_: Throwable) {
                            val done = synchronized(lock) {
                                remaining -= 1
                                remaining <= 0
                            }
                            if (done && !winner.isCompleted) winner.complete(null)
                        }
                    }
                    winner.await()
                }
            } finally {
                signals.forEach { runCatching { it.cancel() } }
            }
            if (live != null) return live
        }

        if (!allowCachedFallback) return null

        val fallbackProviders = (candidates + listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )).distinct()

        return fallbackProviders.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }
}
