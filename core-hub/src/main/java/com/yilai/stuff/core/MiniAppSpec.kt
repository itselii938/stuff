package com.yilai.stuff.core

import androidx.annotation.DrawableRes

enum class StuffPermissionGroup(
    val id: String,
    val label: String,
    val description: String,
    val androidPermissions: List<String>
) {
    NOTIFICATIONS(
        id = "notifications",
        label = "Notifications",
        description = "Post alerts, timers, and background status updates",
        androidPermissions = listOf("android.permission.POST_NOTIFICATIONS")
    ),
    CAMERA(
        id = "camera",
        label = "Camera",
        description = "Take photos, record video, and scan QR codes",
        androidPermissions = listOf("android.permission.CAMERA")
    ),
    MICROPHONE(
        id = "microphone",
        label = "Microphone",
        description = "Record audio and voice input",
        androidPermissions = listOf("android.permission.RECORD_AUDIO")
    ),
    MEDIA(
        id = "media",
        label = "Photos & Media",
        description = "Browse and display photos, videos, and audio files",
        androidPermissions = listOf(
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_MEDIA_AUDIO"
        )
    ),
    LOCATION(
        id = "location",
        label = "Location",
        description = "GPS run tracking, hotspot setup, and location triggers",
        androidPermissions = listOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION"
        )
    ),
    NEARBY_BLUETOOTH(
        id = "nearby_bluetooth",
        label = "Nearby & Bluetooth",
        description = "Local Wi-Fi hotspot, BLE peers, and nearby devices",
        androidPermissions = listOf(
            "android.permission.NEARBY_WIFI_DEVICES",
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_ADVERTISE"
        )
    ),
    ACTIVITY_RECOGNITION(
        id = "activity_recognition",
        label = "Physical Activity",
        description = "Step counting and run/walk detection",
        androidPermissions = listOf("android.permission.ACTIVITY_RECOGNITION")
    ),
    CONTACTS_CALENDAR(
        id = "contacts_calendar",
        label = "Contacts & Calendar",
        description = "Read contacts and calendar events for AI tools",
        androidPermissions = listOf(
            "android.permission.READ_CONTACTS",
            "android.permission.READ_CALENDAR",
            "android.permission.WRITE_CALENDAR"
        )
    ),
    PHONE_SMS(
        id = "phone_sms",
        label = "Phone & SMS",
        description = "Phone state, call log, and SMS/MMS messaging",
        androidPermissions = listOf(
            "android.permission.READ_PHONE_STATE",
            "android.permission.CALL_PHONE",
            "android.permission.ANSWER_PHONE_CALLS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.RECEIVE_MMS",
            "android.permission.RECEIVE_WAP_PUSH"
        )
    );

    companion object {
        fun forAndroidPermission(permission: String): StuffPermissionGroup? =
            entries.firstOrNull { permission in it.androidPermissions }

        fun byId(id: String): StuffPermissionGroup? = entries.firstOrNull { it.id == id }
    }
}

/**
 * What a mini-app is allowed to be, not what folder it sits in. This is the frozen four-layer
 * model described in docs/architecture.md.
 *
 * - [OS] miniOS itself. Not a window, not in the drawer, cannot be disabled or uninstalled.
 * - [SYSTEM] shipped by Stuff and part of the shell's own furniture. Today: settings only.
 *   Visible and launchable, but cannot be disabled, frozen or counted as a user app.
 * - [USER] a normal preinstalled mini-app. Everything a user can remove or hide.
 * - [SIDELOADED] anything installed from outside the APK, so nothing we signed. Empty until the
 *   loader lands in 1.7.
 */
enum class MiniAppRole { OS, SYSTEM, USER, SIDELOADED }

data class MiniAppSpec(
    val id: String,
    val name: String,
    val defaultFolder: String,
    val mainActivityClass: String,
    val isolatedActivityClass: String,
    @DrawableRes val iconRes: Int,
    val defaultIsolated: Boolean = false,
    val permissionGroups: List<StuffPermissionGroup> = emptyList(),
    val usesLocalDatabase: Boolean = false,
    val role: MiniAppRole = MiniAppRole.USER,
    /**
     * May change miniOS state: theme, palettes, glass, island geometry, search order.
     *
     * One app carries it, and the rule is checked by [MiniAppRegistry] instead of by comparing an
     * id to "settings" somewhere in the shell. A second app claiming it is a registry bug, not a
     * runtime decision, so it fails the registration instead of quietly picking one.
     */
    val controlsMiniOs: Boolean = false
)

object MiniAppRegistry {
    @Volatile
    private var _apps: List<MiniAppSpec> = emptyList()

    val allApps: List<MiniAppSpec>
        get() = _apps

    fun registerAll(apps: List<MiniAppSpec>) {
        require(apps.count { it.controlsMiniOs } <= 1) {
            "more than one app claims controlsMiniOs: " +
                apps.filter { it.controlsMiniOs }.joinToString { it.id }
        }
        _apps = apps.toList()
    }

    fun byId(id: String): MiniAppSpec? = _apps.firstOrNull { it.id == id }

    /** The app allowed to change miniOS state, whatever it is called this release. */
    fun miniOsController(): MiniAppSpec? = _apps.firstOrNull { it.controlsMiniOs }

    /** Mini-apps the user may disable, freeze or hide. */
    fun userFacingApps(): List<MiniAppSpec> = _apps.filter { it.role == MiniAppRole.USER }

    /** Everything the drawer is allowed to show. The OS layer is never in it. */
    fun drawerApps(): List<MiniAppSpec> = _apps.filter { it.role != MiniAppRole.OS }

    /** Only these can actually be turned off. A stored id for anything else is ignored. */
    fun effectiveDisabledIds(disabled: Set<String>): Set<String> =
        disabled.filterTo(mutableSetOf()) { id -> byId(id)?.role == MiniAppRole.USER }

    fun byActivityClass(className: String): MiniAppSpec? =
        _apps.firstOrNull { it.mainActivityClass == className || it.isolatedActivityClass == className }

    fun defaultIsolatedIds(): Set<String> =
        _apps.filter { it.defaultIsolated }.mapTo(mutableSetOf()) { it.id }
}
