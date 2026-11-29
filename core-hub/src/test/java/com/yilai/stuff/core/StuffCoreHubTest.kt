package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffCoreHubTest {
    @Test
    fun stateRoundTrip() {
        val original = StuffHubState(
            isolatedAppIds = setOf("shallowseek", "particles", "lan"),
            permissionDecisions = mapOf(
                "pao" to mapOf(StuffPermissionGroup.LOCATION.id to InternalPermissionDecision.ALLOW),
                "camera" to mapOf(StuffPermissionGroup.CAMERA.id to InternalPermissionDecision.DENY),
                "sms" to mapOf(
                    StuffPermissionGroup.PHONE_SMS.id to InternalPermissionDecision.ALLOW,
                    StuffPermissionGroup.CONTACTS_CALENDAR.id to InternalPermissionDecision.ALLOW,
                    StuffPermissionGroup.NOTIFICATIONS.id to InternalPermissionDecision.DENY
                )
            ),
            themeMode = StuffThemeMode.DARK,
            dynamicColor = false,
            surfacePalette = StuffSurfacePalette.MIDNIGHT,
            glassDarkness = 0.72f,
            glassBlurDp = 18f,
            onboardingDone = true,
            otaBaseUrl = "https://ota-wogongzuo.cloud.run"
        )
        val encoded = StuffHubProvider.encodeState(original)
        val decoded = StuffHubProvider.decodeState(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun permissionGroupMapping() {
        assertEquals(
            StuffPermissionGroup.LOCATION,
            StuffPermissionGroup.forAndroidPermission("android.permission.ACCESS_FINE_LOCATION")
        )
        assertEquals(
            StuffPermissionGroup.CAMERA,
            StuffPermissionGroup.forAndroidPermission("android.permission.CAMERA")
        )
        assertTrue(StuffPermissionGroup.MEDIA.androidPermissions.contains("android.permission.READ_MEDIA_IMAGES"))
    }

    @Test
    fun phoneSmsPermissionGroupIncludesReceivePermissions() {
        val expected = listOf(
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
        assertEquals(expected, StuffPermissionGroup.PHONE_SMS.androidPermissions)
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission("android.permission.RECEIVE_SMS")
        )
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission("android.permission.RECEIVE_MMS")
        )
        assertEquals(
            StuffPermissionGroup.PHONE_SMS,
            StuffPermissionGroup.forAndroidPermission("android.permission.RECEIVE_WAP_PUSH")
        )
    }

    @Test
    fun resolvePermissionGroupsDeduplicatesAndIgnoresUngrouped() {
        val groups = resolvePermissionGroups(
            listOf(
                "android.permission.READ_SMS",
                "android.permission.RECEIVE_SMS",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.READ_CONTACTS",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.SEND_SMS"
            )
        )
        assertEquals(
            listOf(
                StuffPermissionGroup.PHONE_SMS,
                StuffPermissionGroup.CONTACTS_CALENDAR,
                StuffPermissionGroup.NOTIFICATIONS
            ),
            groups
        )
    }

    @Test
    fun multiGroupAllowPersistsAllMatchedGroupsAndSkipsSubsequentPrompt() {
        val decisions = mutableMapOf<StuffPermissionGroup, InternalPermissionDecision>()
        val requested = listOf(
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_CONTACTS",
            "android.permission.POST_NOTIFICATIONS"
        )
        val initialPlan = planPermissionLaunch(
            permissions = requested,
            isOsGranted = { true },
            decisionForGroup = { decisions[it] ?: InternalPermissionDecision.UNSET }
        )
        assertTrue(initialPlan is PermissionLaunchPlan.ShowDialog)
        val dialog = initialPlan as PermissionLaunchPlan.ShowDialog
        assertEquals(
            listOf(
                StuffPermissionGroup.PHONE_SMS,
                StuffPermissionGroup.CONTACTS_CALENDAR,
                StuffPermissionGroup.NOTIFICATIONS
            ),
            dialog.groups
        )

        val resolution = resolveDialogAction(
            action = StuffPermissionDialogAction.ALLOW,
            permissions = dialog.permissions,
            groups = dialog.groups,
            isOsGranted = { true },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(
            DialogResolution.Complete(requested.associateWith { true }),
            resolution
        )
        assertEquals(InternalPermissionDecision.ALLOW, decisions[StuffPermissionGroup.PHONE_SMS])
        assertEquals(InternalPermissionDecision.ALLOW, decisions[StuffPermissionGroup.CONTACTS_CALENDAR])
        assertEquals(InternalPermissionDecision.ALLOW, decisions[StuffPermissionGroup.NOTIFICATIONS])

        requested.forEach { perm ->
            assertTrue(
                isEffectivelyGranted(perm, isOsGranted = true) {
                    decisions[it] ?: InternalPermissionDecision.UNSET
                }
            )
        }

        val secondPlan = planPermissionLaunch(
            permissions = requested,
            isOsGranted = { true },
            decisionForGroup = { decisions[it] ?: InternalPermissionDecision.UNSET }
        )
        assertEquals(
            PermissionLaunchPlan.DirectResult(requested.associateWith { true }),
            secondPlan
        )
    }

    @Test
    fun multiGroupDenyPersistsAllMatchedGroups() {
        val decisions = mutableMapOf<StuffPermissionGroup, InternalPermissionDecision>()
        val requested = listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO")
        val groups = resolvePermissionGroups(requested)

        val resolution = resolveDialogAction(
            action = StuffPermissionDialogAction.DENY,
            permissions = requested,
            groups = groups,
            isOsGranted = { true },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(
            DialogResolution.Complete(requested.associateWith { false }),
            resolution
        )
        assertEquals(InternalPermissionDecision.DENY, decisions[StuffPermissionGroup.CAMERA])
        assertEquals(InternalPermissionDecision.DENY, decisions[StuffPermissionGroup.MICROPHONE])
        requested.forEach { perm ->
            assertFalse(
                isEffectivelyGranted(perm, isOsGranted = true) {
                    decisions[it] ?: InternalPermissionDecision.UNSET
                }
            )
        }
    }

    @Test
    fun multiGroupOnceDoesNotPersistDecisionAndPreservesExistingDecisions() {
        val decisions = mutableMapOf(
            StuffPermissionGroup.CAMERA to InternalPermissionDecision.DENY
        )
        val requested = listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO")
        val groups = resolvePermissionGroups(requested)

        val grantedOnce = resolveDialogAction(
            action = StuffPermissionDialogAction.ONCE,
            permissions = requested,
            groups = groups,
            isOsGranted = { true },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(DialogResolution.Complete(requested.associateWith { true }), grantedOnce)
        assertEquals(InternalPermissionDecision.DENY, decisions[StuffPermissionGroup.CAMERA])
        assertFalse(decisions.containsKey(StuffPermissionGroup.MICROPHONE))

        val missingOsOnce = resolveDialogAction(
            action = StuffPermissionDialogAction.ONCE,
            permissions = requested,
            groups = groups,
            isOsGranted = { it == "android.permission.CAMERA" },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(
            DialogResolution.RequestOs(listOf("android.permission.RECORD_AUDIO")),
            missingOsOnce
        )
        assertFalse(
            isEffectivelyGranted("android.permission.RECORD_AUDIO", isOsGranted = true) {
                decisions[it] ?: InternalPermissionDecision.UNSET
            }
        )
        assertTrue(
            planPermissionLaunch(
                permissions = requested,
                isOsGranted = { true },
                decisionForGroup = { decisions[it] ?: InternalPermissionDecision.UNSET }
            ) is PermissionLaunchPlan.ShowDialog
        )
    }

    @Test
    fun dismissDoesNotPersistAndReturnsFalse() {
        val decisions = mutableMapOf<StuffPermissionGroup, InternalPermissionDecision>()
        val requested = listOf("android.permission.READ_SMS", "android.permission.READ_CONTACTS")
        val resolution = resolveDialogAction(
            action = StuffPermissionDialogAction.DISMISS,
            permissions = requested,
            groups = resolvePermissionGroups(requested),
            isOsGranted = { true },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(DialogResolution.Complete(requested.associateWith { false }), resolution)
        assertTrue(decisions.isEmpty())
    }

    @Test
    fun partialGroupAllowanceStillPromptsUntilAllGroupsAllowed() {
        val decisions = mutableMapOf(
            StuffPermissionGroup.PHONE_SMS to InternalPermissionDecision.ALLOW
        )
        val requested = listOf("android.permission.READ_SMS", "android.permission.READ_CONTACTS")
        val plan = planPermissionLaunch(
            permissions = requested,
            isOsGranted = { true },
            decisionForGroup = { decisions[it] ?: InternalPermissionDecision.UNSET }
        )
        assertTrue(plan is PermissionLaunchPlan.ShowDialog)
        val dialog = plan as PermissionLaunchPlan.ShowDialog
        resolveDialogAction(
            action = StuffPermissionDialogAction.ALLOW,
            permissions = dialog.permissions,
            groups = dialog.groups,
            isOsGranted = { true },
            persistDecision = { group, decision -> decisions[group] = decision }
        )
        assertEquals(InternalPermissionDecision.ALLOW, decisions[StuffPermissionGroup.PHONE_SMS])
        assertEquals(InternalPermissionDecision.ALLOW, decisions[StuffPermissionGroup.CONTACTS_CALENDAR])
    }

    @Test
    fun ungroupedPermissionsBypassDialogAndRespectOsGrant() {
        val requested = listOf("android.permission.FOREGROUND_SERVICE")
        val missingPlan = planPermissionLaunch(
            permissions = requested,
            isOsGranted = { false },
            decisionForGroup = { InternalPermissionDecision.DENY }
        )
        assertEquals(PermissionLaunchPlan.RequestOs(requested), missingPlan)

        val grantedPlan = planPermissionLaunch(
            permissions = requested,
            isOsGranted = { true },
            decisionForGroup = { InternalPermissionDecision.DENY }
        )
        assertEquals(PermissionLaunchPlan.DirectResult(requested.associateWith { true }), grantedPlan)
        assertTrue(
            isEffectivelyGranted("android.permission.FOREGROUND_SERVICE", isOsGranted = true) {
                InternalPermissionDecision.DENY
            }
        )
        assertFalse(
            isEffectivelyGranted("android.permission.FOREGROUND_SERVICE", isOsGranted = false) {
                InternalPermissionDecision.ALLOW
            }
        )
    }

    @Test
    fun mergeOsPermissionResultsPreservesAlreadyGrantedPermissions() {
        val requested = listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO")
        val merged = mergeOsPermissionResults(
            requestedPermissions = requested,
            osResults = mapOf("android.permission.RECORD_AUDIO" to true),
            isOsGranted = { it == "android.permission.CAMERA" }
        )
        assertEquals(
            mapOf(
                "android.permission.CAMERA" to true,
                "android.permission.RECORD_AUDIO" to true
            ),
            merged
        )
    }

    @Test
    fun extractApkFromZip_extractsValidApkAndRejectsPathTraversal() {
        val tempDir = java.nio.file.Files.createTempDirectory("stuff_ota_zip_test").toFile()
        try {
            val zipFile = java.io.File(tempDir, "app.apk.zip")
            java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("META-INF/note.txt"))
                zos.write("ignore".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("app.apk"))
                zos.write("fake-apk-payload".toByteArray())
                zos.closeEntry()
            }
            val destApk = java.io.File(tempDir, "extracted.apk")
            val out = StuffOtaUpdater.extractApkFromZip(zipFile, destApk)
            assertEquals("fake-apk-payload", out?.readText())
            assertTrue(StuffOtaUpdater.isZipArchive(zipFile))
            assertFalse(StuffOtaUpdater.isApkArchive(zipFile))

            val unsafeZip = java.io.File(tempDir, "unsafe.apk.zip")
            java.util.zip.ZipOutputStream(unsafeZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("../evil.apk"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            assertEquals(null, StuffOtaUpdater.extractApkFromZip(unsafeZip, java.io.File(tempDir, "unsafe.apk")))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun prepareApk_acceptsWrappedAndBareApks() {
        val tempDir = java.nio.file.Files.createTempDirectory("stuff_prepare_apk").toFile()
        try {
            fun apkBytes(): ByteArray {
                val out = java.io.ByteArrayOutputStream()
                java.util.zip.ZipOutputStream(out).use { zos ->
                    zos.putNextEntry(java.util.zip.ZipEntry("AndroidManifest.xml"))
                    zos.write("manifest".toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(java.util.zip.ZipEntry("classes.dex"))
                    zos.write(ByteArray(256))
                    zos.closeEntry()
                }
                return out.toByteArray()
            }

            val bare = java.io.File(tempDir, "bare.apk").apply { writeBytes(apkBytes()) }
            val bareOut = StuffOtaUpdater.prepareApk(bare, java.io.File(tempDir, "bare_ready.apk"))
            assertTrue(StuffOtaUpdater.isApkArchive(bareOut))

            val wrapped = java.io.File(tempDir, "wrapped.apk.zip")
            java.util.zip.ZipOutputStream(wrapped.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("app.apk"))
                zos.write(apkBytes())
                zos.closeEntry()
            }
            val wrappedOut = StuffOtaUpdater.prepareApk(wrapped, java.io.File(tempDir, "wrapped_ready.apk"))
            assertTrue(StuffOtaUpdater.isApkArchive(wrappedOut))

            val page = java.io.File(tempDir, "portal.html").apply { writeText("<html>blocked</html>") }
            var rejected = false
            try {
                StuffOtaUpdater.prepareApk(page, java.io.File(tempDir, "page.apk"))
            } catch (_: IllegalStateException) {
                rejected = true
            }
            assertTrue(rejected)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun otaUrlsAreNormalisedAndValidated() {
        assertEquals(
            StuffOtaUpdater.DEFAULT_PROXY_BASE,
            StuffOtaUpdater.normaliseBaseUrl("not a url", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            StuffOtaUpdater.DEFAULT_PROXY_BASE,
            StuffOtaUpdater.normaliseBaseUrl("ftp://example.com", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            "http://127.0.0.1:3001",
            StuffOtaUpdater.normaliseBaseUrl(" http://127.0.0.1:3001/ ", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            "https://files.wogongzuo.dev/com.yilai.stuff.beta/app.apk.zip",
            StuffOtaUpdater.resolveUrl("/com.yilai.stuff.beta/app.apk.zip", "https://files.wogongzuo.dev/")
        )
        assertEquals(null, StuffOtaUpdater.resolveUrl("javascript:alert(1)", "https://files.wogongzuo.dev"))
        assertEquals(null, StuffOtaUpdater.resolveUrl("relative/path.zip", "https://files.wogongzuo.dev"))
    }
}
