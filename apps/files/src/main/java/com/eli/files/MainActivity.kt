package com.eli.files

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eli.files.ui.theme.FilesTheme
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset

open class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FilesTheme {
                val viewModel: MainViewModel = viewModel()
                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                
                val sheetState = rememberStandardBottomSheetState(
                    initialValue = SheetValue.PartiallyExpanded,
                    skipHiddenState = false
                )
                val scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = sheetState
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                val otaChecker = remember { OtaChecker(context) }
                val scope = rememberCoroutineScope()
                var updateStatus by remember { mutableStateOf("Check for Updates") }
                var updateInfo by remember { mutableStateOf<OtaChecker.UpdateInfo?>(null) }

                val sheetNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = 38.dp + sheetNavBottom,
                    sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    sheetContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Settings & Updates", style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(16.dp))
                            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                            Text("Current Version: ${pkgInfo.versionName} (${pkgInfo.longVersionCode})", style = MaterialTheme.typography.bodyMedium)
                            
                            Spacer(modifier = Modifier.height(24.dp))
                            
                            Button(onClick = {
                                if (updateInfo != null) {
                                    updateStatus = "Downloading..."
                                    scope.launch {
                                        try {
                                            otaChecker.downloadAndInstall(updateInfo!!)
                                            updateStatus = "Install prompted"
                                        } catch (e: Exception) {
                                            updateStatus = "Update failed: ${e.message}"
                                        }
                                    }
                                } else {
                                    updateStatus = "Checking..."
                                    scope.launch {
                                        val info = otaChecker.check()
                                        if (info != null && info.available) {
                                            updateInfo = info
                                            updateStatus = "Update Available: ${info.versionName}\nTap to Install"
                                        } else {
                                            updateStatus = "You are on the latest version."
                                        }
                                    }
                                }
                            }) {
                                Text(updateStatus, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                            
                            Spacer(modifier = Modifier.height(32.dp))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                ) { padding ->
                    
                    val scrollConnection = remember {
                        object : NestedScrollConnection {
                            override fun onPostScroll(
                                consumed: Offset,
                                available: Offset,
                                source: NestedScrollSource
                            ): Offset {
                                if (available.y < -10f) {
                                    scope.launch { scaffoldState.bottomSheetState.expand() }
                                }
                                return Offset.Zero
                            }
                        }
                    }
                    
                    Box(modifier = Modifier.fillMaxSize().padding(padding).nestedScroll(scrollConnection)) {
                        NavHost(
                            navController = navController, 
                            startDestination = "home",
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable("home") { MainScreen(viewModel) }
                            composable("remote") { RemoteScreen(viewModel) }
                            composable("local") { LocalFileScreen() }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp, start = 24.dp, end = 24.dp)
                                .fillMaxWidth()
                                .height(58.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1A1A1A).copy(alpha = 0.7f))
                                .border(0.4.dp, Color(0xFFFFFFFF), CircleShape)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FloatingNavItem(
                                    icon = Icons.Default.Home,
                                    label = "Share",
                                    selected = currentRoute == "home",
                                    onClick = {
                                        if (currentRoute != "home") {
                                            navController.navigate("home") {
                                                popUpTo("home") { inclusive = true }
                                            }
                                        }
                                    }
                                )
                                FloatingNavItem(
                                    icon = Icons.AutoMirrored.Filled.List,
                                    label = "Remote",
                                    selected = currentRoute == "remote",
                                    onClick = {
                                        if (currentRoute != "remote") {
                                            navController.navigate("remote")
                                        }
                                    }
                                )
                                FloatingNavItem(
                                    icon = Icons.Default.Place,
                                    label = "Local",
                                    selected = currentRoute == "local",
                                    onClick = {
                                        if (currentRoute != "local") {
                                            navController.navigate("local")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RowScope.FloatingNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray
    
    IconButton(
        onClick = onClick,
        modifier = Modifier.weight(1f)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}
