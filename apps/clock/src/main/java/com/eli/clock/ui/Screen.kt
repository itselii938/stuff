package com.eli.clock.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Alarm : Screen("alarm", "Alarm", Icons.Rounded.Alarm)
    object Clock : Screen("clock", "Clock", Icons.Rounded.Schedule)
    object Timer : Screen("timer", "Timer", Icons.Rounded.HourglassEmpty)
    object Stopwatch : Screen("stopwatch", "Stopwatch", Icons.Rounded.Timer)
    object MoneyCounting : Screen("money_counting", "Money", Icons.Rounded.AttachMoney)
}
