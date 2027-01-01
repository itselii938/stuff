package com.yilai.minios.sideload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffSideloadBootstrapTest {

    @Test
    fun injectsFirstInsideHead() {
        val html = "<!doctype html><html><head><meta charset=\"utf-8\"><script src=\"app.js\"></script></head><body></body></html>"
        val out = StuffSideloadBootstrap.inject(html)
        val bootstrapAt = out.indexOf(StuffSideloadBootstrap.SCRIPT)
        val headAt = out.indexOf("<head>")
        val pageScriptAt = out.indexOf("<script src=\"app.js\"></script>")
        assertTrue(headAt >= 0 && bootstrapAt > headAt)
        assertTrue(bootstrapAt < pageScriptAt)
        assertEquals(html.length + "<script>".length + StuffSideloadBootstrap.SCRIPT.length + "</script>".length, out.length)
    }

    @Test
    fun handlesHeadWithAttributesAndUppercase() {
        val html = "<HTML><HEAD lang=\"en\"><title>x</title></HEAD></HTML>"
        val out = StuffSideloadBootstrap.inject(html)
        assertTrue(out.startsWith("<HTML><HEAD lang=\"en\"><script>"))
        assertTrue(out.contains("<title>x</title></HEAD></HTML>"))
    }

    @Test
    fun fallsBackToHtmlTag() {
        val html = "<html><body><p>hi</p></body></html>"
        val out = StuffSideloadBootstrap.inject(html)
        assertTrue(out.startsWith("<html><script>"))
        assertTrue(out.endsWith("<body><p>hi</p></body></html>"))
    }

    @Test
    fun fallsBackToBeforeFirstScript() {
        val html = "<body><script>run()</script></body>"
        val out = StuffSideloadBootstrap.inject(html)
        assertTrue(out.startsWith("<body><script>"))
        assertTrue(out.indexOf(StuffSideloadBootstrap.SCRIPT) < out.indexOf("run()"))
    }

    @Test
    fun fallsBackToAfterDoctype() {
        val html = "<!DOCTYPE html><p>plain</p>"
        val out = StuffSideloadBootstrap.inject(html)
        assertTrue(out.startsWith("<!DOCTYPE html><script>"))
        assertTrue(out.endsWith("<p>plain</p>"))
    }

    @Test
    fun prependsWhenThereIsNoTagToHoldIt() {
        val html = "<p>plain</p>"
        assertTrue(StuffSideloadBootstrap.inject(html).startsWith("<script>"))
        assertTrue(StuffSideloadBootstrap.inject(html).endsWith(html))
    }

    @Test
    fun scriptBlocksSessionStorageAndNormalisesNull() {
        val script = StuffSideloadBootstrap.SCRIPT
        assertTrue(script.contains("sessionStorage"))
        assertTrue(script.contains("TypeError"))
        assertTrue(script.contains("value === undefined ? null : value"))
        assertTrue(script.contains("window.${StuffSideloadBootstrap.FACADE_NAME}"))
        assertTrue(script.contains("window.${StuffSideloadBootstrap.BRIDGE_NAME}"))
        assertFalse(script.contains("</script>"))
    }

    @Test
    fun everyFacadeMethodDelegatesToTheBridge() {
        val script = StuffSideloadBootstrap.SCRIPT
        listOf("getTheme", "haptic", "storageGet", "storageSet", "copyText", "immerse", "postCapsule").forEach {
            assertTrue("missing $it", script.contains("$it: function") && script.contains("native().$it("))
        }
    }

    @Test
    fun onlyHtmlIsInjected() {
        assertTrue(StuffSideloadBootstrap.servesHtml("text/html"))
        assertFalse(StuffSideloadBootstrap.servesHtml("application/javascript"))
        assertFalse(StuffSideloadBootstrap.servesHtml("text/css"))
    }
}
