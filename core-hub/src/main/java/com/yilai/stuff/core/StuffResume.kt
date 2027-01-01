package com.yilai.stuff.core

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.savedstate.SavedStateRegistryController
import com.yilai.stuff.core.profiles.StuffSessionSupervisor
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

    private const val DOUBLE_BACK_WINDOW_MS = 350L
    private const val TTL_MS = 24L * 60L * 60L * 1_000L
    private const val DIR = "resume"
    private const val KEY_VERSION_CODE = "__stuff_resume_version_code"
    private const val KEY_SDK_INT = "__stuff_resume_sdk_int"

    private fun appVersionCode(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrDefault(-1L)

    private val lastBackAt = HashMap<String, Long>()
    private val lastBackWasRoot = HashMap<String, Boolean>()
    private val pendingPrePopSnapshots = HashMap<String, Bundle>()

    // ComponentActivity keeps its registry controller private and the registry itself no longer
    // exposes a save hook, so the controller is fetched by type.
    private val controllerFields = HashMap<Class<*>, java.lang.reflect.Field?>()

    private fun controllerFieldOf(cls: Class<*>): java.lang.reflect.Field? {
        controllerFields[cls]?.let { return it }
        var c: Class<*>? = cls
        while (c != null) {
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

    fun keyFor(activity: Activity): String {
        val cls = activity.javaClass.name
        return MiniAppRegistry.byActivityClass(cls)?.id ?: cls
    }

    fun enabled(context: Context): Boolean = StuffHubPrefs.refresh(context).resumeWhereYouLeftOff

    /** Called from an activity's onCreate. Falls back to the stored bundle when the system has none. */
    @JvmStatic
    fun inject(activity: Activity, savedInstanceState: Bundle?): Bundle? {
        if (savedInstanceState != null) return savedInstanceState
        if (!enabled(activity)) return null
        val key = keyFor(activity)
        val appId = MiniAppRegistry.byActivityClass(activity.javaClass.name)?.id
        if (appId != null && StuffAppHealth.isOffender(activity, appId)) {
            clear(activity)
            return null
        }
        return consume(activity, key)
    }

    /**
     * Pure double-back state decision (unit-testable on JVM).
     * First press always pops immediately. A second press within [DOUBLE_BACK_WINDOW_MS] after a
     * non-root pop parks the task instead of exiting.
     */
    internal fun decideBackAction(
        nowMs: Long,
        lastPressMs: Long,
        previousWasRoot: Boolean,
        isTaskRoot: Boolean,
    ): BackAction {
        if (isTaskRoot && !previousWasRoot && lastPressMs > 0L && nowMs - lastPressMs <= DOUBLE_BACK_WINDOW_MS) {
            return BackAction.PARK_TASK
        }
        return if (isTaskRoot) BackAction.POP_ROOT else BackAction.POP_SUBSCREEN
    }

    internal enum class BackAction { POP_ROOT, POP_SUBSCREEN, PARK_TASK }

    /**
     * Handles a Back press inside a miniapp:
     * - First Back always pops straight through (zero delay).
     * - A rapid second Back after a non-root pop is swallowed and parks the task via `moveTaskToBack(true)`,
     *   keeping live ViewModels intact and saving state for post-kill recreation.
     * - Single Back on the root exits cleanly without writing stale state.
     */
    fun pressBack(activity: Activity, dispatcher: OnBackPressedDispatcher, popDirectly: () -> Unit = { dispatcher.onBackPressed() }) {
        val key = keyFor(activity)
        val isRoot = activity.isTaskRoot && !dispatcher.hasEnabledCallbacks()
        if (!enabled(activity)) {
            pendingPrePopSnapshots.remove(key)
            if (isRoot) {
                clear(activity)
                StuffSessionSupervisor.returnToShell(activity, finishActivity = true)
            } else {
                popDirectly()
            }
            return
        }
        val now = System.currentTimeMillis()
        val last = lastBackAt[key] ?: 0L
        val prevWasRoot = lastBackWasRoot[key] ?: true
        when (decideBackAction(now, last, prevWasRoot, isRoot)) {
            BackAction.PARK_TASK -> {
                lastBackAt.remove(key)
                lastBackWasRoot.remove(key)
                val snap = pendingPrePopSnapshots.remove(key) ?: snapshot(activity)
                save(activity, key, state = snap)
                StuffSessionSupervisor.returnToShell(activity, finishActivity = snap != null)
            }
            BackAction.POP_ROOT -> {
                lastBackAt.remove(key)
                lastBackWasRoot.remove(key)
                pendingPrePopSnapshots.remove(key)
                clear(activity)
                StuffSessionSupervisor.returnToShell(activity, finishActivity = true)
            }
            BackAction.POP_SUBSCREEN -> {
                lastBackAt[key] = now
                lastBackWasRoot[key] = false
                snapshot(activity)?.let { pendingPrePopSnapshots[key] = it }
                popDirectly()
            }
        }
    }

    /**
     * Dumps the saveable state of the live screen without touching the activity's lifecycle.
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
        save(activity, keyFor(activity), state = state)
    }

    fun clear(activity: Activity) {
        clearForKey(activity, keyFor(activity))
    }

    fun clearForKey(context: Context, key: String) {
        pendingPrePopSnapshots.remove(key)
        fileFor(context, key)?.delete()
    }

    private fun save(activity: Activity, key: String, state: Bundle? = null) {
        val bundle = state ?: return
        if (bundle.isEmpty) return
        val file = fileFor(activity, key, create = true) ?: return
        runCatching {
            val stamped = Bundle(bundle).apply {
                putLong(KEY_VERSION_CODE, appVersionCode(activity))
                putInt(KEY_SDK_INT, android.os.Build.VERSION.SDK_INT)
            }
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(stamped)
                val bytes = parcel.marshall()
                if (bytes.size > 2_000_000) return
                val tmp = File(file.parentFile, "${file.name}.${android.os.Process.myPid()}.tmp")
                tmp.writeBytes(bytes)
                tmp.setLastModified(System.currentTimeMillis())
                if (!tmp.renameTo(file)) {
                    tmp.delete()
                }
            } finally {
                parcel.recycle()
            }
        }
    }

    private fun consume(activity: Activity, key: String): Bundle? {
        val file = fileFor(activity, key) ?: return null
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
                val restored = parcel.readBundle(activity.classLoader) ?: return@runCatching null
                // Force unparceling inside runCatching so corrupt/incompatible entries fail cleanly.
                restored.keySet()
                val savedVersion = restored.getLong(KEY_VERSION_CODE, -1L)
                val savedSdk = restored.getInt(KEY_SDK_INT, -1)
                if (savedVersion != appVersionCode(activity) || savedSdk != android.os.Build.VERSION.SDK_INT) {
                    return@runCatching null
                }
                restored.remove(KEY_VERSION_CODE)
                restored.remove(KEY_SDK_INT)
                restored
            } finally {
                parcel.recycle()
            }
        }.getOrNull()
        bundle?.remove("android:fragments")
        file.delete()
        return bundle
    }

    private fun fileFor(context: Context, key: String, create: Boolean = false): File? {
        val ctx = context.applicationContext
        val dir = File(ctx.filesDir, DIR)
        if (create) dir.mkdirs()
        if (!dir.exists()) return null
        val safeKey = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(dir, "$safeKey.bin")
    }
}
