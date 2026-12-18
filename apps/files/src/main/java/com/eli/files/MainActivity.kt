package com.eli.files

import android.os.Bundle
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffNavTab
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "files"))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            FilesTheme {
                val viewModel: MainViewModel = viewModel()
                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                
                StuffGlassHost(modifier = Modifier.fillMaxSize()) { sourceModifier ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = sourceModifier.fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = "home",
                                modifier = Modifier.fillMaxSize()
                            ) {
                                composable("home") { MainScreen(viewModel) }
                                composable("remote") { RemoteScreen(viewModel) }
                                composable("local") { LocalFileScreen() }
                            }
                        }

                        StuffFloatingNavBar(
                            tabs = listOf(
                                StuffNavTab("home", "Share", Icons.Rounded.Home),
                                StuffNavTab("remote", "Remote", Icons.AutoMirrored.Rounded.List),
                                StuffNavTab("local", "Local", Icons.Rounded.Place)
                            ),
                            selectedId = currentRoute ?: "home",
                            onSelect = { id ->
                                if (currentRoute != id) {
                                    navController.navigate(id) {
                                        popUpTo("home") { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}
