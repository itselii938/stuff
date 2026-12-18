package com.yilai.minios.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.minios.boot.StuffPinPad
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.profiles.StuffAdminElevation
import com.yilai.stuff.core.profiles.StuffInactivityAction
import com.yilai.stuff.core.profiles.StuffInactivityScope
import com.yilai.stuff.core.profiles.StuffProfile
import com.yilai.stuff.core.profiles.StuffProfilePolicy
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffProfileRole
import com.yilai.stuff.core.profiles.StuffSessionKeyHolder
import com.yilai.stuff.core.profiles.StuffSessionKeyService
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSessionSupervisor

private val TIMEOUT_OPTIONS: List<Pair<String, Long>> = listOf(
    "Immediately" to 0L,
    "1 min" to 60_000L,
    "5 min" to 300_000L,
    "15 min" to 900_000L,
    "30 min" to 1_800_000L,
)

/**
 * Wraps an Admin-only Settings section (Updates, Developer Options, Process Isolation) with a
 * macOS padlock-style Admin PIN gate when the active profile is Standard or Guest.
 */
@Composable
internal fun AdminPadlockGate(
    contentPadding: PaddingValues,
    sectionTitle: String,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var elevationVersion by remember { mutableIntStateOf(0) }
    val unlocked = remember(elevationVersion) { StuffAdminElevation.isElevated(context) }
    var showAdminPinDialog by remember { mutableStateOf(false) }

    if (unlocked) {
        content()
        return
    }

    val hasAdminPin = remember(elevationVersion) { StuffProfileRegistry.hasAnyAdminPin(context) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Card(
                shape = StuffRadii.largeShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "$sectionTitle is locked",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = if (hasAdminPin) {
                            "Only Admin profiles can change $sectionTitle. Enter an Admin PIN to unlock temporarily."
                        } else {
                            "Only Admin profiles can change $sectionTitle. Set a PIN on an Admin profile or switch to an Admin profile."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasAdminPin) {
                            Button(
                                onClick = { showAdminPinDialog = true },
                                shape = StuffRadii.pillShape,
                            ) {
                                Text("Unlock with Admin PIN")
                            }
                        }
                        OutlinedButton(
                            onClick = { StuffSessionSupervisor.requestLogout(context) },
                            shape = StuffRadii.pillShape,
                        ) {
                            Text("Switch profile")
                        }
                    }
                }
            }
        }
    }

    if (showAdminPinDialog) {
        AdminPinUnlockDialog(
            onDismiss = { showAdminPinDialog = false },
            onUnlocked = {
                showAdminPinDialog = false
                elevationVersion++
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StuffProfilesSettingsContent(
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val registry = remember(refreshTick) { StuffProfileRegistry.load(context) }
    val activeId = remember(refreshTick) { StuffSessionStore.activeProfileId(context) }
    val activeProfile = remember(registry, activeId) { registry.byId(activeId) ?: registry.profiles.first() }
    val adminUnlocked = remember(refreshTick) { StuffAdminElevation.isElevated(context) }
    val hasAdminPin = remember(registry) { registry.profiles.any { it.isAdmin && it.hasPin } }
    val adminCount = remember(registry) { registry.profiles.count { it.isAdmin } }

    var showPinSetup by remember { mutableStateOf(false) }
    var showAdminUnlock by remember { mutableStateOf(false) }
    var showAddProfile by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<StuffProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<StuffProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Active profile card + quick actions
        item(key = "active_card") {
            Card(
                shape = StuffRadii.largeShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsProfileAvatar(profile = activeProfile, sizeDp = 50)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = activeProfile.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (activeProfile.role) {
                                    StuffProfileRole.ADMIN -> "Admin profile"
                                    StuffProfileRole.STANDARD -> "Standard profile"
                                    StuffProfileRole.GUEST -> "Guest profile, erased on log out"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (activeProfile.hasPin) {
                            Button(
                                onClick = { StuffSessionSupervisor.lockActiveSession(context) },
                                shape = StuffRadii.pillShape,
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lock")
                            }
                        }
                        OutlinedButton(
                            onClick = { StuffSessionSupervisor.requestLogout(context) },
                            shape = StuffRadii.pillShape,
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Switch profile")
                        }
                        OutlinedButton(
                            onClick = { StuffSessionSupervisor.requestLogout(context) },
                            shape = StuffRadii.pillShape,
                        ) {
                            Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Log out")
                        }
                    }
                }
            }
        }

        // 2. Own PIN and inactivity policy (persistent profiles only)
        if (!activeProfile.isGuest) {
            item(key = "own_security") {
                Card(
                    shape = StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "Profile lock & inactivity",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (activeProfile.hasPin) "Profile PIN is set" else "No PIN set",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = if (activeProfile.hasPin) {
                                        "Protects sign-in, lock screen and vault keys."
                                    } else {
                                        "Add a PIN to lock this profile and seal its vault key."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { showPinSetup = true },
                                shape = StuffRadii.pillShape,
                            ) {
                                Text(if (activeProfile.hasPin) "Change" else "Set PIN")
                            }
                        }

                        if (activeProfile.hasPin) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Biometric unlock", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Allow fingerprint or face at the lock screen.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = activeProfile.biometricEnabled,
                                    onCheckedChange = { enabled ->
                                        StuffProfileRegistry.update(context) {
                                            StuffProfilePolicy.setBiometricEnabled(it, activeProfile.id, enabled)
                                        }
                                        refreshTick++
                                    },
                                )
                            }
                            TextButton(
                                onClick = {
                                    StuffProfileRegistry.clearPin(context, activeProfile.id)
                                    StuffSessionKeyHolder.clear()
                                    StuffSessionKeyService.pushToBoot(context, activeProfile.id, null)
                                    refreshTick++
                                    Toast.makeText(context, "PIN removed", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Remove PIN", color = MaterialTheme.colorScheme.error)
                            }
                        }

                        HorizontalDivider()

                        Text(
                            text = "When inactive",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Lock keeps open apps in memory. Log out closes the session and returns to sign-in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        val actions = listOf(
                            StuffInactivityAction.OFF to "Off",
                            StuffInactivityAction.LOCK to "Lock",
                            StuffInactivityAction.LOG_OUT to "Log out",
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            actions.forEachIndexed { idx, (action, label) ->
                                val enabled = action != StuffInactivityAction.LOCK || activeProfile.hasPin
                                SegmentedButton(
                                    selected = activeProfile.inactivityAction == action,
                                    enabled = enabled,
                                    onClick = {
                                        StuffProfileRegistry.update(context) {
                                            StuffProfilePolicy.setInactivityPolicy(
                                                it,
                                                activeProfile.id,
                                                action,
                                                activeProfile.inactivityTimeoutMs,
                                                activeProfile.inactivityScope,
                                            )
                                        }
                                        refreshTick++
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = actions.size),
                                ) {
                                    Text(label)
                                }
                            }
                        }

                        if (activeProfile.inactivityAction != StuffInactivityAction.OFF) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TIMEOUT_OPTIONS.forEach { (label, ms) ->
                                    FilterChip(
                                        selected = activeProfile.inactivityTimeoutMs == ms,
                                        onClick = {
                                            StuffProfileRegistry.update(context) {
                                                StuffProfilePolicy.setInactivityPolicy(
                                                    it,
                                                    activeProfile.id,
                                                    activeProfile.inactivityAction,
                                                    ms,
                                                    if (ms == 0L) StuffInactivityScope.BACKGROUND_ONLY else activeProfile.inactivityScope,
                                                )
                                            }
                                            refreshTick++
                                        },
                                        label = { Text(label) },
                                    )
                                }
                            }

                            val scopes = listOf(
                                StuffInactivityScope.BACKGROUND_ONLY to "When leaving Stuff",
                                StuffInactivityScope.ANY_IDLE to "Any inactivity",
                            )
                            val effectiveScope = if (activeProfile.inactivityTimeoutMs == 0L) {
                                StuffInactivityScope.BACKGROUND_ONLY
                            } else {
                                activeProfile.inactivityScope
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                scopes.forEachIndexed { idx, (scope, label) ->
                                    SegmentedButton(
                                        selected = effectiveScope == scope,
                                        enabled = !(scope == StuffInactivityScope.ANY_IDLE && activeProfile.inactivityTimeoutMs == 0L),
                                        onClick = {
                                            StuffProfileRegistry.update(context) {
                                                StuffProfilePolicy.setInactivityPolicy(
                                                    it,
                                                    activeProfile.id,
                                                    activeProfile.inactivityAction,
                                                    activeProfile.inactivityTimeoutMs,
                                                    scope,
                                                )
                                            }
                                            refreshTick++
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = scopes.size),
                                    ) {
                                        Text(label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. macOS padlock bar for Standard/Guest users
        if (!activeProfile.isAdmin) {
            item(key = "padlock") {
                Card(
                    shape = StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (adminUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (adminUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (adminUnlocked) "Admin changes unlocked" else "Admin settings locked",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = when {
                                    adminUnlocked -> "Temporary access while you stay in Settings."
                                    hasAdminPin -> "Enter an Admin PIN to manage profiles."
                                    else -> "Set a PIN on an Admin profile or switch to an Admin."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (adminUnlocked) {
                            TextButton(onClick = {
                                StuffAdminElevation.clear()
                                refreshTick++
                            }) { Text("Lock") }
                        } else if (hasAdminPin) {
                            OutlinedButton(
                                onClick = { showAdminUnlock = true },
                                shape = StuffRadii.pillShape,
                            ) { Text("Unlock") }
                        }
                    }
                }
            }
        }

        // 4. All profiles list + Admin controls
        item(key = "profiles_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "All profiles",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (adminUnlocked) {
                    Button(
                        onClick = { showAddProfile = true },
                        shape = StuffRadii.pillShape,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add profile")
                    }
                }
            }
        }

        items(registry.profiles, key = { it.id }) { profile ->
            val isCurrent = profile.id == activeProfile.id
            Card(
                shape = StuffRadii.largeShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = adminUnlocked) { editingProfile = profile },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsProfileAvatar(profile = profile, sizeDp = 42)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (isCurrent) "${profile.name} (Active)" else profile.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sharedLabel = if (profile.allowDeviceSharedData) "Device-shared on" else "Device-shared off"
                        Text(
                            text = "${if (profile.isAdmin) "Admin" else "Standard"}, $sharedLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (profile.hasPin) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "PIN protected",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    } else if (profile.isAdmin) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Admin",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // 5. Guest profile toggle
        item(key = "guest_toggle") {
            Card(
                shape = StuffRadii.largeShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Guest profile",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Temporary profile shown on sign-in. Everything is erased when Guest logs out.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = registry.guestEnabled,
                        enabled = adminUnlocked,
                        onCheckedChange = { enabled ->
                            StuffProfileRegistry.update(context) { it.copy(guestEnabled = enabled) }
                            refreshTick++
                        },
                    )
                }
            }
        }
    }

    if (showPinSetup) {
        PinSetupDialog(
            profileName = activeProfile.name,
            onDismiss = { showPinSetup = false },
            onPinConfirmed = { newPin ->
                val dek = StuffProfileRegistry.setPin(context, activeProfile.id, newPin)
                StuffSessionKeyHolder.set(activeProfile.id, dek)
                StuffSessionKeyService.pushToBoot(context, activeProfile.id, dek)
                dek.fill(0)
                showPinSetup = false
                refreshTick++
                Toast.makeText(context, "PIN saved", Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showAdminUnlock) {
        AdminPinUnlockDialog(
            onDismiss = { showAdminUnlock = false },
            onUnlocked = {
                showAdminUnlock = false
                refreshTick++
            },
        )
    }

    if (showAddProfile) {
        AddProfileDialog(
            onDismiss = { showAddProfile = false },
            onCreate = { name, role, pin, allowShared ->
                StuffProfileRegistry.createProfile(
                    context = context,
                    name = name,
                    role = role,
                    pin = pin,
                    allowDeviceSharedData = allowShared,
                )
                showAddProfile = false
                refreshTick++
                Toast.makeText(context, "$name created", Toast.LENGTH_SHORT).show()
            },
        )
    }

    editingProfile?.let { target ->
        val isLastAdmin = target.isAdmin && adminCount <= 1
        val isCurrent = target.id == activeProfile.id
        EditProfileDialog(
            profile = target,
            isLastAdmin = isLastAdmin,
            isCurrent = isCurrent,
            onDismiss = { editingProfile = null },
            onSave = { newName, newRole, allowShared ->
                StuffProfileRegistry.update(context) { state ->
                    var next = StuffProfilePolicy.renameProfile(state, target.id, newName)
                    if (newRole != target.role) {
                        next = StuffProfilePolicy.setRole(next, target.id, newRole)
                    }
                    next = StuffProfilePolicy.setAllowDeviceSharedData(next, target.id, allowShared)
                    next
                }
                editingProfile = null
                refreshTick++
            },
            onResetPin = {
                StuffProfileRegistry.clearPin(context, target.id)
                editingProfile = null
                refreshTick++
                Toast.makeText(context, "${target.name} PIN cleared", Toast.LENGTH_SHORT).show()
            },
            onRequestDelete = {
                editingProfile = null
                deletingProfile = target
            },
        )
    }

    deletingProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("Delete ${target.name}?") },
            text = {
                Text("All Stuff data, settings and vaults inside ${target.name} will be permanently deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching { StuffProfileRegistry.deleteProfile(context, target.id) }
                        deletingProfile = null
                        refreshTick++
                        Toast.makeText(context, "${target.name} deleted", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProfile = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsProfileAvatar(profile: StuffProfile, sizeDp: Int) {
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

@Composable
internal fun AdminPinUnlockDialog(
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Admin PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter an Admin profile's PIN to unlock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StuffPinPad(
                    pin = pin,
                    onPinChange = {
                        pin = it
                        error = null
                    },
                    onSubmit = { entered ->
                        val admin = StuffProfileRegistry.verifyAnyAdminPin(context, entered)
                        if (admin != null) {
                            StuffAdminElevation.grant(admin.id)
                            onUnlocked()
                        } else {
                            error = "Wrong Admin PIN."
                            pin = ""
                        }
                    },
                    error = error,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PinSetupDialog(
    profileName: String,
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit,
) {
    var firstPin by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (firstPin == null) "Set PIN for $profileName" else "Confirm PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (firstPin == null) "Choose 4 to 8 digits." else "Enter the same PIN again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StuffPinPad(
                    pin = pin,
                    onPinChange = {
                        pin = it
                        error = null
                    },
                    onSubmit = { entered ->
                        val expected = firstPin
                        if (expected == null) {
                            firstPin = entered
                            pin = ""
                        } else if (expected == entered) {
                            onPinConfirmed(entered)
                        } else {
                            error = "PINs did not match. Try again."
                            firstPin = null
                            pin = ""
                        }
                    },
                    error = error,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun AddProfileDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, role: StuffProfileRole, pin: String?, allowShared: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(StuffProfileRole.STANDARD) }
    var allowShared by remember { mutableStateOf(false) }
    var wantPin by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var pinStep by remember { mutableStateOf(false) }

    if (pinStep) {
        AlertDialog(
            onDismissRequest = { pinStep = false },
            title = { Text("Set PIN for ${name.ifBlank { "new profile" }}") },
            text = {
                StuffPinPad(
                    pin = pin,
                    onPinChange = { pin = it },
                    onSubmit = { entered ->
                        onCreate(name, role, entered, if (role == StuffProfileRole.ADMIN) true else allowShared)
                    },
                )
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pinStep = false }) { Text("Back") }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val roles = listOf(StuffProfileRole.STANDARD to "Standard", StuffProfileRole.ADMIN to "Admin")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    roles.forEachIndexed { idx, (r, label) ->
                        SegmentedButton(
                            selected = role == r,
                            onClick = {
                                role = r
                                if (r == StuffProfileRole.ADMIN) allowShared = true
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = roles.size),
                        ) { Text(label) }
                    }
                }
                if (role == StuffProfileRole.STANDARD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Allow device-shared data", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "SMS, Phone, Contacts, Calendar and Photos are shared by Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = allowShared, onCheckedChange = { allowShared = it })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Set a PIN now", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = wantPin, onCheckedChange = { wantPin = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    if (wantPin) {
                        pin = ""
                        pinStep = true
                    } else {
                        onCreate(name, role, null, if (role == StuffProfileRole.ADMIN) true else allowShared)
                    }
                },
            ) { Text(if (wantPin) "Next" else "Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EditProfileDialog(
    profile: StuffProfile,
    isLastAdmin: Boolean,
    isCurrent: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, role: StuffProfileRole, allowShared: Boolean) -> Unit,
    onResetPin: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var role by remember(profile.id) { mutableStateOf(profile.role) }
    var allowShared by remember(profile.id) { mutableStateOf(profile.allowDeviceSharedData) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${profile.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val roles = listOf(StuffProfileRole.STANDARD to "Standard", StuffProfileRole.ADMIN to "Admin")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    roles.forEachIndexed { idx, (r, label) ->
                        SegmentedButton(
                            selected = role == r,
                            enabled = !(isLastAdmin && r != StuffProfileRole.ADMIN),
                            onClick = {
                                role = r
                                if (r == StuffProfileRole.ADMIN) allowShared = true
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = roles.size),
                        ) { Text(label) }
                    }
                }
                if (role == StuffProfileRole.STANDARD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Allow device-shared data", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "SMS, Phone, Contacts, Calendar and Photos are shared by Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = allowShared, onCheckedChange = { allowShared = it })
                    }
                }
                if (profile.hasPin) {
                    TextButton(onClick = onResetPin) {
                        Text("Clear PIN")
                    }
                }
                if (!isLastAdmin && !isCurrent) {
                    OutlinedButton(
                        onClick = onRequestDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = StuffRadii.pillShape,
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete profile")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onSave(name, role, if (role == StuffProfileRole.ADMIN) true else allowShared) },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
