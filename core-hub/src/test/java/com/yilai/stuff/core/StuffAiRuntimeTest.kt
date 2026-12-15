package com.yilai.stuff.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 3: miniOS owns the `:ai` process, and asks for it exactly once until it is told otherwise. */
class StuffAiRuntimeTest {

    private class FakeHost : StuffAiRuntime.Host {
        var starts = 0
        var stops = 0
        override fun start() {
            starts++
        }

        override fun stop() {
            stops++
        }
    }

    @After
    fun tearDown() {
        StuffAiRuntime.resetForTest()
    }

    @Test
    fun `no host installed means nothing happens and nothing throws`() {
        assertFalse(StuffAiRuntime.ensureRunning())
        assertFalse(StuffAiRuntime.isRunning())
    }

    @Test
    fun `asking twice starts it once`() {
        val host = FakeHost()
        StuffAiRuntime.install(host)
        assertTrue(StuffAiRuntime.ensureRunning())
        assertFalse(StuffAiRuntime.ensureRunning())
        assertEquals(1, host.starts)
    }

    @Test
    fun `shutdown stops it and the next ask starts it again`() {
        val host = FakeHost()
        StuffAiRuntime.install(host)
        StuffAiRuntime.ensureRunning()
        StuffAiRuntime.shutdown()
        assertEquals(1, host.stops)
        assertTrue(StuffAiRuntime.ensureRunning())
        assertEquals(2, host.starts)
    }

    @Test
    fun `shutting down something that never started does not call the host`() {
        val host = FakeHost()
        StuffAiRuntime.install(host)
        StuffAiRuntime.shutdown()
        assertEquals(0, host.stops)
    }
}