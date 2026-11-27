package com.yilai.pao.service

import android.content.Context
import android.location.Location
import com.yilai.stuff.core.StuffLocationSource
import kotlinx.coroutines.flow.Flow

/**
 * Run tracking feed. Platform LocationManager only, so it also works on builds without
 * Google Play services.
 */
class LocationClient(private val context: Context) {

    fun getLocationUpdates(intervalMillis: Long = 1000L): Flow<Location> =
        StuffLocationSource.updates(
            context = context,
            intervalMs = intervalMillis,
            minDistanceM = 1.5f,
            wantPrecise = true
        )
}
