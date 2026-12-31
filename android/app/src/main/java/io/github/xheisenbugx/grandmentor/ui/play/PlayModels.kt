package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Score
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Shared pieces of the Play vs Bots page (web pages/play.js) and Play a friend (pages/local.js):
// time controls, termination texts, stored preferences / unfinished games (same localStorage keys
// and JSON as the web, so a backup carries them), API shapes, and opening-practice parsing
// (web components/practice.js).

const val PLAY_PREFS_KEY = "grandmentor.play.prefs.v1"
const val PLAY_SAVE_KEY = "grandmentor.play.current.v1"
const val LOCAL_PREFS_KEY = "grandmentor.local.prefs.v1"
const val LOCAL_SAVE_KEY = "grandmentor.local.current.v1"
const val ADAPTIVE_ID = "adaptive"
const val MAX_LINE_PLIES = 40
private const val MAX_LINE_CHARS = 400
val UCI_RE = Regex("^[a-h][1-8][a-h][1-8][qrbn]?$")

/** A clock preset (web TIME_CONTROLS; labels are resolved with [tcLabel]). */
data class TimeControl(val id: String, val speed: String, val initialMs: Long, val incMs: Long)

val TIME_CONTROLS = listOf(
    TimeControl("none", "relaxed", 0, 0),
    TimeControl("1+0", "bullet", 60_000, 0),
    TimeControl("3+2", "blitz", 180_000, 2_000),
    TimeControl("5+0", "blitz", 300_000, 0),
    TimeControl("10+0", "rapid", 600_000, 0),
    TimeControl("15+10", "rapid", 900_000, 10_000),
    TimeControl("30+0", "classical", 1_800_000, 0),
)

fun tcById(id: String?): TimeControl? = TIME_CONTROLS.firstOrNull { it.id == id }

/** "No clock", "5 min" or "3 | 2" ([ns] = `play` or `local`). */
fun tcLabel(i18n: I18n, tc: TimeControl, ns: String = "play"): String {
    if (tc.id == "none") return i18n.t("$ns.tc.none")
    val minutes = Math.round(tc.initialMs / 60_000.0)
    return if (tc.incMs > 0) "$minutes | ${Math.round(tc.incMs / 1000.0)}" else i18n.t("$ns.tc.minutes", "count" to minutes)
}

fun tcSpeed(i18n: I18n, tc: TimeControl, ns: String = "play"): String = i18n.t("$ns.tc.speed.${tc.speed}")

/** Termination ids (sent to the server untranslated) → message keys under `<ns>.termination`. */
private val TERMINATION_KEYS = mapOf(
    "checkmate" to "checkmate",
    "resignation" to "resignation",
    "timeout" to "timeout",
    "stalemate" to "stalemate",
    "threefold repetition" to "threefold",
    "insufficient material" to "insufficientMaterial",
    "timeout vs insufficient material" to "timeoutVsInsufficient",
    "50-move rule" to "fiftyMove",
    "agreement" to "agreement",
    "abandoned" to "abandoned",
)

fun terminationText(i18n: I18n, term: String, ns: String = "play"): String {
    val k = TERMINATION_KEYS[term] ?: return term
    val key = "$ns.termination.$k"
    return if (i18n.has(key)) i18n.t(key) else term
}

/** The rules' end-of-game verdict for [g] as `(result, termination)`, or null while it goes on. */
fun gameEnd(g: Game): Pair<String, String>? {
    val s = g.state
    return when {
        s.checkmate -> (if (g.turn.code == 'w') "0-1" else "1-0") to "checkmate"
        s.stalemate -> "1/2-1/2" to "stalemate"
        s.insufficient -> "1/2-1/2" to "insufficient material"
        s.threefold -> "1/2-1/2" to "threefold repetition"
        s.fifty -> "1/2-1/2" to "50-move rule"
        else -> null
    }
}

/** True when [side] still has a piece other than its king on [fen] (a flag win needs it). */
fun hasMatingMaterial(fen: String, side: io.github.xheisenbugx.grandmentor.chess.Side): Boolean =
    io.github.xheisenbugx.grandmentor.chess.parsePlacement(fen).any { it != null && it.side == side && it.type != 'k' }

/** The first four FEN fields (placement, side, castling, en passant). */
fun fenKey(fen: String): String = fen.trim().split(Regex("\\s+")).take(4).joinToString(" ")

