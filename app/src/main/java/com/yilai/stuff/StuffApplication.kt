package com.yilai.stuff

import androidx.work.Configuration
import com.eli.screentime.ScreenTimeApp
import com.yilai.stuff.core.telemetry.StuffTelemetry
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppSpec
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.StuffTaskBrandingCallback

class StuffApplication : ScreenTimeApp(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName(packageName)
            .build()

    override fun onCreate() {
        registerMiniApps()
        super.onCreate()
        registerActivityLifecycleCallbacks(StuffTaskBrandingCallback())
        StuffTelemetry.install(this)
    }

    private fun registerMiniApps() {
        MiniAppRegistry.registerAll(
            listOf(
                MiniAppSpec(
                    id = "shallowseek",
                    name = "ShallowSeek",
                    defaultFolder = "AI",
                    mainActivityClass = "com.yilai.ai.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.ShallowSeekIsolatedActivity",
                    iconRes = com.yilai.ai.R.mipmap.ic_miniapp_shallowseek,
                    defaultIsolated = true,
                    permissionGroups = listOf(
                        StuffPermissionGroup.MICROPHONE,
                        StuffPermissionGroup.CAMERA,
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NEARBY_BLUETOOTH,
                        StuffPermissionGroup.CONTACTS_CALENDAR,
                        StuffPermissionGroup.NOTIFICATIONS
                    )
                ),
                MiniAppSpec(
                    id = "worker",
                    name = "Worker",
                    defaultFolder = "AI",
                    mainActivityClass = "com.yilai.ai.worker.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.WorkerIsolatedActivity",
                    iconRes = com.yilai.ai.worker.R.mipmap.ic_miniapp_worker,
                    permissionGroups = listOf(
                        StuffPermissionGroup.NOTIFICATIONS,
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NEARBY_BLUETOOTH,
                        StuffPermissionGroup.CAMERA,
                        StuffPermissionGroup.CONTACTS_CALENDAR,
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
                    id = "translate",
                    name = "Translate",
                    defaultFolder = "Utilities",
                    mainActivityClass = "com.eli.translate.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.TranslateIsolatedActivity",
                    iconRes = com.eli.translate.R.mipmap.ic_miniapp_translate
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
                    id = "blooket_td2",
                    name = "TD2",
                    defaultFolder = "Games",
                    mainActivityClass = "com.blooket.td2.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.BlooketTd2IsolatedActivity",
                    iconRes = com.blooket.td2.R.mipmap.ic_miniapp_blooket_td2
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
                    id = "revenge",
                    name = "Revenge",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.revenge.MainActivity",
                    isolatedActivityClass = "com.yilai.stuff.RevengeIsolatedActivity",
                    iconRes = com.eli.revenge.R.mipmap.ic_miniapp_revenge,
                    permissionGroups = listOf(
                        StuffPermissionGroup.LOCATION,
                        StuffPermissionGroup.NOTIFICATIONS
                    )
                ),
                MiniAppSpec(
                    id = "settings",
                    name = "Settings",
                    defaultFolder = "System",
                    mainActivityClass = "com.eli.launcher.StuffSettingsActivity",
                    isolatedActivityClass = "com.yilai.stuff.SettingsIsolatedActivity",
                    iconRes = R.mipmap.ic_miniapp_settings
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
                )
            )
        )
    }
}
