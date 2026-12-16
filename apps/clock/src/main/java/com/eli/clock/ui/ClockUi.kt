package com.eli.clock

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffMotion
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eli.clock.data.AlarmDatabase
import com.eli.clock.data.AlarmRepository
import com.eli.clock.logic.AlarmScheduler
import com.eli.clock.ui.Screen
import com.eli.clock.ui.alarm.AlarmScreen
import com.eli.clock.ui.alarm.AlarmViewModel
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Velocity
import com.eli.clock.ui.alarm.AlarmViewModelFactory
import com.eli.clock.ui.screens.ClockViewModel
import com.eli.clock.ui.screens.ClockViewModelFactory
import com.eli.clock.ui.screensaver.ScreensaverActivity
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import com.eli.clock.ui.screens.ClockScreen
import com.eli.clock.ui.screens.MoneyCountingViewModel
import com.eli.clock.ui.screens.MoneyCountingViewModelFactory
import com.eli.clock.ui.screens.MoneyCountingScreen
import com.eli.clock.ui.screens.StopwatchScreen
import com.eli.clock.ui.screens.TimerScreen
import com.eli.clock.ui.theme.ClockTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    repository: AlarmRepository,
    scheduler: AlarmScheduler,
    isOledMode: Boolean,
    onOledModeChange: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val viewModel: AlarmViewModel = viewModel(
        factory = AlarmViewModelFactory(repository, scheduler)
    )
    val clockViewModel: ClockViewModel = viewModel(
        factory = ClockViewModelFactory(repository)
    )
    val moneyViewModel: MoneyCountingViewModel = viewModel(
        factory = MoneyCountingViewModelFactory(repository)
    )
    
    var showSettings by remember { mutableStateOf(false) }

    val items = listOf(
        Screen.Alarm,
        Screen.Clock,
        Screen.Timer,
        Screen.Stopwatch,
        Screen.MoneyCounting
    )

    // Nested scroll connection for global swipe-up
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Only trigger settings when user is deliberately dragging up at the bottom
                if (source == NestedScrollSource.UserInput && available.y < -15f && !showSettings) {
                    showSettings = true
                }
                return super.onPostScroll(consumed, available, source)
            }
        }
    }

    // Permission handling
    val permissionsToRequest = mutableListOf(Manifest.permission.POST_NOTIFICATIONS)

    val launcher = com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher("clock") { _ -> }

    LaunchedEffect(Unit) {
        if (permissionsToRequest.isNotEmpty()) {
            launcher.launch(permissionsToRequest.toTypedArray())
        }
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { showSettings = false }
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.SHEET
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = com.yilai.stuff.kit.StuffSpace.gutter)
                        .padding(top = com.yilai.stuff.kit.StuffSpace.gutter, bottom = 32.dp)
                ) {
                    Text(
                        "Settings",
                        style = StuffType.title,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("OLED mode", style = StuffType.body)
                            Text(
                                "Pure black background",
                                style = StuffType.secondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isOledMode,
                            onCheckedChange = onOledModeChange
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    StuffListRow(
                        title = "Launch screensaver",
                        subtitle = "OLED-safe clock display",
                        trailing = {
                            IconButton(onClick = {
                                val intent = Intent(navController.context, ScreensaverActivity::class.java)
                                navController.context.startActivity(intent)
                            }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Launch screensaver")
                            }
                        },
                        onClick = {
                            val intent = Intent(navController.context, ScreensaverActivity::class.java)
                            navController.context.startActivity(intent)
                        }
                    )
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(nestedScrollConnection),
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                val currentDestination = navController.currentBackStackEntryAsState().value?.destination
                val currentScreen = items.firstOrNull { screen ->
                    currentDestination?.hierarchy?.any { it.route == screen.route } == true
                } ?: items.first()
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = currentScreen.title,
                    modifier = Modifier.align(Alignment.TopCenter),
                    actions = {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Rounded.Settings,
                            contentDescription = "Clock settings",
                            onClick = { showSettings = true }
                        )
                    }
                )
                StuffFloatingNavBar(
                    tabs = items.map { StuffNavTab(it.route, it.title, it.icon) },
                    selectedId = items.firstOrNull { screen ->
                        currentDestination?.hierarchy?.any { it.route == screen.route } == true
                    }?.route ?: items.first().route,
                    onSelect = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        ) { sourceModifier ->
            NavHost(
                navController = navController,
                startDestination = Screen.Alarm.route,
                modifier = sourceModifier
                    .fillMaxSize()
                    .padding(top = com.yilai.stuff.kit.stuffHeaderHeight(false)),
                enterTransition = {
                    val initialIndex = items.indexOfFirst { it.route == initialState.destination.route }
                    val targetIndex = items.indexOfFirst { it.route == targetState.destination.route }
                    if (targetIndex > initialIndex) {
                        slideInHorizontally(animationSpec = StuffMotion.spec(280), initialOffsetX = { it }) + fadeIn(animationSpec = StuffMotion.spec(280))
                    } else {
                        slideInHorizontally(animationSpec = StuffMotion.spec(280), initialOffsetX = { -it }) + fadeIn(animationSpec = StuffMotion.spec(280))
                    }
                },
                exitTransition = {
                    val initialIndex = items.indexOfFirst { it.route == initialState.destination.route }
                    val targetIndex = items.indexOfFirst { it.route == targetState.destination.route }
                    if (targetIndex > initialIndex) {
                        slideOutHorizontally(animationSpec = StuffMotion.spec(280), targetOffsetX = { -it }) + fadeOut(animationSpec = StuffMotion.spec(280))
                    } else {
                        slideOutHorizontally(animationSpec = StuffMotion.spec(280), targetOffsetX = { it }) + fadeOut(animationSpec = StuffMotion.spec(280))
                    }
                },
                popEnterTransition = {
                    val initialIndex = items.indexOfFirst { it.route == initialState.destination.route }
                    val targetIndex = items.indexOfFirst { it.route == targetState.destination.route }
                    if (targetIndex > initialIndex) {
                        slideInHorizontally(animationSpec = StuffMotion.spec(280), initialOffsetX = { it }) + fadeIn(animationSpec = StuffMotion.spec(280))
                    } else {
                        slideInHorizontally(animationSpec = StuffMotion.spec(280), initialOffsetX = { -it }) + fadeIn(animationSpec = StuffMotion.spec(280))
                    }
                },
                popExitTransition = {
                    val initialIndex = items.indexOfFirst { it.route == initialState.destination.route }
                    val targetIndex = items.indexOfFirst { it.route == targetState.destination.route }
                    if (targetIndex > initialIndex) {
                        slideOutHorizontally(animationSpec = StuffMotion.spec(280), targetOffsetX = { -it }) + fadeOut(animationSpec = StuffMotion.spec(280))
                    } else {
                        slideOutHorizontally(animationSpec = StuffMotion.spec(280), targetOffsetX = { it }) + fadeOut(animationSpec = StuffMotion.spec(280))
                    }
                }
            ) {
                composable(Screen.Alarm.route) { AlarmScreen(viewModel) }
                composable(Screen.Clock.route) { ClockScreen(clockViewModel) }
                composable(Screen.Timer.route) { TimerScreen() }
                composable(Screen.Stopwatch.route) { StopwatchScreen() }
                composable(Screen.MoneyCounting.route) { MoneyCountingScreen(moneyViewModel) }
            }
        }
    }
}
