package com.yilai.stuff.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * Theme-aware app glyphs. Apps with a crafted 24dp line icon use it straight
 * from the vector drawable, tinted by the theme so every palette works. The
 * remaining few keep the older duotone Material pair until they get artwork.
 * The tile is a neutral light/dark surface. Only the glyph takes the accent.
 */
object StuffAppIcons {

    private data class Pair2(val fill: ImageVector, val line: ImageVector)

    private val lineIcons: Map<String, Int> = mapOf(
        "shallowfind" to R.drawable.ic_line_shallowfind,
        "calculator" to R.drawable.ic_line_calculator,
        "clock" to R.drawable.ic_line_clock,
        "files" to R.drawable.ic_line_files,
        "pao" to R.drawable.ic_line_pao,
        "camera" to R.drawable.ic_line_camera,
        "photos" to R.drawable.ic_line_photos,
        "lan" to R.drawable.ic_line_lan,
        "towerdefense" to R.drawable.ic_line_towerdefense,
        "particles" to R.drawable.ic_line_particles,
        "screentime" to R.drawable.ic_line_screentime,
        "appstore" to R.drawable.ic_line_appstore,
        "settings" to R.drawable.ic_line_settings,
        "che1" to R.drawable.ic_line_che1,
        "sms" to R.drawable.ic_line_sms,
        "notes" to R.drawable.ic_line_notes,
        "lock" to R.drawable.ic_line_lock,
        "music" to R.drawable.ic_line_music,
        "phone" to R.drawable.ic_line_phone,
        "calendar" to R.drawable.ic_line_calendar,
        "recorder" to R.drawable.ic_line_recorder,
        "weather" to R.drawable.ic_line_weather,
        "passwords" to R.drawable.ic_line_passwords,
        "authenticator" to R.drawable.ic_line_authenticator,
        "email" to R.drawable.ic_line_email,
        "maps" to R.drawable.ic_line_maps,
        "translate" to R.drawable.ic_line_translate,
        "feedback" to R.drawable.ic_line_feedback,
        "learn" to R.drawable.ic_line_learn
    )

    private val glyphs: Map<String, Pair2> = mapOf(
        "hotspot" to Pair2(Icons.Filled.WifiTethering, Icons.Outlined.WifiTethering),
        "keyboard" to Pair2(Icons.Filled.Keyboard, Icons.Outlined.Keyboard),
        "worker" to Pair2(Icons.Filled.Work, Icons.Outlined.Work)
    )

    fun has(appId: String): Boolean = lineIcons.containsKey(appId) || glyphs.containsKey(appId)

    /** Drawable resource for apps that carry a crafted line icon, else 0. */
    fun lineIconRes(appId: String): Int = lineIcons[appId] ?: 0

    @Composable
    fun StuffAppIcon(appId: String, modifier: Modifier = Modifier, shape: Shape) {
        val scheme = MaterialTheme.colorScheme
        val tile = scheme.surfaceContainerHigh
        val glyph = scheme.primary
        val lineRes = lineIcons[appId] ?: 0
        Box(
            modifier = modifier
                .clip(shape)
                .background(tile),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val pad = maxWidth * 0.16f
                Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                    if (lineRes != 0) {
                        Icon(
                            painter = painterResource(lineRes),
                            contentDescription = null,
                            tint = glyph,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        glyphs[appId]?.let { g ->
                            Icon(g.fill, contentDescription = null, tint = glyph.copy(alpha = 0.16f), modifier = Modifier.fillMaxSize())
                            Icon(g.line, contentDescription = null, tint = glyph, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }

    /** Modern theme-tinted fallback tile for sideloaded bundles without a custom icon. */
    @Composable
    fun StuffSideloadDefaultIcon(modifier: Modifier = Modifier, shape: Shape) {
        val scheme = MaterialTheme.colorScheme
        val tile = scheme.surfaceContainerHigh
        val glyph = scheme.primary
        Box(
            modifier = modifier
                .clip(shape)
                .background(tile),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val pad = maxWidth * 0.18f
                Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Widgets,
                        contentDescription = null,
                        tint = glyph.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxSize()
                    )
                    Icon(
                        Icons.Outlined.Widgets,
                        contentDescription = null,
                        tint = glyph,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
