package com.yilai.stuff.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffBackupTest {

    private fun files(id: String = "notes", path: String = "files/notes/a.json") = StuffBackup.Entry(
        id = id,
        label = "Notes",
        kind = StuffBackup.Kind.FILES,
        count = 1,
        body = JSONObject().put(
            "paths",
            JSONObject().put(path, StuffBackup.b64("hello".toByteArray()))
        )
    )

    private fun file(vararg entries: StuffBackup.Entry) = StuffBackup.File(
        made = "2026-12-15T21:40:11+13:00",
        build = "1.7.0-beta10 (130)",
        device = "Pixel 10 Pro XL",
        sdk = 37,
        apps = entries.toList()
    )

    @Test
    fun `a backup survives a round trip`() {
        val decoded = StuffBackup.decode(StuffBackup.encode(file(files()))).getOrThrow()
        assertEquals("1.7.0-beta10 (130)", decoded.build)
        assertEquals(1, decoded.apps.size)
        assertEquals("notes", decoded.apps.first().id)
        assertEquals(1, decoded.totalCount())
        val bytes = StuffBackup.unb64(
            decoded.apps.first().body.getJSONObject("paths").getString("files/notes/a.json")
        )
        assertEquals("hello", bytes!!.toString(Charsets.UTF_8))
    }

    @Test
    fun `a database entry carries its schema and its rows`() {
        val entry = StuffBackup.Entry(
            id = "clock",
            label = "Clock",
            kind = StuffBackup.Kind.DATABASE,
            count = 1,
            body = JSONObject()
                .put("file", "alarm_database")
                .put(
                    "tables",
                    JSONObject().put(
                        "alarms",
                        JSONObject()
                            .put("sql", "CREATE TABLE alarms (id INTEGER, hour INTEGER)")
                            .put("rows", JSONArray().put(JSONObject().put("id", 1).put("hour", 6)))
                    )
                )
        )
        val decoded = StuffBackup.decode(StuffBackup.encode(file(entry))).getOrThrow()
        val table = decoded.apps.first().body.getJSONObject("tables").getJSONObject("alarms")
        assertEquals(6, table.getJSONArray("rows").getJSONObject(0).getInt("hour"))
    }

    @Test
    fun `a newer format is refused rather than half read`() {
        val text = StuffBackup.encode(file(files()))
            .replace("\"stuff_backup\": 1", "\"stuff_backup\": 9")
        val result = StuffBackup.decode(text)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("newer Stuff"))
    }

    @Test
    fun `a file that is not ours is refused`() {
        assertTrue(StuffBackup.decode("""{"hello":"world"}""").isFailure)
        assertTrue(StuffBackup.decode("not json at all").isFailure)
    }

    @Test
    fun `an unknown kind is refused`() {
        val text = StuffBackup.encode(file(files())).replace("\"kind\": \"files\"", "\"kind\": \"magic\"")
        assertTrue(StuffBackup.decode(text).isFailure)
    }

    @Test
    fun `a path that climbs out of the sandbox is refused`() {
        assertTrue(StuffBackup.decode(StuffBackup.encode(file(files(path = "files/../../etc/x")))).isFailure)
        assertTrue(StuffBackup.decode(StuffBackup.encode(file(files(path = "/data/x")))).isFailure)
    }

    @Test
    fun `an undecodable file is refused before anything is written`() {
        val broken = StuffBackup.Entry(
            id = "notes",
            label = "Notes",
            kind = StuffBackup.Kind.FILES,
            count = 1,
            body = JSONObject().put("paths", JSONObject().put("files/notes/a.json", "%%%not base64%%%"))
        )
        assertTrue(StuffBackup.decode(StuffBackup.encode(file(broken))).isFailure)
    }

    @Test
    fun `a sealed entry needs the seal it was written with`() {
        val sealed = StuffBackup.Entry(
            id = "passwords",
            label = "Passwords",
            kind = StuffBackup.Kind.SEALED,
            count = 1,
            body = JSONObject().put("seal", "something else").put("blob", StuffBackup.b64(ByteArray(4)))
        )
        assertTrue(StuffBackup.decode(StuffBackup.encode(file(sealed))).isFailure)
    }

    @Test
    fun `an empty backup is refused`() {
        assertTrue(StuffBackup.decode(StuffBackup.encode(file())).isFailure)
    }
}