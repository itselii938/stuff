package com.yilai.stuff.core

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class StuffProfileSyncTest {

    @Test
    fun pushToEndpoint_sendsPutWithoutPriorGetAndPullReadsItBack() {
        val methods = mutableListOf<String>()
        var storedProfile: JSONObject? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/account/profile") { exchange ->
            methods.add(exchange.requestMethod)
            when (exchange.requestMethod) {
                "PUT" -> {
                    val body = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
                    val obj = JSONObject(body)
                    storedProfile = obj.optJSONObject("data")
                    val resp = """{"ok":true,"updatedAt":12345}""".toByteArray(StandardCharsets.UTF_8)
                    exchange.sendResponseHeaders(200, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                "GET" -> {
                    val respObj = JSONObject().put("ok", true).put("profile", storedProfile ?: JSONObject.NULL)
                    val resp = respObj.toString().toByteArray(StandardCharsets.UTF_8)
                    exchange.sendResponseHeaders(200, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                else -> exchange.sendResponseHeaders(405, -1)
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val payload = JSONObject()
                .put("device", "dev-source")
                .put(
                    "data",
                    JSONObject()
                        .put("themeMode", "DARK")
                        .put("accent", "COBALT_DEEP")
                        .put("surfacePalette", "OBSIDIAN")
                )
            assertTrue(StuffProfileSync.pushToEndpoint(base, "tok", payload))
            assertEquals(listOf("PUT"), methods)

            val pulled = StuffProfileSync.pullFromEndpoint(base, "tok")
            assertNotNull(pulled)
            assertEquals("DARK", pulled?.optString("themeMode"))
            assertEquals("COBALT_DEEP", pulled?.optString("accent"))
            assertEquals(listOf("PUT", "GET"), methods)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun pushMessage_identifiesSilentProfileSyncOnly() {
        val syncByTag = StuffPushMessage(
            id = "sync_1",
            title = "",
            body = "",
            tag = StuffPush.TAG_PROFILE_SYNC,
            at = 100L,
            route = "profile_sync",
            extras = mapOf("sourceDevice" to "dev-1"),
        )
        val syncByExtra = StuffPushMessage(
            id = "sync_2",
            title = "",
            body = "",
            tag = "other",
            at = 100L,
            route = null,
            extras = mapOf("type" to StuffPush.TAG_PROFILE_SYNC),
        )
        val normal = StuffPushMessage(
            id = "msg_1",
            title = "Alert",
            body = "Hello",
            tag = "stuff",
            at = 100L,
            route = null,
            extras = emptyMap(),
        )
        assertTrue(StuffPush.isProfileSyncMessage(syncByTag))
        assertTrue(StuffPush.isProfileSyncMessage(syncByExtra))
        assertFalse(StuffPush.isProfileSyncMessage(normal))
    }

    @Test
    fun inspectSharedCode_validatesWithoutMutatingAndRejectsGarbage() {
        val raw = JSONObject()
            .put("themeMode", "DARK")
            .put("dynamicColor", false)
            .put("accent", "RACING_GREEN")
            .put("surfacePalette", "MIDNIGHT")
            .put("glassDarkness", 0.62)
            .put("glassBlurDp", 18.0)
            .put("iconShape", "SQUIRCLE")
            .put("useParticlesWallpaper", true)
            .toString()
        val encoded = java.util.Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))

        val preview = StuffProfileSync.inspectSharedCode(encoded)
        assertNotNull(preview)
        assertEquals("DARK", preview?.themeMode)
        assertEquals("RACING_GREEN", preview?.accent)
        assertEquals("MIDNIGHT", preview?.surfacePalette)
        assertEquals("SQUIRCLE", preview?.iconShape)
        assertEquals(true, preview?.useParticlesWallpaper)
        assertTrue(preview?.summaryLines()?.isNotEmpty() == true)

        assertEquals(null, StuffProfileSync.inspectSharedCode("not-base64!!!"))
        assertEquals(
            null,
            StuffProfileSync.inspectSharedCode(
                java.util.Base64.getEncoder().encodeToString("""{"foo":"bar"}""".toByteArray(StandardCharsets.UTF_8))
            )
        )
    }
}
