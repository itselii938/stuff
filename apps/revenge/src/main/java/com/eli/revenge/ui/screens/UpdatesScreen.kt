package com.eli.revenge.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eli.revenge.data.UpdateStatus
import com.eli.revenge.ui.MainViewModel
import com.eli.revenge.ui.liquidCard
import kotlinx.coroutines.launch

@Composable
fun UpdatesScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val status by viewModel.updateManager.status.collectAsState()
    val scope = rememberCoroutineScope()

    val currentVersionCode = remember { viewModel.updateManager.getCurrentVersionCode() }
    val currentVersionName = remember { viewModel.updateManager.getCurrentVersionName() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text("OTA Software Updates", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Over-the-air updates from ota-wogongzuo.cloud.run",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Current Version & Status Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Installed Version", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Version $currentVersionName (Build $currentVersionCode)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { scope.launch { viewModel.updateManager.checkForUpdates() } }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Check for updates")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(14.dp))

                when (val st = status) {
                    is UpdateStatus.Idle -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Revenge is up to date.", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { scope.launch { viewModel.updateManager.checkForUpdates() } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Check for Updates")
                        }
                    }

                    is UpdateStatus.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Checking ota-wogongzuo.cloud.run...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    is UpdateStatus.Available -> {
                        Text(
                            "New Version Available: v${st.info.versionName} (Build ${st.info.versionCode})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Changelog: ${st.info.changelog}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { scope.launch { viewModel.updateManager.downloadUpdate(st.info) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download Update")
                        }
                    }

                    is UpdateStatus.Downloading -> {
                        Text("Downloading update (${st.progressPct}%)...", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        if (st.progressPct > 0) {
                            LinearProgressIndicator(
                                progress = { st.progressPct / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }

                    is UpdateStatus.ReadyToInstall -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Update downloaded and verified!", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.updateManager.installApk(st.apkFile) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Install Update Now")
                        }
                    }

                    is UpdateStatus.Error -> {
                        Text(
                            "Update error: ${st.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { scope.launch { viewModel.updateManager.checkForUpdates() } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Retry Check")
                        }
                    }
                }
            }
        }

        // Install Unknown Apps Permission Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Text("Installation Permission", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "To install OTA updates directly from the app, ensure 'Install Unknown Apps' is permitted for Revenge.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Manage Unknown Apps Permission")
                }
            }
        }
    }
}
