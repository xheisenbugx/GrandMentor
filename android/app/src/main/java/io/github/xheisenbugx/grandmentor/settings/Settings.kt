package io.github.xheisenbugx.grandmentor.settings

import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.Language
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.Executors

/**
 * User settings with the web's keys, defaults and validation (web/js/settings.js), stored as the
 * same JSON object (`grandmentor.settings.v1`) so a backup moves between the apps.
 *
 * Android additions: `theme` also accepts `system`; `language` may be absent (= follow the device).
 */
@Serializable
data class Settings(
    val boardTheme: String = "green",
    val pieceSet: String = "cburnett",
    val sounds: Boolean = true,
    val soundVolume: Int = 100,
    val soundPicks: Map<String, String> = emptyMap(),
    val showCoords: Boolean = true,
    val showLegal: Boolean = true,
    val animationMs: Int = 200,
    val showEvalBar: Boolean = true,
    val autoQueen: Boolean = false,
    val theme: String = "dark",
    val moveNotation: String = "san",
    val language: String? = null,
    val highContrast: Boolean = false,
    val cbPalette: Boolean = false,
    val motion: String = "system",
    val announceMoves: Boolean = true,
    val squareNames: Boolean = false,
    val uiScale: Int = 100,
    val speakMoves: Boolean = false,
    val speakOwnMoves: Boolean = false,
) {
    companion object {
        val BOARD_THEMES = listOf("green", "brown", "blue", "purple", "gray", "contrast")
        val PIECE_SETS = listOf("cburnett", "merida", "chessnut")
        val UI_SCALES = listOf(100, 115, 130)
        val THEMES = listOf("dark", "light", "system")
        val MOTIONS = listOf("system", "reduce", "full")
        private val RENAMED_PIECE_SETS = mapOf("alpha" to "chessnut")

        /**
         * Parses stored JSON key by key; an invalid or missing value falls back to its default,
         * so corrupted storage never breaks the app (like the web's VALIDATE table).
         */
        fun parse(json: String?, soundPicksValid: (Map<String, String>) -> Boolean = { true }): Settings {
            val d = Settings()
            val o = runCatching { GmJson.parseToJsonElement(json ?: "{}").jsonObject }.getOrNull() ?: return d
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            fun bool(k: String, def: Boolean) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: def
            fun int(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.let { p -> p.intOrNull ?: p.content.toDoubleOrNull()?.takeIf { it % 1.0 == 0.0 }?.toInt() }
            val picks = (o["soundPicks"] as? JsonObject)?.let { m ->
                m.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { k to it } }.toMap()
                    .takeIf { it.size == m.size && soundPicksValid(it) }
            }
            val pieceSet = str("pieceSet")?.let { RENAMED_PIECE_SETS[it] ?: it }
            return Settings(
                boardTheme = str("boardTheme")?.takeIf { it in BOARD_THEMES } ?: d.boardTheme,
                pieceSet = pieceSet?.takeIf { it in PIECE_SETS } ?: d.pieceSet,
                sounds = bool("sounds", d.sounds),
                soundVolume = int("soundVolume")?.takeIf { it in 0..100 } ?: d.soundVolume,
                soundPicks = picks ?: d.soundPicks,
                showCoords = bool("showCoords", d.showCoords),
                showLegal = bool("showLegal", d.showLegal),
                animationMs = int("animationMs")?.takeIf { it in 0..1000 } ?: d.animationMs,
                showEvalBar = bool("showEvalBar", d.showEvalBar),
                autoQueen = bool("autoQueen", d.autoQueen),
                theme = str("theme")?.takeIf { it in THEMES } ?: d.theme,
                moveNotation = str("moveNotation")?.takeIf { it == "san" || it == "figurine" } ?: d.moveNotation,
                language = str("language")?.takeIf { Language.of(it) != null },
                highContrast = bool("highContrast", d.highContrast),
                cbPalette = bool("cbPalette", d.cbPalette),
                motion = str("motion")?.takeIf { it in MOTIONS } ?: d.motion,
                announceMoves = bool("announceMoves", d.announceMoves),
                squareNames = bool("squareNames", d.squareNames),
                uiScale = int("uiScale")?.takeIf { it in UI_SCALES } ?: d.uiScale,
                speakMoves = bool("speakMoves", d.speakMoves),
                speakOwnMoves = bool("speakOwnMoves", d.speakOwnMoves),
            )
        }
    }

    fun toJson(): String = GmJson.encodeToString(serializer(), this)

    /** Animation length after the motion preference ([systemReduced] = the OS "remove animations"). */
    fun effectiveAnimationMs(systemReduced: Boolean): Int = when {
        motion == "reduce" -> 0
        motion == "system" && systemReduced -> 0
        else -> animationMs
    }
}

/** Loads settings synchronously (one small file; needed before the first frame) and saves off-thread. */
class SettingsStore(private val file: File, private val soundPicksValid: (Map<String, String>) -> Boolean = { true }) {
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "gm-settings").apply { isDaemon = true } }
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<Settings> = _flow.asStateFlow()
    val value: Settings get() = _flow.value

    private fun load(): Settings = Settings.parse(runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull(), soundPicksValid)

    fun update(f: (Settings) -> Settings) {
        _flow.update(f)
        val json = _flow.value.toJson()
        io.execute { write(json) }
    }

    fun reset() = update { Settings(language = it.language) }

    private fun write(json: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        }
    }
}
