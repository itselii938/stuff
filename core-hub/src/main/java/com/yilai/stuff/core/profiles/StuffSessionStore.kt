package com.yilai.stuff.core.profiles

import android.app.Activity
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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object StuffFileLock {
    private val jvmLocks = ConcurrentHashMap<String, Any>()

    fun <T> withLock(lockFile: File, block: () -> T): T {
        lockFile.parentFile?.mkdirs()
        val key = runCatching { lockFile.canonicalPath }.getOrDefault(lockFile.absolutePath)
        val monitor = jvmLocks.computeIfAbsent(key) { Any() }
        synchronized(monitor) {
            RandomAccessFile(lockFile, "rw").use { raf ->
                raf.channel.lock().use {
                    return block()
                }
            }
        }
    }
}

/**
 * Active session state shared across `:boot`, main, `:iso_*`, `:worker`, and `:recovery`.
 *
 * Stored in `<rawDataDir>/stuff_system/active_session.json` so every process reads the exact same
 * truth without touching any profile's private storage.
 */
object StuffSessionStore {

    private const val FILE_NAME = "active_session.json"
    private const val LOCK_FILE_NAME = "active_session.lock"
    internal const val POST_UNLOCK_GRACE_MS = 2_500L
    @Volatile
    private var lastInteractionHintMs: Long = 0L
    private val interactionExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun file(context: Context): File = File(StuffSystemContext.systemDir(context), FILE_NAME)

    private fun lockFile(context: Context): File = File(StuffSystemContext.systemDir(context), LOCK_FILE_NAME)

    private fun readUnlocked(f: File): StuffActiveSession {
        if (!f.exists()) return StuffActiveSession()
        return runCatching { StuffActiveSession.fromJson(JSONObject(f.readText())) }
            .getOrDefault(StuffActiveSession())
    }

    fun read(context: Context): StuffActiveSession = StuffFileLock.withLock(lockFile(context)) {
        readUnlocked(file(context))
    }

    fun activeProfileId(context: Context): String? =
        read(context).takeIf { it.isLoggedIn }?.activeProfileId

    fun isUnlocked(context: Context): Boolean = read(context).isUnlocked

    fun isLocked(context: Context): Boolean = read(context).isLocked

    fun isLoggedOut(context: Context): Boolean = !read(context).isLoggedIn

    fun startSession(context: Context, profileId: String, nowMs: Long = System.currentTimeMillis()): StuffActiveSession =
        StuffFileLock.withLock(lockFile(context)) {
            require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
            val session = StuffActiveSession(
                activeProfileId = profileId,
                sessionId = UUID.randomUUID().toString(),
                state = StuffSessionState.ACTIVE,
                startedAtMs = nowMs,
                unlockedAtMs = nowMs,
                lastActivityMs = nowMs,
                backgroundedAtMs = 0L,
            )
            saveLocked(file(context), session)
            lastInteractionHintMs = nowMs
            session
        }

    fun markLocked(context: Context): StuffActiveSession = StuffFileLock.withLock(lockFile(context)) {
        val f = file(context)
        val cur = readUnlocked(f)
        if (!cur.isLoggedIn) return@withLock cur
        val next = cur.copy(state = StuffSessionState.LOCKED)
        saveLocked(f, next)
        next
    }

    fun markUnlocked(context: Context, nowMs: Long = System.currentTimeMillis()): StuffActiveSession =
        StuffFileLock.withLock(lockFile(context)) {
            val f = file(context)
            val cur = readUnlocked(f)
            if (!cur.isLoggedIn) return@withLock cur
            val next = cur.copy(
                state = StuffSessionState.ACTIVE,
                unlockedAtMs = nowMs,
                lastActivityMs = nowMs,
                backgroundedAtMs = 0L,
            )
            saveLocked(f, next)
            lastInteractionHintMs = nowMs
            next
        }

    fun clearSession(context: Context) = StuffFileLock.withLock(lockFile(context)) {
        lastInteractionHintMs = 0L
        saveLocked(file(context), StuffActiveSession())
        StuffSessionBiometricStore.clear(context)
    }

    fun recordForeground(context: Context, nowMs: Long = System.currentTimeMillis()) =
        StuffFileLock.withLock(lockFile(context)) {
            val f = file(context)
            val cur = readUnlocked(f)
            if (!cur.isLoggedIn) return@withLock
            lastInteractionHintMs = nowMs
            saveLocked(f, cur.copy(lastActivityMs = nowMs, backgroundedAtMs = 0L))
        }

    fun recordBackground(context: Context, nowMs: Long = System.currentTimeMillis()) =
        StuffFileLock.withLock(lockFile(context)) {
            val f = file(context)
            val cur = readUnlocked(f)
            if (!cur.isUnlocked) return@withLock
            if (nowMs - cur.unlockedAtMs < POST_UNLOCK_GRACE_MS) return@withLock
            if (cur.backgroundedAtMs == 0L) {
                saveLocked(f, cur.copy(backgroundedAtMs = nowMs))
            }
        }

