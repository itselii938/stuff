package com.eli.clock.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Alarm : Screen("alarm", "Alarm", Icons.Default.Alarm)
    object Clock : Screen("clock", "Clock", Icons.Default.Schedule)
    object Timer : Screen("timer", "Timer", Icons.Default.HourglassEmpty)
    object Stopwatch : Screen("stopwatch", "Stopwatch", Icons.Default.Timer)
    object MoneyCounting : Screen("money_counting", "$ Counting", Icons.Default.AttachMoney)
}
