package com.yilai.stuff.core

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

internal enum class StuffPermissionDialogAction {
    ALLOW,
    ONCE,
    DENY,
    DISMISS
}

internal sealed interface PermissionLaunchPlan {
    data object Empty : PermissionLaunchPlan
    data class DirectResult(val results: Map<String, Boolean>) : PermissionLaunchPlan
    data class RequestOs(val missingPermissions: List<String>) : PermissionLaunchPlan
    data class ShowDialog(
        val permissions: List<String>,
        val groups: List<StuffPermissionGroup>
    ) : PermissionLaunchPlan
}

internal sealed interface DialogResolution {
    data class Complete(val results: Map<String, Boolean>) : DialogResolution
    data class RequestOs(val missingPermissions: List<String>) : DialogResolution
}

internal fun resolvePermissionGroups(permissions: List<String>): List<StuffPermissionGroup> =
    permissions.mapNotNull { StuffPermissionGroup.forAndroidPermission(it) }.distinct()

internal fun isDeviceSharedBlocked(permission: String, allowDeviceSharedData: Boolean): Boolean {
    if (allowDeviceSharedData) return false
    val group = StuffPermissionGroup.forAndroidPermission(permission) ?: return false
    return group in StuffPermissionBroker.DEVICE_SHARED_GROUPS
}

internal fun isEffectivelyGranted(
    permission: String,
    isOsGranted: Boolean,
    allowDeviceSharedData: Boolean = true,
    decisionForGroup: (StuffPermissionGroup) -> InternalPermissionDecision
): Boolean {
    if (isDeviceSharedBlocked(permission, allowDeviceSharedData)) return false
    if (!isOsGranted) return false
    val group = StuffPermissionGroup.forAndroidPermission(permission) ?: return true
    return decisionForGroup(group) == InternalPermissionDecision.ALLOW
}

internal fun planPermissionLaunch(
    permissions: List<String>,
    isOsGranted: (String) -> Boolean,
    decisionForGroup: (StuffPermissionGroup) -> InternalPermissionDecision,
    declaredGroups: Set<StuffPermissionGroup>? = null,
    allowDeviceSharedData: Boolean = true
): PermissionLaunchPlan {
    if (permissions.isEmpty()) return PermissionLaunchPlan.Empty
    // The spec is the policy. A group the app never declared, or a device-shared group disabled
    // for this profile, is refused without a prompt.
    val askable = permissions.filter { permission ->
        if (isDeviceSharedBlocked(permission, allowDeviceSharedData)) return@filter false
        if (declaredGroups == null) return@filter true
        val group = StuffPermissionGroup.forAndroidPermission(permission)
        group == null || group in declaredGroups
    }
    if (askable.isEmpty()) return PermissionLaunchPlan.DirectResult(permissions.associateWith { false })
    val groups = resolvePermissionGroups(askable)
    val allInternallyAllowed = groups.isEmpty() || groups.all {
        decisionForGroup(it) == InternalPermissionDecision.ALLOW
    }
    if (allInternallyAllowed) {
        val missingOs = askable.filterNot(isOsGranted)
        return if (missingOs.isEmpty()) {
            PermissionLaunchPlan.DirectResult(permissions.associateWith { it in askable })
        } else {
            PermissionLaunchPlan.RequestOs(missingOs)
        }
    }
    return PermissionLaunchPlan.ShowDialog(permissions = askable, groups = groups)
}

/** Groups the app's spec declares, or null when the app is not in the registry. */
internal fun declaredGroupsFor(miniAppId: String): Set<StuffPermissionGroup>? =
    MiniAppRegistry.byId(miniAppId)?.permissionGroups?.toSet()

/**
 * Permissions this app never declared. Empty when the app is unknown, because a typo in an id would
 * otherwise deny everything that app owns; a registered app is held to its own spec.
 */
internal fun undeclaredPermissions(miniAppId: String, permissions: List<String>): Set<String> {
    val declared = declaredGroupsFor(miniAppId) ?: return emptySet()
    return permissions.filterTo(mutableSetOf()) { permission ->
        val group = StuffPermissionGroup.forAndroidPermission(permission)
        group != null && group !in declared
    }
}

internal fun resolveDialogAction(
    action: StuffPermissionDialogAction,
    permissions: List<String>,
    groups: List<StuffPermissionGroup>,
    isOsGranted: (String) -> Boolean,
    persistDecision: (StuffPermissionGroup, InternalPermissionDecision) -> Unit
): DialogResolution = when (action) {
    StuffPermissionDialogAction.DISMISS ->
        DialogResolution.Complete(permissions.associateWith { false })

    StuffPermissionDialogAction.DENY -> {
        groups.forEach { persistDecision(it, InternalPermissionDecision.DENY) }
        DialogResolution.Complete(permissions.associateWith { false })
    }

    StuffPermissionDialogAction.ONCE -> {
        val missingOs = permissions.filterNot(isOsGranted)
        if (missingOs.isEmpty()) {
            DialogResolution.Complete(permissions.associateWith { true })
        } else {
            DialogResolution.RequestOs(missingOs)
        }
    }

    StuffPermissionDialogAction.ALLOW -> {
        groups.forEach { persistDecision(it, InternalPermissionDecision.ALLOW) }
        val missingOs = permissions.filterNot(isOsGranted)
        if (missingOs.isEmpty()) {
            DialogResolution.Complete(permissions.associateWith { true })
        } else {
            DialogResolution.RequestOs(missingOs)
        }
    }
}

