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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffMotion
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
import androidx.compose.material.icons.filled.PlayArrow
import com.eli.clock.ui.screens.ClockScreen
import com.eli.clock.ui.screens.MoneyCountingViewModel
import com.eli.clock.ui.screens.MoneyCountingViewModelFactory
import com.eli.clock.ui.screens.MoneyCountingScreen
import com.eli.clock.ui.screens.StopwatchScreen
import com.eli.clock.ui.screens.TimerScreen
import com.eli.clock.ui.theme.ClockTheme

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = AlarmDatabase.getDatabase(this)
        val repository = AlarmRepository(database.alarmDao())
        val scheduler = AlarmScheduler(this)

        val prefs = getSharedPreferences("clock_prefs", MODE_PRIVATE)
        setContent {
            var isOledMode by remember { mutableStateOf(prefs.getBoolean("oled_mode", true)) }
            ClockTheme(isOledMode = isOledMode) {
                MainScreen(repository, scheduler, isOledMode) { next ->
                    isOledMode = next
                    prefs.edit().putBoolean("oled_mode", next).apply()
                }
            }
        }
    }
}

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
    val sheetState = rememberModalBottomSheetState()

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
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 48.dp)
            ) {
                Text(
                    "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
                
                // OLED Mode Toggle
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("OLED Mode", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Pure black background",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isOledMode,
                        onCheckedChange = onOledModeChange
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                // Screensaver Launcher
                ListItem(
                    headlineContent = { Text("Launch Screensaver") },
                    supportingContent = { Text("OLED-safe clock display") },
                    trailingContent = { 
                        IconButton(onClick = {
                            val intent = Intent(navController.context, ScreensaverActivity::class.java)
                            navController.context.startActivity(intent)
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Launch")
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(nestedScrollConnection)
    ) { innerPadding ->
        StuffGlassHost(modifier = Modifier.fillMaxSize().padding(innerPadding)) { sourceModifier ->
            NavHost(
                navController = navController,
                startDestination = Screen.Alarm.route,
                modifier = sourceModifier.fillMaxSize().padding(bottom = 86.dp),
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

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                val itemWidth = 68.dp
                StuffLiquidGlassSurface(
                    modifier = Modifier.width(itemWidth * items.size + 12.dp),
                    shape = RoundedCornerShape(28.dp),
                    elevation = 10.dp,
                    // Pure black OLED has nothing to refract, so a glass bar would vanish.
                    hazeState = if (isOledMode) null else com.yilai.stuff.core.LocalStuffHazeState.current
                ) {
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentDestination = navBackStackEntry?.destination

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .height(64.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(items) { screen ->
                            val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true

                            Box(
                                modifier = Modifier
                                    .width(itemWidth)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(bounded = false, radius = 28.dp),
                                        onClick = {
                                            navController.navigate(screen.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = screen.icon,
                                        contentDescription = screen.title,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = screen.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
