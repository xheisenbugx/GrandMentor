package io.github.xheisenbugx.grandmentor.ui.settings

import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.settings.SettingsStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate

class BackupLogicTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun bytes() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("3.0 MB", formatBytes(3L * 1024 * 1024))
    }

    @Test fun tableLabels() {
        assertEquals("settings.data.tables.games", tableLabelKey("games"))
        assertNull(tableLabelKey("drill_runs"))
        assertEquals("Drill runs", humanizeTable("drill_runs"))
    }

    @Test fun reminderAfterThirtyDaysWithData() {
        val now = Instant.parse("2026-12-06T12:00:00Z")
        val data = listOf(TableRows("profile", 1), TableRows("games", 4))
        assertTrue(shouldRemind(BackupStatus(null, data), now))
        assertTrue(shouldRemind(BackupStatus("2026-11-01T00:00:00Z", data), now))
        assertFalse(shouldRemind(BackupStatus("2026-11-20T00:00:00Z", data), now))
        assertFalse(shouldRemind(BackupStatus(null, listOf(TableRows("profile", 1))), now))
        assertEquals(4, BackupStatus(tables = data).rows("games"))
    }

    @Test fun fileName() {
        assertEquals("grandmentor-backup-2026-12-06.json", backupFileName(LocalDate.of(2026, 12, 6)))
    }

    @Test fun browserSectionIsAppendedWithoutReparsing() {
        val out = withBrowserSettings("""{"format":"grandmentor-backup","tables":{}}""", mapOf("gm.x" to "1", "grandmentor.settings.v1" to """{"theme":"light"}"""))
        val o = GmJson.parseToJsonElement(out).jsonObject
        assertEquals("grandmentor-backup", o["format"]?.jsonPrimitive?.content)
        val b = o["browser"]!!.jsonObject
        assertEquals("1", b["gm.x"]?.jsonPrimitive?.content)
        assertEquals("""{"theme":"light"}""", b["grandmentor.settings.v1"]?.jsonPrimitive?.content)
        assertEquals("""{"browser":{}}""", withBrowserSettings("{}", emptyMap()))
        assertEquals("not json", withBrowserSettings("not json", emptyMap()))
    }

    @Test fun collectsSettingsAndBackupKeysOnly() {
        val local = mapOf(
            "gm.endgames.v1" to JsonObject(mapOf("done" to JsonArray(listOf(JsonPrimitive("kq"))))),
            "grandmentor.daily.celebrated.v1" to JsonPrimitive("2026-12-06"),
            "other.key" to JsonPrimitive(1),
            "gm.huge" to JsonPrimitive("x".repeat(300 * 1024)),
        )
        val b = collectBrowser("""{"theme":"dark"}""", local)
        assertEquals(setOf("grandmentor.settings.v1", "gm.endgames.v1", "grandmentor.daily.celebrated.v1"), b.keys)
        assertEquals("""{"done":["kq"]}""", b["gm.endgames.v1"])
        assertEquals("\"2026-12-06\"", b["grandmentor.daily.celebrated.v1"])
    }

    @Test fun storageValuesParseJsonOrKeepTheString() {
        assertEquals(JsonPrimitive(true), storageValue("true"))
        assertEquals(JsonPrimitive("2026-12-06"), storageValue("\"2026-12-06\""))
        assertEquals(JsonPrimitive("plain text"), storageValue("plain text"))
    }

    @Test fun devicePrefsRoundTrip() {
        val settings = SettingsStore(tmp.newFile("settings.json"))
        val local = LocalStore(tmp.newFile("local.json"))
        settings.update { it.copy(theme = "light", boardTheme = "blue") }
        local.set("gm.test.v1", JsonPrimitive(3))
        val prefs = DeviceBackupPrefs(settings, local)
        val collected = prefs.collect()
        assertTrue(collected.getValue(SETTINGS_STORAGE_KEY).contains("\"boardTheme\":\"blue\""))
        assertEquals("3", collected["gm.test.v1"])

        settings.update { it.copy(theme = "dark", boardTheme = "green") }
        local.clear()
        val n = prefs.restore(collected + ("evil.key" to "1") + ("gm.raw" to "hello"))
        assertEquals(3, n)
        assertEquals("light", settings.value.theme)
        assertEquals("blue", settings.value.boardTheme)
        assertEquals(JsonPrimitive(3), local["gm.test.v1"])
        assertEquals(JsonPrimitive("hello"), local["gm.raw"])
        assertNull(local["evil.key"])
    }

    @Test fun decodesPreviewAndReport() {
        val p = GmJson.decodeFromString<BackupPreview>(
            """{"format_version":1,"schema_version":2,"current_schema_version":2,"app_version":"0.1.0","created_at":"2026-10-08T12:00:00Z",
               "profile_name":"Alex","tables":[{"name":"games","rows":3,"known":true,"current_rows":1}],"total_rows":3,
               "warnings":[{"code":"unknown_table","table":"x","count":2}],"browser":{"gm.a":"1"}}""",
        )
        assertEquals("Alex", p.profileName)
        assertEquals(1L, p.tables.single().currentRows)
        assertEquals("unknown_table", p.warnings.single().code)
        val r = GmJson.decodeFromString<ImportReport>("""{"mode":"replace","tables":[],"inserted":3,"updated":0,"skipped":1,"failed":0,"warnings":[],"browser":{}}""")
        assertEquals("replace", r.mode)
        assertEquals(3L, r.inserted)
    }
}
