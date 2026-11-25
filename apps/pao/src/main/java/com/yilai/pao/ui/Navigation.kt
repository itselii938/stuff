package com.yilai.pao.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.data.repository.SettingsRepository
import com.yilai.pao.ui.detail.RunDetailScreen
import com.yilai.pao.ui.history.HistoryScreen
import com.yilai.pao.ui.home.HomeScreen
import com.yilai.pao.ui.settings.SettingsScreen
import com.yilai.pao.ui.tracking.ActiveRunScreen

sealed class BottomNavItem(
    val route: String,
    val title: String,
    val icon: ImageVector
) {
    object Home : BottomNavItem("home", "Home", Icons.Default.Home)
    object History : BottomNavItem("history", "History", Icons.Default.History)
    object Settings : BottomNavItem("settings", "Settings", Icons.Default.Settings)
}

@Composable
fun AppNavigation(
    runRepository: RunRepository,
    insightsRepository: InsightsRepository,
    settingsRepository: SettingsRepository,
    onStartRunClick: () -> Unit,
    onPauseRunClick: () -> Unit,
    onResumeRunClick: () -> Unit,
    onStopRunClick: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomNavItems = listOf(
        BottomNavItem.Home,
        BottomNavItem.History,
        BottomNavItem.Settings
    )

    val showBottomBar = currentRoute in bottomNavItems.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(28.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            modifier = Modifier.height(56.dp)
                        ) {
                            bottomNavItems.forEach { item ->
                                NavigationBarItem(
                                    selected = currentRoute == item.route,
                                    onClick = {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(item.icon, contentDescription = item.title) },
                                    label = { Text(item.title) }
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomNavItem.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomNavItem.Home.route) {
                HomeScreen(
                    runsFlow = runRepository.getAllRunsFlow(),
                    runRepository = runRepository,
                    insightsRepository = insightsRepository,
                    onStartRunClick = {
                        onStartRunClick()
                        navController.navigate("active_run")
                    },
                    onRunClick = { runId ->
                        navController.navigate("run_detail/$runId")
                    }
                )
            }

            composable(BottomNavItem.History.route) {
                HistoryScreen(
                    runsFlow = runRepository.getAllRunsFlow(),
                    runRepository = runRepository,
                    onRunClick = { runId ->
                        navController.navigate("run_detail/$runId")
                    }
                )
            }

            composable(BottomNavItem.Settings.route) {
                SettingsScreen(
                    settingsRepository = settingsRepository
                )
            }

            composable("active_run") {
                ActiveRunScreen(
                    onPauseClick = onPauseRunClick,
                    onResumeClick = onResumeRunClick,
                    onStopClick = {
                        onStopRunClick()
                        navController.popBackStack()
                    }
                )
            }

            composable(
                route = "run_detail/{runId}",
                arguments = listOf(navArgument("runId") { type = NavType.LongType })
            ) { backStackEntry ->
                val runId = backStackEntry.arguments?.getLong("runId") ?: 0L
                RunDetailScreen(
                    runId = runId,
                    runRepository = runRepository,
                    insightsRepository = insightsRepository,
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }
        }
    }
}