internal fun mergeOsPermissionResults(
    requestedPermissions: List<String>,
    osResults: Map<String, Boolean>,
    isOsGranted: (String) -> Boolean
): Map<String, Boolean> {
    if (requestedPermissions.isEmpty()) return osResults
    return requestedPermissions.associateWith { perm ->
        osResults[perm] ?: isOsGranted(perm)
    }
}

/**
 * Mini-OS internal permission broker.
 *
 * When a mini-app requests a permission:
 * 1. If the user already granted it internally for this mini-app AND the OS permission is granted,
 *    succeeds immediately without any prompt.
 * 2. Otherwise, shows Stuff's own in-app permission dialog ("Allow [MiniApp] to use [Group]?").
 * 3. If user chooses Allow / Only this time:
 *    - If the OS permission is already granted (e.g. from first-launch setup), succeeds immediately
 *      with NO Android system dialog.
 *    - If the OS permission is not yet granted, transparently falls back to requesting the OS permission.
 */
object StuffPermissionBroker {

    /** Groups backed by Android device-shared providers (SMS, Phone, Contacts, Calendar, Media). */
    val DEVICE_SHARED_GROUPS: Set<StuffPermissionGroup> = setOf(
        StuffPermissionGroup.PHONE_SMS,
        StuffPermissionGroup.CONTACTS_CALENDAR,
        StuffPermissionGroup.MEDIA,
    )

    fun allowsDeviceSharedData(context: Context): Boolean {
        val active = runCatching {
            com.yilai.stuff.core.profiles.StuffProfileRegistry.activeProfile(context)
        }.getOrNull() ?: return true
        return active.allowDeviceSharedData
    }

    fun isOsGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasEffectivePermission(context: Context, miniAppId: String, permission: String): Boolean =
        isEffectivelyGranted(
            permission = permission,
            isOsGranted = isOsGranted(context, permission),
            decisionForGroup = { group -> StuffHubPrefs.getPermissionDecision(context, miniAppId, group) },
            allowDeviceSharedData = allowsDeviceSharedData(context)
        )
}

class StuffPermissionLauncher(
    private val onLaunch: (List<String>) -> Unit
) {
    fun launch(permission: String) = onLaunch(listOf(permission))
    fun launch(permissions: Array<String>) = onLaunch(permissions.toList())
}

@Composable
fun rememberStuffPermissionLauncher(
    miniAppId: String,
    onResult: (Boolean) -> Unit
): StuffPermissionLauncher {
    return rememberStuffMultiplePermissionsLauncher(miniAppId) { map ->
        onResult(map.values.all { it })
    }
}

