package io.github.xheisenbugx.grandmentor.ui.endgames

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.openings.BoardFx
import io.github.xheisenbugx.grandmentor.ui.openings.FeedbackKind
import io.github.xheisenbugx.grandmentor.ui.openings.LearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.fenKey
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class DrillPhase { Lesson, Practice }
enum class DrillStatus { Play, Won, Lost }

/**
 * A feedback line: a translated [key] (HTML-lite) or the drill's own markdown [md], followed by
 * a muted [subtleKey] sentence. [retry] adds the engine "Retry" button.
 */
data class EgMsg(
    val kind: FeedbackKind,
    val key: String? = null,
    val params: Map<String, Any?> = emptyMap(),
    val md: String? = null,
    val subtleKey: String? = null,
    val retry: Boolean = false,
    val seq: Long = nextSeq(),
) {
    companion object {
        private var counter = 0L
        private fun nextSeq(): Long = synchronized(this) { ++counter }
    }
}

/** A SAN param rendered with the user's notation. */
data class SanParam(val san: String)

/** An error message given by key (translated by the UI) or as raw text. */
data class ErrorParam(val key: String?, val raw: String?)

/** The `.lrn-complete` result card. */
data class DrillResult(
    val won: Boolean,
    val reason: Reason,
    val moves: Int,
    val assisted: Boolean,
    val fen: String,
    val canUndo: Boolean,
    val justMastered: Boolean = false,
    /** Successes in a row after a won (not yet mastered) attempt. */
    val streak: Int? = null,
    val showNext: Boolean = false,
    val seq: Long = System.nanoTime(),
)

private class KeyedException(val key: String) : Exception(key)

