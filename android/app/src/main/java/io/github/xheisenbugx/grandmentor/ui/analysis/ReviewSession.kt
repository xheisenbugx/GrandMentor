package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Badge
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.game.formatScore
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

// Game review logic (web `pages/review.js` + `components/whyline.js`), kept apart from the
// composables so it can be unit tested. The board is driven the way the web drives its Board
// component: every action sets the position, arrows, badges and who may move.

val TABLE_ORDER = listOf("brilliant", "great", "best", "excellent", "good", "book", "inaccuracy", "mistake", "miss", "blunder")
val RETRY_CLASSES = setOf("inaccuracy", "mistake", "miss", "blunder")
val GOOD_RETRY = setOf("brilliant", "great", "best", "excellent")
val SHOW_BEST = setOf("inaccuracy", "mistake", "miss", "blunder", "good", "excellent")
private val PHRASE_CLASSES = setOf("brilliant", "great", "best", "excellent", "good", "book", "inaccuracy", "mistake", "miss", "blunder", "forced")
val WHY_KINDS = setOf(
    "allows_mate", "hangs_piece", "allows_fork", "allows_pin", "allows_skewer", "loses_material",
    "missed_mate", "missed_fork", "missed_material", "positional",
)

/** Whole-sentence verdict, e.g. "Nf3 is a blunder"; [fallback] phrase when unknown. */
fun phrase(i18n: I18n, cls: String?, move: String, fallback: String? = null): String = when {
    cls != null && cls in PHRASE_CLASSES -> i18n.t("review.phrase.$cls", "move" to move)
    fallback != null -> i18n.t("review.phrase.$fallback", "move" to move)
    else -> ""
}

/** The phrase split around `{move}` (keeps translated word order); null when there is no phrase. */
fun phraseParts(i18n: I18n, cls: String?): List<String>? =
    if (cls != null && cls in PHRASE_CLASSES) i18n.t("review.phrase.$cls").split("{move}") else null

/** Strips the characters mdLite would interpret from engine / user fragments. */
fun escapeMd(s: String?): String = (s ?: "").replace(Regex("[*`]"), "")

/** Accuracy with one decimal (100 when ≥ 99.95), in the UI language. */
fun fmtAcc(a: Float, locale: Locale = Locale.getDefault()): String {
    val f = NumberFormat.getNumberInstance(locale)
    return if (a >= 99.95f) f.format(100) else {
        f.minimumFractionDigits = 1
        f.maximumFractionDigits = 1
        f.format(a.toDouble())
    }
}

/** Accuracy colour band (web `accColor`) as a classification key. */
fun accClass(a: Float): String = when {
    a >= 90 -> "best"
    a >= 75 -> "excellent"
    a >= 60 -> "inaccuracy"
    a >= 45 -> "mistake"
    else -> "blunder"
}

/** The web's `normalizeReview`: drops broken moves, fills defaults, pads the evals; null when empty. */
fun normalizeReview(r: GameReview?): GameReview? {
    if (r == null || r.moves.isEmpty()) return null
    val moves = r.moves.filter { it.fenAfter.isNotEmpty() && it.uci.isNotEmpty() }.map {
        it.copy(
            san = it.san.ifEmpty { it.uci },
            classification = it.classification.ifEmpty { "good" },
            color = if (it.color == "black") "black" else "white",
        )
    }
    if (moves.isEmpty()) return null
    val evals = ArrayList<Score?>(r.evals.take(moves.size + 1))
    if (evals.isEmpty()) evals += moves[0].evalBefore ?: Score(cp = 0)
    while (evals.size < moves.size + 1) evals += moves[evals.size - 1].evalAfter ?: evals.last() ?: Score(cp = 0)
    return r.copy(
        startFen = r.startFen.ifEmpty { START_FEN },
        moves = moves,
        evals = evals,
        keyMoments = r.keyMoments.sorted(),
    )
}

