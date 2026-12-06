package io.github.xheisenbugx.grandmentor.ui.settings

import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.settings.Settings
import io.github.xheisenbugx.grandmentor.settings.SettingsStore
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

// "Your data" (web/js/components/backup.js): constants, API shapes and pure helpers.

const val MAX_BACKUP_FILE_BYTES = 200L * 1024 * 1024
const val REMIND_AFTER_DAYS = 30

/** The web settings' localStorage key; on Android it maps to [SettingsStore]. */
const val SETTINGS_STORAGE_KEY = "grandmentor.settings.v1"

/** Keys that travel in a backup's `browser` section (localStorage `grandmentor*` / `gm.` / `gm_` / `gm-`). */
val BROWSER_KEY_RE = Regex("^(grandmentor|gm[._-])", RegexOption.IGNORE_CASE)
private const val MAX_ENTRY_CHARS = 256 * 1024

private val TABLE_LABELS = setOf("games", "profile", "puzzle_attempts", "rating_history", "rush_scores", "lesson_progress", "activity")

@Serializable
data class TableRows(val name: String = "", val rows: Long = 0)

/** `GET /api/backup/status`. */
@Serializable
data class BackupStatus(
    @SerialName("last_backup_at") val lastBackupAt: String? = null,
    val tables: List<TableRows> = emptyList(),
) {
    fun rows(table: String): Long = tables.firstOrNull { it.name == table }?.rows ?: 0

    /** Any user data besides the profile row. */
    val hasData: Boolean get() = tables.any { it.name != "profile" && it.rows > 0 }
}

@Serializable
data class BackupWarning(val code: String = "", val table: String? = null, val column: String? = null, val count: Long = 0)

@Serializable
data class PreviewTable(
    val name: String = "",
    val rows: Long = 0,
    val known: Boolean = false,
    @SerialName("current_rows") val currentRows: Long? = null,
)

/** `POST /api/backup/preview`. */
@Serializable
data class BackupPreview(
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    val tables: List<PreviewTable> = emptyList(),
    val warnings: List<BackupWarning> = emptyList(),
    val browser: Map<String, String> = emptyMap(),
)

/** `POST /api/backup/import` (ImportReport). */
@Serializable
data class ImportReport(
    val mode: String = "merge",
    val inserted: Long = 0,
    val updated: Long = 0,
    val skipped: Long = 0,
    val failed: Long = 0,
    val warnings: List<BackupWarning> = emptyList(),
    val browser: Map<String, String> = emptyMap(),
)

/** Friendly table label key, or null for tables without one (then [humanizeTable]). */
fun tableLabelKey(name: String): String? = if (name in TABLE_LABELS) "settings.data.tables.$name" else null

fun humanizeTable(name: String): String =
    name.replace(Regex("[_-]+"), " ").trim().replaceFirstChar { it.uppercase() }

/** backup.js `formatBytes()`: "512 B", "1.5 KB", "3.2 MB". */
fun formatBytes(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", n / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", n / 1024.0 / 1024.0)
}

/** Whether to nudge the user to back up: data exists and the last backup is older than 30 days (or never). */
fun shouldRemind(status: BackupStatus, now: Instant = Instant.now()): Boolean {
    if (!status.hasData) return false
    val last = status.lastBackupAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return true
    return (now.toEpochMilli() - last.toEpochMilli()) / 86_400_000.0 > REMIND_AFTER_DAYS
}

/** The export's suggested file name (the server's `Content-Disposition` default). */
fun backupFileName(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): String = "grandmentor-backup-$today.json"

/**
 * The backup's `browser` section on Android: the settings under the web's key plus every
 * [LocalStore] entry with a backup key, as the same JSON strings the web keeps in localStorage.
 */
fun collectBrowser(settingsJson: String, local: Map<String, JsonElement>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out[SETTINGS_STORAGE_KEY] = settingsJson
    for ((k, v) in local.toSortedMap()) {
        if (k == SETTINGS_STORAGE_KEY || !BROWSER_KEY_RE.containsMatchIn(k)) continue
        val s = v.toString()
        if (s.length < MAX_ENTRY_CHARS) out[k] = s
    }
    return out
}

/** Inserts `"browser": {...}` before the closing brace of the server's backup JSON (no re-parse). */
fun withBrowserSettings(text: String, browser: Map<String, String>): String {
    val end = text.lastIndexOf('}')
    if (end < 0) return text
    val json = JsonObject(browser.mapValues { JsonPrimitive(it.value) }).toString()
    val head = text.substring(0, end)
    val sep = if (head.trimEnd().endsWith("{")) "" else ","
    return "$head$sep\"browser\":$json}"
}

/** A localStorage string as a [LocalStore] value: its JSON, or the raw string when it isn't JSON. */
fun storageValue(raw: String): JsonElement {
    val s = raw.trim()
    val looksJson = s.startsWith("{") || s.startsWith("[") || s.startsWith("\"") || s == "true" || s == "false" || s == "null" ||
        JSON_NUMBER.matches(s)
    return if (looksJson) runCatching { GmJson.parseToJsonElement(s) }.getOrElse { JsonPrimitive(raw) } else JsonPrimitive(raw)
}

private val JSON_NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

/** Where restored preferences go. */
interface BackupPrefs {
    fun collect(): Map<String, String>

    /** Applies the backup's preferences; returns how many were restored. */
    fun restore(entries: Map<String, String>): Int
}

/** [BackupPrefs] over the app's settings and local store. */
class DeviceBackupPrefs(private val settings: SettingsStore, private val local: LocalStore) : BackupPrefs {
    override fun collect(): Map<String, String> =
        collectBrowser(settings.value.toJson(), local.keys().mapNotNull { k -> local[k]?.let { k to it } }.toMap())

    override fun restore(entries: Map<String, String>): Int {
        var n = 0
        for ((k, v) in entries) {
            if (!BROWSER_KEY_RE.containsMatchIn(k)) continue
            if (k == SETTINGS_STORAGE_KEY) {
                val parsed = Settings.parse(v)
                settings.update { parsed }
            } else {
                local.set(k, storageValue(v))
            }
            n++
        }
        return n
    }
}
