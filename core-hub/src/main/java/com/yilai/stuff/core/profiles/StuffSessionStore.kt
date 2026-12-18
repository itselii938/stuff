package com.yilai.stuff.core.profiles

import android.app.ActivityManager
import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Active session state shared across `:boot`, main, `:iso_*`, `:worker`, and `:recovery`.
 *
 * Stored in `<rawDataDir>/stuff_system/active_session.json` so every process reads the exact same
 * truth without touching any profile's private storage.
 */
object StuffSessionStore {

    private const val FILE_NAME = "active_session.json"
    private val lock = Any()

    fun file(context: Context): File = File(StuffSystemContext.systemDir(context), FILE_NAME)

    fun read(context: Context): StuffActiveSession = synchronized(lock) {
        val f = file(context)
        if (!f.exists()) return StuffActiveSession()
        runCatching { StuffActiveSession.fromJson(JSONObject(f.readText())) }
            .getOrDefault(StuffActiveSession())
    }

    fun activeProfileId(context: Context): String? =
        read(context).takeIf { it.isLoggedIn }?.activeProfileId

    fun isUnlocked(context: Context): Boolean = read(context).isUnlocked

    fun isLocked(context: Context): Boolean = read(context).isLocked

    fun isLoggedOut(context: Context): Boolean = !read(context).isLoggedIn

    fun startSession(context: Context, profileId: String, nowMs: Long = System.currentTimeMillis()): StuffActiveSession =
        synchronized(lock) {
            require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
            val session = StuffActiveSession(
                activeProfileId = profileId,
                sessionId = UUID.randomUUID().toString(),
                state = StuffSessionState.ACTIVE,
                startedAtMs = nowMs,
                lastActivityMs = nowMs,
                backgroundedAtMs = 0L,
            )
            saveLocked(file(context), session)
            session
        }

    fun markLocked(context: Context): StuffActiveSession = synchronized(lock) {
        val cur = read(context)
        if (!cur.isLoggedIn) return cur
        val next = cur.copy(state = StuffSessionState.LOCKED)
        saveLocked(file(context), next)
        next
    }

    fun markUnlocked(context: Context, nowMs: Long = System.currentTimeMillis()): StuffActiveSession = synchronized(lock) {
        val cur = read(context)
        if (!cur.isLoggedIn) return cur
        val next = cur.copy(
            state = StuffSessionState.ACTIVE,
            lastActivityMs = nowMs,
            backgroundedAtMs = 0L,
        )
        saveLocked(file(context), next)
        next
    }

    fun clearSession(context: Context) = synchronized(lock) {
        saveLocked(file(context), StuffActiveSession())
    }

    fun recordForeground(context: Context, nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        val cur = read(context)
        if (!cur.isLoggedIn) return
        saveLocked(file(context), cur.copy(lastActivityMs = nowMs, backgroundedAtMs = 0L))
    }

    fun recordBackground(context: Context, nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        val cur = read(context)
        if (!cur.isLoggedIn) return
        if (cur.backgroundedAtMs == 0L) {
            saveLocked(file(context), cur.copy(backgroundedAtMs = nowMs))
        }
    }

    fun recordInteraction(context: Context, nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        val cur = read(context)
        if (!cur.isUnlocked) return
        if (nowMs - cur.lastActivityMs >= 5_000L) {
            saveLocked(file(context), cur.copy(lastActivityMs = nowMs))
        }
    }

    private fun saveLocked(target: File, session: StuffActiveSession) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(session.toJson().toString())
        if (!tmp.renameTo(target)) {
            target.writeText(session.toJson().toString())
            tmp.delete()
        }
    }
}

/**
 * In-memory holder for the active profile's unwrapped DEK.
 * Never persisted to disk; zeroed explicitly on lock, logout, or profile switch.
 */
object StuffSessionKeyHolder {
    private val lock = Any()
    private var profileId: String? = null
    private var dek: ByteArray? = null

    fun set(profileId: String, rawDek: ByteArray?) = synchronized(lock) {
        clearLocked()
        this.profileId = profileId
        if (rawDek != null && rawDek.isNotEmpty()) {
            this.dek = rawDek.copyOf()
        }
    }

    fun currentProfileId(): String? = synchronized(lock) { profileId }

    fun copyDek(): ByteArray? = synchronized(lock) { dek?.copyOf() }

    fun clear() = synchronized(lock) { clearLocked() }

    private fun clearLocked() {
        dek?.fill(0)
        dek = null
        profileId = null
    }
}

/**
 * Non-exported same-UID Binder service running in `:boot` so newly spawned session processes
 * (main, `:iso_*`) can retrieve the active profile's in-memory DEK without ever writing plaintext
 * key material to disk.
 */
