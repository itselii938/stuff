package com.yilai.stuff.core

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/**
 * Tracks whether any Stuff activity (main launcher or any :iso_* mini-app process) is on screen.
 * Mini-apps post Stuff's custom Liquid Glass banner overlay while any Stuff window is open,
 * and fall back to Android system notifications only when Stuff is closed/backgrounded.
 */
object StuffForeground {
    internal const val ACTION_IN_APP_BANNER = "com.yilai.stuff.action.IN_APP_BANNER"
    internal const val EXTRA_APP_ID = "app_id"
    internal const val EXTRA_TITLE = "title"
    internal const val EXTRA_BODY = "body"
    internal const val EXTRA_DEEP_LINK_ACTION = "deep_link_action"
    internal const val EXTRA_DEEP_LINK_DATA = "deep_link_data"
    internal const val EXTRA_DEEP_LINK_EXTRAS = "deep_link_extras"
    internal const val EXTRA_SENDER_PID = "sender_pid"

    private var started = 0
    private var attached = false
    private var appContext: Context? = null
    private val ipcExecutor = Executors.newSingleThreadExecutor()

    val isForeground: Boolean
        @Synchronized get() = started > 0

    /**
     * Cross-process foreground check: returns true if the current process OR any other Stuff
     * process (Home screen or another :iso_* mini-app) currently has a started Activity.
     */
    fun isAnyStuffForeground(context: Context): Boolean {
        if (isForeground) return true
        return StuffHubPrefs.isAnyProcessForeground(context.applicationContext)
    }

