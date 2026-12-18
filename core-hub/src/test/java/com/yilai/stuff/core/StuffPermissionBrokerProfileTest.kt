package com.yilai.stuff.core

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffPermissionBrokerProfileTest {

    @Test
    fun deviceSharedPermissionsBlockedWhenProfileDisallowsThem() {
        val sharedPerms = listOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.READ_MEDIA_IMAGES,
        )
        sharedPerms.forEach { perm ->
            assertFalse(
                "Expected $perm blocked when allowDeviceSharedData=false",
                isEffectivelyGranted(
                    permission = perm,
                    isOsGranted = true,
                    decisionForGroup = { InternalPermissionDecision.ALLOW },
                    allowDeviceSharedData = false,
                )
            )
        }

        // Non-shared permissions (e.g. CAMERA, POST_NOTIFICATIONS) still work normally.
        assertTrue(
            isEffectivelyGranted(
                permission = Manifest.permission.CAMERA,
                isOsGranted = true,
                decisionForGroup = { InternalPermissionDecision.ALLOW },
                allowDeviceSharedData = false,
            )
        )
    }

    @Test
    fun planPermissionLaunchRefusesSharedGroupsWithoutPrompting() {
        val plan = planPermissionLaunch(
            permissions = listOf(Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS),
            isOsGranted = { true },
            decisionForGroup = { InternalPermissionDecision.UNSET },
            allowDeviceSharedData = false,
        )
        assertTrue(plan is PermissionLaunchPlan.DirectResult)
        val results = (plan as PermissionLaunchPlan.DirectResult).results
        assertEquals(mapOf(Manifest.permission.READ_SMS to false, Manifest.permission.READ_CONTACTS to false), results)
    }
}
