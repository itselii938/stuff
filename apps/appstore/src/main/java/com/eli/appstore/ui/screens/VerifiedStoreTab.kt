package com.eli.appstore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.appstore.domain.VerifiedAppEntry
import com.eli.appstore.domain.VerifiedCatalogDocument
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.sideload.SideloadedAppRecord
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffStateView

internal fun LazyListScope.verifiedStoreItems(
    storeState: StuffScreenState,
    catalog: VerifiedCatalogDocument?,
    installedMap: Map<String, SideloadedAppRecord>,
    busyAppId: String?,
    searchQuery: String,
    onRetry: () -> Unit,
    onInstallOrUpdate: (VerifiedAppEntry) -> Unit,
    onOpen: (String) -> Unit,
    onRequestUninstall: (VerifiedAppEntry) -> Unit
) {
    when (storeState) {
        is StuffScreenState.Loading -> {
            item(key = "store_loading") {
                StuffSkeletonRows(4)
            }
        }
        is StuffScreenState.Denied -> {
            item(key = "store_denied") {
                StuffStateView(state = storeState)
            }
        }
        is StuffScreenState.Error -> {
            item(key = "store_error") {
                StuffStateView(state = storeState)
            }
        }
        is StuffScreenState.Empty -> {
            item(key = "store_empty") {
                StuffStateView(state = storeState)
            }
        }
        is StuffScreenState.Ready -> {
            val apps = catalog?.apps.orEmpty().filter { app ->
                val q = searchQuery.trim()
                if (q.isEmpty()) true
                else app.name.contains(q, ignoreCase = true) ||
                    app.summary.contains(q, ignoreCase = true) ||
                    app.id.contains(q, ignoreCase = true)
            }
            if (apps.isEmpty()) {
                item(key = "store_no_apps") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.Storefront,
                            message = if (searchQuery.isBlank()) {
                                "No verified mini-apps published yet."
                            } else {
                                "No verified mini-apps match \"$searchQuery\"."
                            },
                            actionLabel = "Refresh",
                            onAction = onRetry
                        )
                    )
                }
            } else {
                items(apps, key = { "verified_${it.id}" }) { app ->
                    val installed = installedMap[app.id]
                    val devName = catalog?.developers?.get(app.developerId)?.displayName ?: app.developerId
                    VerifiedStoreAppCard(
                        app = app,
                        developerName = devName,
                        installed = installed,
                        isBusy = busyAppId == app.id,
                        onInstallOrUpdate = { onInstallOrUpdate(app) },
                        onOpen = { onOpen(app.id) },
                        onRequestUninstall = { onRequestUninstall(app) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VerifiedStoreAppCard(
    app: VerifiedAppEntry,
    developerName: String,
    installed: SideloadedAppRecord?,
    isBusy: Boolean,
    onInstallOrUpdate: () -> Unit,
    onOpen: () -> Unit,
    onRequestUninstall: () -> Unit
) {
    val hasUpdate = installed != null && app.versionCode > installed.versionCode
    Card(
        shape = StuffRadii.mediumShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified developer",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "$developerName · v${app.version}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (installed != null) {
                    Surface(
                        shape = StuffRadii.pillShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (hasUpdate) "Update" else "Installed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            if (app.summary.isNotBlank()) {
                Text(
                    text = app.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (app.capabilities.isNotEmpty()) {
                Text(
                    text = "Capabilities: ${app.capabilities.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    installed == null -> {
                        Button(
                            onClick = onInstallOrUpdate,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isBusy) "Verifying & installing..." else "Install")
                        }
                    }
                    hasUpdate -> {
                        Button(
                            onClick = onInstallOrUpdate,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isBusy) "Updating..." else "Update")
                        }
                        OutlinedButton(onClick = onOpen, enabled = !isBusy) {
                            Text("Open")
                        }
                        OutlinedButton(onClick = onRequestUninstall, enabled = !isBusy) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Uninstall", modifier = Modifier.size(16.dp))
                        }
                    }
                    else -> {
                        Button(
                            onClick = onOpen,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Open")
                        }
                        OutlinedButton(onClick = onRequestUninstall, enabled = !isBusy) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Uninstall")
                        }
                    }
                }
            }
        }
    }
}
