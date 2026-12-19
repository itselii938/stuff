package com.yilai.minios.boot

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.profiles.StuffBiometricLockPolicy
import com.yilai.stuff.core.profiles.StuffLegacyMigrator
import com.yilai.stuff.core.profiles.StuffProfile
import com.yilai.stuff.core.profiles.StuffProfileIds
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffProfileRegistryState
import com.yilai.stuff.core.profiles.StuffProfileRole
import com.yilai.stuff.core.profiles.StuffSessionBiometricStore
import com.yilai.stuff.core.profiles.StuffSessionKeyHolder
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSessionSupervisor

/**
 * The `:boot` supervisor and `loginwindow` activity.
 *
 * Runs strictly in `android:process=":boot"` with zero `StuffHubProvider`, zero `StuffMiniOs`,
 * zero Haze glass, and zero miniapps. Any crash here is caught by the System Boot Gate and routed
 * directly to framework-only `:recovery` (1TR).
 *
 * Boot stages:
 *  1. Preboot: atomic legacy migration into `profiles/default/`, stale Guest cleanup, System Gate check.
 *  2. `loginwindow`: auto-boot fast path (single unlocked profile, Guest off), Lock overlay, or Profile Picker.
 *  3. Hand-off: per-profile boot gate check -> `:recovery` (Profile Mode) if broken, else launch main shell.
 */
open class StuffBootActivity : FragmentActivity() {

    private var registryState by mutableStateOf(StuffProfileRegistryState.defaultState())
    private var bootMode by mutableStateOf(StuffSessionSupervisor.MODE_BOOT)
    private var lockedProfileId by mutableStateOf<String?>(null)
    private var preselectedProfileId by mutableStateOf<String?>(null)
    private var biometricPromptNonce by mutableStateOf(0)
    private var biometricError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Stage 1: Preboot verification and one-time legacy data migration (before shell/DBs exist).
        StuffLegacyMigrator.runIfNeeded(this)

        if (StuffBootGate.systemRecoveryOnly(this)) {
            StuffBootGate.launchRecovery(this, scope = StuffBootGate.SCOPE_SYSTEM, profileId = null)
            finish()
            return
        }

        if (handleIntentAndAutoBoot(intent)) {
            return
        }

