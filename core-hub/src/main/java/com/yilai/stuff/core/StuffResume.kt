package com.yilai.stuff.core

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.savedstate.SavedStateRegistryController
import java.io.File

/**
 * "Resume where you left off": two back presses in a row leave the mini-app but keep the screen it
 * was on, so opening it again lands there instead of the start menu. Off by default.
 *
 * How it works: every press goes through immediately, because a single back has to feel like a
 * single back. If a second press lands inside the window the task is pushed to the back instead of
 * being finished, which keeps the live activity and every ViewModel behind it exactly as it was.
 *
 * The saved instance bundle is written on that park for when the parked task is rebuilt, so apps
 * that keep their screen in saveable state come back to it. The bundle is captured before the first
 * press pops anything, otherwise the park would store the menu the first press already revealed
 * instead of the screen the user was actually on. While the parked activity is still alive its live
 * state is whatever the presses left, so this path only pays off once the activity is recreated.
 */
object StuffResume {

    private const val HOLD_MS = 400L
    private const val TTL_MS = 24L * 60L * 60L * 1_000L
    private const val DIR = "resume"

    private val lastBackAt = HashMap<String, Long>()

    /** Screen state as it was before the first press popped it, waiting for a second press. */
    private val earlySnapshot = HashMap<String, Bundle>()

    // onSaveInstanceState is protected, but it is the only way to pull Compose saveable state out
    // of a live activity. Called on the activity instance so the ComponentActivity override runs.
    private val saveStateMethod = runCatching {
        Activity::class.java
            .getDeclaredMethod("onSaveInstanceState", Bundle::class.java)
            .apply { isAccessible = true }
    }.getOrNull()

    // ComponentActivity keeps its registry controller private and the registry itself no longer
    // exposes a save hook, so the controller is fetched by type. The field name changed between
    // activity versions (mSavedStateRegistryController -> savedStateRegistryController), so the
    // lookup walks the hierarchy for whatever field holds one rather than trusting a name.
    // performSave only walks the registered providers; it does not move the activity's lifecycle the
    // way onSaveInstanceState does, which is why the snapshot can be taken while the screen is live.
    private val controllerFields = HashMap<Class<*>, java.lang.reflect.Field?>()

    private fun controllerFieldOf(cls: Class<*>): java.lang.reflect.Field? {
        controllerFields[cls]?.let { return it }
        var c: Class<*>? = cls
        while (c != null) {
            // Matched by value type rather than field name: release builds rename private fields.
            val found = c.declaredFields.firstOrNull { f ->
                SavedStateRegistryController::class.java.isAssignableFrom(f.type)
            }
            if (found != null) {
                runCatching { found.isAccessible = true }
                controllerFields[cls] = found
                return found
            }
            c = c.superclass
        }
        controllerFields[cls] = null
        return null
    }

    fun enabled(context: Context): Boolean = StuffHubPrefs.stateFlow.value.resumeWhereYouLeftOff

    /** Called from an activity's onCreate. Falls back to the stored bundle when the system has none. */
    @JvmStatic
    fun inject(activity: Activity, savedInstanceState: Bundle?): Bundle? {
        if (savedInstanceState != null) return savedInstanceState
        if (!enabled(activity)) return null
        val cls = activity.javaClass.name
        // An app that has died twice in a row does not get its screen handed back: what it would
        // restore is the screen it died on. It opens clean until someone opens it on purpose.
        val appId = MiniAppRegistry.byActivityClass(cls)?.id
        if (appId != null && StuffAppHealth.isOffender(activity, appId)) {
            clear(activity)
            return null
        }
        return consume(activity, cls)
    }

    /**
     * One back press inside a mini-app. It always goes through straight away. A second press inside
     * the window parks the task on the current screen instead of finishing it.
     *
     * The snapshot is written to disk on the first press, not only on the park. A single back that
     * finishes the mini-app is the common exit, so waiting for a second press to persist meant most
     * exits never left anything to resume to. Captured before the pop so it holds the screen the user
     * was on, not the one the back revealed.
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
            // Write the snapshot from before the first press, so coming back lands on the screen
            // the user was on. Saveable state only: the registry dumps what the screen and its
            // navigation graph declared, without moving the activity's lifecycle.
            val early = earlySnapshot.remove(cls) ?: snapshot(activity)
            save(activity, cls, confirmed = true, state = early)
            activity.moveTaskToBack(true)
            return
        }
        earlySnapshot.remove(cls)
        val snap = snapshot(activity)
        if (snap != null) earlySnapshot[cls] = snap
        // Save regardless of whether the lightweight snapshot worked: if the registry reflection
        // came up empty, save() falls back to onSaveInstanceState so an exit still leaves something
        // to resume to.
        save(activity, cls, confirmed = true, state = snap)
        lastBackAt[cls] = now
        dispatcher.onBackPressed()
    }

    /**
     * Dumps the saveable state of the live screen without touching the activity's lifecycle. The
     * registry is the same thing Activity.onSaveInstanceState reads from, so the result restores
     * through the normal onCreate path.
     */
    private fun snapshot(activity: Activity): Bundle? {
        val field = controllerFieldOf(activity.javaClass) ?: return null
        val controller = runCatching { field.get(activity) }.getOrNull()
            as? SavedStateRegistryController ?: return null
        val bundle = Bundle()
        runCatching { controller.performSave(bundle) }.onFailure { return null }
        if (bundle.isEmpty) return null
        return bundle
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
