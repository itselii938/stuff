package com.eli.appstore.utils

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
    val combined: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trim())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(stderr.trim())
            }
        }
}

object ShizukuHelper {
    const val REQUEST_CODE = 4201

    fun isBinderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        isBinderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestPermission(): Boolean = try {
        if (isBinderAlive() && !Shizuku.isPreV11()) {
            Shizuku.requestPermission(REQUEST_CODE)
            true
        } else {
            false
        }
    } catch (_: Throwable) {
        false
    }

    suspend fun runShell(command: String): ShellResult = withContext(Dispatchers.IO) {
        if (!hasPermission()) {
            return@withContext ShellResult(-1, "", "Shizuku permission not granted")
        }
        val process = try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        } catch (t: Throwable) {
            return@withContext ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
        readProcess(process)
    }

    /**
     * Reads both pipes on their own threads and gives up after a timeout.
     * Reading stdout then stderr in order deadlocks as soon as one pipe fills.
     */
    internal fun readProcess(process: Process, timeoutSeconds: Long = 20L): ShellResult {
        val out = StringBuilder()
        val err = StringBuilder()
        val outThread = Thread {
            runCatching { process.inputStream.bufferedReader().use { out.append(it.readText()) } }
        }
        val errThread = Thread {
            runCatching { process.errorStream.bufferedReader().use { err.append(it.readText()) } }
        }
        outThread.start()
        errThread.start()
        val finished = runCatching {
            process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrDefault(false)
        if (!finished) {
            runCatching { process.destroyForcibly() }
            return ShellResult(-1, out.toString().take(4000), "Timed out after ${timeoutSeconds}s")
        }
        runCatching { outThread.join(1000) }
        runCatching { errThread.join(1000) }
        val code = runCatching { process.exitValue() }.getOrDefault(-1)
        return ShellResult(code, out.toString().take(8000), err.toString().take(8000))
    }
}

/**
 * Plain shell for the common case: no Shizuku, commands run as this app's own
 * Linux user. Enough for toybox basics, getprop and its own sandbox.
 */
object LocalShell {
    suspend fun run(command: String): ShellResult = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            ShizukuHelper.readProcess(process)
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }
}
