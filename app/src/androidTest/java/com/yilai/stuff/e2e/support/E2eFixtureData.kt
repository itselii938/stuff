package com.yilai.stuff.e2e.support

import android.content.Context
import com.yilai.stuff.core.StuffPermissionGroup
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

data class ExpectedMiniAppContract(
    val id: String,
    val displayName: String,
    val defaultFolder: String,
    val mainActivityClass: String,
    val isolatedActivityClass: String,
    val defaultIsolated: Boolean,
    val usesLocalDatabase: Boolean,
    val permissionGroups: List<StuffPermissionGroup>
)

object E2eFixtureData {

    const val APP_PACKAGE = "com.yilai.stuff"
    const val HUB_PROVIDER_AUTHORITY = "com.yilai.stuff.hub.provider"
    const val FILE_PROVIDER_AUTHORITY = "com.yilai.stuff.fileprovider"

    const val APP_ID_CAMERA = "camera"
    const val NAME_CAMERA = "Camera"

    const val APP_ID_CHE1 = "che1"
    const val NAME_CHE1 = "车"

    const val APP_ID_SMS = "sms"
    const val NAME_SMS = "Messages"

    const val APP_ID_NOTES = "notes"
    const val NAME_NOTES = "Notes"

    const val APP_ID_PHOTOS = "photos"
    const val NAME_PHOTOS = "Photos"

    const val APP_ID_SETTINGS = "settings"
    const val NAME_SETTINGS = "Settings"

    const val LAUNCHER_ACTIVITY = "com.yilai.stuff.StuffLauncherActivity"
    const val SETTINGS_ACTIVITY = "com.eli.launcher.StuffSettingsActivity"
    const val SETTINGS_ISOLATED_ACTIVITY = "com.yilai.stuff.SettingsIsolatedActivity"

    const val CAMERA_MAIN_ACTIVITY = "com.eli.camera.MainActivity"
    const val CAMERA_ISOLATED_ACTIVITY = "com.yilai.stuff.CameraIsolatedActivity"

    const val CHE1_MAIN_ACTIVITY = "com.eli.che1.MainActivity"
    const val CHE1_ISOLATED_ACTIVITY = "com.yilai.stuff.Che1IsolatedActivity"

    const val SMS_MAIN_ACTIVITY = "com.eli.sms.MainActivity"
    const val SMS_ISOLATED_ACTIVITY = "com.yilai.stuff.SmsIsolatedActivity"

    const val NOTES_MAIN_ACTIVITY = "com.eli.notes.MainActivity"
    const val NOTES_ISOLATED_ACTIVITY = "com.yilai.stuff.NotesIsolatedActivity"

    const val CAR_APP_SERVICE = "com.eli.che1.shared.MyCarAppService"

    const val SMS_RECEIVER = "com.eli.sms.SmsReceiver"
    const val MMS_RECEIVER = "com.eli.sms.MmsReceiver"
    const val HEADLESS_SMS_SERVICE = "com.eli.sms.HeadlessSmsSendService"

    const val PERM_BROADCAST_SMS = "android.permission.BROADCAST_SMS"
    const val PERM_BROADCAST_WAP_PUSH = "android.permission.BROADCAST_WAP_PUSH"
    const val PERM_SEND_RESPOND_VIA_MESSAGE = "android.permission.SEND_RESPOND_VIA_MESSAGE"