@Composable
fun rememberStuffMultiplePermissionsLauncher(
    miniAppId: String,
    onResult: (Map<String, Boolean>) -> Unit
): StuffPermissionLauncher {
    val context = LocalContext.current
    val appName = remember(miniAppId) { MiniAppRegistry.byId(miniAppId)?.name ?: miniAppId }
    val latestOnResult by rememberUpdatedState(onResult)

    var pendingPermissions by remember { mutableStateOf<List<String>?>(null) }
    var pendingGroups by remember { mutableStateOf<List<StuffPermissionGroup>>(emptyList()) }
    var pendingOsPermissions by remember { mutableStateOf<List<String>>(emptyList()) }

    val osLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { osResults ->
        val requested = pendingOsPermissions
        pendingOsPermissions = emptyList()
        pendingGroups.forEach { group ->
            val granted = group.androidPermissions.all { perm ->
                osResults[perm] ?: StuffPermissionBroker.isOsGranted(context, perm)
            }
            StuffChannels.current.onPermissionDecision(context, group.id, granted)
        }
        latestOnResult(
            mergeOsPermissionResults(requested, osResults) {
                StuffPermissionBroker.isOsGranted(context, it)
            }
        )
    }

    val activePerms = pendingPermissions
    val activeGroups = pendingGroups
    if (activePerms != null && activeGroups.isNotEmpty()) {
        val primaryGroup = activeGroups.first()
        val groupTitle = if (activeGroups.size == 1) {
            primaryGroup.label
        } else {
            activeGroups.joinToString(", ") { it.label }
        }
        val groupDescription = if (activeGroups.size == 1) {
            primaryGroup.description
        } else {
            activeGroups.joinToString("\n") { "• ${it.label}: ${it.description}" }
        }
        val handleAction = { action: StuffPermissionDialogAction ->
            val resolution = resolveDialogAction(
                action = action,
                permissions = activePerms,
                groups = activeGroups,
                isOsGranted = { StuffPermissionBroker.isOsGranted(context, it) },
                persistDecision = { group, decision ->
                    StuffHubPrefs.setPermissionDecision(context, miniAppId, group, decision)
                }
            )
            pendingPermissions = null
            pendingGroups = emptyList()
            when (resolution) {
                is DialogResolution.Complete -> latestOnResult(resolution.results)
                is DialogResolution.RequestOs -> {
                    pendingOsPermissions = activePerms
                    osLauncher.launch(resolution.missingPermissions.toTypedArray())
                }
            }
        }

        AlertDialog(
            onDismissRequest = { handleAction(StuffPermissionDialogAction.DISMISS) },
            icon = { Icon(Icons.Default.Security, contentDescription = null) },
            title = {
                Text(
                    text = "Allow $appName to use $groupTitle?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column {
                    Text(
                        text = groupDescription,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { handleAction(StuffPermissionDialogAction.DENY) }
                        ) {
                            Text("Deny")
                        }
                        OutlinedButton(
                            onClick = { handleAction(StuffPermissionDialogAction.ONCE) },
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("Once")
                        }
                        Button(
                            onClick = { handleAction(StuffPermissionDialogAction.ALLOW) },
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("Allow")
                        }
                    }
                }
            },
            shape = RoundedCornerShape(28.dp)
        )
    }

    return remember(miniAppId, context) {
        StuffPermissionLauncher { perms ->
            val allowShared = StuffPermissionBroker.allowsDeviceSharedData(context)
            val refused = undeclaredPermissions(miniAppId, perms) +
                perms.filter { isDeviceSharedBlocked(it, allowShared) }
            val asked = perms.filterNot { it in refused }
            val refusedResult = refused.associateWith { false }
            when (val plan = planPermissionLaunch(
                permissions = asked,
                isOsGranted = { StuffPermissionBroker.isOsGranted(context, it) },
                decisionForGroup = { StuffHubPrefs.getPermissionDecision(context, miniAppId, it) },
                allowDeviceSharedData = allowShared
            )) {
                PermissionLaunchPlan.Empty -> latestOnResult(refusedResult)
                is PermissionLaunchPlan.DirectResult -> latestOnResult(plan.results + refusedResult)
                is PermissionLaunchPlan.RequestOs -> {
                    pendingOsPermissions = asked
                    osLauncher.launch(plan.missingPermissions.toTypedArray())
                }
                is PermissionLaunchPlan.ShowDialog -> {
                    pendingPermissions = plan.permissions
                    pendingGroups = plan.groups
                }
            }
        }
    }
}

/**
 * Helper for non-Compose activities (e.g. Hotspot) to show Stuff's internal permission prompt.
 */
fun requestStuffPermissionsDialog(
    activity: Activity,
    miniAppId: String,
    permissions: Array<String>,
    requestCode: Int,
    onGranted: () -> Unit,
    onDenied: () -> Unit = {}
) {
    val perms = permissions.toList()
    // Same rule as the Compose path: anything the spec did not declare, or device-shared groups
    // disabled for this profile, is refused before a prompt.
    val allowShared = StuffPermissionBroker.allowsDeviceSharedData(activity)
    if (undeclaredPermissions(miniAppId, perms).isNotEmpty() ||
        perms.any { isDeviceSharedBlocked(it, allowShared) }
    ) {
        onDenied()
        return
    }
    val groups = resolvePermissionGroups(perms)
    val primaryGroup = groups.firstOrNull()
    val allInternallyAllowed = primaryGroup != null && groups.all {
        StuffHubPrefs.getPermissionDecision(activity, miniAppId, it) == InternalPermissionDecision.ALLOW
    }
    if (allInternallyAllowed) {
        val missingOs = perms.filterNot { StuffPermissionBroker.isOsGranted(activity, it) }
        if (missingOs.isEmpty()) onGranted()
        else ActivityCompat.requestPermissions(activity, missingOs.toTypedArray(), requestCode)
        return
    }
    val appName = MiniAppRegistry.byId(miniAppId)?.name ?: miniAppId
    val groupLabel = primaryGroup?.label ?: "Permissions"
    val desc = primaryGroup?.description ?: "Allow $appName to use requested permissions?"
    android.app.AlertDialog.Builder(activity)
        .setTitle("Allow $appName to use $groupLabel?")
        .setPositiveButton("Allow") { _, _ ->
            groups.forEach {
                StuffHubPrefs.setPermissionDecision(activity, miniAppId, it, InternalPermissionDecision.ALLOW)
            }
            val missingOs = perms.filterNot { StuffPermissionBroker.isOsGranted(activity, it) }
            if (missingOs.isEmpty()) onGranted()
            else ActivityCompat.requestPermissions(activity, missingOs.toTypedArray(), requestCode)
        }
        .setNeutralButton("Once") { _, _ ->
            val missingOs = perms.filterNot { StuffPermissionBroker.isOsGranted(activity, it) }
            if (missingOs.isEmpty()) onGranted()
            else ActivityCompat.requestPermissions(activity, missingOs.toTypedArray(), requestCode)
        }
        .setNegativeButton("Deny") { _, _ ->
            groups.forEach {
                StuffHubPrefs.setPermissionDecision(activity, miniAppId, it, InternalPermissionDecision.DENY)
            }
            onDenied()
        }
        .show()
}