class StuffSessionKeyService : Service() {

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (getCallingUid() != Process.myUid()) {
                throw SecurityException("Cross-UID session key access denied")
            }
            if (code == TX_GET_DEK) {
                val requestedProfile = data.readString()
                val session = StuffSessionStore.read(this@StuffSessionKeyService)
                reply?.writeNoException()
                if (session.isUnlocked &&
                    requestedProfile != null &&
                    session.activeProfileId == requestedProfile &&
                    StuffSessionKeyHolder.currentProfileId() == requestedProfile
                ) {
                    val key = StuffSessionKeyHolder.copyDek()
                    reply?.writeByteArray(key)
                    key?.fill(0)
                } else {
                    reply?.writeByteArray(null)
                }
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    companion object {
        internal const val TX_GET_DEK = IBinder.FIRST_CALL_TRANSACTION + 1

        /** Best-effort async fetch of the active profile's in-memory DEK into this process's holder. */
        fun fetchIntoProcess(context: Context, profileId: String) {
            if (StuffSessionKeyHolder.currentProfileId() == profileId && StuffSessionKeyHolder.copyDek() != null) {
                return
            }
            val app = context.applicationContext
            val intent = Intent(app, StuffSessionKeyService::class.java)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val data = Parcel.obtain()
                    val reply = Parcel.obtain()
                    try {
                        data.writeString(profileId)
                        service?.transact(TX_GET_DEK, data, reply, 0)
                        reply.readException()
                        val key = reply.createByteArray()
                        if (key != null && key.isNotEmpty()) {
                            StuffSessionKeyHolder.set(profileId, key)
                            key.fill(0)
                        }
                    } catch (_: Exception) {
                        // Non-fatal: unlocked profiles without PIN have no DEK to fetch.
                    } finally {
                        data.recycle()
                        reply.recycle()
                        runCatching { app.unbindService(this) }
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) = Unit
            }
            runCatching { app.bindService(intent, conn, Context.BIND_AUTO_CREATE) }
        }
    }
}

/**
 * Temporary in-memory macOS padlock elevation for Standard profiles in Settings / Recovery.
 * Cleared when leaving Settings, locking, or logging out.
 */
object StuffAdminElevation {
    private const val TTL_MS = 5L * 60L * 1_000L

    @Volatile
    private var elevatedByAdminId: String? = null

    @Volatile
    private var expiresAtMs: Long = 0L

    fun isElevated(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val active = StuffProfileRegistry.activeProfile(context)
        if (active?.isAdmin == true) return true
        val admin = elevatedByAdminId ?: return false
        if (nowMs > expiresAtMs) {
            clear()
            return false
        }
        return admin.isNotBlank()
    }

    fun grant(adminProfileId: String, nowMs: Long = System.currentTimeMillis()) {
        elevatedByAdminId = adminProfileId
        expiresAtMs = nowMs + TTL_MS
    }

    fun clear() {
        elevatedByAdminId = null
        expiresAtMs = 0L
    }
}

/**
 * Pure inactivity evaluation helper (unit-testable on JVM).
 */
object StuffInactivityPolicy {

    fun evaluate(
        profile: StuffProfile,
        session: StuffActiveSession,
        isAnyForeground: Boolean,
        nowMs: Long,
    ): StuffInactivityAction {
        if (!session.isUnlocked) return StuffInactivityAction.OFF
        if (profile.inactivityAction == StuffInactivityAction.OFF) return StuffInactivityAction.OFF
        // Locking requires a PIN; if none is set, fall back to OFF rather than a dead lock screen.
        if (profile.inactivityAction == StuffInactivityAction.LOCK && !profile.hasPin) {
            return StuffInactivityAction.OFF
        }
        val referenceMs = when (profile.inactivityScope) {
            StuffInactivityScope.BACKGROUND_ONLY -> {
                if (isAnyForeground) return StuffInactivityAction.OFF
                if (session.backgroundedAtMs <= 0L) return StuffInactivityAction.OFF
                session.backgroundedAtMs
            }
            StuffInactivityScope.ANY_IDLE -> {
                val bg = session.backgroundedAtMs
                val act = session.lastActivityMs
                if (!isAnyForeground && bg > 0L) minOf(bg, if (act > 0L) act else bg) else act
            }
        }
        if (referenceMs <= 0L) return StuffInactivityAction.OFF
        val elapsed = nowMs - referenceMs
        return if (elapsed >= profile.inactivityTimeoutMs) profile.inactivityAction else StuffInactivityAction.OFF
    }
}

/**
 * Coordinates Lock, Log out, Switch Profile, and full process-domain teardown (`gui/<uid>`).
 */
object StuffSessionSupervisor {

    const val BOOT_ACTIVITY_CLASS = "com.yilai.stuff.StuffLauncherActivity"
    const val SHELL_ACTIVITY_CLASS = "com.yilai.stuff.StuffShellActivity"