    fun recordInteraction(context: Context, nowMs: Long = System.currentTimeMillis()) {
        if (nowMs - lastInteractionHintMs < 5_000L) return
        lastInteractionHintMs = nowMs
        val appCtx = context.applicationContext ?: context
        interactionExecutor.execute {
            runCatching {
                StuffFileLock.withLock(lockFile(appCtx)) {
                    val f = file(appCtx)
                    val cur = readUnlocked(f)
                    if (!cur.isUnlocked) return@withLock
                    if (nowMs - cur.lastActivityMs >= 5_000L) {
                        saveLocked(f, cur.copy(lastActivityMs = nowMs))
                    }
                }
            }
        }
    }

    private fun saveLocked(target: File, session: StuffActiveSession) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "$FILE_NAME.${Process.myPid()}.tmp")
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

    fun hasDek(forProfileId: String): Boolean = synchronized(lock) {
        profileId == forProfileId && dek != null && dek!!.isNotEmpty()
    }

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
            if (code == TX_PUT_DEK) {
                val targetProfile = data.readString()
                val key = data.createByteArray()
                try {
                    val session = StuffSessionStore.read(this@StuffSessionKeyService)
                    if (session.isLoggedIn && targetProfile != null && session.activeProfileId == targetProfile) {
                        if (key != null && key.isNotEmpty()) {
                            StuffSessionKeyHolder.set(targetProfile, key)
                        } else {
                            StuffSessionKeyHolder.clear()
                        }
                    }
                    reply?.writeNoException()
                } finally {
                    key?.fill(0)
                }
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    companion object {
        internal const val TX_GET_DEK = IBinder.FIRST_CALL_TRANSACTION + 1
        internal const val TX_PUT_DEK = IBinder.FIRST_CALL_TRANSACTION + 2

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

        /** Pushes a newly created or cleared DEK into `:boot`'s in-memory key service. */
        fun pushToBoot(context: Context, profileId: String, rawDek: ByteArray?) {
            val app = context.applicationContext
            val copy = rawDek?.takeIf { it.isNotEmpty() }?.copyOf()
            val intent = Intent(app, StuffSessionKeyService::class.java)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val data = Parcel.obtain()
                    val reply = Parcel.obtain()
                    try {
                        data.writeString(profileId)
                        data.writeByteArray(copy)
                        service?.transact(TX_PUT_DEK, data, reply, 0)
                        reply.readException()
                    } catch (_: Exception) {
                        // Best-effort sync to :boot
                    } finally {
                        copy?.fill(0)
                        data.recycle()
                        reply.recycle()
                        runCatching { app.unbindService(this) }
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    copy?.fill(0)
                }
            }
            val bound = runCatching { app.bindService(intent, conn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
            if (!bound) {
                copy?.fill(0)
            }
        }
    }
}

/**
 * Seals the active session's unwrapped DEK using an Android Keystore AES-256-GCM key bound to
 * `(sessionId, profileId)` via GCM AAD so biometric unlock in `:boot` survives process reclamation
 * without ever writing plaintext key material to disk.
 */
object StuffSessionBiometricStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "stuff_session_lock_v1"
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val FILE_NAME = "session_lock.bin"

    private fun file(context: Context): File = File(StuffSystemContext.systemDir(context), FILE_NAME)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun existingKey(): SecretKey? {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return ks.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun aad(sessionId: String, profileId: String): ByteArray =
        "$sessionId|$profileId".toByteArray(Charsets.UTF_8)

    fun seal(context: Context, sessionId: String, profileId: String, rawDek: ByteArray?): Boolean {
        if (sessionId.isBlank() || profileId.isBlank() || rawDek == null || rawDek.isEmpty()) {
            clear(context)
            return false
        }
        return runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(aad(sessionId, profileId))
            val ct = cipher.doFinal(rawDek)
            val iv = cipher.iv
            val payload = JSONObject()
                .put("sessionId", sessionId)
                .put("profileId", profileId)
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
                .toString()
            val target = file(context)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "$FILE_NAME.${Process.myPid()}.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(target)) {
                target.writeText(payload)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun hasSealed(context: Context, sessionId: String, profileId: String): Boolean {
        if (sessionId.isBlank() || profileId.isBlank()) return false
        val target = file(context)
        if (!target.exists()) return false
        return runCatching {
            val obj = JSONObject(target.readText())
            obj.optString("sessionId") == sessionId &&
                obj.optString("profileId") == profileId &&
                obj.optString("iv").isNotBlank() &&
                obj.optString("ct").isNotBlank()
        }.getOrDefault(false)
    }

    fun unseal(context: Context, sessionId: String, profileId: String): ByteArray? {
        if (sessionId.isBlank() || profileId.isBlank()) return null
        val target = file(context)
        if (!target.exists()) return null
        return runCatching {
            val obj = JSONObject(target.readText())
            if (obj.optString("sessionId") != sessionId || obj.optString("profileId") != profileId) {
                return@runCatching null
            }
            val iv = Base64.decode(obj.optString("iv"), Base64.NO_WRAP)
            val ct = Base64.decode(obj.optString("ct"), Base64.NO_WRAP)
            val key = existingKey() ?: return@runCatching null
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad(sessionId, profileId))
            cipher.doFinal(ct)
        }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching {
            val target = file(context)
            target.delete()
            File(target.parentFile, "$FILE_NAME.${Process.myPid()}.tmp").delete()
        }
    }
}

/**
 * Pure JVM gating logic for when biometric unlock may be offered on `:boot`.
 * Strictly limited to `MODE_LOCK` on an active locked PIN session; `MODE_LOGOUT` and
 * `MODE_SWITCH` remain PIN-only.
 */
object StuffBiometricLockPolicy {
    fun canOfferBiometric(
        mode: String,
        session: StuffActiveSession,
        profile: StuffProfile?,
        hardwareAvailable: Boolean,
        hasKeyMaterial: Boolean,
    ): Boolean {
        if (mode != StuffSessionSupervisor.MODE_LOCK) return false
        if (!session.isLocked) return false
        if (profile == null || profile.isGuest || !profile.hasPin || !profile.biometricEnabled) return false
        if (session.activeProfileId != profile.id) return false
        return hardwareAvailable && hasKeyMaterial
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
        if (session.unlockedAtMs > 0L && nowMs - session.unlockedAtMs < StuffSessionStore.POST_UNLOCK_GRACE_MS) {
            return StuffInactivityAction.OFF
        }
        if (profile.inactivityAction == StuffInactivityAction.OFF) return StuffInactivityAction.OFF
        // Locking requires a PIN; if none is set, fall back to OFF rather than a dead lock screen.
        if (profile.inactivityAction == StuffInactivityAction.LOCK && !profile.hasPin) {
            return StuffInactivityAction.OFF
        }
        // "Immediately" (0ms) only means immediately upon leaving Stuff, never while actively
        // foregrounded or during intra-Stuff activity transitions where backgroundedAtMs == 0.
        if (profile.inactivityTimeoutMs <= 0L) {
            if (isAnyForeground) return StuffInactivityAction.OFF
            if (session.backgroundedAtMs <= 0L || session.backgroundedAtMs <= session.unlockedAtMs) {
                return StuffInactivityAction.OFF
            }
            return profile.inactivityAction
        }
        val referenceMs = when (profile.inactivityScope) {
            StuffInactivityScope.BACKGROUND_ONLY -> {
                if (isAnyForeground) return StuffInactivityAction.OFF
                if (session.backgroundedAtMs <= 0L || session.backgroundedAtMs <= session.unlockedAtMs) {
                    return StuffInactivityAction.OFF
                }
                session.backgroundedAtMs
            }
            StuffInactivityScope.ANY_IDLE -> {
                val bg = session.backgroundedAtMs.takeIf { it > session.unlockedAtMs } ?: 0L
                val act = maxOf(session.lastActivityMs, session.unlockedAtMs)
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
        val currentSession = StuffSessionStore.read(context)
        if (currentSession.isLoggedIn &&
            currentSession.activeProfileId == active.id &&
            !StuffSessionBiometricStore.hasSealed(context, currentSession.sessionId, active.id)
        ) {
            val dek = StuffSessionKeyHolder.copyDek()
            if (dek != null && dek.isNotEmpty()) {
                try {
                    StuffSessionBiometricStore.seal(context, currentSession.sessionId, active.id, dek)
                } finally {
                    dek.fill(0)
                }
            }
        }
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
    @Suppress("DEPRECATION")
    fun terminateActiveSession(context: Context) {
        val prev = StuffSessionStore.read(context)
        val prevId = prev.activeProfileId
        StuffAdminElevation.clear()
        StuffSessionKeyHolder.clear()
        StuffSessionBiometricStore.clear(context)
        StuffSessionStore.clearSession(context)

        val pkg = context.packageName
        val bootProc = "$pkg${StuffProfileIds.BOOT_PROCESS_SUFFIX}"
        val recoveryProc = "$pkg${StuffProfileIds.RECOVERY_PROCESS_SUFFIX}"
        val myPid = Process.myPid()

        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
            // A START_STICKY service (worker daemon, run tracking, navigation) is relaunched by the
            // system as soon as its process dies. Stop own services first, leaving :boot and
            // :recovery alone, so the kill below sticks instead of respawning the session.
            am.getRunningServices(Int.MAX_VALUE).orEmpty()
                .filter { it.uid == Process.myUid() }
                .filter { it.process != bootProc && it.process != recoveryProc }
                .mapNotNull { it.service }
                .forEach { component -> runCatching { context.stopService(Intent().setComponent(component)) } }

            am.appTasks.orEmpty().forEach { task ->
                val baseCmp = runCatching { task.taskInfo?.baseActivity?.className }.getOrNull()
                if (baseCmp != BOOT_ACTIVITY_CLASS && baseCmp != "com.yilai.minios.boot.StuffBootActivity") {
                    runCatching { task.finishAndRemoveTask() }
                }
            }

            val targets = LinkedHashMap<Int, String>()
            am.runningAppProcesses.orEmpty().forEach { proc -> targets[proc.pid] = proc.processName.orEmpty() }
            // runningAppProcesses can come back empty or partial. Fill the gaps from /proc.
            currentUidProcesses().forEach { (pid, name) -> if (targets[pid] == null) targets[pid] = name }
            targets.forEach { (pid, name) ->
                if (pid == myPid) return@forEach
                if (name == bootProc || name == recoveryProc) return@forEach
                if (name == pkg || name.startsWith("$pkg:")) {
                    runCatching { Process.killProcess(pid) }
                }
            }
        }

        if (prevId == StuffProfileIds.GUEST) {
            StuffStorage.deleteProfileStorage(context, StuffProfileIds.GUEST)
        }
    }

    /** Pids and process names owned by this app's UID, read from /proc. */
    private fun currentUidProcesses(): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        val myUid = Process.myUid()
        val dirs = runCatching { File("/proc").listFiles() }.getOrNull() ?: return out
        dirs.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            val status = runCatching { File(dir, "status").readLines() }.getOrNull() ?: return@forEach
            val uid = status.firstOrNull { it.startsWith("Uid:") }
                ?.removePrefix("Uid:")?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toIntOrNull()
            if (uid != myUid) return@forEach
            val cmd = runCatching {
                File(dir, "cmdline").readBytes().toString(Charsets.UTF_8).trim('\u0000', ' ')
            }.getOrNull().orEmpty()
            if (cmd.isNotEmpty()) out[pid] = cmd
        }
        return out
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

    fun launchShell(context: Context, clearTask: Boolean = true) {
        val intent = Intent().apply {
            setClassName(context.packageName, SHELL_ACTIVITY_CLASS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (clearTask) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    /** Returns to the Stuff home shell instead of dropping to the Android launcher. */
    fun returnToShell(activity: Activity, finishActivity: Boolean = true) {
        launchShell(activity, clearTask = false)
        if (finishActivity) {
            activity.finish()
        }
    }

    /** Brings the running session task (shell or miniapp) back to the front, or launches the shell. */
    fun bringSessionToFrontOrLaunch(context: Context) {
        val brought = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching false
            val sessionTask = am.appTasks.orEmpty().firstOrNull { task ->
                val info = task.taskInfo
                val baseCmp = info?.baseActivity?.className
                val numActivities = info?.numActivities ?: 0
                numActivities > 0 &&
                    baseCmp != BOOT_ACTIVITY_CLASS &&
                    baseCmp != "com.yilai.minios.boot.StuffBootActivity"
            } ?: return@runCatching false
            sessionTask.moveToFront()
            true
        }.getOrDefault(false)
        if (!brought) {
            launchShell(context, clearTask = false)
        }
    }

    /** Evaluates inactivity timer on foreground resume and triggers Lock or Log out if elapsed. */
    fun checkInactivityOnResume(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        allowFromBoot: Boolean = false,
    ): Boolean {
        val proc = runCatching { Application.getProcessName() }.getOrDefault("")
        val pkg = context.packageName
        if (proc == "$pkg${StuffProfileIds.RECOVERY_PROCESS_SUFFIX}") {
            return false
        }
        if (!allowFromBoot && proc == "$pkg${StuffProfileIds.BOOT_PROCESS_SUFFIX}") {
            return false
        }
        val session = StuffSessionStore.read(context)
        if (!session.isLoggedIn) {
            if (!allowFromBoot) launchBoot(context, MODE_BOOT)
            return true
        }
        if (session.isLocked) {
            if (!allowFromBoot) launchBoot(context, MODE_LOCK)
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
                if (allowFromBoot) {
                    StuffAdminElevation.clear()
                    StuffSessionStore.markLocked(context)
                } else {
                    lockActiveSession(context)
                }
                true
            }
            StuffInactivityAction.LOG_OUT -> {
                if (allowFromBoot) {
                    terminateActiveSession(context)
                } else {
                    requestLogout(context)
                }
                true
            }
            StuffInactivityAction.OFF -> {
                StuffSessionStore.recordForeground(context, nowMs)
                false
            }
        }
    }
}
