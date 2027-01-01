package com.eli.appstore.utils

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Manages an on-demand Termux-style standalone CPython 3 runtime inside the app's private
 * filesDir/python directory so the APK stays lean while giving the Commands Terminal real
 * `python` / `python3` execution.
 */
object PythonRuntimeManager {

    private const val PYTHON_DIR = "python_runtime"
    // Astral python-build-standalone (aarch64-unknown-linux-musl install_only_stripped — self-contained static-friendly musl build)
    private const val DOWNLOAD_URL =
        "https://github.com/astral-sh/python-build-standalone/releases/download/20241016/cpython-3.12.7+20241016-aarch64-unknown-linux-musl-install_only_stripped.tar.gz"

    fun pythonDir(context: Context): File = File(context.filesDir, PYTHON_DIR)

    fun pythonBinary(context: Context): File = File(pythonDir(context), "python/bin/python3")

    fun isInstalled(context: Context): Boolean {
        val bin = pythonBinary(context)
        return bin.exists() && bin.canExecute()
    }

    suspend fun installPython(
        context: Context,
        onProgress: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val root = pythonDir(context)
        if (isInstalled(context)) {
            return@withContext "Python 3 is already installed at ${pythonBinary(context).absolutePath}"
        }
        runCatching {
            root.mkdirs()
            val archive = File(context.cacheDir, "cpython_arm64.tar.gz")
            onProgress.let { cb -> withContext(Dispatchers.Main) { cb("Downloading CPython 3.12 (arm64)...") } }
            val conn = (URL(DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "StuffSuperApp/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext "Download failed (HTTP $code). Check internet connection."
            }
            conn.inputStream.use { input ->
                FileOutputStream(archive).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        total += n
                    }
                    val downloadedMb = total / (1024 * 1024)
                    withContext(Dispatchers.Main) { onProgress("Downloaded $downloadedMb MB. Extracting...") }
                }
            }
            conn.disconnect()

            extractTarGz(archive, root)
            runCatching { archive.delete() }

            // Mark binaries executable
            val binDir = File(root, "python/bin")
            binDir.listFiles()?.forEach { f -> f.setExecutable(true, false) }

            val pyBin = pythonBinary(context)
            if (pyBin.exists()) {
                pyBin.setExecutable(true, false)
                "Installed CPython 3.12! Try: python3 --version or python3 -c \"print(2**10)\""
            } else {
                "Extracted archive, but python3 binary not found in ${binDir.absolutePath}"
            }
        }.getOrElse { e ->
            "Python install error: ${e.message}"
        }
    }

    suspend fun runPythonCommand(context: Context, fullCommand: String): ShellResult = withContext(Dispatchers.IO) {
        val args = parseArgs(fullCommand)
        val pyArgs = if (args.isNotEmpty() && args[0] in setOf("python", "python3", "py")) {
            args.drop(1)
        } else {
            args
        }

        // 1. Prefer our downloaded standalone CPython 3 runtime
        val localBin = pythonBinary(context)
        if (localBin.exists() && localBin.canExecute()) {
            return@withContext execBinary(context, localBin, pyArgs)
        }

        // 2. Check if system/Termux python3 exists on PATH
        val which = LocalShell.run("command -v python3 || command -v python")
        val sysBin = which.stdout.trim().lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }
        if (sysBin != null) {
            return@withContext execBinary(context, File(sysBin), pyArgs)
        }

        // 3. Not installed yet: helpful prompt to run install-python
        ShellResult(
            exitCode = 127,
            stdout = "",
            stderr = "Python runtime not installed yet.\nRun 'install-python' to download standalone CPython 3.12 (arm64) into Stuff Terminal."
        )
    }

    private fun execBinary(context: Context, binary: File, args: List<String>): ShellResult {
        return runCatching {
            val pyRoot = File(pythonDir(context), "python")
            val pb = ProcessBuilder(listOf(binary.absolutePath) + args)
            pb.directory(context.filesDir)
            pb.environment()["PYTHONHOME"] = pyRoot.absolutePath
            pb.environment()["LD_LIBRARY_PATH"] = File(pyRoot, "lib").absolutePath
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().readText()
            val err = proc.errorStream.bufferedReader().readText()
            val exit = proc.waitFor()
            ShellResult(exit, out, err)
        }.getOrElse { e ->
            ShellResult(1, "", "Failed to run python: ${e.message}")
        }
    }

    /** Minimal pure-Kotlin POSIX tar.gz extractor (zero extra libraries). */
    private fun extractTarGz(tarGz: File, destDir: File) {
        GZIPInputStream(BufferedInputStream(tarGz.inputStream())).use { gis ->
            val header = ByteArray(512)
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = readFully(gis, header)
                if (read < 512) break
                if (header.all { it == 0.toByte() }) break

                val name = readNullTerminatedString(header, 0, 100)
                val sizeOctal = readNullTerminatedString(header, 124, 12).trim()
                val size = sizeOctal.toLongOrNull(8) ?: 0L
                val typeFlag = header[156].toInt().toChar()

                val destCanonical = destDir.canonicalPath
                val destPrefix = destCanonical + File.separator
                val outFile = File(destDir, name).canonicalFile
                val safeTarget = outFile.path.startsWith(destPrefix)

                if (safeTarget) {
                    when (typeFlag) {
                        '5' -> outFile.mkdirs()
                        '0', '\u0000' -> {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                var remaining = size
                                while (remaining > 0) {
                                    val chunk = gis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                                    if (chunk <= 0) break
                                    fos.write(buf, 0, chunk)
                                    remaining -= chunk
                                }
                            }
                        }
                        '2' -> {
                            val linkTarget = readNullTerminatedString(header, 157, 100)
                            val linkTargetFile = if (linkTarget.startsWith("/")) {
                                File(linkTarget).canonicalFile
                            } else {
                                File(outFile.parentFile, linkTarget).canonicalFile
                            }
                            if (linkTargetFile.path.startsWith(destPrefix)) {
                                outFile.parentFile?.mkdirs()
                                runCatching {
                                    android.system.Os.symlink(linkTarget, outFile.absolutePath)
                                }
                            }
                        }
                        else -> skipBytes(gis, size)
                    }
                } else {
                    skipBytes(gis, size)
                }

                // Skip 512-byte padding
                val pad = (512 - (size % 512)) % 512
                if (pad > 0) skipBytes(gis, pad)
            }
        }
    }

    private fun readFully(input: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipBytes(input: java.io.InputStream, count: Long) {
        var rem = count
        val tmp = ByteArray(4096)
        while (rem > 0) {
            val n = input.read(tmp, 0, minOf(tmp.size.toLong(), rem).toInt())
            if (n <= 0) break
            rem -= n
        }
    }

    private fun readNullTerminatedString(bytes: ByteArray, offset: Int, maxLen: Int): String {
        var end = offset
        val limit = (offset + maxLen).coerceAtMost(bytes.size)
        while (end < limit && bytes[end] != 0.toByte()) end++
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    private fun parseArgs(cmd: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inSingle = false
        var inDouble = false
        for (ch in cmd) {
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (cur.isNotEmpty()) {
                        result.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }
}
