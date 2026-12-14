package com.yilai.stuff

import androidx.work.Configuration
import com.eli.screentime.ScreenTimeApp
import com.yilai.stuff.core.MiniAppController
import com.yilai.stuff.core.StuffForeground
import com.yilai.stuff.core.StuffEdgeFadeCallback
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppRole
import com.yilai.stuff.core.MiniAppSpec
import com.yilai.stuff.core.StuffConnectivityWatcher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.StuffPush
import com.yilai.stuff.core.StuffTaskBrandingCallback

class StuffApplication : ScreenTimeApp(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName(packageName)
            .build()

    override fun onCreate() {
        // Fallback for the rare case the guard provider never ran. It is a no-op once the provider
        // has opened the gate, and it sits above everything else so a failure further down still
        // leaves the attempt on record.
        runCatching { com.yilai.stuff.core.StuffBootGate.onProcessCreate(this) }
        // Deliberately outside any catch. Also only ever throws in a build that ships an injector
        // and only when it has been armed from developer options.
        com.yilai.stuff.core.StuffChannels.current.onStartupStage(com.yilai.stuff.core.StuffStartupStage.APPLICATION)
        registerMiniApps()
        super.onCreate()
        val overrides = com.yilai.stuff.core.StuffBootGate.overrides(this)
        if (applicationInfo.processName == packageName) {
            runCatching { MiniAppController.applyAll(this) }
        }
        registerActivityLifecycleCallbacks(StuffTaskBrandingCallback())
        registerActivityLifecycleCallbacks(StuffEdgeFadeCallback())
        runCatching { StuffForeground.attach(this) }
        ChannelInstaller.install(this)
        // Optional subsystems. Anything the gate told us to skip stays skipped for this run, and
        // anything that throws here is something the user can live without for one boot.
        if (applicationInfo.processName == packageName) {
            if (!overrides.pushOff) {
                runCatching {
                    StuffPush.ensureChannels(this)
                    if (StuffHubPrefs.stateFlow.value.aiSessionToken.isNotBlank()) {
                        StuffPush.schedule(this)
                    }
                }
            }
            if (!overrides.connectivityOff) {
                runCatching { StuffConnectivityWatcher.attach(this) }
            }
        }
    }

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
                    mainActivityClass = "com.eli.launcher.StuffSettingsActivity",
                    isolatedActivityClass = "com.yilai.stuff.SettingsIsolatedActivity",
                    iconRes = R.mipmap.ic_miniapp_settings,
                    role = MiniAppRole.SYSTEM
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
                    defaultIsolated = false
                )
            )
        )
    }
}
