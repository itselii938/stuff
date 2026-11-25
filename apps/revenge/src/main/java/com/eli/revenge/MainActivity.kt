package com.eli.revenge

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eli.revenge.ui.MainViewModel
import com.eli.revenge.ui.screens.*
import com.eli.revenge.ui.theme.RevengeTheme

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val permissions = mutableListOf(
            Manifest.permission.VIBRATE,
            Manifest.permission.MODIFY_AUDIO_SETTINGS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            permissions.add(Manifest.permission.FOREGROUND_SERVICE_DATA_SYNC)
            permissions.add(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
        }

        val missingPerms = permissions.filter {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "revenge", it)
        }
        if (missingPerms.isNotEmpty()) {
            com.yilai.stuff.core.requestStuffPermissionsDialog(
                activity = this,
                miniAppId = "revenge",
                permissions = missingPerms.toTypedArray(),
                requestCode = 9003,
                onGranted = {}
            )
        }

        setContent {
            RevengeTheme {
                MainApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp() {
    val navController = rememberNavController()
    val viewModel: MainViewModel = viewModel()
    val session by viewModel.currentSession.collectAsState()
    val isTemp by viewModel.isTempActive.collectAsState()

    var showTempLoginDialog by remember { mutableStateOf(false) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "Controller"

    val items = listOf("Controller", "Receiver", "Map", "Updates", "Advanced")
    val icons = listOf(
        Icons.Default.Build,
        Icons.Default.Settings,
        Icons.Default.LocationOn,
        Icons.Default.Upgrade,
        Icons.Default.Shield
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Revenge",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (session.isLoggedIn) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = if (session.isTemp) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = if (session.isTemp) "@${session.username} (Temp)" else "@${session.username}",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (isTemp) {
                        TextButton(
                            onClick = { viewModel.exitTempSession() },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.ExitToApp, contentDescription = "Exit Temp")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Exit Temp")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { showTempLoginDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Temp Sign In", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Temp Sign In", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        icon = { Icon(icons[index], contentDescription = item) },
                        label = { Text(item) },
                        selected = currentRoute == item,
                        onClick = {
                            if (currentRoute != item) {
                                navController.navigate(item) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Temporary Session banner warning
            if (session.isTemp) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "⚡ Temporary Controller Mode",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                "Controlling @${session.username}'s devices. Primary background receiver remains unaffected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(onClick = { viewModel.exitTempSession() }) {
                            Text("Close")
                        }
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = "Controller",
                modifier = Modifier.fillMaxSize()
            ) {
                composable("Controller") { ControllerScreen(viewModel) }
                composable("Receiver") { ReceiverScreen(viewModel) }
                composable("Map") { MapScreen(viewModel) }
                composable("Updates") { UpdatesScreen(viewModel) }
                composable("Advanced") { AdvancedPermissionsScreen() }
            }
        }
    }

    if (showTempLoginDialog) {
        TempLoginDialog(
            viewModel = viewModel,
            onDismiss = { showTempLoginDialog = false }
        )
    }
}

@Composable
fun TempLoginDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Borrow a Phone (Temp Sign In)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Sign in temporarily to control and locate your devices from this phone without signing out the owner or interrupting background tracking.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Your Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Your Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    loading = true
                    errorMsg = null
                    viewModel.loginTemp(username.trim(), password) { ok, err ->
                        loading = false
                        if (ok) {
                            onDismiss()
                        } else {
                            errorMsg = err ?: "Login failed"
                        }
                    }
                },
                enabled = !loading && username.isNotBlank() && password.isNotBlank()
            ) {
                Text(if (loading) "Signing in..." else "Sign In")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
