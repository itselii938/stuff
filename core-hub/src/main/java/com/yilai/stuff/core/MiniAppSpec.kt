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
    val controlsMiniOs: Boolean = false,
    /**
     * Capabilities this app asks for: things miniOS owns the data for, not Android permissions.
     *
     * An app that declares nothing gets nothing, and a grant is stored per app, per capability, so
     * revoking one takes it away from the app that asked and from no other. Declaring is only half:
     * the data is gated at the read, in [StuffCapabilities.readCrashes].
     */
    val capabilities: List<StuffCapability> = emptyList(),
    val sideloadKind: String? = null,
    val sideloadPackage: String? = null,
    val sideloadCertSha256: String? = null,
    val sideloadRootDir: String? = null,
    val sideloadEntry: String? = null,
    val sideloadCapabilities: Set<String> = emptySet()
)

object MiniAppRegistry {
    @Volatile
    private var _builtinApps: List<MiniAppSpec> = emptyList()

    @Volatile
    private var _apps: List<MiniAppSpec> = emptyList()

    val allApps: List<MiniAppSpec>
        get() = _apps

    private val _revision = kotlinx.coroutines.flow.MutableStateFlow(0)

    /**
     * Goes up every time [allApps] actually changes. The shell's view model and the settings
     * screen each own a registry snapshot, so a `.stuffapp` installed from another screen has to
     * announce itself instead of waiting for the next process start.
     */
    val revision: kotlinx.coroutines.flow.StateFlow<Int> = _revision

    fun registerAll(apps: List<MiniAppSpec>) {
        require(apps.count { it.controlsMiniOs } <= 1) {
            "more than one app claims controlsMiniOs: " +
                apps.filter { it.controlsMiniOs }.joinToString { it.id }
        }
        _builtinApps = apps.toList()
        if (_apps != _builtinApps) {
            _apps = _builtinApps
            _revision.value = _revision.value + 1
        }
    }

    fun syncSideloaded(context: android.content.Context, defaultIconRes: Int) {
        val builtinIds = _builtinApps.mapTo(mutableSetOf()) { it.id }
        val extra = com.yilai.stuff.core.sideload.StuffSideloadStore
            .toMiniAppSpecs(context, defaultIconRes)
            .filter { it.id !in builtinIds }
        val next = _builtinApps + extra
        if (next != _apps) {
            _apps = next
            _revision.value = _revision.value + 1
        }
    }

    fun byId(id: String): MiniAppSpec? = _apps.firstOrNull { it.id == id }

    /** The app allowed to change miniOS state, whatever it is called this release. */
    fun miniOsController(): MiniAppSpec? = _apps.firstOrNull { it.controlsMiniOs }

    /** Mini-apps the user may disable, freeze or hide. */
    fun userFacingApps(): List<MiniAppSpec> =
        _apps.filter { it.role == MiniAppRole.USER || it.role == MiniAppRole.SIDELOADED }

    /** Everything the drawer is allowed to show. The OS layer is never in it. */
    fun drawerApps(): List<MiniAppSpec> = _apps.filter { it.role != MiniAppRole.OS }

    /** Only these can actually be turned off. A stored id for anything else is ignored. */
    fun effectiveDisabledIds(disabled: Set<String>): Set<String> =
        disabled.filterTo(mutableSetOf()) { id ->
            val r = byId(id)?.role
            r == MiniAppRole.USER || r == MiniAppRole.SIDELOADED
        }

    /** Bundled apps only: a sideloaded app runs on a pooled host class and is found by intent. */
    fun byActivityClass(className: String): MiniAppSpec? =
        _apps.firstOrNull {
            it.role != MiniAppRole.SIDELOADED &&
                (it.mainActivityClass == className || it.isolatedActivityClass == className)
        }

    /**
     * The spec that owns an activity instance. Sideloaded apps all run on one of four pooled host
     * classes, so the class name says nothing about which app is on screen; the launch intent does.
     */
    fun specForActivity(activity: android.app.Activity): MiniAppSpec? {
        val hosted = runCatching {
            activity.intent?.getStringExtra(com.yilai.stuff.core.sideload.StuffSideloadSlots.EXTRA_APP_ID)
        }.getOrNull()
        if (!hosted.isNullOrBlank()) {
            val spec = byId(hosted)
            if (spec?.role == MiniAppRole.SIDELOADED) return spec
        }
        return byActivityClass(activity.javaClass.name)
    }

    fun defaultIsolatedIds(): Set<String> =
        _apps.filter { it.defaultIsolated }.mapTo(mutableSetOf()) { it.id }
}

/**
 * What an app may read that miniOS owns, as opposed to what Android will let it touch.
 *
 * Today this is one entry on purpose. [DIAGNOSTICS] is a real capability with a real audience: the
 * feedback app can attach the last crashes to a report, which is worth having and worth being able
 * to take away. It is not logcat, not screen time and not another app's storage, and adding entries
 * here is how any of those would get in, so the list stays short and explicit.
 */
enum class StuffCapability(
    val id: String,
    val label: String,
    val description: String
) {
    DIAGNOSTICS(
        id = "diagnostics",
        label = "Diagnostics",
        description = "Read Stuff's own crash records and recent app events"
    );

    companion object {
        fun byId(id: String?): StuffCapability? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Where a capability grant lives, and the only place it is read.
 *
 * Stored in the same per-app decision map as permission groups, under a `cap:` prefix, because that
 * map already survives process boundaries through the hub provider, is already cleared by a settings
 * reset, and already belongs to the app id. A second store would be a second thing to reset.
 *
 * Default is denied. A key that is missing means no, and [granted] is the only way in, so an app
 * cannot get data by never having been asked.
 */
object StuffCapabilities {

    fun key(capability: StuffCapability): String = "cap:${capability.id}"

    /** Everything this app declared, whether or not any of it is granted. */
    fun declared(appId: String): List<StuffCapability> =
        MiniAppRegistry.byId(appId)?.capabilities.orEmpty()

    fun granted(context: android.content.Context, appId: String, capability: StuffCapability): Boolean {
        if (capability !in declared(appId)) return false
        return StuffHubPrefs.getDecisionByKey(context, appId, key(capability)) == InternalPermissionDecision.ALLOW
    }

    fun grant(context: android.content.Context, appId: String, capability: StuffCapability, granted: Boolean) {
        if (capability !in declared(appId)) return
        val decision = if (granted) InternalPermissionDecision.ALLOW else InternalPermissionDecision.DENY
        StuffHubPrefs.setDecisionByKey(context, appId, key(capability), decision)
    }

    /** Apps that ask for anything, for the settings screen to render. */
    fun declaringApps(): List<MiniAppSpec> = MiniAppRegistry.allApps.filter { it.capabilities.isNotEmpty() }

    /**
     * The read the capability gates.
     *
     * Returns nothing rather than throwing, because the caller is a screen that should say "no crash
     * records" the same way whether the buffer is empty or the grant is missing. Nothing else in the
     * app may read [StuffCrashLog] on another app's behalf.
     */
    fun readCrashes(context: android.content.Context, appId: String): List<StuffCrash> =
        if (granted(context, appId, StuffCapability.DIAGNOSTICS)) StuffCrashLog.all(context) else emptyList()
}
