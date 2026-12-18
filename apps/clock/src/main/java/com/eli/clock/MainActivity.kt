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
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffNavTab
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
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "clock"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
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
