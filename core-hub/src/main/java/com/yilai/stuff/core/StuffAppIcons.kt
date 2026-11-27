package com.yilai.stuff.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Castle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fort
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Castle
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Fort
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Theme-aware duotone app glyphs. A faint filled underlay plus a full-strength
 * outline of the same Material geometry reproduces the crafted duotone look and
 * is guaranteed to render correctly. Tile = primaryContainer gradient, glyph =
 * onPrimaryContainer, so both track the active accent and light/dark.
 */
object StuffAppIcons {

    private data class Pair2(val fill: ImageVector, val line: ImageVector)

    private val glyphs: Map<String, Pair2> = mapOf(
        "shallowseek" to Pair2(Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
        "worker" to Pair2(Icons.Filled.Work, Icons.Outlined.Work),
        "calculator" to Pair2(Icons.Filled.Calculate, Icons.Outlined.Calculate),
        "clock" to Pair2(Icons.Filled.AccessTime, Icons.Outlined.AccessTime),
        "files" to Pair2(Icons.Filled.Folder, Icons.Outlined.Folder),
        "translate" to Pair2(Icons.Filled.Translate, Icons.Outlined.Translate),
        "hotspot" to Pair2(Icons.Filled.WifiTethering, Icons.Outlined.WifiTethering),
        "pao" to Pair2(Icons.Filled.DirectionsRun, Icons.Outlined.DirectionsRun),
        "camera" to Pair2(Icons.Filled.PhotoCamera, Icons.Outlined.PhotoCamera),
        "photos" to Pair2(Icons.Filled.Image, Icons.Outlined.Image),
        "lan" to Pair2(Icons.Filled.Language, Icons.Outlined.Language),
        "towerdefense" to Pair2(Icons.Filled.Castle, Icons.Outlined.Castle),
        "blooket_td2" to Pair2(Icons.Filled.Fort, Icons.Outlined.Fort),
        "particles" to Pair2(Icons.Filled.Grain, Icons.Outlined.Grain),
        "screentime" to Pair2(Icons.Filled.BarChart, Icons.Outlined.BarChart),
        "keyboard" to Pair2(Icons.Filled.Keyboard, Icons.Outlined.Keyboard),
        "appstore" to Pair2(Icons.Filled.Terminal, Icons.Outlined.Terminal),
        "revenge" to Pair2(Icons.Filled.Adjust, Icons.Outlined.Adjust),
        "settings" to Pair2(Icons.Filled.Settings, Icons.Outlined.Settings),
        "che1" to Pair2(Icons.Filled.TwoWheeler, Icons.Outlined.TwoWheeler),
        "sms" to Pair2(Icons.Filled.ChatBubble, Icons.Outlined.ChatBubble),
        "notes" to Pair2(Icons.Filled.Description, Icons.Outlined.Description),
        "lock" to Pair2(Icons.Filled.Lock, Icons.Outlined.Lock),
        "music" to Pair2(Icons.Filled.MusicNote, Icons.Outlined.MusicNote),
        "phone" to Pair2(Icons.Filled.Phone, Icons.Outlined.Phone),
        "calendar" to Pair2(Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
        "recorder" to Pair2(Icons.Filled.Mic, Icons.Outlined.Mic),
        "weather" to Pair2(Icons.Filled.Cloud, Icons.Outlined.Cloud)
    )

    fun has(appId: String): Boolean = glyphs.containsKey(appId)

    @Composable
    fun StuffAppIcon(appId: String, modifier: Modifier = Modifier, shape: Shape) {
        val scheme = MaterialTheme.colorScheme
        val tile = scheme.primaryContainer
        val glyph = scheme.onPrimaryContainer
        val g = glyphs[appId]
        Box(
            modifier = modifier
                .clip(shape)
                .background(Brush.linearGradient(listOf(tile.copy(alpha = 0.92f), tile))),
            contentAlignment = Alignment.Center
        ) {
            if (g != null) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val pad = maxWidth * 0.16f
                    Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                        Icon(g.fill, contentDescription = null, tint = glyph.copy(alpha = 0.16f), modifier = Modifier.fillMaxSize())
                        Icon(g.line, contentDescription = null, tint = glyph, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}