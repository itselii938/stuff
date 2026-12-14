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
    fun `only two are kept`() {
        val merged = StuffCrashLog.merge(listOf(crash(100), crash(50)), crash(200))
        assertEquals(2, merged.size)
        assertEquals(listOf(200L, 100L), merged.map { it.whenMs })
    }

    @Test
    fun `a record survives a round trip through json`() {
        val original = crash(1234)
        val restored = StuffCrash.fromJson(original.toJson())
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
}