fun isStandardStart(fen: String): Boolean = fenKey(fen) == fenKey(START_FEN)

// ---------------------------------------------------------------------------------------------
// Local storage (never throws)
// ---------------------------------------------------------------------------------------------

fun <T> LocalStore.read(key: String, serializer: KSerializer<T>): T? =
    this[key]?.let { runCatching { GmJson.decodeFromJsonElement(serializer, it) }.getOrNull() }

fun <T> LocalStore.write(key: String, serializer: KSerializer<T>, value: T) {
    runCatching { set(key, GmJson.encodeToJsonElement(serializer, value)) }
}

// ---------------------------------------------------------------------------------------------
// Play vs bots: preferences and the unfinished game
// ---------------------------------------------------------------------------------------------

@Serializable
data class HelpOpts(val hints: Boolean = true, val takebacks: Boolean = true, val evalBar: Boolean = true, val coach: Boolean = false) {
    fun get(key: String): Boolean = when (key) {
        "hints" -> hints
        "takebacks" -> takebacks
        "evalBar" -> evalBar
        else -> coach
    }

    fun with(key: String, v: Boolean): HelpOpts = when (key) {
        "hints" -> copy(hints = v)
        "takebacks" -> copy(takebacks = v)
        "evalBar" -> copy(evalBar = v)
        else -> copy(coach = v)
    }

    val none: Boolean get() = !hints && !takebacks && !evalBar && !coach
}

@Serializable
data class Extras(val premoves: Boolean = true, val confirmMove: Boolean = false, val typeMoves: Boolean = false, val blindfold: Boolean = false) {
    fun get(key: String): Boolean = when (key) {
        "premoves" -> premoves
        "confirmMove" -> confirmMove
        "typeMoves" -> typeMoves
        else -> blindfold
    }

    fun with(key: String, v: Boolean): Extras = when (key) {
        "premoves" -> copy(premoves = v)
        "confirmMove" -> copy(confirmMove = v)
        "typeMoves" -> copy(typeMoves = v)
        else -> copy(blindfold = v)
    }
}

/** Option rows (key, icon) in web order. */
val OPTION_DEFS = listOf("hints" to "hint", "takebacks" to "undo", "evalBar" to "chart", "coach" to "mentor")
val EXTRA_DEFS = listOf("premoves" to "bolt", "confirmMove" to "check-circle", "typeMoves" to "keyboard", "blindfold" to "eye-off")

/** Help levels; `custom` has no fixed options. */
val MODES: Map<String, HelpOpts?> = linkedMapOf(
    "challenge" to HelpOpts(hints = false, takebacks = false, evalBar = false, coach = false),
    "friendly" to HelpOpts(hints = true, takebacks = true, evalBar = true, coach = true),
    "custom" to null,
)

/** The mode whose options equal [opts], else `custom` (web `matchMode`). */
fun matchMode(opts: HelpOpts): String = MODES.entries.firstOrNull { it.value == opts }?.key ?: "custom"

@Serializable
data class StoredPlayPrefs(
    val botId: String? = null,
    val color: String? = null,
    val mode: String? = null,
    val opts: HelpOpts? = null,
    val extras: Extras? = null,
    val tc: String? = null,
)

data class PlayPrefs(val botId: String?, val color: String, val mode: String, val opts: HelpOpts, val extras: Extras, val tc: String)

/** Web `loadPrefs`: invalid values fall back to their defaults. [showEvalBar] is the global setting. */
fun loadPlayPrefs(local: LocalStore, showEvalBar: Boolean): PlayPrefs {
    val p = local.read(PLAY_PREFS_KEY, StoredPlayPrefs.serializer()) ?: StoredPlayPrefs()
    val mode = if (p.mode != null && p.mode in MODES) p.mode else "friendly"
    val base = MODES.getValue("friendly")!!.copy(evalBar = showEvalBar)
    val opts = when {
        mode == "custom" && p.opts != null -> p.opts
        else -> MODES[mode] ?: base
    }
    return PlayPrefs(
        botId = p.botId,
        color = p.color?.takeIf { it in listOf("white", "black", "random") } ?: "random",
        mode = mode,
        opts = opts,
        extras = p.extras ?: Extras(),
        tc = p.tc?.takeIf { tcById(it) != null } ?: "none",
    )
}