    @Synchronized
    fun attach(app: Application) {
        if (attached) return
        attached = true
        appContext = app.applicationContext
        val processName = runCatching { Application.getProcessName() }.getOrDefault(app.packageName)

        // Listen for cross-process in-app banner broadcasts so whichever Stuff process is on screen displays it.
        runCatching {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action != ACTION_IN_APP_BANNER) return
                    if (!isForeground) return
                    val senderPid = intent.getIntExtra(EXTRA_SENDER_PID, -1)
                    if (senderPid == android.os.Process.myPid()) return
                    val appId = intent.getStringExtra(EXTRA_APP_ID).orEmpty()
                    val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                    val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
                    val dlAction = intent.getStringExtra(EXTRA_DEEP_LINK_ACTION)
                    val dlData = intent.getStringExtra(EXTRA_DEEP_LINK_DATA)
                    val dlExtras = intent.getBundleExtra(EXTRA_DEEP_LINK_EXTRAS)
                    if (title.isNotBlank() || body.isNotBlank()) {
                        StuffBanners.show(appId, title, body, dlAction, dlData, dlExtras)
                    }
                }
            }
            app.registerReceiver(
                receiver,
                IntentFilter(ACTION_IN_APP_BANNER),
                Context.RECEIVER_NOT_EXPORTED
            )
        }

        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                val count = synchronized(this@StuffForeground) {
                    started++
                    started
                }
                ipcExecutor.execute {
                    StuffHubPrefs.reportForegroundCount(app, processName, count)
                }
            }

            override fun onActivityStopped(activity: Activity) {
                val count = synchronized(this@StuffForeground) {
                    started = (started - 1).coerceAtLeast(0)
                    started
                }
                ipcExecutor.execute {
                    StuffHubPrefs.reportForegroundCount(app, processName, count)
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    internal fun appContextOrNull(): Context? = appContext
}

/** One in-app banner. Only the newest one is ever on screen; a new one replaces it. */
data class StuffBanner(
    val id: Long,
    val appId: String,
    val title: String,
    val body: String,
    val deepLinkAction: String? = null,
    val deepLinkData: String? = null,
    val deepLinkExtras: Bundle? = null
)

object StuffBanners {
    private val seq = java.util.concurrent.atomic.AtomicLong(0L)
    private val _current = MutableStateFlow<StuffBanner?>(null)
    val current: StateFlow<StuffBanner?> = _current

    fun show(
        appId: String,
        title: String,
        body: String,
        deepLinkAction: String? = null,
        deepLinkData: String? = null,
        deepLinkExtras: Bundle? = null
    ) {
        _current.value = StuffBanner(seq.incrementAndGet(), appId, title, body, deepLinkAction, deepLinkData, deepLinkExtras)
    }

    fun postAcrossProcesses(
        context: Context,
        appId: String,
        title: String,
        body: String,
        deepLinkAction: String? = null,
        deepLinkData: String? = null,
        deepLinkExtras: Bundle? = null
    ) {
        StuffNotificationStore.recordStuffNotification(
            context = context,
            appId = appId,
            title = title,
            body = body,
            deepLinkAction = deepLinkAction,
            deepLinkData = deepLinkData
        )
        if (StuffForeground.isForeground) {
            show(appId, title, body, deepLinkAction, deepLinkData, deepLinkExtras)
        }
        val intent = Intent(StuffForeground.ACTION_IN_APP_BANNER).apply {
            setPackage(context.packageName)
            putExtra(StuffForeground.EXTRA_SENDER_PID, android.os.Process.myPid())
            putExtra(StuffForeground.EXTRA_APP_ID, appId)
            putExtra(StuffForeground.EXTRA_TITLE, title)
            putExtra(StuffForeground.EXTRA_BODY, body)
            if (!deepLinkAction.isNullOrBlank()) putExtra(StuffForeground.EXTRA_DEEP_LINK_ACTION, deepLinkAction)
            if (!deepLinkData.isNullOrBlank()) putExtra(StuffForeground.EXTRA_DEEP_LINK_DATA, deepLinkData)
            if (deepLinkExtras != null) putExtra(StuffForeground.EXTRA_DEEP_LINK_EXTRAS, deepLinkExtras)
        }
        runCatching { context.sendBroadcast(intent) }
    }

    fun dismiss(id: Long) {
        if (_current.value?.id == id) _current.value = null
    }
}

/**
 * The custom Liquid Glass notification overlay itself. Lives in [StuffThemeRoot] so the Stuff
 * Home screen and every mini-app get it automatically.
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
        val context = androidx.compose.ui.platform.LocalContext.current
        val appDisplayName = MiniAppRegistry.byId(item.appId)?.name
            ?: item.appId.replaceFirstChar { it.uppercase() }.ifBlank { "Stuff" }
        Surface(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clickable {
                    StuffBanners.dismiss(item.id)
                    if (item.appId.isNotBlank()) {
                        MiniAppWindowLauncher.launch(context, item.appId) {
                            item.deepLinkAction?.takeIf { it.isNotBlank() }?.let { action = it }
                            item.deepLinkData?.takeIf { it.isNotBlank() }?.let { data = android.net.Uri.parse(it) }
                            item.deepLinkExtras?.let { putExtras(it) }
                            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                    }
                },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StuffNotificationAppIcon(
                        appId = item.appId,
                        sourcePackage = "",
                        isExternal = false,
                        size = 16.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = appDisplayName.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (item.body.isNotBlank()) {
                    Text(
                        text = item.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Multi-process-aware helper: if Stuff Home or ANY mini-app is open on screen, renders Stuff's
 * custom Liquid Glass notification banner overlay; otherwise runs [notify] for a system notification.
 */
fun stuffPostBannerOrNotify(
    context: Context,
    appId: String,
    title: String,
    body: String,
    deepLinkAction: String? = null,
    deepLinkData: String? = null,
    deepLinkExtras: Bundle? = null,
    notify: () -> Unit
) {
    if (StuffForeground.isAnyStuffForeground(context)) {
        StuffBanners.postAcrossProcesses(context, appId, title, body, deepLinkAction, deepLinkData, deepLinkExtras)
    } else {
        StuffNotificationStore.recordStuffNotification(
            context = context,
            appId = appId,
            title = title,
            body = body,
            deepLinkAction = deepLinkAction,
            deepLinkData = deepLinkData
        )
        notify()
    }
}

/** Backwards-compatible overload using cached application context when available. */
fun stuffPostBannerOrNotify(
    appId: String,
    title: String,
    body: String,
    deepLinkAction: String? = null,
    deepLinkData: String? = null,
    deepLinkExtras: Bundle? = null,
    notify: () -> Unit
) {
    val ctx = StuffForeground.appContextOrNull()
    if (ctx != null) {
        stuffPostBannerOrNotify(ctx, appId, title, body, deepLinkAction, deepLinkData, deepLinkExtras, notify)
    } else if (StuffForeground.isForeground) {
        StuffBanners.show(appId, title, body, deepLinkAction, deepLinkData, deepLinkExtras)
    } else {
        notify()
    }
}
