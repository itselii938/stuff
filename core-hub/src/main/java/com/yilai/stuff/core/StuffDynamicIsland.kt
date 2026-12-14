package com.yilai.stuff.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Dynamic Island: a compact top-centre pill for whatever is live right now (music, hotspot,
 * timers). Tap to expand into a small card with the capsule's actions; tap Open to jump into
 * the owning mini-app. Hides itself when nothing is running.
 */
@Composable
fun StuffDynamicIsland(
    modifier: Modifier = Modifier,
    offsetYdp: Float = 0f,
    widthScale: Float = 1f,
    idleHeightDp: Float = 34f,
    idlePill: Boolean = true
) {
    val context = LocalContext.current
    // Guarded here as well as in prefs: a bad value from any caller, present or future, must never
    // reach the layout as a negative or non-finite size.
    val safeOffsetY = if (offsetYdp.isFinite()) offsetYdp.coerceIn(-24f, 80f) else 0f
    val safeWidthScale = if (widthScale.isFinite()) widthScale.coerceIn(0.7f, 1.5f) else 1f
    val safeIdleHeight = if (idleHeightDp.isFinite()) idleHeightDp.coerceIn(20f, 60f) else 34f
    var capsules by remember { mutableStateOf(StuffLiveCapsuleStore.readAll(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                capsules = StuffLiveCapsuleStore.readAll(context)
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(StuffLiveCapsuleStore.ACTION_CAPSULES_CHANGED),
                Context.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val top = capsules.filter { it.isRunning }.maxByOrNull { it.priority }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded, top?.id) {
        if (expanded) {
            delay(6_000L)
            expanded = false
        }
    }
    val islandHeight = safeIdleHeight.dp
    if (top == null) {
        // Nothing live. The idle shape is the user's choice: a bare pill so the cutout looks
        // deliberate, or a cutout-sized black disc that reads as part of the camera hole.
        // Reset off the composition thread; writing state while composing re-enters composition.
        LaunchedEffect(Unit) { expanded = false }
        Box(
            modifier = modifier
                .padding(top = 6.dp + safeOffsetY.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black,
                modifier = Modifier.size(
                    width = if (idlePill) (86f * safeWidthScale).dp else islandHeight,
                    height = islandHeight
                )
            ) {}
        }
        return
    }

    Box(
        modifier = modifier
            .padding(top = 6.dp + safeOffsetY.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            shape = RoundedCornerShape(if (expanded) 24.dp else 50.dp),
            color = Color.Black,
            modifier = Modifier
                .animateContentSize()
                .heightIn(min = islandHeight)
                .clickable { expanded = !expanded }
        ) {
            if (!expanded) {
                Row(
                    modifier = Modifier
                        .heightIn(min = islandHeight)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StuffNotificationAppIcon(
                        appId = top.appId,
                        sourcePackage = "",
                        isExternal = false,
                        size = 16.dp
                    )
                    Text(
                        text = top.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width((140f * safeWidthScale).dp)
                    )
                    if (top.badgeText.isNotBlank()) {
                        Text(
                            text = top.badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(top.accentArgb)
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .width((260f * safeWidthScale).dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StuffNotificationAppIcon(
                            appId = top.appId,
                            sourcePackage = "",
                            isExternal = false,
                            size = 20.dp
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = top.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (top.subtitle.isNotBlank()) {
                                Text(
                                    text = top.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        top.actions.filter { it.inputLabel == null }.take(2).forEach { action ->
                            TextButton(onClick = {
                                StuffLiveCapsuleStore.invokeAction(context, action)
                                if (action.removesCapsule) {
                                    StuffLiveCapsuleStore.remove(context, top.id)
                                }
                                capsules = StuffLiveCapsuleStore.readAll(context)
                            }) {
                                Text(action.label, fontSize = 12.sp, color = Color(top.accentArgb))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            expanded = false
                            MiniAppWindowLauncher.launch(context, top.appId)
                        }) {
                            Text("Open", fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}