/** Opening practice: pre-played UCI [moves], the opening's main line [book] and the user's [color]. */
@Serializable
data class Practice(
    val id: String? = null,
    val name: String = "",
    val moves: List<String> = emptyList(),
    val sans: List<String> = emptyList(),
    val book: List<String> = emptyList(),
    val color: String = "w",
    val fen: String = START_FEN,
)

/** The `practice` record kept with an unfinished game (no sans / fen, like the web). */
@Serializable
data class SavedPractice(val id: String? = null, val name: String = "", val moves: List<String> = emptyList(), val book: List<String> = emptyList(), val color: String = "w")

@Serializable
data class SavedClocks(val white: Long, val black: Long)

/** `localStorage["grandmentor.play.current.v1"]` (web `persist`). */
@Serializable
data class SavedPlayGame(
    val v: Int = 0,
    val bot: Bot? = null,
    val userColor: String = "",
    val colorChoice: String? = null,
    val startFen: String? = null,
    val moves: List<String> = emptyList(),
    val opts: HelpOpts? = null,
    val extras: Extras? = null,
    val tcId: String? = null,
    val clocks: SavedClocks? = null,
    val hintsUsed: Int = 0,
    val takebacksUsed: Int = 0,
    val cls: List<String?> = emptyList(),
    val openingName: String? = null,
    val drawOfferPly: Int = -99,
    val practice: SavedPractice? = null,
    val updatedAt: String? = null,
    val training: Training? = null,
)

fun loadSavedPlayGame(local: LocalStore): SavedPlayGame? {
    val s = local.read(PLAY_SAVE_KEY, SavedPlayGame.serializer()) ?: return null
    if (s.v != 1 || s.bot == null || s.bot.id.isEmpty() || s.moves.isEmpty()) return null
    if (s.userColor != "w" && s.userColor != "b") return null
    return s
}

/** A practice record restored from storage, or null if it does not look right (web `sanitizePractice`). */
fun sanitizePractice(p: SavedPractice?, moveCount: Int): Practice? {
    if (p == null) return null
    val moves = p.moves.filter { UCI_RE.matches(it) }.take(MAX_LINE_PLIES)
    if (moves.isEmpty() || moves.size > moveCount) return null
    return Practice(id = p.id, name = p.name.take(120), moves = moves, book = p.book.take(MAX_LINE_PLIES), color = if (p.color == "b") "b" else "w")
}

/** How a game starts (web `onPlay` config). */
data class PlayConfig(
    val bot: Bot,
    val userColor: Char,
    val colorChoice: String,
    val opts: HelpOpts,
    val extras: Extras,
    val tcId: String,
    val startFen: String,
    val practice: Practice?,
    val resume: SavedPlayGame? = null,
    val training: Training? = null,
)

/** The recommended bot: the weakest ladder bot not beaten yet (web `recommendedId`). */
fun recommendedBotId(bots: List<Bot>, perBot: List<BotRecord>): String? {
    val won = perBot.associate { it.botId to it.won }
    val ladder = bots.filter { it.category != "coach" && it.id != ADAPTIVE_ID }.sortedBy { it.elo }
    val pick = ladder.firstOrNull { (won[it.id] ?: 0) <= 0 }
    return (pick ?: ladder.lastOrNull() ?: bots.firstOrNull())?.id
}

/** Bot categories in display order (others go under "More bots"). */
val CATEGORIES = listOf("coach", "beginner", "intermediate", "advanced", "master")

/**
 * A start position from the URL (`#/play?fen=`): the full FEN and side to move, an error key, or
 * null for the normal start (web `checkCustomFen`).
 */
sealed interface CustomFen {
    data class Ok(val fen: String, val turn: Char) : CustomFen
    data class Error(val key: String) : CustomFen
}

fun checkCustomFen(raw: String?, rules: Rules = NativeRules): CustomFen? {
    val fen = raw.orEmpty().trim().replace(Regex("\\s+"), " ")
    if (fen.isEmpty()) return null
    if (fen.length > 120) return CustomFen.Error("play.custom.invalid")
    val g = runCatching { Game.of(fen, rules = rules) }.getOrNull() ?: return CustomFen.Error("play.custom.invalid")
    if (g.state.error != null) return CustomFen.Error("play.custom.invalid")
    if (g.isGameOver) return CustomFen.Error("play.custom.finished")
    if (isStandardStart(g.fen)) return null
    return CustomFen.Ok(g.fen, g.turn.code)
}

