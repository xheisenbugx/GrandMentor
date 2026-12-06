package io.github.xheisenbugx.grandmentor.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Small per-device values the web keeps in localStorage (`grandmentor.*` / `gm.*` keys: last
 * time control, a game to resume, dismissed tips, ...). Same key names and JSON values, so the
 * backup's "browser" section can carry them between the apps. One JSON file, written off-thread.
 */
class LocalStore(private val file: File) {
    private val map = ConcurrentHashMap<String, JsonElement>()
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "gm-local").apply { isDaemon = true } }

    init {
        runCatching { file.takeIf { it.isFile }?.readText()?.let { GmJson.parseToJsonElement(it).jsonObject } }
            .getOrNull()?.let { map.putAll(it) }
    }

    operator fun get(key: String): JsonElement? = map[key]

    fun set(key: String, value: JsonElement?) {
        if (value == null) map.remove(key) else map[key] = value
        flush()
    }

    fun remove(key: String) = set(key, null)

    fun keys(): Set<String> = map.keys.toSet()

    /** Removes every key (the web's "clear data on this device"). */
    fun clear() {
        map.clear()
        flush()
    }

    private fun flush() {
        val json = JsonObject(map.toMap()).toString()
        io.execute {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json)
                if (!tmp.renameTo(file)) file.writeText(json)
            }
        }
    }
}