        enableEdgeToEdge()
        setContent {
            BootTheme {
                BootScreen(
                    registry = registryState,
                    mode = bootMode,
                    lockedProfileId = lockedProfileId,
                    initialSelectedId = preselectedProfileId,
                    biometricPromptNonce = biometricPromptNonce,
                    biometricError = biometricError,
                    canOfferBiometricFor = { profile -> canOfferBiometricFor(profile) },
                    onRequestBiometric = { profile ->
                        biometricError = null
                        launchBiometricPrompt(profile) {
                            unlockWithBiometrics(profile)
                        }
                    },
                    onUnlockProfile = { profile, pin ->
                        biometricError = null
                        verifyAndEnter(profile, pin)
                    },
                    onEnterUnlockedProfile = { profile ->
                        enterProfile(profile, rawDek = null)
                    },
                    onSwitchFromLock = {
                        // Switching out of a locked session logs out first so RAM/processes clear.
                        StuffSessionSupervisor.terminateActiveSession(this)
                        registryState = StuffProfileRegistry.load(this)
                        lockedProfileId = null
                        preselectedProfileId = null
                        bootMode = StuffSessionSupervisor.MODE_BOOT
                    },
                    onOpenRecovery = { profileId ->
                        StuffBootGate.launchRecovery(
                            this,
                            scope = if (profileId != null) StuffBootGate.SCOPE_PROFILE else StuffBootGate.SCOPE_SYSTEM,
                            profileId = profileId,
                        )
                    },
                    onMoveToBack = {
                        moveTaskToBack(true)
                    }
                )
            }
        }
        window.decorView.post { StuffBootGate.markBootHealthy(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentAndAutoBoot(intent)
    }

    override fun onRestart() {
        super.onRestart()
        if (bootMode == StuffSessionSupervisor.MODE_LOCK && lockedProfileId != null) {
            biometricError = null
            biometricPromptNonce++
        }
    }

    /** Returns true if this activity handed off immediately and finished itself. */
    private fun handleIntentAndAutoBoot(intent: Intent?): Boolean {
        val mode = intent?.getStringExtra(StuffSessionSupervisor.EXTRA_BOOT_MODE)
            ?: StuffSessionSupervisor.MODE_BOOT
        val targetId = intent?.getStringExtra(StuffSessionSupervisor.EXTRA_TARGET_PROFILE_ID)

        if (mode == StuffSessionSupervisor.MODE_LOGOUT || mode == StuffSessionSupervisor.MODE_SWITCH) {
            StuffSessionSupervisor.terminateActiveSession(this)
            preselectedProfileId = null
        }

        registryState = StuffProfileRegistry.load(this)
        val session = StuffSessionStore.read(this)

        if (mode == StuffSessionSupervisor.MODE_LOCK || session.isLocked) {
            val active = session.activeProfileId?.let { registryState.byId(it) }
            if (active != null && active.hasPin) {
                bootMode = StuffSessionSupervisor.MODE_LOCK
                lockedProfileId = active.id
                preselectedProfileId = active.id
                biometricError = null
                biometricPromptNonce++
                return false
            }
            // No PIN on profile: unlock straight back into the running session.
            StuffSessionStore.markUnlocked(this)
            StuffSessionSupervisor.launchShell(this)
            finish()
            return true
        }

        // Warm resume into an already unlocked active session (normal launcher tap while signed in).
        if (mode == StuffSessionSupervisor.MODE_BOOT && session.isUnlocked) {
            val active = registryState.byId(session.activeProfileId)
            if (active != null) {
                if (StuffSessionSupervisor.checkInactivityOnResume(this, allowFromBoot = true)) {
                    // Inactivity triggered lock or logout; reload state and stay on `:boot`.
                    registryState = StuffProfileRegistry.load(this)
                    val refreshed = StuffSessionStore.read(this)
                    bootMode = if (refreshed.isLocked) StuffSessionSupervisor.MODE_LOCK else StuffSessionSupervisor.MODE_BOOT
                    lockedProfileId = if (refreshed.isLocked) refreshed.activeProfileId else null
                    preselectedProfileId = if (refreshed.isLocked) refreshed.activeProfileId else null
                    if (refreshed.isLocked) {
                        biometricError = null
                        biometricPromptNonce++
                    }
                    return false
                }
                StuffBootGate.markBootHealthy(this)
                StuffSessionSupervisor.launchShell(this, clearTask = false)
                finish()
                return true
            }
        }

        // Direct switch target (e.g. user chose a specific profile from Quick Panel).
        if (mode == StuffSessionSupervisor.MODE_SWITCH && !targetId.isNullOrBlank()) {
            val target = registryState.byId(targetId)
            if (target != null && !target.hasPin) {
                return enterProfile(target, rawDek = null)
            }
            preselectedProfileId = target?.id
        }

        // Fast path: 1 unlocked persistent profile and Guest disabled -> auto-boot straight to shell.
        if (mode == StuffSessionSupervisor.MODE_BOOT && !session.isLoggedIn) {
            val auto = registryState.shouldAutoBoot()
            if (auto != null) {
                return enterProfile(auto, rawDek = null)
            }
        }

        bootMode = StuffSessionSupervisor.MODE_BOOT
        lockedProfileId = null
        return false
    }

    private fun verifyAndEnter(profile: StuffProfile, pin: String): String? {
        val dek = StuffProfileRegistry.verifyPin(this, profile.id, pin)
            ?: return "Wrong PIN."
        enterProfile(profile, rawDek = dek)
        dek.fill(0)
        return null
    }

    private fun enterProfile(profile: StuffProfile, rawDek: ByteArray?): Boolean {
        // Stage 3: Per-profile boot gate check before spawning the shell.
        if (StuffBootGate.recoveryOnly(this, profile.id)) {
            StuffBootGate.markBootHealthy(this)
            StuffBootGate.launchRecovery(this, scope = StuffBootGate.SCOPE_PROFILE, profileId = profile.id)
            finish()
            return true
        }

        val session = StuffSessionStore.read(this)
        val resumingLocked = session.isLocked && session.activeProfileId == profile.id

        val activeSession = if (!resumingLocked) {
            // Unconditionally tear down any lingering session/background-woken main process
            // so the new profile always starts in a fresh, properly scoped process.
            StuffSessionSupervisor.terminateActiveSession(this)
            if (profile.isGuest) {
                StuffLegacyMigrator.cleanupStaleGuest(this)
            } else {
                StuffProfileRegistry.update(this) { it.copy(lastProfileId = profile.id) }
            }
            StuffSessionStore.startSession(this, profile.id)
        } else {
            StuffSessionStore.markUnlocked(this)
        }

        if (rawDek != null && rawDek.isNotEmpty()) {
            StuffSessionKeyHolder.set(profile.id, rawDek)
            StuffSessionBiometricStore.seal(this, activeSession.sessionId, profile.id, rawDek)
        } else if (profile.hasPin &&
            !StuffSessionKeyHolder.hasDek(profile.id) &&
            !StuffSessionBiometricStore.hasSealed(this, activeSession.sessionId, profile.id)
        ) {
            StuffSessionBiometricStore.clear(this)
        }

        StuffBootGate.markBootHealthy(this)
        if (resumingLocked) {
            StuffSessionSupervisor.bringSessionToFrontOrLaunch(this)
        } else {
            StuffSessionSupervisor.launchShell(this, clearTask = true)
        }
        finish()
        return true
    }

    private fun canUseBiometrics(): Boolean {
        val mgr = BiometricManager.from(this)
        return mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun canOfferBiometricFor(profile: StuffProfile): Boolean {
        val session = StuffSessionStore.read(this)
        val hasKey = StuffSessionKeyHolder.hasDek(profile.id) ||
            StuffSessionBiometricStore.hasSealed(this, session.sessionId, profile.id)
        return StuffBiometricLockPolicy.canOfferBiometric(
            mode = bootMode,
            session = session,
            profile = profile,
            hardwareAvailable = canUseBiometrics(),
            hasKeyMaterial = hasKey,
        )
    }

    private fun unlockWithBiometrics(profile: StuffProfile) {
        if (StuffSessionKeyHolder.hasDek(profile.id)) {
            enterProfile(profile, rawDek = null)
            return
        }
        val session = StuffSessionStore.read(this)
        if (!session.isLocked || session.activeProfileId != profile.id) {
            biometricError = "Enter PIN to unlock."
            return
        }
        val unsealed = StuffSessionBiometricStore.unseal(this, session.sessionId, profile.id)
        if (unsealed == null || unsealed.isEmpty()) {
            biometricError = "Enter PIN to unlock."
            return
        }
        try {
            enterProfile(profile, rawDek = unsealed)
        } finally {
            unsealed.fill(0)
        }
    }

    private fun launchBiometricPrompt(profile: StuffProfile, onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ${profile.name}")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        runCatching { prompt.authenticate(info) }
    }
}

@Composable
private fun BootTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme: ColorScheme = if (dark) {
        darkColorScheme(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLow = Color(0xFF141416),
            surfaceContainerHigh = Color(0xFF1E1E22),
            primary = Color(0xFF4F8EF7),
            onPrimary = Color.White,
            onSurface = Color(0xFFF4F4F6),
            onSurfaceVariant = Color(0xFFA0A0AA),
        )
    } else {
        lightColorScheme(
            background = Color(0xFFF6F7FB),
            surface = Color(0xFFF6F7FB),
            surfaceContainerLow = Color.White,
            surfaceContainerHigh = Color(0xFFEBECEF),
            primary = Color(0xFF2563EB),
            onPrimary = Color.White,
            onSurface = Color(0xFF111114),
            onSurfaceVariant = Color(0xFF5A5A64),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun BootScreen(
    registry: StuffProfileRegistryState,
    mode: String,
    lockedProfileId: String?,
    initialSelectedId: String?,
    biometricPromptNonce: Int,
    biometricError: String?,
    canOfferBiometricFor: (StuffProfile) -> Boolean,
    onRequestBiometric: (StuffProfile) -> Unit,
    onUnlockProfile: (StuffProfile, String) -> String?,
    onEnterUnlockedProfile: (StuffProfile) -> Unit,
    onSwitchFromLock: () -> Unit,
    onOpenRecovery: (String?) -> Unit,
    onMoveToBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var selectedForPin by remember(mode, lockedProfileId, initialSelectedId) {
        mutableStateOf(
            when {
                mode == StuffSessionSupervisor.MODE_LOCK && lockedProfileId != null ->
                    registry.byId(lockedProfileId)
                initialSelectedId != null ->
                    registry.byId(initialSelectedId)?.takeIf { it.hasPin }
                else -> null
            }
        )
    }
    var pinInput by remember(selectedForPin?.id) { mutableStateOf("") }
    var pinError by remember(selectedForPin?.id) { mutableStateOf<String?>(null) }

    val isLockScreen = mode == StuffSessionSupervisor.MODE_LOCK && selectedForPin != null
    val canUnlockWithBiometric = isLockScreen &&
        selectedForPin?.let(canOfferBiometricFor) == true

    BackHandler(enabled = selectedForPin != null && !isLockScreen) {
        selectedForPin = null
        pinInput = ""
        pinError = null
    }
    BackHandler(enabled = isLockScreen) {
        onMoveToBack()
    }

    LaunchedEffect(selectedForPin?.id, canUnlockWithBiometric, biometricPromptNonce) {
        val p = selectedForPin
        if (p != null && canUnlockWithBiometric) {
            onRequestBiometric(p)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = scheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            val activePinTarget = selectedForPin
            if (activePinTarget != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isLockScreen) {
                        IconButton(onClick = {
                            selectedForPin = null
                            pinInput = ""
                            pinError = null
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBack,
                                contentDescription = "Back to profiles",
                                tint = scheme.onSurface,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        text = if (isLockScreen) "Locked" else "Sign in",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                }

                Spacer(Modifier.height(28.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ProfileAvatar(profile = activePinTarget, sizeDp = 72)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = activePinTarget.name,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isLockScreen) "Enter PIN to resume" else "Enter PIN to open",
                        fontSize = 14.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.weight(1f))

                StuffPinPad(
                    pin = pinInput,
                    onPinChange = {
                        pinInput = it
                        if (pinError != null) pinError = null
                    },
                    onSubmit = { entered ->
                        val err = onUnlockProfile(activePinTarget, entered)
                        if (err != null) {
                            pinError = err
                            pinInput = ""
                        }
                    },
                    error = biometricError ?: pinError,
                    showBiometric = canUnlockWithBiometric,
                    onBiometricClick = {
                        onRequestBiometric(activePinTarget)
                    },
                )

                Spacer(Modifier.height(20.dp))

                if (isLockScreen) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TextButton(onClick = onSwitchFromLock) {
                            Text("Switch profile (logs out)")
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "Stuff",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Choose a profile",
                    fontSize = 14.sp,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))

                val itemsList = remember(registry) {
                    buildList {
                        addAll(registry.profiles)
                        if (registry.guestEnabled) add(registry.guestProfile())
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(itemsList, key = { it.id }) { profile ->
                        ProfilePickerRow(
                            profile = profile,
                            onClick = {
                                if (profile.hasPin) {
                                    selectedForPin = profile
                                    pinInput = ""
                                    pinError = null
                                } else {
                                    onEnterUnlockedProfile(profile)
                                }
                            },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { onOpenRecovery(registry.lastProfileId) }) {
                        Text("Recovery", color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePickerRow(
    profile: StuffProfile,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(StuffRadii.largeShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.onSurface.copy(alpha = 0.13f), StuffRadii.largeShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(profile = profile, sizeDp = 46)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when (profile.role) {
                    StuffProfileRole.ADMIN -> "Admin"
                    StuffProfileRole.STANDARD -> "Standard"
                    StuffProfileRole.GUEST -> "Temporary, wiped on log out"
                },
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (profile.hasPin) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "PIN protected",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        } else if (profile.isAdmin) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = "Admin",
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ProfileAvatar(profile: StuffProfile, sizeDp: Int) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (profile.isAdmin) scheme.primary.copy(alpha = 0.14f) else scheme.surfaceContainerHigh)
            .border(
                1.dp,
                if (profile.isAdmin) scheme.primary.copy(alpha = 0.35f) else scheme.onSurface.copy(alpha = 0.13f),
                CircleShape,
            ),
    ) {
        if (profile.isGuest) {
            Icon(
                imageVector = Icons.Rounded.PersonOutline,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size((sizeDp * 0.5f).dp),
            )
        } else {
            Text(
                text = profile.initials(),
                fontSize = (sizeDp * 0.36f).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (profile.isAdmin) scheme.primary else scheme.onSurface,
            )
        }
    }
}