/** A cached `review_json` (may be stale or of an older shape); null when unusable. */
fun parseCachedReview(json: String?): GameReview? {
    if (json.isNullOrBlank()) return null
    return runCatching { normalizeReview(GmJson.decodeFromString(GameReview.serializer(), json)) }.getOrNull()
}

/** True when a reviewed move has a reason worth showing (web `hasReason`). */
fun hasReason(m: MoveReview): Boolean {
    val r = m.reason ?: return false
    return r.kind in WHY_KINDS && (r.text.isNotBlank() || r.refutationUci.isNotEmpty() || r.betterUci.isNotEmpty())
}

/** One move of a line shown on the board. */
data class LineMove(val uci: String, val from: String, val to: String, val san: String, val fen: String)

private val UCI_RE = Regex("^[a-h][1-8][a-h][1-8][qrbn]?$")

/** Replays a UCI (or SAN) line from [fen]; stops at the first illegal move (web `buildLine`). */
fun buildLine(fen: String, moves: List<String>, sans: List<String> = emptyList(), rules: Rules = NativeRules, max: Int = 12, uciOnly: Boolean = true): List<LineMove> {
    val list = ArrayList<String>()
    for (m in moves.take(max)) {
        if (uciOnly && !UCI_RE.matches(m)) break
        list += m
    }
    if (list.isEmpty() || fen.isBlank()) return emptyList()
    val r = runCatching { rules.replay(fen, list) }.getOrNull() ?: return emptyList()
    if (r.error != null && !r.error.startsWith("illegal move")) return emptyList()
    return r.played.mapIndexed { i, m ->
        LineMove(m.uci, m.from, m.to, sans.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: m.san, r.fens.getOrElse(i + 1) { r.fen })
    }
}

enum class ReviewMode { Report, Walk }
enum class Movable { None, Both, White, Black }
enum class RetryKind { Info, Success, Error }

@Stable
class RetryState(val ply: Int, val move: MoveReview, val color: Side) {
    var tries = 0
    var busy by mutableStateOf(false)
    var solved by mutableStateOf(false)
    var text by mutableStateOf("")
    var kind by mutableStateOf(RetryKind.Info)
    internal var job: Job? = null
}

@Stable
class ExEntry(val uci: String, val san: String, val from: String, val to: String, val fen: String, val before: String) {
    var cls by mutableStateOf<String?>(null)
    var expl by mutableStateOf("")
    var best by mutableStateOf("")
    var pending by mutableStateOf(true)
}

@Stable
class ExploreState(val basePly: Int) {
    val line = mutableStateListOf<ExEntry>()
    var idx by mutableIntStateOf(0)
    var info by mutableStateOf<SearchInfo?>(null)
    var engineError by mutableStateOf<String?>(null)
    val current: ExEntry? get() = line.getOrNull(idx - 1)
}

/** The "Why?" box state of the current move (web `WhyPanel`). */
@Stable
class WhyState(val move: MoveReview, val refutation: List<LineMove>, val better: List<LineMove>) {
    var mode by mutableStateOf<String?>(null)
    var idx by mutableIntStateOf(0)
    var playing by mutableStateOf(false)
    internal var job: Job? = null
    fun line(which: String? = mode): List<LineMove> = if (which == "better") better else if (which == "refutation") refutation else emptyList()
}

/**
 * One review on screen: the walk-through position, show-line playback, retry, explore and the
 * board those drive. Timers and requests run in [scope] and are cancelled with it.
 */
