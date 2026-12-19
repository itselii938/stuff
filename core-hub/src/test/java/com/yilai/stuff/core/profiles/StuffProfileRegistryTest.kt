package com.yilai.stuff.core.profiles

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffProfileRegistryTest {

    @Test
    fun defaultStateHasSingleUnlockedAdminAndAutoBoots() {
        val state = StuffProfileRegistryState.defaultState("Eli", nowMs = 1000L)
        assertEquals(1, state.profiles.size)
        val owner = state.profiles.first()
        assertEquals(StuffProfileIds.DEFAULT, owner.id)
        assertEquals("Eli", owner.name)
        assertTrue(owner.isAdmin)
        assertTrue(owner.allowDeviceSharedData)
        assertEquals(owner, state.shouldAutoBoot())
    }

    @Test
    fun multipleProfilesOrGuestOrPinDisablesAutoBoot() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        assertNull(base.copy(guestEnabled = true).shouldAutoBoot())

        val (withTwo, work) = StuffProfilePolicy.createProfile(
            state = base,
            name = "Work",
            role = StuffProfileRole.STANDARD,
            allowDeviceSharedData = false,
            idOverride = "p_work0001",
        )
        assertNull(withTwo.shouldAutoBoot())
        assertFalse(work.isAdmin)
        assertFalse(work.allowDeviceSharedData)

        val (pinnedSingle, dek) = StuffProfilePolicy.setPin(base, StuffProfileIds.DEFAULT, "2468")
        dek.fill(0)
        assertNull(pinnedSingle.shouldAutoBoot())
    }

    @Test(expected = IllegalArgumentException::class)
    fun cannotDemoteLastAdmin() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        StuffProfilePolicy.setRole(base, StuffProfileIds.DEFAULT, StuffProfileRole.STANDARD)
    }

    @Test(expected = IllegalArgumentException::class)
    fun cannotDeleteLastAdmin() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        StuffProfilePolicy.deleteProfile(base, StuffProfileIds.DEFAULT)
    }

    @Test
    fun canDemoteOrDeleteAdminWhenSecondAdminExists() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        val (withTwo, second) = StuffProfilePolicy.createProfile(
            base,
            name = "Backup Admin",
            role = StuffProfileRole.ADMIN,
            idOverride = "p_admin002",
        )
        val demoted = StuffProfilePolicy.setRole(withTwo, second.id, StuffProfileRole.STANDARD)
        assertFalse(demoted.byId(second.id)!!.isAdmin)

        val deleted = StuffProfilePolicy.deleteProfile(withTwo, second.id)
        assertEquals(1, deleted.profiles.size)
        assertNull(deleted.byId(second.id))
    }

    @Test
    fun pinVerifyUnwrapsSameDekAndRejectsWrongPin() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        val (withPin, createdDek) = StuffProfilePolicy.setPin(base, StuffProfileIds.DEFAULT, "13579")
        val profile = withPin.byId(StuffProfileIds.DEFAULT)!!
        assertTrue(profile.hasPin)

        val unwrapped = StuffProfileAuth.verifyAndUnwrap(profile, "13579")
        assertNotNull(unwrapped)
        assertArrayEquals(createdDek, unwrapped)
        assertNull(StuffProfileAuth.verifyAndUnwrap(profile, "00000"))

        // Admin padlock elevation succeeds for Admin PIN, fails for Standard PIN.
        assertEquals(profile.id, StuffProfilePolicy.verifyAnyAdminPin(withPin, "13579")?.id)
        assertNull(StuffProfilePolicy.verifyAnyAdminPin(withPin, "99999"))

        createdDek.fill(0)
        unwrapped?.fill(0)
    }

    @Test
    fun pinProfileWithMissingOrCorruptWrappedDekFailsClosed() {
        val base = StuffProfileRegistryState.defaultState("Eli")
        val (withPin, createdDek) = StuffProfilePolicy.setPin(base, StuffProfileIds.DEFAULT, "24680")
        val valid = withPin.byId(StuffProfileIds.DEFAULT)!!

        // A matching pin hash is not enough. Without a usable wrapped DEK the profile stays locked.
        val missingWrapped = valid.copy(wrappedDekB64 = null)
        assertNull(StuffProfileAuth.verifyAndUnwrap(missingWrapped, "24680"))
        assertFalse(StuffProfileAuth.verifyOnly(missingWrapped, "24680"))

        val blankWrapped = valid.copy(wrappedDekB64 = "   ")
        assertNull(StuffProfileAuth.verifyAndUnwrap(blankWrapped, "24680"))

        val corruptWrapped = valid.copy(wrappedDekB64 = "bm90LWEtZGVr")
        assertNull(StuffProfileAuth.verifyAndUnwrap(corruptWrapped, "24680"))

        val unwrapped = StuffProfileAuth.verifyAndUnwrap(valid, "24680")
        assertArrayEquals(createdDek, unwrapped)
        createdDek.fill(0)
        unwrapped?.fill(0)
    }

    @Test
    fun noPinProfileStillVerifiesWithoutWrappedDek() {
        val profile = StuffProfile(
            id = "p_open",
            name = "Open",
            role = StuffProfileRole.STANDARD,
            hasPin = false,
        )
        val dek = StuffProfileAuth.verifyAndUnwrap(profile, "")
        assertNotNull(dek)
        assertEquals(0, dek!!.size)
        assertTrue(StuffProfileAuth.verifyOnly(profile, ""))
    }

    @Test
    fun guestProfileInvariantsAreAlwaysEnforced() {
        val state = StuffProfileRegistryState.defaultState("Eli").copy(guestEnabled = true)
        val guest = state.byId(StuffProfileIds.GUEST)
        assertNotNull(guest)
        assertTrue(guest!!.isGuest)
        assertFalse(guest.isAdmin)
        assertFalse(guest.hasPin)
        assertFalse(guest.allowDeviceSharedData)
    }

    @Test
    fun inactivityPolicyDistinguishesLockLogoutAndScope() {
        val lockedProfile = StuffProfile(
            id = "p_work",
            name = "Work",
            role = StuffProfileRole.STANDARD,
            hasPin = true,
            inactivityAction = StuffInactivityAction.LOCK,
            inactivityTimeoutMs = 60_000L,
            inactivityScope = StuffInactivityScope.BACKGROUND_ONLY,
        )
        val bgSession = StuffActiveSession(
            activeProfileId = "p_work",
            sessionId = "s1",
            state = StuffSessionState.ACTIVE,
            startedAtMs = 1_000L,
            lastActivityMs = 10_000L,
            backgroundedAtMs = 20_000L,
        )
        // While foregrounded, BACKGROUND_ONLY never triggers.
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(lockedProfile, bgSession, isAnyForeground = true, nowMs = 999_000L),
        )
        // Before timeout elapses, stays OFF.
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(lockedProfile, bgSession, isAnyForeground = false, nowMs = 79_999L),
        )
        // Once backgrounded >= 60s, triggers LOCK.
        assertEquals(
            StuffInactivityAction.LOCK,
            StuffInactivityPolicy.evaluate(lockedProfile, bgSession, isAnyForeground = false, nowMs = 80_000L),
        )
        // ANY_IDLE triggers LOG_OUT even while foreground if no interaction for timeout.
        val idleLogoutProfile = lockedProfile.copy(
            hasPin = false,
            inactivityAction = StuffInactivityAction.LOG_OUT,
            inactivityScope = StuffInactivityScope.ANY_IDLE,
        )
        assertEquals(
            StuffInactivityAction.LOG_OUT,
            StuffInactivityPolicy.evaluate(idleLogoutProfile, bgSession, isAnyForeground = true, nowMs = 70_000L),
        )
        // LOCK without a PIN degrades safely to OFF.
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(lockedProfile.copy(hasPin = false), bgSession, isAnyForeground = false, nowMs = 90_000L),
        )
    }

    @Test
    fun inactivityPolicy_respectsPostUnlockGraceAndIgnoresStaleBackground() {
        val immediateLockProfile = StuffProfile(
            id = StuffProfileIds.DEFAULT,
            name = "Owner",
            role = StuffProfileRole.ADMIN,
            hasPin = true,
            inactivityAction = StuffInactivityAction.LOCK,
            inactivityTimeoutMs = 0L,
            inactivityScope = StuffInactivityScope.BACKGROUND_ONLY,
        )
        val justUnlocked = StuffActiveSession(
            activeProfileId = StuffProfileIds.DEFAULT,
            sessionId = "s2",
            state = StuffSessionState.ACTIVE,
            startedAtMs = 1_000L,
            unlockedAtMs = 50_000L,
            lastActivityMs = 50_000L,
            backgroundedAtMs = 50_100L,
        )
        // Inside POST_UNLOCK_GRACE_MS (2_500ms): even timeoutMs = 0 must NOT re-lock immediately.
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(immediateLockProfile, justUnlocked, isAnyForeground = false, nowMs = 51_000L),
        )

        // Stale backgroundedAtMs <= unlockedAtMs must be ignored after grace window too.
        val staleBgSession = justUnlocked.copy(backgroundedAtMs = 49_000L)
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(immediateLockProfile, staleBgSession, isAnyForeground = false, nowMs = 60_000L),
        )

        // Fresh background after unlock + grace expires triggers LOCK.
        val freshBgSession = justUnlocked.copy(backgroundedAtMs = 53_000L)
        assertEquals(
            StuffInactivityAction.LOCK,
            StuffInactivityPolicy.evaluate(immediateLockProfile, freshBgSession, isAnyForeground = false, nowMs = 53_000L),
        )
    }

    @Test
    fun activeSession_jsonRoundTripPreservesAndDefaultsUnlockedAtMs() {
        val session = StuffActiveSession(
            activeProfileId = StuffProfileIds.DEFAULT,
            sessionId = "s3",
            state = StuffSessionState.ACTIVE,
            startedAtMs = 1_000L,
            unlockedAtMs = 9_000L,
            lastActivityMs = 9_500L,
            backgroundedAtMs = 0L,
        )
        val parsed = StuffActiveSession.fromJson(session.toJson())
        assertEquals(9_000L, parsed.unlockedAtMs)

        val legacyJson = session.toJson().apply { remove("unlockedAtMs") }
        val legacyParsed = StuffActiveSession.fromJson(legacyJson)
        assertEquals(1_000L, legacyParsed.unlockedAtMs)
    }

    @Test
    fun inactivityPolicy_immediateNeverLocksWhileForegroundOrUnbackgrounded() {
        val immediateAnyIdle = StuffProfile(
            id = StuffProfileIds.DEFAULT,
            name = "Owner",
            role = StuffProfileRole.ADMIN,
            hasPin = true,
            inactivityAction = StuffInactivityAction.LOCK,
            inactivityTimeoutMs = 0L,
            inactivityScope = StuffInactivityScope.ANY_IDLE,
        )
        val foregroundSession = StuffActiveSession(
            activeProfileId = StuffProfileIds.DEFAULT,
            sessionId = "s4",
            state = StuffSessionState.ACTIVE,
            startedAtMs = 1_000L,
            unlockedAtMs = 10_000L,
            lastActivityMs = 10_000L,
            backgroundedAtMs = 0L,
        )
        // Even well past grace window, zero-timeout must NOT lock while foreground or unbackgrounded.
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(immediateAnyIdle, foregroundSession, isAnyForeground = true, nowMs = 60_000L),
        )
        assertEquals(
            StuffInactivityAction.OFF,
            StuffInactivityPolicy.evaluate(immediateAnyIdle, foregroundSession, isAnyForeground = false, nowMs = 60_000L),
        )
        // Real background after unlock + grace DOES lock.
        val realBgSession = foregroundSession.copy(backgroundedAtMs = 15_000L)
        assertEquals(
            StuffInactivityAction.LOCK,
            StuffInactivityPolicy.evaluate(immediateAnyIdle, realBgSession, isAnyForeground = false, nowMs = 15_000L),
        )
    }

    @Test
    fun biometricLockPolicy_onlyAllowsActiveLockedSessionInLockMode() {
        val profile = StuffProfile(
            id = StuffProfileIds.DEFAULT,
            name = "Owner",
            role = StuffProfileRole.ADMIN,
            hasPin = true,
            biometricEnabled = true,
        )
        val lockedSession = StuffActiveSession(
            activeProfileId = StuffProfileIds.DEFAULT,
            sessionId = "s5",
            state = StuffSessionState.LOCKED,
            startedAtMs = 1_000L,
        )
        assertTrue(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_LOCK,
                session = lockedSession,
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
        // Logout / Switch / Boot never expose biometrics.
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_LOGOUT,
                session = lockedSession,
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_SWITCH,
                session = lockedSession,
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_BOOT,
                session = lockedSession,
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
        // Missing key material, disabled biometric, or wrong profile fails closed.
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_LOCK,
                session = lockedSession,
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = false,
            )
        )
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_LOCK,
                session = lockedSession,
                profile = profile.copy(biometricEnabled = false),
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
        assertFalse(
            StuffBiometricLockPolicy.canOfferBiometric(
                mode = StuffSessionSupervisor.MODE_LOCK,
                session = lockedSession.copy(activeProfileId = "p_other"),
                profile = profile,
                hardwareAvailable = true,
                hasKeyMaterial = true,
            )
        )
    }
}