    const val EXTRA_BOOT_MODE = "stuff_boot_mode"
    const val EXTRA_TARGET_PROFILE_ID = "stuff_target_profile_id"
    const val EXTRA_RETURN_TO_BOOT = "stuff_return_to_boot"

    const val MODE_BOOT = "boot"
    const val MODE_LOCK = "lock"
    const val MODE_LOGOUT = "logout"
    const val MODE_SWITCH = "switch"

    /** Lock the active session (keeps shell + miniapp processes alive behind `:boot` lock UI). */
    fun lockActiveSession(context: Context) {
        val active = StuffProfileRegistry.activeProfile(context)
        if (active == null || !active.hasPin) return
        StuffAdminElevation.clear()
        StuffSessionStore.markLocked(context)
        launchBoot(context, MODE_LOCK)
    }

    /** Request full Log out (routes to `:boot`, which kills all session processes and zeroes DEK). */
    fun requestLogout(context: Context, targetProfileId: String? = null) {
        StuffAdminElevation.clear()
        StuffSessionKeyHolder.clear()
        launchBoot(context, if (targetProfileId != null) MODE_SWITCH else MODE_LOGOUT, targetProfileId)
    }

    /**
     * Executed inside `:boot` to cleanly tear down the active `gui/<uid>` domain:
     * closes non-boot tasks, kills main + `:iso_*` + `:worker` + `:ai`, zeroes DEK,
     * clears active session, and deletes Guest storage if outgoing profile was Guest.
     */
    fun terminateActiveSession(context: Context) {
        val prev = StuffSessionStore.read(context)
        val prevId = prev.activeProfileId
        StuffAdminElevation.clear()
        StuffSessionKeyHolder.clear()
        StuffSessionStore.clearSession(context)

        val pkg = context.packageName
        val bootProc = "$pkg${StuffProfileIds.BOOT_PROCESS_SUFFIX}"
        val recoveryProc = "$pkg${StuffProfileIds.RECOVERY_PROCESS_SUFFIX}"
        val myPid = Process.myPid()

        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
            am.appTasks.orEmpty().forEach { task ->
                val baseCmp = runCatching { task.taskInfo?.baseActivity?.className }.getOrNull()
                if (baseCmp != BOOT_ACTIVITY_CLASS && baseCmp != "com.yilai.minios.boot.StuffBootActivity") {
                    runCatching { task.finishAndRemoveTask() }
                }
            }
            am.runningAppProcesses.orEmpty().forEach { proc ->
                if (proc.pid == myPid) return@forEach
                val name = proc.processName.orEmpty()
                if (name == bootProc || name == recoveryProc) return@forEach
                if (name == pkg || name.startsWith("$pkg:")) {
                    runCatching { Process.killProcess(proc.pid) }
                }
            }
        }

        if (prevId == StuffProfileIds.GUEST) {
            StuffStorage.deleteProfileStorage(context, StuffProfileIds.GUEST)
        }
    }

    fun launchBoot(context: Context, mode: String = MODE_BOOT, targetProfileId: String? = null) {
        val intent = Intent().apply {
            setClassName(context.packageName, BOOT_ACTIVITY_CLASS)
            putExtra(EXTRA_BOOT_MODE, mode)
            if (targetProfileId != null) putExtra(EXTRA_TARGET_PROFILE_ID, targetProfileId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { context.startActivity(intent) }
    }

    fun launchShell(context: Context) {
        val intent = Intent().apply {
            setClassName(context.packageName, SHELL_ACTIVITY_CLASS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** Evaluates inactivity timer on foreground resume and triggers Lock or Log out if elapsed. */
    fun checkInactivityOnResume(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val proc = runCatching { Application.getProcessName() }.getOrDefault("")
        val pkg = context.packageName
        if (proc == "$pkg${StuffProfileIds.BOOT_PROCESS_SUFFIX}" ||
            proc == "$pkg${StuffProfileIds.RECOVERY_PROCESS_SUFFIX}"
        ) {
            return false
        }
        val session = StuffSessionStore.read(context)
        if (session.isLocked) {
            launchBoot(context, MODE_LOCK)
            return true
        }
        val profile = StuffProfileRegistry.activeProfile(context) ?: return false
        val action = StuffInactivityPolicy.evaluate(
            profile = profile,
            session = session,
            isAnyForeground = false,
            nowMs = nowMs,
        )
        return when (action) {
            StuffInactivityAction.LOCK -> {
                lockActiveSession(context)
                true
            }
            StuffInactivityAction.LOG_OUT -> {
                requestLogout(context)
                true
            }
            StuffInactivityAction.OFF -> {
                StuffSessionStore.recordForeground(context, nowMs)
                false
            }
        }
    }
}
