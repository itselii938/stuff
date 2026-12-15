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
}
