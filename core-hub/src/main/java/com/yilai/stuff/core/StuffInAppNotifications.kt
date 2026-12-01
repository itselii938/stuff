package com.yilai.stuff.core

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Tracks whether any Stuff activity is on screen. Mini apps post a banner instead of a system
 * notification while this is true, so the user never gets a heads-up on top of the app they are
 * already inside.
 */
object StuffForeground {
    private var started = 0
    private var attached = false

    val isForeground: Boolean
        @Synchronized get() = started > 0

    @Synchronized
    fun attach(app: Application) {
        if (attached) return
        attached = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                synchronized(this@StuffForeground) { started++ }
            }

            override fun onActivityStopped(activity: Activity) {
                synchronized(this@StuffForeground) { started = (started - 1).coerceAtLeast(0) }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}

/** One in-app banner. Only the newest one is ever on screen; a new one replaces it. */
data class StuffBanner(
    val id: Long,
    val appId: String,
    val title: String,
    val body: String
)

object StuffBanners {
    private var seq = 0L
    private val _current = MutableStateFlow<StuffBanner?>(null)
    val current: StateFlow<StuffBanner?> = _current

    fun show(appId: String, title: String, body: String) {
        _current.value = StuffBanner(++seq, appId, title, body)
    }

    fun dismiss(id: Long) {
        if (_current.value?.id == id) _current.value = null
    }
}

/**
 * The overlay itself. Lives in [StuffThemeRoot] so every mini app gets it for free.
 */
@Composable
fun StuffBannerHost(modifier: Modifier = Modifier) {
    val banner by StuffBanners.current.collectAsState()
    val shown = banner != null

    LaunchedEffect(banner?.id) {
        val current = banner ?: return@LaunchedEffect
        delay(4200)
        StuffBanners.dismiss(current.id)
    }

    AnimatedVisibility(
        visible = shown,
        enter = slideInVertically(tween(260)) { -it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
        modifier = modifier
    ) {
        val item = banner ?: return@AnimatedVisibility
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    RoundedCornerShape(22.dp)
                )
                .clickable { StuffBanners.dismiss(item.id) }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** Small helper so mini apps can share the "banner when open, notification otherwise" rule. */
fun stuffPostBannerOrNotify(
    appId: String,
    title: String,
    body: String,
    notify: () -> Unit
) {
    if (StuffForeground.isForeground) {
        StuffBanners.show(appId, title, body)
    } else {
        notify()
    }
}
