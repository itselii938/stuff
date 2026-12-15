package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StuffCrashLogTest {

    private fun crash(at: Long, exception: String = "java.lang.IllegalStateException") = StuffCrash(
        whenMs = at,
        exception = exception,
        message = "boom",
        frames = listOf("com.yilai.stuff.Shell.run(Shell.kt:42)", "android.os.Looper.loop(Looper.java:1)"),
        layer = "SHELL_COMPOSE",
        tier = 1,
        exitReason = "crash",
        version = "1.7.0-beta1 (121)",
    )

    @Test
    fun `the newest crash goes to the front`() {
        val merged = StuffCrashLog.merge(listOf(crash(100)), crash(200))
        assertEquals(listOf(200L, 100L), merged.map { it.whenMs })
    }

    @Test
    fun `the buffer stops at four`() {
        val existing = listOf(crash(100), crash(90), crash(80), crash(70))
        val merged = StuffCrashLog.merge(existing, crash(200))
        assertEquals(4, merged.size)
        assertEquals(listOf(200L, 100L, 90L, 80L), merged.map { it.whenMs })
    }

    @Test
    fun `a shell crash is not pushed out by mini-app crashes`() {
        // Four slots, because every process writes this file and an app that dies twice in its own
        // process must not be able to hide the failure that actually stopped the home screen.
        val merged = StuffCrashLog.merge(
            listOf(
                crash(100).copy(process = ":iso_notes"),
                crash(90).copy(process = ":iso_notes"),
                crash(80).copy(process = ":worker"),
                crash(70),
            ),
            crash(110).copy(process = ":iso_sms")
        )
        assertEquals(4, merged.size)
        assertEquals(listOf(110L, 100L, 90L, 80L), merged.map { it.whenMs })
    }

    @Test
    fun `a crash from a mini-app process is not a shell crash`() {
        assertEquals(true, crash(1).copy(process = "").fromShellProcess)
        assertEquals(true, crash(1).copy(process = "main").fromShellProcess)
        assertEquals(false, crash(1).copy(process = ":iso_notes").fromShellProcess)
        assertEquals(true, crash(1).copy(process = ":iso_notes").summary().contains("process: :iso_notes"))
    }

    @Test
    fun `an app that died in the shell process is still not a shell crash`() {
        // A mini-app with isolation off dies in the shell's process, so the process name says
        // "main". The app id is the only thing that keeps it off the boot ladder.
        val inShell = crash(1).copy(process = "main", app = "notes")
        assertEquals(false, inShell.fromShellProcess)
        assertEquals(true, inShell.summary().contains("app: notes"))
    }

    @Test
    fun `the app survives a round trip through json`() {
        val original = crash(77).copy(process = "main", app = "notes")
        val restored = StuffCrash.fromJson(original.toJson())
        assertEquals("notes", restored.app)
        assertEquals(original, restored)
    }

    @Test
    fun `the process survives a round trip through json`() {
        val original = crash(77).copy(process = ":iso_notes")
        val restored = StuffCrash.fromJson(original.toJson())
        assertEquals(":iso_notes", restored.process)
        assertEquals(original, restored)
    }

    @Test
    fun `a record without a layer reads back without one`() {
        val restored = StuffCrash.fromJson(crash(9).copy(layer = null).toJson())
        assertNull(restored.layer)
    }

    @Test
    fun `the summary names the stage and the exit`() {
        val summary = crash(1).summary()
        assertEquals(true, summary.contains("IllegalStateException: boom"))
        assertEquals(true, summary.contains("stage: SHELL_COMPOSE"))
        assertEquals(true, summary.contains("exit: crash"))
    }

    @Test
    fun `the deepest cause is what gets remembered`() {
        val root = IllegalStateException("Deliberate crash: shell onCreate (once)")
        val wrapper = RuntimeException("Unable to start activity ComponentInfo{x/y}", root)
        val text = StuffCrashLog.rootCause(wrapper)
        assertEquals("IllegalStateException: Deliberate crash: shell onCreate (once)", text)
    }

    @Test
    fun `a throwable with no cause has nothing to add`() {
        assertEquals("", StuffCrashLog.rootCause(IllegalStateException("boom")))
    }

    @Test
    fun `the summary shows the cause under the wrapper`() {
        val summary = crash(1).copy(cause = "IllegalStateException: boom").summary()
        assertEquals(true, summary.contains("caused by: IllegalStateException: boom"))
    }

    @Test
    fun `a process name is the running process, not the package`() {
        assertEquals("main", StuffCrashLog.labelFor("com.yilai.stuff.beta", "com.yilai.stuff.beta"))
        assertEquals("main", StuffCrashLog.labelFor("", "com.yilai.stuff.beta"))
        assertEquals(":iso_notes", StuffCrashLog.labelFor("com.yilai.stuff.beta:iso_notes", "com.yilai.stuff.beta"))
        assertEquals(":worker", StuffCrashLog.labelFor("com.yilai.stuff.beta:worker", "com.yilai.stuff.beta"))
        assertEquals("something.else", StuffCrashLog.labelFor("something.else", "com.yilai.stuff.beta"))
    }

    @Test
    fun `a mini-app record does not read as a shell failure`() {
        val iso = crash(1).copy(process = ":iso_notes", app = "notes")
        assertEquals(false, iso.fromShellProcess)
        assertEquals(true, iso.summary().contains("process: :iso_notes"))
        // A death that never reached the handler still belongs to the app when the process says so.
        assertEquals(false, crash(2).copy(process = ":iso_notes").fromShellProcess)
        assertEquals(true, crash(3).fromShellProcess)
    }

    @Test
    fun `a repeat replaces its own row instead of taking a second slot`() {
        val first = crash(100).copy(hash = "abc", count = 1)
        val merged = StuffCrashLog.merge(listOf(first), crash(200).copy(hash = "abc", count = 2))
        assertEquals(1, merged.size)
        assertEquals(2, merged.first().count)
        assertEquals(200L, merged.first().whenMs)
    }

    @Test
    fun `records without a fingerprint are never folded together`() {
        // An old record cannot say it is the same bug, so the buffer keeps both rather than guessing.
        val merged = StuffCrashLog.merge(listOf(crash(100)), crash(200))
        assertEquals(2, merged.size)
    }

    @Test
    fun `the same death gets the same fingerprint`() {
        assertEquals(StuffCrashLog.stackHash(crash(1)), StuffCrashLog.stackHash(crash(2)))
    }

    @Test
    fun `the message does not change the fingerprint`() {
        // "file 3 of 9" versus "file 4 of 9" is the same bug. If the message were hashed, every run
        // would look like a new one and the dedupe would never fire.
        val a = StuffCrashLog.stackHash(crash(1).copy(message = "file 3 of 9"))
        val b = StuffCrashLog.stackHash(crash(1).copy(message = "file 4 of 9"))
        assertEquals(a, b)
    }

    @Test
    fun `another build or another process is another fingerprint`() {
        val base = StuffCrashLog.stackHash(crash(1))
        assertEquals(true, base != StuffCrashLog.stackHash(crash(1).copy(version = "1.7.0-beta9 (129)")))
        assertEquals(true, base != StuffCrashLog.stackHash(crash(1).copy(process = ":iso_notes")))
        assertEquals(true, base != StuffCrashLog.stackHash(crash(1).copy(exception = "java.lang.Error")))
    }

    @Test
    fun `a repeat counts up and a different death starts again`() {
        val hash = StuffCrashLog.stackHash(crash(1))
        assertEquals(1, StuffCrashLog.nextCount(emptyList(), hash))
        assertEquals(2, StuffCrashLog.nextCount(listOf(crash(1).copy(hash = hash, count = 1)), hash))
        // Highest wins, not size: one row that already says nine is still one row.
        assertEquals(10, StuffCrashLog.nextCount(listOf(crash(1).copy(hash = hash, count = 9)), hash))
        assertEquals(1, StuffCrashLog.nextCount(listOf(crash(1).copy(hash = "other", count = 4)), hash))
    }

    @Test
    fun `the device line survives as much of the name as the phone gives`() {
        assertEquals("Pixel 10 Pro XL, API 37", StuffCrashLog.deviceLabel("Pixel 10 Pro XL", 37))
        assertEquals("unknown, API 33", StuffCrashLog.deviceLabel(null, 33))
        assertEquals("unknown, API 33", StuffCrashLog.deviceLabel("  ", 33))
    }

    @Test
    fun `the report carries the build the device and the count`() {
        val text = crash(1).copy(hash = "abc123", device = "Pixel 10 Pro XL, API 37", count = 3).reportText()
        assertEquals(true, text.contains("build: 1.7.0-beta1 (121)"))
        assertEquals(true, text.contains("device: Pixel 10 Pro XL, API 37"))
        assertEquals(true, text.contains("hash: abc123"))
        assertEquals(true, text.contains("seen: 3 times"))
    }

    @Test
    fun `a first occurrence does not claim a repeat`() {
        assertEquals(false, crash(1).reportText().contains("seen:"))
    }

    @Test
    fun `the new fields survive a round trip through json`() {
        val original = crash(5).copy(device = "Pixel 10 Pro XL, API 37", hash = "abc123", count = 7)
        val restored = StuffCrash.fromJson(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun `a record written before counts existed reads as one`() {
        val json = crash(5).toJson().apply { remove("count"); remove("hash"); remove("device") }
        val restored = StuffCrash.fromJson(json)
        assertEquals(1, restored.count)
        assertEquals("", restored.hash)
        assertEquals("", restored.device)
    }
}
