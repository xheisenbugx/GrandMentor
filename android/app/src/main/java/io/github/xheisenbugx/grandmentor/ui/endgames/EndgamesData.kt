package io.github.xheisenbugx.grandmentor.ui.endgames

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Piece
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLEncoder

// =============================================================================================
// Constants (web pages/endgames.js)
// =============================================================================================

const val ENGINE_MOVETIME_MS = 500
const val BASELINE_MOVETIME_MS = 400
const val HINT_MOVETIME_MS = 700
const val MIN_THINK_MS = 350L
const val LOST_CP = -500
const val LOST_MARGIN_CP = 600
const val DRAWN_CP = 25
const val DRAWN_STREAK = 2
const val DEFAULT_MASTERY = 3
const val ENGINE_TIMEOUT_MS = 15_000L

val CATEGORY_ORDER = listOf("basic", "pawn", "rook", "queen", "minor")
private val CATEGORY_EMOJI = mapOf("basic" to "👑", "pawn" to "♟️", "rook" to "🏰", "queen" to "👸", "minor" to "🐴")
private val ARROW_COLORS = setOf("green", "red", "blue", "yellow")
private val SQUARE = Regex("^[a-h][1-8]$")

fun categoryEmoji(c: String): String = CATEGORY_EMOJI[c] ?: "♟️"
fun categoryRank(c: String): Int = CATEGORY_ORDER.indexOf(c).let { if (it < 0) 99 else it }
fun isKnownCategory(c: String) = c in CATEGORY_ORDER

// =============================================================================================
// API models
// =============================================================================================

@Serializable
data class LessonArrow(val from: String = "", val to: String = "", val color: String = "green")

@Serializable
data class LessonStep(
    val text: String? = null,
    val fen: String? = null,
    val orientation: String? = null,
    val arrows: List<LessonArrow> = emptyList(),
    val highlights: List<String> = emptyList(),
) {
    /** Arrows with valid squares; unknown colours become green. */
    val validArrows: List<LessonArrow>
        get() = arrows.filter { SQUARE.matches(it.from) && SQUARE.matches(it.to) }
            .map { if (it.color in ARROW_COLORS) it else it.copy(color = "green") }
    val validHighlights: List<String> get() = highlights.filter { SQUARE.matches(it) }
}

@Serializable
data class DrillSuccess(val kind: String = "", val moves: Int = 0)

@Serializable
data class EndgameDrill(
    val id: String = "",
    val title: String = "",
    val category: String = "",
    val level: String = "",
    val fen: String = "",
    val goal: String = "win",
    val description: String = "",
    val hint: String = "",
    val technique: List<String> = emptyList(),
    val variants: List<String> = emptyList(),
    val lesson: List<LessonStep> = emptyList(),
    val success: DrillSuccess? = null,
    val pitfall: String = "",
) {
    val isDraw: Boolean get() = goal == "draw"
    val goalKey: String get() = if (isDraw) "draw" else "win"
    val lessonSteps: List<LessonStep> get() = lesson.filter { it.text != null }
    val techniqueSteps: List<String> get() = technique.filter { it.isNotBlank() }
}

@Serializable
data class DrillProgress(
    @SerialName("drill_id") val drillId: String = "",
    val attempts: Int = 0,
    val successes: Int = 0,
    val streak: Int = 0,
    @SerialName("best_streak") val bestStreak: Int = 0,
    @SerialName("best_moves") val bestMoves: Int? = null,
    val mastered: Boolean = false,
    @SerialName("mastered_at") val masteredAt: String? = null,
    @SerialName("last_at") val lastAt: String? = null,
    @SerialName("last_success") val lastSuccess: Boolean? = null,
    /** Only in attempt responses. */
    @SerialName("just_mastered") val justMastered: Boolean = false,
)

@Serializable
data class TrainingProgress(
    @SerialName("mastery_streak") val masteryStreak: Int = DEFAULT_MASTERY,
    val drills: List<DrillProgress> = emptyList(),
)

/** `loadProgress()`: progress by drill id, the mastery streak and whether it loaded. */
data class ProgressMap(val map: Map<String, DrillProgress>, val need: Int, val ok: Boolean)

@Serializable
data class EngineScore(val cp: Int? = null, val mate: Int? = null)

@Serializable
data class PvLine(val score: EngineScore? = null, val moves: List<String> = emptyList(), val san: List<String> = emptyList())

@Serializable
data class SearchInfo(val lines: List<PvLine> = emptyList())

@Serializable
private data class AnalyzeBody(val fen: String, @SerialName("movetime_ms") val movetimeMs: Int, val multipv: Int = 1)

@Serializable
private data class AttemptBody(val success: Boolean, val moves: Int)