@Stable
class ReviewSession(
    val gameId: Long,
    val game: GameRecord,
    val rv: GameReview,
    private val scope: CoroutineScope,
    private val api: Api,
    private val i18n: () -> I18n,
    private val notation: () -> String,
    private val playSound: (String) -> Unit,
    private val newEngine: () -> LiveEngine,
    private val rules: Rules = NativeRules,
) {
    val moves: List<MoveReview> = rv.moves
    val n: Int = moves.size
    val startFen: String = rv.startFen.ifEmpty { game.startFen.ifEmpty { START_FEN } }
    val ply0: Int = fenPly(startFen)
    val keySet: Set<Int> = rv.keyMoments.toSet()

    var ply by mutableIntStateOf(0)
        private set
    var mode by mutableStateOf(ReviewMode.Report)
        private set
    var tab by mutableStateOf("review")
    var orientation by mutableStateOf(if (game.userColor == "black") Side.Black else Side.White)

    // ---- board ----
    var boardFen by mutableStateOf(startFen)
        private set
    var lastMove by mutableStateOf<Pair<String, String>?>(null)
        private set
    var arrows by mutableStateOf<List<Arrow>>(emptyList())
        private set
    var badges by mutableStateOf<List<Badge>>(emptyList())
        private set
    var highlights by mutableStateOf<List<Highlight>>(emptyList())
        private set
    var movable by mutableStateOf(Movable.None)
        private set
    var animate by mutableStateOf(false)
        private set
    var evalScore by mutableStateOf<Score?>(rv.evals.firstOrNull())
        private set
    var evalFen by mutableStateOf(startFen)
        private set

    // ---- show line ----
    var lineSans by mutableStateOf<List<String>?>(null)
        private set
    var lineStartPly by mutableIntStateOf(0)
        private set
    var lineOn by mutableIntStateOf(-1)
        private set
    private var lineJob: Job? = null

    var retry by mutableStateOf<RetryState?>(null)
        private set
    var explore by mutableStateOf<ExploreState?>(null)
        private set
    var why by mutableStateOf<WhyState?>(null)
        private set
    /** Bumped on every walk-card change so the panel scrolls back to its top. */
    var cardVersion by mutableIntStateOf(0)
        private set

    private var engine: LiveEngine? = null
    private var judgeJob: Job? = null

    fun moveLabel(p: Int, san: String): String {
        val abs = ply0 + p - 1
        return "${abs / 2 + 1}${if (abs % 2 == 0) "." else "…"} $san"
    }

    fun fenAt(p: Int): String = if (p <= 0) startFen else moves[p - 1].fenAfter

    /** The position "Analyse" and "Play from here" open. */
    val currentFen: String get() = explore?.current?.fen ?: fenAt(ply)

    fun analyseHref(): String {
        val ex = explore?.current
        return if (ex != null) "#/analysis?fen=${android.net.Uri.encode(ex.fen)}" else "#/analysis?game=$gameId&ply=$ply"
    }

    fun playHref(): String {
        val q = StringBuilder("#/play?fen=").append(android.net.Uri.encode(currentFen))
        game.botId?.takeIf { it.isNotEmpty() }?.let { q.append("&bot=").append(android.net.Uri.encode(it)) }
        if (game.userColor == "white" || game.userColor == "black") q.append("&color=").append(if (game.userColor == "black") "b" else "w")
        return q.toString()
    }

    // ---- start / modes ---------------------------------------------------------------------

    /** `?ply=<n>` opens that move in the walk-through. */
    fun start(startPly: Int?) {
        if (startPly != null && startPly in 1..n) {
            switchMode(ReviewMode.Walk)
            goTo(startPly)
        } else {
            switchMode(ReviewMode.Report)
            goTo(0)
        }
    }

    fun switchMode(m: ReviewMode) {
        mode = m
        cardVersion++
        if (m == ReviewMode.Walk) renderWalk()
    }

    fun startWalk() {
        switchMode(ReviewMode.Walk)
        goTo(if (ply == n) 0 else ply)
    }

    fun selectFromGraph(p: Int) {
        if (mode == ReviewMode.Report) switchMode(ReviewMode.Walk)
        goTo(p)
    }

    fun openKeyMoment(p: Int) {
        switchMode(ReviewMode.Walk)
        goTo(p)
    }

    fun flip() { orientation = orientation.other }

    // ---- navigation ------------------------------------------------------------------------

    private fun arrowsFor(p: Int): List<Arrow> {
        if (p <= 0) return emptyList()
        val m = moves[p - 1]
        val out = ArrayList<Arrow>(2)
        if (m.bestMoveUci.isNotEmpty() && m.bestMoveUci != m.uci && m.classification in SHOW_BEST) {
            uciSquares(m.bestMoveUci)?.let { out += Arrow(it.first, it.second, BoardColors.arrowGreen) }
            val pl = uciSquares(m.uci)
            if (pl != null && m.classification in setOf("mistake", "blunder", "miss")) out += Arrow(pl.first, pl.second, BoardColors.arrowRed)
            else if (pl != null && m.classification == "inaccuracy") out += Arrow(pl.first, pl.second, BoardColors.arrowYellow)
        }
        return out
    }

    private fun setEval(score: Score?, fen: String) {
        evalScore = score ?: Score(cp = 0)
        evalFen = fen
    }

    /** Puts the game position after [p] moves on the board (it stays movable: moving explores). */
    fun showPly(p: Int, anim: Boolean) {
        val m = if (p > 0) moves[p - 1] else null
        movable = Movable.Both
        animate = anim
        boardFen = m?.fenAfter ?: startFen
        lastMove = m?.let { uciSquares(it.uci) }
        badges = m?.let { mv -> uciSquares(mv.uci)?.let { listOf(Badge(it.second, mv.classification)) } } ?: emptyList()
        highlights = emptyList()
        arrows = arrowsFor(p)
        setEval(rv.evals.getOrNull(p), boardFen)
    }

    fun goTo(target: Int) {
        val p = target.coerceIn(0, n)
        stopLine()
        endRetry()
        endExplore()
        val anim = kotlin.math.abs(p - ply) == 1
        ply = p
        showPly(p, anim)
        if (mode == ReviewMode.Walk) renderWalk()
    }

    fun stepBack() {
        val ex = explore
        if (ex == null) { goTo(ply - 1); return }
        if (ex.idx > 1) exploreGo(ex.idx - 1) else goTo(ex.basePly)
    }

    fun stepForward() {
        val ex = explore
        if (ex == null) {
            if (mode == ReviewMode.Report) switchMode(ReviewMode.Walk)
            goTo(ply + 1)
            return
        }
        if (ex.idx < ex.line.size) exploreGo(ex.idx + 1)
    }

    val canStepBack: Boolean get() = explore != null || ply > 0
    val canStepForward: Boolean get() = explore?.let { it.idx < it.line.size } ?: (ply < n)

    // ---- walk card --------------------------------------------------------------------------

    private fun renderWalk() {
        why?.let { stopWhy(it, false) }
        cardVersion++
        val p = ply
        val m = if (p > 0) moves[p - 1] else null
        why = if (m != null && m.classification in RETRY_CLASSES && hasReason(m)) {
            val r = m.reason!!
            WhyState(
                m,
                buildLine(m.fenAfter, r.refutationUci, r.refutationSan, rules),
                buildLine(m.fenBefore, r.betterUci, r.betterSan, rules),
            )
        } else null
    }

    /** Actions of the walk card for move [p]. */
    fun canShowLine(m: MoveReview): Boolean =
        m.bestLineSan.isNotEmpty() && m.bestMoveUci != m.uci && m.classification != "book" && m.classification != "forced"

    fun canRetry(m: MoveReview): Boolean = m.classification in RETRY_CLASSES && m.bestMoveUci.isNotEmpty() && m.bestMoveUci != m.uci

    fun nextKey(p: Int): Int? = if (keySet.isEmpty()) null else rv.keyMoments.firstOrNull { it > p }

    // ---- show line -------------------------------------------------------------------------

    fun stopLine() {
        why?.let { stopWhy(it, false) }
        lineJob?.cancel()
        lineJob = null
        lineSans = null
        lineOn = -1
    }

    fun stopLineAndRestore() {
        stopLine()
        showPly(ply, false)
    }

    fun playLine() {
        val p = ply
        if (p < 1) return
        endRetry()
        stopLine()
        val m = moves[p - 1]
        val line = buildLine(m.fenBefore, m.bestLineSan.take(10), m.bestLineSan, rules, max = 10, uciOnly = false)
        lineSans = m.bestLineSan.take(10)
        lineStartPly = ply0 + p - 1
        lineOn = -1
        movable = Movable.None
        badges = emptyList()
        arrows = emptyList()
        animate = false
        boardFen = m.fenBefore
        lastMove = null
        lineJob = scope.launch {
            delay(350)
            for ((i, mv) in line.withIndex()) {
                animate = true
                boardFen = mv.fen
                lastMove = mv.from to mv.to
                lineOn = i
                delay(900)
            }
        }
    }

    // ---- retry -----------------------------------------------------------------------------

    val questions = moves.indices.filter { i ->
        val m = moves[i]
        canRetry(m) && m.fenBefore.isNotBlank() &&
            (game.userColor !in listOf("white", "black") || m.color == game.userColor)
    }.map { it + 1 }
    var question by mutableIntStateOf(-1)
        private set
    val inQuiz get() = question >= 0
    var solvedCount by mutableStateOf<Int?>(null)
        private set

    fun nextQuestion() {
        if (inQuiz && retry?.solved != true) return
        if (inQuiz && retry?.kind == RetryKind.Success) solvedCount = (solvedCount ?: 0) + 1
        val next = question + 1
        if (next >= questions.size) {
            exitQuiz(completed = true)
            return
        }
        if (!inQuiz) solvedCount = 0
        question = next
        tab = "review"
        switchMode(ReviewMode.Walk)
        goTo(questions[next])
        startRetry()
        retry?.let {
            orientation = it.color
            it.text = i18n().t("play.mentorLab.question", "index" to next + 1, "total" to questions.size,
                "side" to i18n().t(if (it.color == Side.White) "play.color.white" else "play.color.black"))
        }
    }

    fun exitQuiz(completed: Boolean = false) {
        if (!completed) solvedCount = null
        question = -1
        switchMode(ReviewMode.Report)
        goTo(0)
    }

    private fun endRetry() {
        val r = retry ?: return
        r.job?.cancel()
        retry = null
        movable = Movable.None
    }

    fun startRetry() {
        val p = ply
        if (p < 1) return
        stopLine()
        endRetry()
        val m = moves[p - 1]
        val color = if (m.color == "black") Side.Black else Side.White
        val r = RetryState(p, m, color)
        badges = emptyList()
        arrows = emptyList()
        highlights = emptyList()
        animate = false
        boardFen = m.fenBefore
        lastMove = null
        movable = if (color == Side.Black) Movable.Black else Movable.White
        setEval(rv.evals.getOrNull(p - 1), m.fenBefore)
        val i = i18n()
        r.text = i.t(
            if (color == Side.White) "review.retry.promptWhite" else "review.retry.promptBlack",
            "played" to phrase(i, m.classification, escapeMd(m.san), "played"),
        )
        r.kind = RetryKind.Info
        retry = r
        cardVersion++
    }

    fun stopRetry() = goTo(ply)

    fun retryHint() {
        val r = retry ?: return
        uciSquares(r.move.bestMoveUci)?.let { highlights = listOf(Highlight(it.first, HighlightKind.Hint)) }
        r.text = i18n().t("review.retry.hintText")
        r.kind = RetryKind.Info
    }

    fun retryAnswer() {
        val r = retry ?: return
        if (r.solved || r.busy) return
        r.job?.cancel()
        boardFen = r.move.fenBefore
        lastMove = null
        badges = emptyList()
        highlights = emptyList()
        uciSquares(r.move.bestMoveUci)?.let { arrows = listOf(Arrow(it.first, it.second, BoardColors.arrowGreen)) }
        r.solved = true
        movable = Movable.None
        r.text = i18n().t(
            "review.retry.answer",
            "move" to escapeMd(r.move.bestMoveSan),
            "line" to escapeMd(numberedLine(r.move.bestLineSan, ply0 + r.ply - 1, notation(), 8)),
        )
        r.kind = RetryKind.Info
    }

    private fun onRetryMove(r: RetryState, mv: MoveInfo) {
        if (r.busy || r.solved) return
        r.tries++
        highlights = emptyList()
        // Show the move on the board while it is judged.
        boardAfter(r.move.fenBefore, mv)
        val i = i18n()
        if (mv.uci == r.move.bestMoveUci) {
            retrySuccess(r, mv, "best", i.t(if (r.tries == 1) "review.retry.bestFirstTry" else "review.retry.bestLater", "move" to escapeMd(mv.san)))
            return
        }
        if (mv.uci == r.move.uci) {
            retryFail(r, mv, r.move.classification, i.t("review.retry.sameAsGame", "move" to escapeMd(mv.san)))
            return
        }
        r.busy = true
        movable = Movable.None
        r.job = scope.launch {
            try {
                val res: ExplainResponse = api.post("/api/mentor/explain", ExplainRequest(r.move.fenBefore, mv.uci))
                if (retry !== r) return@launch
                r.busy = false
                val cls = res.classification
                val ii = i18n()
                if (cls in GOOD_RETRY) {
                    retrySuccess(r, mv, cls, ii.t("review.retry.alsoGood", "verdict" to phrase(ii, cls, "**${escapeMd(mv.san)}**", "works"), "explanation" to res.explanation).trim())
                } else {
                    retryFail(
                        r, mv, cls.ifEmpty { "inaccuracy" },
                        ii.t("review.retry.notGood", "verdict" to phrase(ii, cls, escapeMd(mv.san), "notBest"), "explanation" to res.explanation.ifEmpty { ii.t("review.retry.tryAgain") }),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (retry !== r) return@launch
                r.busy = false
                retryFail(r, mv, null, i18n().t("review.retry.checkFailed"))
            }
        }
    }

    private fun boardAfter(before: String, mv: MoveInfo) {
        val after = runCatching { rules.replay(before, listOf(mv.uci)) }.getOrNull()
        if (after != null && after.error == null) {
            animate = false
            boardFen = after.fen
            lastMove = mv.from to mv.to
        }
    }

    private fun retrySuccess(r: RetryState, mv: MoveInfo, cls: String, text: String) {
        r.solved = true
        movable = Movable.None
        badges = listOf(Badge(mv.to, cls))
        playSound("correct")
        r.text = text
        r.kind = RetryKind.Success
    }

    private fun retryFail(r: RetryState, mv: MoveInfo, cls: String?, text: String) {
        if (cls != null) badges = listOf(Badge(mv.to, cls))
        playSound("wrong")
        r.text = if (inQuiz) i18n().t("review.retry.tryAgain") else text
        r.kind = RetryKind.Error
        movable = Movable.None
        r.job = scope.launch {
            delay(1100)
            if (retry !== r) return@launch
            badges = emptyList()
            animate = true
            boardFen = r.move.fenBefore
            lastMove = null
            movable = if (r.color == Side.Black) Movable.Black else Movable.White
        }
    }

    // ---- explore ---------------------------------------------------------------------------

    private fun exploreBaseFen(ex: ExploreState) = fenAt(ex.basePly)

    private fun endExplore() {
        if (explore == null) return
        explore = null
        judgeJob?.cancel()
        judgeJob = null
        engine?.stop()
    }

    /** A move made on the board: retry answer, the game's own next move, or an explored line. */
    fun onBoardMove(mv: MoveInfo) {
        retry?.let { onRetryMove(it, mv); return }
        if (why?.mode != null) return
        if (mode == ReviewMode.Report) switchMode(ReviewMode.Walk)
        stopLine()
        val before = boardFen
        var ex = explore
        if (ex == null) {
            val next = moves.getOrNull(ply)
            if (next != null && next.uci == mv.uci) {
                goTo(ply + 1)
                return
            }
            ex = ExploreState(ply)
            explore = ex
            why?.let { stopWhy(it, false) }
        }
        if (ex.idx < ex.line.size) {
            if (ex.line[ex.idx].uci == mv.uci) { exploreGo(ex.idx + 1, false); return }
            while (ex.line.size > ex.idx) ex.line.removeAt(ex.line.size - 1)
        }
        val after = runCatching { rules.replay(before, listOf(mv.uci)) }.getOrNull()
        if (after == null || after.error != null) return
        val entry = ExEntry(mv.uci, mv.san, mv.from, mv.to, after.fen, before)
        ex.line += entry
        ex.idx = ex.line.size
        exploreShow(ex, false)
        judge(entry, ex)
    }

    private fun judge(entry: ExEntry, ex: ExploreState) {
        judgeJob?.cancel()
        judgeJob = scope.launch {
            try {
                val res: ExplainResponse = api.post("/api/mentor/explain", ExplainRequest(entry.before, entry.uci))
                entry.pending = false
                entry.cls = res.classification.ifEmpty { null }
                entry.expl = res.explanation
                entry.best = if (res.bestMoveSan.isNotEmpty() && res.bestMoveSan != entry.san) res.bestMoveSan else ""
                if (explore !== ex || ex.current !== entry) return@launch
                entry.cls?.let { badges = listOf(Badge(entry.to, it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                entry.pending = false
            }
        }
    }

    fun exploreGo(i: Int, anim: Boolean = true) {
        val ex = explore ?: return
        ex.idx = i.coerceIn(1, ex.line.size)
        exploreShow(ex, anim)
        val cur = ex.current ?: return
        if (cur.cls == null && !cur.pending) {
            cur.pending = true
            judge(cur, ex)
        }
    }

    private fun exploreShow(ex: ExploreState, anim: Boolean) {
        val cur = ex.current ?: return
        movable = Movable.Both
        animate = anim
        boardFen = cur.fen
        lastMove = cur.from to cur.to
        badges = cur.cls?.let { listOf(Badge(cur.to, it)) } ?: emptyList()
        arrows = emptyList()
        highlights = emptyList()
        ex.info = null
        cardVersion++
        analyse(cur.fen, ex)
    }

    private fun analyse(fen: String, ex: ExploreState) {
        val over = runCatching { Game.of(fen, rules = rules)?.isGameOver ?: true }.getOrDefault(true)
        if (over) {
            engine?.stop()
            setEval(Score(mate = 0), fen)
            return
        }
        val e = engine ?: newEngine().also { engine = it }
        ex.engineError = null
        e.analyze(
            fen, multipv = 1, movetimeMs = 2500,
            onInfo = { info, _ ->
                if (explore === ex && ex.current?.fen == fen) {
                    val top = info.lines.firstOrNull()
                    if (top != null) {
                        ex.info = info
                        setEval(top.score, fen)
                        val sq = uciSquares(top.moves.firstOrNull())
                        if (sq != null && retry == null) arrows = listOf(Arrow(sq.first, sq.second, BoardColors.arrowBlue))
                    }
                }
            },
            onError = { msg ->
                if (explore === ex) ex.engineError = msg?.takeIf { it.isNotBlank() } ?: i18n().t("common.errors.engineUnreachable")
            },
        )
    }

    fun exploreUndo() {
        val ex = explore ?: return
        while (ex.line.size > ex.idx - 1 && ex.line.isNotEmpty()) ex.line.removeAt(ex.line.size - 1)
        if (ex.line.isEmpty()) { goTo(ex.basePly); return }
        exploreGo(ex.line.size, true)
    }

    fun exitExplore() = goTo(explore?.basePly ?: ply)

    // ---- why ---------------------------------------------------------------------------------

    fun whyStart(w: WhyState, which: String) {
        val line = w.line(which)
        if (line.isEmpty()) return
        if (w.mode != null) stopWhy(w, false)
        // onStart: stop the line player and the retry.
        lineJob?.cancel(); lineJob = null; lineSans = null; lineOn = -1
        endRetry()
        w.mode = which
        w.idx = 0
        movable = Movable.None
        badges = emptyList()
        highlights = emptyList()
        whyGo(w, 0, false)
        w.playing = true
        whySchedule(w)
    }

    private fun whyBase(w: WhyState) = if (w.mode == "better") w.move.fenBefore else w.move.fenAfter

    /** Absolute half-move index of the line's first move. */
    fun whyStartAbsPly(w: WhyState) = ply0 + w.move.ply.coerceAtLeast(1) - 1 + if (w.mode == "better") 0 else 1

    fun whyGo(w: WhyState, i: Int, anim: Boolean = true) {
        val line = w.line()
        if (w.mode == null) return
        w.idx = i.coerceIn(0, line.size)
        val cur = line.getOrNull(w.idx - 1)
        animate = anim
        boardFen = cur?.fen ?: whyBase(w)
        lastMove = cur?.let { it.from to it.to }
        val next = line.getOrNull(w.idx)
        val color = if (w.mode == "better") BoardColors.arrowGreen else BoardColors.arrowRed
        arrows = if (next != null) listOf(Arrow(next.from, next.to, color)) else emptyList()
        if (w.idx >= line.size) whyPause(w)
    }

    fun whyStep(w: WhyState, i: Int) {
        whyPause(w)
        whyGo(w, i)
    }

    private fun whySchedule(w: WhyState) {
        w.job?.cancel()
        if (!w.playing) return
        w.job = scope.launch {
            while (w.playing && w.mode != null) {
                delay(if (w.idx == 0) 500 else 1000)
                if (!w.playing || w.mode == null) break
                if (w.idx >= w.line().size) { whyPause(w); break }
                whyGo(w, w.idx + 1)
            }
        }
    }

    fun whyPause(w: WhyState) {
        w.playing = false
        w.job?.cancel()
        w.job = null
    }

    fun whyTogglePlay(w: WhyState) {
        if (w.playing) { whyPause(w); return }
        if (w.idx >= w.line().size) whyGo(w, 0, false)
        w.playing = true
        whySchedule(w)
    }

    /** Leaves the line; [restore] shows the game position again (web `onExit`). */
    fun stopWhy(w: WhyState, restore: Boolean = true) {
        if (w.mode == null) return
        w.mode = null
        whyPause(w)
        if (restore) showPly(ply, false)
    }

    // ---- mentor ------------------------------------------------------------------------------

    fun mentorContext(): MentorContext {
        val ex = explore
        if (ex != null) {
            val cur = ex.current
            val lines = ArrayList<String>()
            ex.info?.lines?.firstOrNull()?.let { top -> lines += "${formatScore(top.score)}: ${top.san.take(8).joinToString(" ")}" }
            return MentorContext(
                cur?.fen ?: exploreBaseFen(ex),
                moves.take(ex.basePly).map { it.san } + ex.line.take(ex.idx).map { it.san },
                lines,
            )
        }
        val p = ply
        val m = if (p > 0) moves[p - 1] else null
        val lines = ArrayList<String>()
        if (m != null) lines += "${formatScore(m.evalAfter)}: played ${m.san} (${m.classification}); best was ${m.bestMoveSan} — ${m.bestLineSan.take(8).joinToString(" ")}"
        return MentorContext(fenAt(p), moves.take(p).map { it.san }, lines)
    }

    /** Winner of a finished mate shown on the eval bar (`{mate: 0}`). */
    fun mateWinner(): Side? = if (evalScore?.mate == 0) sideToMove(evalFen).other else null

    fun dispose() {
        lineJob?.cancel()
        retry?.job?.cancel()
        why?.job?.cancel()
        judgeJob?.cancel()
        engine?.close()
        engine = null
    }
}
