package com.yilai.stuff.core

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.activity.OnBackPressedDispatcher
import java.io.File

/**
 * "Resume where you left off": two back presses in a row leave the mini-app but keep the screen it
 * was on, so opening it again lands there instead of the start menu. Off by default.
 *
 * How it works: every press goes through immediately, because a single back has to feel like a
 * single back. If a second press lands inside the window the task is pushed to the back instead of
 * being finished, which keeps the live activity and every ViewModel behind it exactly as it was.
 *
 * The saved instance bundle is still written on that park as a fallback for when the system kills
 * the parked task, so apps that keep their screen in rememberSaveable come back too.
 */
object StuffResume {

    private const val HOLD_MS = 400L
    private const val TTL_MS = 24L * 60L * 60L * 1_000L
    private const val DIR = "resume"

    private val lastBackAt = HashMap<String, Long>()

    // onSaveInstanceState is protected, but it is the only way to pull Compose saveable state out
    // of a live activity. Called on the activity instance so the ComponentActivity override runs.
    private val saveStateMethod = runCatching {
        Activity::class.java
            .getDeclaredMethod("onSaveInstanceState", Bundle::class.java)
            .apply { isAccessible = true }
    }.getOrNull()

    fun enabled(context: Context): Boolean = StuffHubPrefs.stateFlow.value.resumeWhereYouLeftOff

    /** Called from an activity's onCreate. Falls back to the stored bundle when the system has none. */
    @JvmStatic
    fun inject(activity: Activity, savedInstanceState: Bundle?): Bundle? {
        if (savedInstanceState != null) return savedInstanceState
        if (!enabled(activity)) return null
        return consume(activity, activity.javaClass.name)
    }

    /**
     * One back press inside a mini-app. It always goes through straight away. A second press inside
     * the window parks the task on the current screen instead of finishing it.
     */
    fun pressBack(activity: Activity, dispatcher: OnBackPressedDispatcher) {
        if (!enabled(activity)) {
            dispatcher.onBackPressed()
            return
        }
        val cls = activity.javaClass.name
        val now = System.currentTimeMillis()
        val last = lastBackAt[cls] ?: 0L
        if (now - last <= HOLD_MS) {
            lastBackAt.remove(cls)
            // Snapshotting a live activity pushes it out of RESUMED, so the bundle is written on
            // the park path only, immediately before the task goes to the back.
            save(activity, cls, confirmed = true)
            activity.moveTaskToBack(true)
            return
        }
        lastBackAt[cls] = now
        dispatcher.onBackPressed()
    }

    /** Leaving through home or recents already gives us the real saved state. */
    fun saveFromSystem(activity: Activity, state: Bundle) {
        if (!enabled(activity)) return
        save(activity, activity.javaClass.name, confirmed = true, state = state)
    }

    fun clear(activity: Activity) {
        fileFor(activity, activity.javaClass.name)?.delete()
    }

    private fun save(activity: Activity, cls: String, confirmed: Boolean, state: Bundle? = null) {
        val bundle = state ?: run {
            val captured = Bundle()
            val ok = runCatching { saveStateMethod?.invoke(activity, captured) }.isSuccess
            if (!ok) return
            captured
        }
        if (bundle.isEmpty) return
        val file = fileFor(activity, cls, create = true) ?: return
        runCatching {
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(bundle)
                val bytes = parcel.marshall()
                if (bytes.size > 2_000_000) return
                file.writeBytes(bytes)
                file.setLastModified(
                    if (confirmed) System.currentTimeMillis() + 1L else System.currentTimeMillis()
                )
            } finally {
                parcel.recycle()
            }
        }
    }

    private fun consume(activity: Activity, cls: String): Bundle? {
        val file = fileFor(activity, cls) ?: return null
        if (!file.exists()) return null
        val age = System.currentTimeMillis() - file.lastModified()
        if (age > TTL_MS) {
            file.delete()
            return null
        }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val bundle = runCatching {
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                parcel.readBundle(activity.classLoader)
            } finally {
                parcel.recycle()
            }
        }.getOrNull()
        // Fragment state names classes from whichever build wrote it; handing that to a fresh
        // activity from another build throws. Screen state lives in the view registry key instead.
        bundle?.remove("android:fragments")
        file.delete()
        return bundle
    }

    private fun fileFor(context: Context, cls: String, create: Boolean = false): File? {
        val ctx = context.applicationContext
        val dir = File(ctx.filesDir, DIR)
        if (create) dir.mkdirs()
        if (!dir.exists()) return null
        return File(dir, cls.hashCode().toString() + ".bin")
    }
}