@Serializable
private data class BotMoveBody(@SerialName("bot_id") val botId: String, @SerialName("start_fen") val startFen: String, val moves: List<String>)

@Serializable
data class BotMove(val uci: String? = null)

object EndgamesApi {
    suspend fun drills(api: Api): List<EndgameDrill> = api.get("/api/endgames")
    suspend fun progress(api: Api): TrainingProgress = api.get("/api/training")
    suspend fun attempt(api: Api, id: String, success: Boolean, moves: Int): DrillProgress =
        api.post("/api/training/${encodeUriComponent(id)}/attempt", AttemptBody(success, moves.coerceAtMost(500)))
    suspend fun analyze(api: Api, fen: String, movetimeMs: Int): SearchInfo = api.post("/api/engine/analyze", AnalyzeBody(fen, movetimeMs, 1))
    suspend fun bots(api: Api): List<Bot> = api.get("/api/bots")
    suspend fun botMove(api: Api, botId: String, startFen: String, moves: List<String>): BotMove =
        api.post("/api/bot/move", BotMoveBody(botId, startFen, moves))
}

// =============================================================================================
// Pure helpers
// =============================================================================================

/** JS `encodeURIComponent`. */
fun encodeUriComponent(s: String): String =
    URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%21", "!").replace("%27", "'")
        .replace("%28", "(").replace("%29", ")").replace("%7E", "~")

private val LEVEL_RANK = mapOf("beginner" to 0, "intermediate" to 1, "advanced" to 2, "master" to 3)

/** Category order, then level, then title. */
fun sortDrills(list: List<EndgameDrill>): List<EndgameDrill> =
    list.sortedWith(compareBy<EndgameDrill>({ categoryRank(it.category) }, { LEVEL_RANK[it.level] ?: 9 }).thenComparator { a, b -> a.title.compareTo(b.title) })

/** Drills with an id and a valid FEN, sorted. */
fun validDrills(raw: List<EndgameDrill>, rules: Rules): List<EndgameDrill> =
    sortDrills(raw.filter { it.id.isNotEmpty() && Game.of(it.fen, emptyList(), rules) != null })

/** The main position and the valid variants (normalised FENs). */
fun drillFens(d: EndgameDrill, rules: Rules): List<String> {
    val main = Game.of(d.fen, emptyList(), rules)?.fen ?: d.fen
    return listOf(main) + d.variants.mapNotNull { Game.of(it, emptyList(), rules)?.fen }
}

/** The drill's success rule with the web's defaults (`successOf`). */
fun successOf(d: EndgameDrill): DrillSuccess {
    val s = d.success
    val kind = if (s != null && s.kind in listOf("mate", "promote", "bare_king", "hold")) s.kind else if (d.isDraw) "hold" else "mate"
    val moves = if (s != null && s.moves > 0) minOf(100, s.moves) else if (kind == "hold") 30 else 50
    return DrillSuccess(kind, moves)
}

fun progressMap(p: TrainingProgress?): ProgressMap =
    if (p == null) ProgressMap(emptyMap(), DEFAULT_MASTERY, false)
    else ProgressMap(p.drills.filter { it.drillId.isNotEmpty() }.associateBy { it.drillId }, p.masteryStreak.takeIf { it > 0 } ?: DEFAULT_MASTERY, true)

/** The next drill to suggest: one in progress, else the first not mastered. */
fun nextDrill(drills: List<EndgameDrill>, map: Map<String, DrillProgress>): EndgameDrill? =
    drills.firstOrNull { map[it.id]?.mastered != true && (map[it.id]?.attempts ?: 0) > 0 } ?: drills.firstOrNull { map[it.id]?.mastered != true }

fun piecesOf(fen: String, side: Side): List<Piece> = parsePlacement(fen).filterNotNull().filter { it.side == side }

/** A translatable reason ("key" + params), possibly two sentences joined by a space. */
data class Reason(val parts: List<Pair<String, Map<String, Any?>>>) {
    constructor(key: String, vararg params: Pair<String, Any?>) : this(listOf(key to params.toMap()))

    operator fun plus(o: Reason) = Reason(parts + o.parts)
}

data class Outcome(val won: Boolean, val reason: Reason)

/** The user's point of view of an engine score (white POV). */
fun userPov(score: EngineScore?, user: Side): EngineScore? {
    if (score == null) return null
    val sign = if (user == Side.White) 1 else -1
    return when {
        score.mate != null -> EngineScore(mate = score.mate * sign)
        score.cp != null -> EngineScore(cp = score.cp * sign)
        else -> null
    }
}

