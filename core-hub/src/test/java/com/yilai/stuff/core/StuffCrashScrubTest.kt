package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffCrashScrubTest {

    private fun crash(
        message: String = "boom",
        process: String = "main",
        app: String = "",
        frames: List<String> = listOf("com.yilai.stuff.Shell.run(Shell.kt:42)"),
    ) = StuffCrash(
        whenMs = 1_700_000_000_000,
        exception = "java.lang.IllegalStateException",
        message = message,
        frames = frames,
        layer = null,
        tier = 0,
        exitReason = "crash",
        version = "1.7.0-beta8 (128)",
        process = process,
        app = app,
        device = "Pixel 10 Pro XL, API 37",
        hash = "abc123def456",
        count = 2,
    )

    @Test
    fun `a file path loses every segment after the second`() {
        val text = StuffCrashScrub.text("open /data/user/0/com.yilai.stuff.beta/files/crash_history.json failed")
        assertEquals("open <path> failed", text)
        assertFalse(text.contains("com.yilai.stuff.beta"))
    }

    @Test
    fun `a stack frame is not mistaken for a path`() {
        val frame = "com.yilai.stuff.Shell.run(Shell.kt:42)"
        assertEquals(frame, StuffCrashScrub.text(frame))
    }

    @Test
    fun `a url keeps its host and loses the rest`() {
        assertEquals(
            "GET https://files.wogongzuo.dev",
            StuffCrashScrub.text("GET https://files.wogongzuo.dev/com.yilai.stuff.beta/app.apk?token=abc123")
        )
    }

    @Test
    fun `an address is not a detail anyone needs`() {
        assertEquals("sent to <email> and stopped", StuffCrashScrub.text("sent to eli@example.com and stopped"))
    }

    @Test
    fun `a long quoted string is treated as somebody's text`() {
        val text = StuffCrashScrub.text("""parse failed on "summarise the last six emails about the house" """.trim())
        assertTrue(text.contains("\"<text>\""))
        assertFalse(text.contains("summarise"))
    }

    @Test
    fun `a short quoted word is left alone`() {
        assertEquals("bad value \"null\"", StuffCrashScrub.text("bad value \"null\""))
    }

    @Test
    fun `a long token is a blob`() {
        val token = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGHIJ"
        assertEquals("token <blob>", StuffCrashScrub.text("token $token"))
    }

    @Test
    fun `scrubbing twice changes nothing the second time`() {
        val once = StuffCrashScrub.text("open /data/user/0/com.x/files/a.json for eli@example.com")
        assertEquals(once, StuffCrashScrub.text(once))
    }

    @Test
    fun `a long message from the worker is withheld`() {
        val long = "the user asked about the weather in Auckland and the model replied with a full forecast"
        assertEquals("", StuffCrashScrub.message(crash(message = long, process = ":worker")))
    }

    @Test
    fun `a short message from the worker is still an error`() {
        assertEquals("queue full", StuffCrashScrub.message(crash(message = "queue full", process = ":worker")))
    }

    @Test
    fun `a long error is kept even from the worker`() {
        // No spaces means no sentence. An allocation failure is long, and losing it would make the
        // withhold rule useless exactly where it matters.
        val error = "OutOfMemoryError:Failed allocating 536870912 bytes for context.window=(4096,2048)"
        assertEquals(error, StuffCrashScrub.message(crash(message = error, process = ":worker")))
    }

    @Test
    fun `prose is what gets withheld, not length`() {
        assertEquals(
            false,
            StuffCrashScrub.readsAsProse("OutOfMemoryError:Failed allocating 536870912 bytes")
        )
        assertEquals(
            true,
            StuffCrashScrub.readsAsProse(
                "the user asked about the weather in Auckland and the model replied with a full forecast"
            )
        )
    }

    @Test
    fun `the shell's own long message is kept`() {
        val long = "Failed to open the state file for writing because the directory was read only"
        assertEquals(long, StuffCrashScrub.message(crash(message = long)))
    }

    @Test
    fun `a long unbroken run of characters is a token`() {
        // No spaces means no sentence, which means it is a key, an id or a hash. Either way it is not
        // something to publish.
        assertEquals("<blob>", StuffCrashScrub.message(crash(message = "x".repeat(120))))
    }

    @Test
    fun `the copied report says when text was withheld`() {
        val prose = "summarise the last six emails from the estate agent about the house on the hill"
        val text = StuffCrashScrub.reportText(crash(message = prose, process = ":worker", app = "shallowfind"))
        assertTrue(text.contains("message: withheld"))
        assertFalse(text.contains("estate agent"))
    }

    @Test
    fun `the copied report is scrubbed like the sent one`() {
        val text = StuffCrashScrub.reportText(crash(message = "no file /data/user/0/com.x/files/state.json"))
        assertFalse(text.contains("/data/user/0"))
        assertTrue(text.contains("<path>"))
    }

    @Test
    fun `the payload carries what a report needs and nothing else`() {
        val payload = StuffCrashScrub.payload(crash(message = "no file /data/user/0/com.x/files/a.json"), "install-1", 128L)
        assertEquals("crash", payload.getString("kind"))
        assertEquals("install-1", payload.getString("install_id"))
        assertEquals(128L, payload.getLong("version_code"))
        assertEquals("Pixel 10 Pro XL", payload.getJSONObject("device").getString("model"))
        assertEquals(37, payload.getJSONObject("device").getInt("sdk"))
        val body = payload.getJSONObject("crash")
        assertEquals("abc123def456", body.getString("hash"))
        assertEquals(2, body.getInt("count"))
        assertEquals("1.7.0-beta8 (128)", body.getString("version"))
        assertFalse(body.getString("message").contains("/data/user/0"))
        assertFalse(payload.toString().contains("/data/user/0"))
    }

    @Test
    fun `a payload for an unknown device does not invent one`() {
        val payload = StuffCrashScrub.payload(crash().copy(device = ""), "install-1", 128L)
        assertEquals("unknown", payload.getJSONObject("device").getString("model"))
    }

    @Test
    fun `dedupe is per build`() {
        assertEquals("abc@1.7.0-beta8 (128)", StuffCrashScrub.dedupeKey("abc", "1.7.0-beta8 (128)"))
        // The same stack on the next build is a new question: the fix might not have worked.
        assertTrue(
            StuffCrashScrub.dedupeKey("abc", "1.7.0-beta8 (128)") !=
                StuffCrashScrub.dedupeKey("abc", "1.7.0-beta9 (129)")
        )
    }
}