/** A parsed practice line (web `parseLine`): UCI moves, SANs and the final FEN, or an error id. */
sealed interface LineParse {
    data class Ok(val moves: List<String>, val sans: List<String>, val fen: String) : LineParse
    data class Error(val reason: String) : LineParse // invalid | tooLong | finished
}

fun parseLine(raw: String?, rules: Rules = NativeRules): LineParse? {
    val text = raw.orEmpty().trim()
    if (text.isEmpty()) return null
    if (text.length > MAX_LINE_CHARS) return LineParse.Error("tooLong")
    val parts = text.lowercase().split(Regex("[\\s,+]+")).filter { it.isNotEmpty() }
    if (parts.size > MAX_LINE_PLIES) return LineParse.Error("tooLong")
    if (parts.any { !UCI_RE.matches(it) }) return LineParse.Error("invalid")
    val g = Game.of(START_FEN, parts, rules) ?: return LineParse.Error("invalid")
    if (g.ply != parts.size) return LineParse.Error("invalid")
    if (g.isGameOver) return LineParse.Error("finished")
    return LineParse.Ok(g.moves, g.sanList, g.fen)
}

/** "1. e4 e5 2. Nf3" (web `numberedSans`). */
fun numberedSans(sans: List<String>): String = buildList {
    sans.forEachIndexed { i, s ->
        if (i % 2 == 0) add("${i / 2 + 1}.")
        add(s)
    }
}.joinToString(" ")

// ---------------------------------------------------------------------------------------------
// API shapes (docs/CONTRACT.md)
// ---------------------------------------------------------------------------------------------

@Serializable
data class Profile(val name: String = "", val avatar: String = "")

@Serializable
data class BotRecord(@SerialName("bot_id") val botId: String = "", val played: Int = 0, val won: Int = 0, val lost: Int = 0, val drawn: Int = 0)

@Serializable
data class PlayStats(@SerialName("per_bot") val perBot: List<BotRecord> = emptyList())

@Serializable
data class AdaptiveEstimate(
    val rating: Int? = null,
    val games: Int = 0,
    val provisional: Boolean = false,
    @SerialName("bot_level") val botLevel: Int? = null,
    @SerialName("bot_games") val botGames: Int = 0,
)

/** `POST /api/adaptive/result` reply. */
@Serializable
data class AdaptiveResult(
    val skipped: String? = null,
    val counted: Boolean = false,
    val previous: Int? = null,
    val rating: Int? = null,
    val delta: Int = 0,
    val games: Int = 0,
    val provisional: Boolean = false,
    @SerialName("bot_level") val botLevel: Int? = null,
    @SerialName("bot_level_delta") val botLevelDelta: Int = 0,
    val estimate: AdaptiveEstimate? = null,
)

@Serializable
data class BotMoveReq(@SerialName("bot_id") val botId: String, @SerialName("start_fen") val startFen: String, val moves: List<String>)

@Serializable
data class BotMoveResp(val uci: String = "", val san: String = "", val chat: String? = null, @SerialName("think_ms") val thinkMs: Long = 0)

@Serializable
data class ExplainReq(val fen: String, @SerialName("move_uci") val moveUci: String)

@Serializable
data class ExplainResp(
    val classification: String? = null,
    val explanation: String = "",
    @SerialName("best_move_san") val bestMoveSan: String = "",
    @SerialName("eval_after") val evalAfter: Score? = null,
)

@Serializable
data class AnalyzeReq(val fen: String, @SerialName("movetime_ms") val movetimeMs: Long, val multipv: Int = 1)

@Serializable
data class OpeningRef(val id: String = "", val name: String = "")

@Serializable
data class OpeningMatch(val opening: OpeningRef? = null)

@Serializable
data class OpeningInfo(val id: String = "", val name: String = "", val side: String = "", val uci: List<String> = emptyList())

/** `POST /api/games` body. */
@Serializable
data class NewGame(
    val white: String,
    val black: String,
    val result: String,
    val termination: String,
    @SerialName("start_fen") val startFen: String,
    val moves: List<String>,
    @SerialName("bot_id") val botId: String?,
    @SerialName("user_color") val userColor: String?,
    @SerialName("time_control") val timeControl: String?,
    @SerialName("opening_name") val openingName: String?,
    val notes: String,
    val tags: List<String>,
)

@Serializable
data class SavedRecord(val id: Long? = null)