/** The result decided by the position itself (web `outcome(lastMove)`). */
fun positionOutcome(game: Game, goalDraw: Boolean, success: DrillSuccess, user: Side, oppHadMaterial: Boolean, lastMove: MoveInfo?): Outcome? {
    val st = game.state
    if (st.checkmate) {
        return if (game.turn == user) Outcome(false, Reason("endgames.reason.mated"))
        else Outcome(true, Reason(if (!goalDraw) "endgames.reason.mateWin" else "endgames.reason.mateDraw"))
    }
    val drawKey = when {
        st.stalemate -> "endgames.reason.stalemate"
        st.insufficient -> "endgames.reason.insufficient"
        st.threefold -> "endgames.reason.threefold"
        st.fifty -> "endgames.reason.fifty"
        st.gameOver -> "endgames.reason.drawn"
        else -> null
    }
    if (drawKey != null) {
        return if (goalDraw) Outcome(true, Reason(drawKey) + Reason("endgames.reason.heldDraw"))
        else Outcome(false, Reason(drawKey) + Reason("endgames.reason.neededWin"))
    }
    val opp = user.other
    if (!goalDraw) {
        val mine = piecesOf(game.fen, user)
        if (mine.all { it.type == 'k' }) return Outcome(false, Reason("endgames.reason.noPieces"))
        val theirs = piecesOf(game.fen, opp)
        if ((success.kind == "bare_king" || success.kind == "promote") && oppHadMaterial && theirs.all { it.type == 'k' }) {
            return Outcome(true, Reason("endgames.reason.bareKing"))
        }
        // The last move was the user's when it is now the opponent's turn.
        if (success.kind == "promote" && lastMove != null && game.turn == opp && lastMove.promotion != null) {
            val safe = game.legal.none { it.to == lastMove.to }
            if (safe) return Outcome(true, Reason("endgames.reason.promoted"))
        }
    } else {
        val theirs = piecesOf(game.fen, opp).filter { it.type != 'k' }
        if (theirs.size <= 1 && theirs.all { it.type == 'b' || it.type == 'n' }) return Outcome(true, Reason("endgames.reason.cantWin"))
    }
    return null
}

/** Result after the engine's reply (web `afterEngine`); returns the outcome and the new drawn streak. */
fun engineOutcome(
    score: EngineScore?,
    user: Side,
    goalDraw: Boolean,
    baseline: EngineScore?,
    drawnStreak: Int,
    userMoves: Int,
    success: DrillSuccess,
): Pair<Outcome?, Int> {
    val s = userPov(score, user)
    var streak = drawnStreak
    if (s?.mate != null && s.mate < 0) {
        return Outcome(false, Reason(if (!goalDraw) "endgames.reason.slipped" else "endgames.reason.engineMate")) to streak
    }
    if (s?.cp != null) {
        val base = baseline?.cp
        val limit = if (base != null) minOf(LOST_CP, base - LOST_MARGIN_CP) else if (!goalDraw) LOST_CP else Int.MIN_VALUE
        if (s.cp <= limit) return Outcome(false, Reason(if (!goalDraw) "endgames.reason.slipped" else "endgames.reason.engineWinning")) to streak
        if (!goalDraw) {
            streak = if (kotlin.math.abs(s.cp) <= DRAWN_CP) streak + 1 else 0
            if (streak >= DRAWN_STREAK) return Outcome(false, Reason("endgames.reason.drawnNow")) to streak
        }
    }
    if (userMoves >= success.moves) {
        return (
            if (success.kind == "hold") Outcome(true, Reason("endgames.reason.survived", "count" to success.moves))
            else Outcome(false, Reason("endgames.reason.tooSlow", "count" to success.moves))
            ) to streak
    }
    return null to streak
}

/** Move list tokens for `.eg-movelist`: (text, isNumber). */
fun moveListTokens(startFen: String, sans: List<String>, fmt: (String) -> String): List<Pair<String, Boolean>> {
    val parts = startFen.trim().split(Regex("\\s+"))
    var no = parts.getOrNull(5)?.toIntOrNull()?.takeIf { it > 0 } ?: 1
    val blackFirst = parts.getOrNull(1) == "b"
    val out = ArrayList<Pair<String, Boolean>>()
    sans.forEachIndexed { i, s ->
        val isWhite = if (blackFirst) i % 2 == 1 else i % 2 == 0
        if (isWhite) out += "$no." to true else if (i == 0) out += "$no…" to true
        out += fmt(s) to false
        if (!isWhite) no++
    }
    return out
}

/** `#/play?fen=…&color=w|b` (the web's "Play this position vs a bot"). */
fun playHref(fen: String, user: Side): String = "#/play?fen=${encodeUriComponent(fen)}&color=${user.code}"

fun analysisHref(fen: String): String = "#/analysis?fen=${encodeUriComponent(fen)}"
