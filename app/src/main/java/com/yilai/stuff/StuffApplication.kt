package com.yilai.stuff

import androidx.work.Configuration
import kotlinx.coroutines.launch
import com.eli.screentime.ScreenTimeApp
import com.yilai.stuff.core.StuffForeground
import com.yilai.stuff.core.StuffEdgeFadeCallback
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppRole
import com.yilai.stuff.core.MiniAppSpec
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.StuffTaskBrandingCallback

class StuffApplication : ScreenTimeApp(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName(packageName)
            .build()

    override fun onCreate() {
        // The process the recovery screen runs in, and nothing else. It is deliberately kept to the
        // gate: no miniOS, no hub, no mini-apps, no work, no AI host. Everything that can break the
        // shell is absent here, which is what lets a broken shell still have a screen that explains
        // itself. It also skips the injector hook, because making this process reproduce the shell's
        // fault would leave no screen at all, and no screen at all is the one outcome this whole
        // subsystem exists to prevent.
        if (android.app.Application.getProcessName() == RECOVERY_PROCESS) {
            runCatching { com.yilai.stuff.core.StuffBootGate.onProcessCreate(this) }
            runCatching { ChannelInstaller.install(this) }
            super.onCreate()
            return
        }
        // The gate, and only the gate. Everything below this point is either cheap enough that it
        // cannot fail, or something an activity needs before it can exist at all. miniOS itself is
        // not started here any more: see StuffMiniOs, which the shell (or a receiver that needs it)
        // asks for once the gate has said the app is allowed to run.
        runCatching { com.yilai.stuff.core.StuffBootGate.onProcessCreate(this) }
        // The channel object has to exist before the stage hook below, in every process. Only the
        // shell's process runs the beta provider, so leaving this at the end of onCreate meant the
        // hook was a no-op in :worker and all thirty :iso_* processes: a crash injected there could
        // never fire, and neither could anything else keyed on the startup stages.
        ChannelInstaller.install(this)
        // Deliberately outside any catch. Also only ever throws in a build that ships an injector
        // and only when it has been armed from developer options.
        com.yilai.stuff.core.StuffChannels.current.onStartupStage(com.yilai.stuff.core.StuffStartupStage.APPLICATION)
        // Pure data: the specs are a literal list. Activities in other processes resolve themselves
        // through it, so it has to exist in every process, not just the one with a screen.
        runCatching { registerMiniApps() }
        runCatching { com.yilai.stuff.core.StuffBackups.install(com.yilai.stuff.backup.StuffBackupSources) }
        super.onCreate()
        // Before anything else that reacts to an activity existing: when the gate has the recovery screen up
        // up, miniOS is not running, and an app with nothing under it must not run either.
        registerActivityLifecycleCallbacks(StuffRecoveryGuard())
        registerActivityLifecycleCallbacks(StuffTaskBrandingCallback())
        registerActivityLifecycleCallbacks(StuffEdgeFadeCallback())
        // An isolated mini-app process reads the hub for theme, edge fade and resume, but only the
        // shell ever asked for the state to be loaded. Without this every one of those settings is
        // the default in exactly the processes that were split off for isolation.
        // Application.getProcessName(), not applicationInfo.processName: the latter is the main
        // process name in every process, which made both branches below run in all of them.
        val process = android.app.Application.getProcessName().orEmpty()
        if (process.startsWith("$packageName:iso_")) {
            runCatching { com.yilai.stuff.core.StuffHubPrefs.refresh(this) }
        }
        runCatching { StuffForeground.attach(this) }
        // miniOS owns the AI side; this gives it something to call. Not a subsystem of its own.
        runCatching { StuffAiHost.install(this) }
        // The buffer is shared by every process, so only the main one files what is in it. A mini-app
        // that died in its own process is therefore reported from here, without that process having
        // to stay alive long enough to say anything.
        if (process == packageName) runCatching { submitPendingCrashes() }
    }

    /**
     * Anything in the crash buffer that has not been filed yet, newest first.
     *
     * Two, not four: a record from four launches ago has been overtaken, and the dedupe means a
     * repeat costs nothing after the first send. Reporting off exits before the buffer is even read,
     * so a build with reporting off does not touch the file on start.
     */
    private fun submitPendingCrashes() {
        val channel = com.yilai.stuff.core.StuffChannels.current
        if (!channel.reportsUsage) return
        val app = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                if (!channel.isUsageOptedIn(app)) return@runCatching
                com.yilai.stuff.core.StuffCrashLog.all(app)
                    .take(2)
                    .forEach { channel.submitCrash(app, it) }
            }
        }
    }

    private companion object {
        /** Where the recovery screen lives. Nothing else is in this process. */
        const val RECOVERY_PROCESS_SUFFIX = ":recovery"
    }

    private val RECOVERY_PROCESS: String get() = packageName + RECOVERY_PROCESS_SUFFIX

    private fun registerMiniApps() {
        MiniAppRegistry.registerAll(
            listOf(
                MiniAppSpec(
                    id = "shallowfind",
                    name = "ShallowFind",
                    defaultFolder = "AI",
                    mainActivityClass = "com.yilai.ai.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.ShallowFindIsolatedActivity",
                    iconRes = com.yilai.ai.R.mipmap.ic_miniapp_shallowfind,
                    defaultIsolated = true,
                    permissionGroups = listOf(
                        StuffPermissionGroup.MICROPHONE,
                        StuffPermissionGroup.CAMERA,
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NEARBY_BLUETOOTH,
                        StuffPermissionGroup.CONTACTS_CALENDAR,
                        StuffPermissionGroup.NOTIFICATIONS,
                        StuffPermissionGroup.PHONE_SMS
                    )
                ),
                MiniAppSpec(
                    id = "calculator",
                    name = "Calculator",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.calculator.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.CalculatorIsolatedActivity",
                    iconRes = com.eli.calculator.R.mipmap.ic_miniapp_calculator
                ),
                MiniAppSpec(
                    id = "clock",
                    name = "Clock",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.clock.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.ClockIsolatedActivity",
                    iconRes = com.eli.clock.R.mipmap.ic_miniapp_clock,
                    permissionGroups = listOf(StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "files",
                    name = "Files",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.files.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.FilesIsolatedActivity",
                    iconRes = com.eli.files.R.mipmap.ic_miniapp_files,
                    permissionGroups = listOf(StuffPermissionGroup.NEARBY_BLUETOOTH, StuffPermissionGroup.MEDIA)
                ),
                MiniAppSpec(
                    id = "hotspot",
                    name = "Hotspot",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.hotspot.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.HotspotIsolatedActivity",
                    iconRes = com.eli.hotspot.R.mipmap.ic_miniapp_hotspot,
                    permissionGroups = listOf(
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NEARBY_BLUETOOTH,
                        StuffPermissionGroup.NOTIFICATIONS
                    )
                ),
                MiniAppSpec(
                    id = "pao",
                    name = "跑",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.yilai.pao.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.PaoIsolatedActivity",
                    iconRes = com.yilai.pao.R.mipmap.ic_miniapp_pao,
                    permissionGroups = listOf(
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.ACTIVITY_RECOGNITION,
                        StuffPermissionGroup.NOTIFICATIONS
                    )
                ),
                MiniAppSpec(
                    id = "camera",
                    name = "Camera",
                    defaultFolder = "Media",
                    mainActivityClass = "com.eli.camera.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.CameraIsolatedActivity",
                    iconRes = com.eli.camera.R.mipmap.ic_miniapp_camera,
                    permissionGroups = listOf(StuffPermissionGroup.CAMERA, StuffPermissionGroup.MICROPHONE)
                ),
                MiniAppSpec(
                    id = "photos",
                    name = "Photos",
                    defaultFolder = "Media",
                    mainActivityClass = "com.eli.photos.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.PhotosIsolatedActivity",
                    iconRes = com.eli.photos.R.mipmap.ic_miniapp_photos,
                    permissionGroups = listOf(StuffPermissionGroup.MEDIA)
                ),
                MiniAppSpec(
                    id = "lan",
                    name = "Lan Browser",
                    defaultFolder = "Media",
                    mainActivityClass = "com.eli.lan.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.LanIsolatedActivity",
                    iconRes = com.eli.lan.R.mipmap.ic_miniapp_lan,
                    permissionGroups = listOf(StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "towerdefense",
                    name = "TD",
                    defaultFolder = "Games",
                    mainActivityClass = "com.eli.towerdefense.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.TowerDefenseIsolatedActivity",
                    iconRes = com.eli.towerdefense.R.mipmap.ic_miniapp_towerdefense
                ),
                MiniAppSpec(
                    id = "particles",
                    name = "Particles",
                    defaultFolder = "Games",
                    mainActivityClass = "com.eli.cpp.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.ParticlesIsolatedActivity",
                    iconRes = com.eli.cpp.R.mipmap.ic_miniapp_particles,
                    defaultIsolated = true
                ),
                MiniAppSpec(
                    id = "screentime",
                    name = "Screen Time",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.screentime.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.ScreenTimeIsolatedActivity",
                    iconRes = com.eli.screentime.R.mipmap.ic_miniapp_screentime,
                    permissionGroups = listOf(StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "keyboard",
                    name = "The Keyboard",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.thekeyboard.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.KeyboardIsolatedActivity",
                    iconRes = com.eli.thekeyboard.R.mipmap.ic_miniapp_keyboard
                ),
                MiniAppSpec(
                    id = "appstore",
                    name = "Commands",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.appstore.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.AppStoreIsolatedActivity",
                    iconRes = com.eli.appstore.R.mipmap.ic_miniapp_appstore
                ),
                MiniAppSpec(
                    id = "settings",
                    name = "Settings",
                    defaultFolder = "System",
                    mainActivityClass = "com.yilai.minios.StuffSettingsActivity",
                    isolatedActivityClass = "com.yilai.stuff.SettingsIsolatedActivity",
                    iconRes = R.mipmap.ic_miniapp_settings,
                    role = MiniAppRole.SYSTEM,
                    controlsMiniOs = true
                ),
                MiniAppSpec(
                    id = "che1",
                    name = "车",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.che1.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.Che1IsolatedActivity",
                    iconRes = com.eli.che1.R.mipmap.ic_miniapp_che1,
                    permissionGroups = listOf(
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NEARBY_BLUETOOTH,
                        StuffPermissionGroup.CAMERA,
                        StuffPermissionGroup.NOTIFICATIONS
                    ),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "sms",
                    name = "Messages",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.sms.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.SmsIsolatedActivity",
                    iconRes = com.eli.sms.R.mipmap.ic_miniapp_sms,
                    defaultIsolated = false,
                    permissionGroups = listOf(
                        StuffPermissionGroup.PHONE_SMS,
                        StuffPermissionGroup.CONTACTS_CALENDAR,
                        StuffPermissionGroup.MICROPHONE,
                        StuffPermissionGroup.NOTIFICATIONS
                    ),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "notes",
                    name = "Notes",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.notes.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.NotesIsolatedActivity",
                    iconRes = com.eli.notes.R.mipmap.ic_miniapp_notes,
                    defaultIsolated = false,
                    permissionGroups = emptyList(),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "lock",
                    name = "Lock",
                    defaultFolder = "System",
                    mainActivityClass = "com.yilai.lock.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.LockIsolatedActivity",
                    iconRes = com.yilai.lock.R.mipmap.ic_miniapp_lock,
                    defaultIsolated = false,
                    permissionGroups = emptyList(),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "music",
                    name = "Music",
                    defaultFolder = "Media",
                    mainActivityClass = "com.eli.music.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.MusicIsolatedActivity",
                    iconRes = com.eli.music.R.mipmap.ic_miniapp_music,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.MEDIA, StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "phone",
                    name = "Phone",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.phone.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.PhoneIsolatedActivity",
                    iconRes = com.eli.phone.R.mipmap.ic_miniapp_phone,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.CONTACTS_CALENDAR, StuffPermissionGroup.PHONE_SMS, StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = false
                ),
                MiniAppSpec(
                    id = "calendar",
                    name = "Calendar",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.calendar.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.CalendarIsolatedActivity",
                    iconRes = com.eli.calendar.R.mipmap.ic_miniapp_calendar,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.CONTACTS_CALENDAR, StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "recorder",
                    name = "Recorder",
                    defaultFolder = "Media",
                    mainActivityClass = "com.eli.recorder.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.RecorderIsolatedActivity",
                    iconRes = com.eli.recorder.R.mipmap.ic_miniapp_recorder,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.MICROPHONE),
                    usesLocalDatabase = false
                ),
                MiniAppSpec(
                    id = "weather",
                    name = "Weather",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.weather.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.WeatherIsolatedActivity",
                    iconRes = com.eli.weather.R.mipmap.ic_miniapp_weather,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.LOCATION),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "passwords",
                    name = "Passwords",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.passwords.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.PasswordsIsolatedActivity",
                    iconRes = com.eli.passwords.R.mipmap.ic_miniapp_passwords,
                    defaultIsolated = true
                ),
                MiniAppSpec(
                    id = "authenticator",
                    name = "Authenticator",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.authenticator.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.AuthenticatorIsolatedActivity",
                    iconRes = com.eli.authenticator.R.mipmap.ic_miniapp_authenticator,
                    defaultIsolated = true,
                    permissionGroups = listOf(StuffPermissionGroup.CAMERA)
                ),
                MiniAppSpec(
                    id = "email",
                    name = "Email",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.email.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.EmailIsolatedActivity",
                    iconRes = com.eli.email.R.mipmap.ic_miniapp_email,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.NOTIFICATIONS),
                    usesLocalDatabase = true
                ),
                MiniAppSpec(
                    id = "maps",
                    name = "Maps",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.maps.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.MapsIsolatedActivity",
                    iconRes = com.eli.maps.R.mipmap.ic_miniapp_maps,
                    defaultIsolated = false,
                    permissionGroups = listOf(StuffPermissionGroup.LOCATION, StuffPermissionGroup.NOTIFICATIONS)
                ),
                MiniAppSpec(
                    id = "translate",
                    name = "Translate",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.translate.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.TranslateIsolatedActivity",
                    iconRes = com.eli.translate.R.mipmap.ic_miniapp_translate,
                    defaultIsolated = false
                ),
                MiniAppSpec(
                    id = "feedback",
                    name = "Feedback",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.feedback.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.FeedbackIsolatedActivity",
                    iconRes = com.eli.feedback.R.mipmap.ic_miniapp_feedback,
                    defaultIsolated = false,
                    // The only app that asks: a report is worth more with the crash attached, and
                    // the grant is a switch the user owns, off until they say otherwise.
                    capabilities = listOf(com.yilai.stuff.core.StuffCapability.DIAGNOSTICS)
                )
            )
        )
    }
}