    val EXPECTED_PHONE_SMS_PERMISSIONS: List<String> = listOf(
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

    val MINI_APP_CONTRACTS: Map<String, ExpectedMiniAppContract> = mapOf(
        APP_ID_CAMERA to ExpectedMiniAppContract(
            id = APP_ID_CAMERA,
            displayName = NAME_CAMERA,
            defaultFolder = "Media",
            mainActivityClass = CAMERA_MAIN_ACTIVITY,
            isolatedActivityClass = CAMERA_ISOLATED_ACTIVITY,
            defaultIsolated = false,
            usesLocalDatabase = false,
            permissionGroups = listOf(StuffPermissionGroup.CAMERA, StuffPermissionGroup.MICROPHONE)
        ),
        APP_ID_CHE1 to ExpectedMiniAppContract(
            id = APP_ID_CHE1,
            displayName = NAME_CHE1,
            defaultFolder = "System",
            mainActivityClass = CHE1_MAIN_ACTIVITY,
            isolatedActivityClass = CHE1_ISOLATED_ACTIVITY,
            defaultIsolated = false,
            usesLocalDatabase = true,
            permissionGroups = listOf(
                StuffPermissionGroup.LOCATION,
                StuffPermissionGroup.NEARBY_BLUETOOTH,
                StuffPermissionGroup.CAMERA,
                StuffPermissionGroup.NOTIFICATIONS
            )
        ),
        APP_ID_SMS to ExpectedMiniAppContract(
            id = APP_ID_SMS,
            displayName = NAME_SMS,
            defaultFolder = "Utilities",
            mainActivityClass = SMS_MAIN_ACTIVITY,
            isolatedActivityClass = SMS_ISOLATED_ACTIVITY,
            defaultIsolated = false,
            usesLocalDatabase = true,
            permissionGroups = listOf(
                StuffPermissionGroup.PHONE_SMS,
                StuffPermissionGroup.CONTACTS_CALENDAR,
                StuffPermissionGroup.NOTIFICATIONS
            )
        ),
        APP_ID_NOTES to ExpectedMiniAppContract(
            id = APP_ID_NOTES,
            displayName = NAME_NOTES,
            defaultFolder = "Utilities",
            mainActivityClass = NOTES_MAIN_ACTIVITY,
            isolatedActivityClass = NOTES_ISOLATED_ACTIVITY,
            defaultIsolated = false,
            usesLocalDatabase = true,
            permissionGroups = emptyList()
        )
    )

    const val PARKING_NOTE_BASIC = "B2 Pillar E4"
    const val PARKING_NOTE_UNICODE = "地下B3 🚗⚡ #12"
    val LONG_NOTE_2000: String = "LongNoteSegment-".repeat(125).take(2_000)
    val SMS_MULTIPART_200: String = "A".repeat(200)
    val SMS_UNICODE_MULTIPART: String = "你好🚗✨".repeat(50)
    val NOTES_CHECKLIST_WITH_FENCE: String = """
        # Checklist
        - [ ] outside
        ```
        - [ ] inside
        ```
    """.trimIndent()
    const val NOTES_REGEX_METACHAR_QUERY = "[ ] ( ) * + ? \\ ^ $ | ."
    const val NOTES_UNSAFE_EXPORT_TITLE = "A/B:C*D?\"<>|"

    fun createSampleCacheFile(
        context: Context,
        name: String = "e2e_cache_sample.txt",
        content: String = "stuff-e2e-cache-payload"
    ): File {
        val dir = File(context.cacheDir, "e2e_fixtures").apply { mkdirs() }
        return File(dir, name).apply {
            writeText(content, StandardCharsets.UTF_8)
        }
    }

    fun createSampleFilesFile(
        context: Context,
        name: String = "e2e_files_sample.txt",
        content: String = "stuff-e2e-files-payload"
    ): File {
        val dir = File(context.filesDir, "e2e_fixtures").apply { mkdirs() }
        return File(dir, name).apply {
            writeText(content, StandardCharsets.UTF_8)
        }
    }

    fun createMinimalJpegFile(
        context: Context,
        name: String = "e2e_sample.jpg"
    ): File {
        val dir = File(context.cacheDir, "e2e_fixtures").apply { mkdirs() }
        val file = File(dir, name)
        val bitmap = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            val out = ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            file.writeBytes(out.toByteArray())
        } finally {
            bitmap.recycle()
        }
        return file
    }
}