/** The drill page (`#/endgames/:id`): lesson, then practice against the engine. */
@Stable
class EndgameDrillModel(
    val drill: EndgameDrill,
    val nextDrill: EndgameDrill?,
    initialProgress: DrillProgress?,
    val need: Int,
    private val deps: LearnDeps,
    private val scope: CoroutineScope,
    private val fx: BoardFx? = null,
    private val onMoveLanded: (MoveInfo, Side, Boolean) -> Unit = { _, _, _ -> },
) {
    val success: DrillSuccess = successOf(drill)
    val goalDraw: Boolean = drill.isDraw
    val fens: List<String> = drillFens(drill, deps.rules)
    val user: Side = sideToMove(fens[0])
    val engine: Side = user.other
    val lessonSteps: List<LessonStep> = drill.lessonSteps
    val technique: List<String> = drill.techniqueSteps

    var progress by mutableStateOf(initialProgress)
        private set
    var phase by mutableStateOf(DrillPhase.Lesson)
        private set
    var lessonIdx by mutableIntStateOf(0)
        private set
    var lessonFen by mutableStateOf(fens[0])
        private set
    var variantIdx by mutableIntStateOf(0)
        private set
    var startFen by mutableStateOf(fens[0])
        private set
    var game by mutableStateOf(Game.of(fens[0], emptyList(), deps.rules))
        private set
    var status by mutableStateOf(DrillStatus.Play)
        private set
    var busy by mutableStateOf(false)
        private set
    var hintLoading by mutableStateOf(false)
        private set
    var arrows by mutableStateOf<List<Arrow>>(emptyList())
        private set
    var highlights by mutableStateOf<List<Highlight>>(emptyList())
        private set
    var orientation by mutableStateOf(user)
        private set
    var feedback by mutableStateOf<EgMsg?>(null)
        private set
    var result by mutableStateOf<DrillResult?>(null)
        private set

    private var gen = 0
    private var hintStage = 0
    var assisted = false
        private set
    private var recorded = false
    private var drawnStreak = 0
    private var baseline: EngineScore? = null
    private var attemptNo = 0
    private var oppHadMaterial = false
    private val hintCache = HashMap<String, Pair<String, String>>()
    private var engineJob: Job? = null
    private var hintJob: Job? = null
    private var baseJob: Job? = null
    private val timers = ArrayList<Job>()
    private var botId: String? = null

    val sans: List<String> get() = game?.sanList.orEmpty()
    val userMoveCount: Int get() = (sans.size + 1) / 2
    val boardFen: String get() = if (phase == DrillPhase.Lesson) lessonFen else game?.fen ?: startFen
    val lastMove: Pair<String, String>? get() = if (phase == DrillPhase.Lesson) null else game?.lastMove?.let { it.from to it.to }
    val myTurn: Boolean get() = phase == DrillPhase.Practice && status == DrillStatus.Play && !busy && game?.turn == user
    val counter: Pair<String, Int> get() = (if (success.kind == "hold") "endgames.practice.movesHeld" else "endgames.practice.movesUsed") to minOf(userMoveCount, success.moves)

    fun start() {
        if (lessonSteps.isNotEmpty() && (progress?.attempts ?: 0) <= 0) showLesson(0) else startPractice(true)
    }

    fun flip() { orientation = orientation.other }

    // ------------------------------------------------------------------ lesson
    fun showLesson(i: Int) {
        phase = DrillPhase.Lesson
        cancelEngine()
        if (lessonSteps.isEmpty()) { startPractice(true); return }
        lessonIdx = i.coerceIn(0, lessonSteps.size - 1)
        val step = lessonSteps[lessonIdx]
        lessonFen = step.fen?.let { f -> Game.of(f, emptyList(), deps.rules)?.let { f } } ?: fens[0]
        arrows = step.validArrows.map { Arrow(it.from, it.to, arrowColor(it.color)) }
        highlights = step.validHighlights.map { Highlight(it, HighlightKind.Hint) }
    }

    private fun arrowColor(c: String) = when (c) {
        "red" -> BoardColors.arrowRed
        "blue" -> BoardColors.arrowBlue
        "yellow" -> BoardColors.arrowYellow
        else -> BoardColors.arrowGreen
    }

    // ------------------------------------------------------------------ practice
    fun startPractice(fresh: Boolean) {
        phase = DrillPhase.Practice
        newAttempt(fresh)
    }

    private fun pickVariant(fresh: Boolean): Int {
        if (!fresh || fens.size == 1) return variantIdx
        if ((progress?.attempts ?: 0) <= 0) return 0
        var k = deps.random.nextInt(fens.size - 1)
        if (k >= variantIdx) k++
        return k
    }

    fun newAttempt(fresh: Boolean) {
        cancelEngine()
        attemptNo++
        variantIdx = pickVariant(fresh)
        startFen = fens[variantIdx]
        val g = Game.of(startFen, emptyList(), deps.rules)
        game = g
        oppHadMaterial = piecesOf(startFen, engine).any { it.type != 'k' }
        status = DrillStatus.Play
        hintStage = 0
        assisted = false
        recorded = false
        drawnStreak = 0
        hintCache.clear()
        arrows = emptyList()
        highlights = emptyList()
        result = null
        feedback = null
        fetchBaseline(startFen)
    }

    private fun fetchBaseline(fen: String) {
        baseline = null
        baseJob?.cancel()
        val my = attemptNo
        baseJob = scope.launch {
            try {
                val info = withTimeout(ENGINE_TIMEOUT_MS) { EndgamesApi.analyze(deps.api, fen, BASELINE_MOVETIME_MS) }
                val line = info.lines.firstOrNull()
                if (my == attemptNo && line?.score != null) baseline = userPov(line.score, user)
            } catch (e: TimeoutCancellationException) {
                // best effort
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // best effort: fall back to the fixed threshold
            }
        }
    }

    // ------------------------------------------------------------------ moves
    /** A user move (board or typed); false = rejected. */
    fun onUserMove(mv: MoveInfo): Boolean {
        val g = game ?: return false
        if (phase != DrillPhase.Practice || status != DrillStatus.Play || busy || g.turn != user) return false
        val next = g.play(mv.uci) ?: return false
        game = next
        hintStage = 0
        arrows = emptyList()
        highlights = emptyList()
        feedback = null
        val out = positionOutcome(next, goalDraw, success, user, oppHadMaterial, next.lastMove)
        if (out != null) finish(out) else engineTurn()
        return true
    }

    private suspend fun strongestBotId(): String {
        botId?.let { return it }
        val list = EndgamesApi.bots(deps.api).filter { it.id.isNotEmpty() && it.category != "coach" }.sortedByDescending { it.elo }
        val id = list.firstOrNull()?.id ?: throw KeyedException("endgames.errors.noBots")
        botId = id
        return id
    }

    private suspend fun fetchEngineMove(g: Game): Pair<String, EngineScore?> {
        try {
            val info = withTimeout(ENGINE_TIMEOUT_MS) { EndgamesApi.analyze(deps.api, g.fen, ENGINE_MOVETIME_MS) }
            val line = info.lines.firstOrNull()
            if (line != null && line.moves.isNotEmpty()) return line.moves[0] to line.score
        } catch (e: TimeoutCancellationException) {
            // fall back to the bot
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // fall back to the bot
        }
        val id = strongestBotId()
        val bm = withTimeout(ENGINE_TIMEOUT_MS) { EndgamesApi.botMove(deps.api, id, g.startFen, g.moves) }
        val uci = bm.uci?.takeIf { it.isNotEmpty() } ?: throw KeyedException("endgames.errors.noMove")
        return uci to null
    }

    fun engineTurn() {
        val my = ++gen
        busy = true
        engineJob?.cancel()
        val g = game ?: return
        engineJob = scope.launch {
            val started = deps.now()
            val res = try {
                fetchEngineMove(g)
            } catch (e: TimeoutCancellationException) {
                engineFailed(my, ErrorParam(null, e.message))
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: KeyedException) {
                engineFailed(my, ErrorParam(e.key, null))
                return@launch
            } catch (e: Exception) {
                engineFailed(my, ErrorParam(null, e.message))
                return@launch
            }
            val elapsed = deps.now() - started
            if (elapsed < MIN_THINK_MS) delay(MIN_THINK_MS - elapsed)
            if (my != gen || status != DrillStatus.Play) return@launch
            val cur = game ?: return@launch
            val next = cur.play(res.first)
            if (next == null) {
                busy = false
                feedback = EgMsg(FeedbackKind.Bad, "endgames.illegal")
                return@launch
            }
            next.lastMove?.let { onMoveLanded(it, engine, false) }
            game = next
            busy = false
            val out = positionOutcome(next, goalDraw, success, user, oppHadMaterial, next.lastMove)
                ?: engineOutcome(res.second, user, goalDraw, baseline, drawnStreak, userMoveCount, success).let { (o, s) -> drawnStreak = s; o }
            if (out != null) { finish(out); return@launch }
            if (next.state.check) feedback = EgMsg(FeedbackKind.Warn, "endgames.check")
        }
    }

    private fun engineFailed(my: Int, err: ErrorParam) {
        if (my != gen) return
        busy = false
        feedback = EgMsg(FeedbackKind.Bad, "endgames.engineError", mapOf("error" to err), retry = true)
    }

    /** The "Retry" button of an engine error. */
    fun retryEngine() {
        feedback = null
        engineTurn()
    }

    // ------------------------------------------------------------------ result
    private fun finish(out: Outcome) {
        status = if (out.won) DrillStatus.Won else DrillStatus.Lost
        busy = false
        feedback = null
        val r = DrillResult(out.won, out.reason, userMoveCount, assisted, startFen, canUndo = !out.won && sans.isNotEmpty())
        result = r
        if (out.won) {
            deps.sound("gameEnd")
            fx?.confetti(48)
            fx?.flash(BoardColors.good)
        } else {
            deps.sound("wrong")
            fx?.shake()
        }
        if (recorded || assisted) return
        recorded = true
        scope.launch {
            val res = try {
                withContext(NonCancellable) { EndgamesApi.attempt(deps.api, drill.id, out.won, userMoveCount) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (result === r) feedback = EgMsg(FeedbackKind.Bad, "endgames.saveFailed")
                return@launch
            }
            if (res.drillId.isNotEmpty()) progress = res
            if (result !== r) return@launch
            var updated = r
            if (out.won && res.justMastered) {
                updated = updated.copy(justMastered = true)
                fx?.confetti(72)
            } else if (out.won && !res.mastered) {
                updated = updated.copy(streak = minOf(need, res.streak))
            }
            if (out.won && nextDrill != null && res.mastered) updated = updated.copy(showNext = true)
            result = updated
        }
    }

    // ------------------------------------------------------------------ controls
    val hintEnabled: Boolean get() = status == DrillStatus.Play && !busy
    val undoEnabled: Boolean get() = sans.isNotEmpty()
    val resetEnabled: Boolean get() = !(sans.isEmpty() && status == DrillStatus.Play)

    fun showHint() {
        val g = game ?: return
        if (phase != DrillPhase.Practice || status != DrillStatus.Play || busy || g.turn != user) return
        if (hintStage == 0) {
            hintStage = 1
            val text = if (variantIdx == 0) drill.hint else technique.firstOrNull() ?: drill.hint
            feedback = if (text.isNotBlank()) EgMsg(FeedbackKind.Warn, md = text, subtleKey = "endgames.hintAgain")
            else EgMsg(FeedbackKind.Warn, "endgames.defaultHint", subtleKey = "endgames.hintAgain")
            return
        }
        val fen = g.fen
        val key = fenKey(fen)
        val cached = hintCache[key]
        if (cached != null) { applyHint(cached); return }
        hintJob?.cancel()
        val my = gen
        hintLoading = true
        hintJob = scope.launch {
            val best = try {
                val info = withTimeout(ENGINE_TIMEOUT_MS) { EndgamesApi.analyze(deps.api, fen, HINT_MOVETIME_MS) }
                val uci = info.lines.firstOrNull()?.moves?.firstOrNull() ?: throw KeyedException("endgames.hintFailed")
                uci to (g.findLegal(uci)?.san ?: uci)
            } catch (e: TimeoutCancellationException) {
                hintLoading = false
                feedback = EgMsg(FeedbackKind.Bad, "endgames.hintFailed")
                return@launch
            } catch (e: CancellationException) {
                hintLoading = false
                throw e
            } catch (_: Exception) {
                hintLoading = false
                feedback = EgMsg(FeedbackKind.Bad, "endgames.hintFailed")
                return@launch
            }
            hintLoading = false
            if (hintCache.size > 64) hintCache.clear()
            hintCache[key] = best
            if (my != gen || game?.fen?.let(::fenKey) != key) return@launch
            applyHint(best)
        }
    }

    private fun applyHint(best: Pair<String, String>) {
        val uci = best.first
        if (uci.length < 4) return
        hintStage = 2
        assisted = true
        arrows = listOf(Arrow(uci.substring(0, 2), uci.substring(2, 4), BoardColors.arrowGreen))
        highlights = listOf(Highlight(uci.substring(0, 2), HighlightKind.Hint))
        feedback = EgMsg(FeedbackKind.Warn, "endgames.engineSuggests", mapOf("san" to SanParam(best.second)), subtleKey = "endgames.practice.assisted")
    }

    fun cancelEngine() {
        gen++
        engineJob?.cancel()
        engineJob = null
        hintJob?.cancel()
        hintJob = null
        hintLoading = false
        timers.forEach { it.cancel() }
        timers.clear()
        busy = false
    }

    fun undo() {
        var g = game ?: return
        if (g.ply == 0) return
        cancelEngine()
        while (g.ply > 0) {
            g = g.undo(1)
            if (g.turn == user) break
        }
        game = g
        // A takeback during an attempt is help; after a recorded result it is just exploring.
        if (!recorded) assisted = true
        status = DrillStatus.Play
        hintStage = 0
        drawnStreak = 0
        arrows = emptyList()
        highlights = emptyList()
        result = null
        feedback = EgMsg(FeedbackKind.Info, "endgames.takenBack", subtleKey = if (recorded) null else "endgames.practice.assisted")
    }

    fun dispose() {
        cancelEngine()
        baseJob?.cancel()
    }
}
