package com.eli.che1.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup

const val CHE1_MINI_APP_ID = "che1"

enum class Che1GroupPermissionStatus {
    GRANTED,
    HUB_DENIED,
    OS_PERMANENTLY_DENIED,
    NEEDS_RATIONALE,
    NOT_REQUESTED
}

data class Che1PermissionsState(
    val locationGranted: Boolean = false,
    val locationStatus: Che1GroupPermissionStatus = Che1GroupPermissionStatus.NOT_REQUESTED,
    val bluetoothGranted: Boolean = false,
    val bluetoothStatus: Che1GroupPermissionStatus = Che1GroupPermissionStatus.NOT_REQUESTED,
    val cameraGranted: Boolean = false,
    val cameraStatus: Che1GroupPermissionStatus = Che1GroupPermissionStatus.NOT_REQUESTED,
    val notificationsGranted: Boolean = false,
    val notificationsStatus: Che1GroupPermissionStatus = Che1GroupPermissionStatus.NOT_REQUESTED
)

object Che1Permissions {
    val LOCATION_PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    val BLUETOOTH_PERMISSIONS = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT
    )

    const val CAMERA_PERMISSION = Manifest.permission.CAMERA
    const val NOTIFICATIONS_PERMISSION = Manifest.permission.POST_NOTIFICATIONS

    fun hasAnyLocationPermission(
        context: Context,
        sessionOnceGranted: Set<StuffPermissionGroup>
    ): Boolean {
        val effective = StuffPermissionBroker.hasEffectivePermission(
            context,
            CHE1_MINI_APP_ID,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) || StuffPermissionBroker.hasEffectivePermission(
            context,
            CHE1_MINI_APP_ID,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (effective) return true
        return StuffPermissionGroup.LOCATION in sessionOnceGranted && (
            StuffPermissionBroker.isOsGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                StuffPermissionBroker.isOsGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
    }

    fun hasBluetoothPermissions(
        context: Context,
        sessionOnceGranted: Set<StuffPermissionGroup>
    ): Boolean {
        val effective = BLUETOOTH_PERMISSIONS.all {
            StuffPermissionBroker.hasEffectivePermission(context, CHE1_MINI_APP_ID, it)
        }
        if (effective) return true
        return StuffPermissionGroup.NEARBY_BLUETOOTH in sessionOnceGranted &&
            BLUETOOTH_PERMISSIONS.all { StuffPermissionBroker.isOsGranted(context, it) }
    }

    fun hasCameraPermission(
        context: Context,
        sessionOnceGranted: Set<StuffPermissionGroup>
    ): Boolean {
        if (StuffPermissionBroker.hasEffectivePermission(context, CHE1_MINI_APP_ID, CAMERA_PERMISSION)) {
            return true
        }
        return StuffPermissionGroup.CAMERA in sessionOnceGranted &&
            StuffPermissionBroker.isOsGranted(context, CAMERA_PERMISSION)
    }

    fun hasNotificationsPermission(
        context: Context,
        sessionOnceGranted: Set<StuffPermissionGroup>
    ): Boolean {
        if (StuffPermissionBroker.hasEffectivePermission(context, CHE1_MINI_APP_ID, NOTIFICATIONS_PERMISSION)) {
            return true
        }
        return StuffPermissionGroup.NOTIFICATIONS in sessionOnceGranted &&
            StuffPermissionBroker.isOsGranted(context, NOTIFICATIONS_PERMISSION)
    }

    fun inspect(
        context: Context,
        sessionOnceGranted: Set<StuffPermissionGroup>,
        attemptedOsGroups: Set<StuffPermissionGroup>
    ): Che1PermissionsState {
        val activity = context.findActivity()
        val locGranted = hasAnyLocationPermission(context, sessionOnceGranted)
        val btGranted = hasBluetoothPermissions(context, sessionOnceGranted)
        val camGranted = hasCameraPermission(context, sessionOnceGranted)
        val notifGranted = hasNotificationsPermission(context, sessionOnceGranted)

        return Che1PermissionsState(
            locationGranted = locGranted,
            locationStatus = resolveGroupStatus(
                context = context,
                activity = activity,
                group = StuffPermissionGroup.LOCATION,
                permissions = LOCATION_PERMISSIONS.toList(),
                isGranted = locGranted,
                attemptedOsGroups = attemptedOsGroups
            ),
            bluetoothGranted = btGranted,
            bluetoothStatus = resolveGroupStatus(
                context = context,
                activity = activity,
                group = StuffPermissionGroup.NEARBY_BLUETOOTH,
                permissions = BLUETOOTH_PERMISSIONS.toList(),
                isGranted = btGranted,
                attemptedOsGroups = attemptedOsGroups
            ),
            cameraGranted = camGranted,
            cameraStatus = resolveGroupStatus(
                context = context,
                activity = activity,
                group = StuffPermissionGroup.CAMERA,
                permissions = listOf(CAMERA_PERMISSION),
                isGranted = camGranted,
                attemptedOsGroups = attemptedOsGroups
            ),
            notificationsGranted = notifGranted,
            notificationsStatus = resolveGroupStatus(
                context = context,
                activity = activity,
                group = StuffPermissionGroup.NOTIFICATIONS,
                permissions = listOf(NOTIFICATIONS_PERMISSION),
                isGranted = notifGranted,
                attemptedOsGroups = attemptedOsGroups
            )
        )
    }

    private fun resolveGroupStatus(
        context: Context,
        activity: Activity?,
        group: StuffPermissionGroup,
        permissions: List<String>,
        isGranted: Boolean,
        attemptedOsGroups: Set<StuffPermissionGroup>
    ): Che1GroupPermissionStatus {
        if (isGranted) return Che1GroupPermissionStatus.GRANTED
        val hubDecision = StuffHubPrefs.getPermissionDecision(context, CHE1_MINI_APP_ID, group)
        if (hubDecision == InternalPermissionDecision.DENY) {
            return Che1GroupPermissionStatus.HUB_DENIED
        }
        val missingOs = permissions.any { !StuffPermissionBroker.isOsGranted(context, it) }
        if (!missingOs) {
            return Che1GroupPermissionStatus.NOT_REQUESTED
        }
        if (activity != null && permissions.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }) {
            return Che1GroupPermissionStatus.NEEDS_RATIONALE
        }
        if (group in attemptedOsGroups) {
            return Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED
        }
        return Che1GroupPermissionStatus.NOT_REQUESTED
    }

    fun openAppSettings(context: Context): Boolean = runCatching {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    fun openLocationSettings(context: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
