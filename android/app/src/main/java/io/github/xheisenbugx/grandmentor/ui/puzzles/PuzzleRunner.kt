package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Badge
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A puzzle has an id, a FEN and enough moves (web `validPuzzle`). */
fun validPuzzle(p: Puzzle?): Boolean =
    p != null && p.id.isNotEmpty() && p.fen.isNotEmpty() && p.moves.size >= (if (p.userFirst) 1 else 2)

/** FEN of the position the user has to solve (after the opponent's set-up move). */
fun solveFen(p: Puzzle, rules: Rules = NativeRules): String {
    if (p.userFirst) return p.fen
    return runCatching { Game.of(p.fen, rules = rules)?.play(p.moves[0])?.fen }.getOrNull() ?: p.fen
}

/** `#/analysis?fen=…` for a puzzle's starting position. */
fun analysisHref(fen: String): String = "#/analysis?fen=" + java.net.URLEncoder.encode(fen, "UTF-8").replace("+", "%20")

/** Runner states (web `PuzzleRunner.state`). */
enum class RunnerState { Idle, Intro, User, Reply, Wrong, Failed, Solved, Solution, Shown, Broken, Dead }

/** Timings of a runner: the opponent's first move, its replies, and whether a wrong move may be retried. */
data class RunnerOpts(val firstMoveDelay: Long = 550, val replyDelay: Long = 380, val allowRetry: Boolean = true)

/** Callbacks of a [PuzzleRunner] (web hooks). [onError] gets a translation key. */
class RunnerHooks(
    val onReady: () -> Unit = {},
    val onCorrect: () -> Unit = {},
    val onWrong: (String) -> Unit = {},
    val onSolved: () -> Unit = {},
    val onSolutionDone: () -> Unit = {},
    val onError: (String) -> Unit = {},
)

/**
 * Drives one puzzle (web `PuzzleRunner`, shared by rated, daily, rush, mistakes and weekly): plays
 * the opponent's set-up move, checks the user's moves (any mate counts on the last move), plays the
 * scripted replies, shows a wrong move in red then takes it back, two-stage hints and the animated
 * solution. The board reads the observable fields below; timers run in [scope] and are cancelled
 * on every new puzzle and on [destroy].
 */
@Stable
class PuzzleRunner(
    private val scope: CoroutineScope,
    var hooks: RunnerHooks = RunnerHooks(),
    val opts: RunnerOpts = RunnerOpts(),
    private val rules: Rules = NativeRules,
    private val sound: (String) -> Unit = {},
    /** A move landed on the board: the move, the side that played it, and whether the user made it. */
    private val announceMove: (MoveInfo, Side, Boolean) -> Unit = { _, _, _ -> },
) {
    private val timers = SupervisorJob(scope.coroutineContext[Job])

    var puzzle: Puzzle? by mutableStateOf(null)
        private set
    var state by mutableStateOf(RunnerState.Idle)
        private set
    /** The puzzle position so far (scripted + correct moves). */
    var game: Game? by mutableStateOf(null)
        private set
    private var idx = 0
    var hintStage by mutableIntStateOf(0)
        private set
    var userColor by mutableStateOf(Side.White)
        private set

    // ----- what the board shows -----
    var fen by mutableStateOf(io.github.xheisenbugx.grandmentor.chess.START_FEN)
        private set
    var orientation by mutableStateOf(Side.White)
    var lastMove: Pair<String, String>? by mutableStateOf(null)
        private set
    var highlights by mutableStateOf<List<Highlight>>(emptyList())
        private set
    var arrows by mutableStateOf<List<Arrow>>(emptyList())
        private set
    var badges by mutableStateOf<List<Badge>>(emptyList())
        private set
    var animate by mutableStateOf(true)
        private set
    /** False while a wrong move is taken back (the web's `sound: false`). */
    var boardSounds by mutableStateOf(true)
        private set
    /** In check after the last move (the king glows). */
    var inCheck by mutableStateOf(false)
        private set

    /** Legal moves while it is the user's turn, else empty (the board is view-only). */
    val legal: List<MoveInfo> get() = if (state == RunnerState.User) game?.legal.orEmpty() else emptyList()

    private fun later(ms: Long, fn: () -> Unit) {
        scope.launch(timers) {
            delay(ms)
            fn()
        }
    }

    private fun clearTimers() = timers.cancelChildren()

    private fun clearMarks() {
        arrows = emptyList()
        highlights = emptyList()
        badges = emptyList()
    }

    private fun show(fen: String, last: Pair<String, String>?, animate: Boolean = true, sounds: Boolean = true, check: Boolean = false) {
        this.animate = animate
        this.boardSounds = sounds
        this.lastMove = last
        this.inCheck = check
        this.fen = fen
    }

    private fun fail(key: String) {
        state = RunnerState.Broken
        hooks.onError(key)
    }

    /** Loads [p] and starts it. False when it cannot be played (the error hook has fired). */
    fun load(p: Puzzle): Boolean {
        clearTimers()
        clearMarks()
        if (!validPuzzle(p)) {
            fail("puzzles.errors.loadFailed")
            return false
        }
        val g = runCatching { Game.of(p.fen, rules = rules) }.getOrNull()
        if (g == null) {
            fail("puzzles.errors.invalidPosition")
            return false
        }
        puzzle = p
        game = g
        idx = 0
        hintStage = 0
        state = RunnerState.Intro
        // The opponent moves first, so the solver plays the side NOT to move in the FEN
        // (unless the puzzle starts with the solver's own move).
        userColor = if (p.userFirst) g.turn else g.turn.other
        orientation = userColor
        show(g.fen, null, animate = false, check = g.state.check)
        if (p.userFirst) {
            later(120) { if (state == RunnerState.Intro) toUser() }
            return true
        }
        later(opts.firstMoveDelay) {
            if (state != RunnerState.Intro) return@later
            if (!playScripted()) return@later
            toUser()
        }
        return true
    }

    private fun playScripted(): Boolean {
        val p = puzzle ?: return false
        val g = game ?: return false
        val uci = p.moves.getOrNull(idx)?.lowercase()
        val next = uci?.takeIf { it.length >= 4 }?.let { runCatching { g.play(it) }.getOrNull() }
        val m = next?.lastMove
        if (next == null || m == null) {
            fail("puzzles.errors.illegalMove")
            return false
        }
        idx++
        game = next
        show(next.fen, m.from to m.to, check = next.state.check)
        announceMove(m, g.turn, false)
        return true
    }

    private fun toUser() {
        val p = puzzle ?: return
        if (idx >= p.moves.size) {
            solved()
            return
        }
        state = RunnerState.User
        hooks.onReady()
    }

    private fun solved() {
        state = RunnerState.Solved
        hooks.onSolved()
    }

    private fun isAltMate(g: Game, uci: String, expected: String): Boolean = runCatching {
        val a = g.play(expected) ?: return false
        if (!a.state.checkmate) return false
        g.play(uci)?.state?.checkmate == true
    }.getOrDefault(false)

    /** The board's `onMove`: checks the user's move. False when it is not the user's turn. */
    fun handleMove(mv: MoveInfo): Boolean {
        val p = puzzle ?: return false
        val g = game ?: return false
        if (state != RunnerState.User) return false
        val uci = mv.uci.lowercase()
        val expected = p.moves.getOrNull(idx)?.lowercase().orEmpty()
        val isLast = idx == p.moves.size - 1
        val correct = uci == expected || (isLast && isAltMate(g, uci, expected))
        clearMarks()
        hintStage = 0
        val after = runCatching { g.play(uci) }.getOrNull() ?: return false
        val m = after.lastMove ?: mv
        announceMove(m, g.turn, true)

        if (correct) {
            idx++
            game = after
            show(after.fen, m.from to m.to, check = after.state.check)
            highlights = listOf(Highlight(m.to, HighlightKind.Good))
            badges = listOf(Badge(m.to, "best"))
            sound("correct")
            if (idx >= p.moves.size) {
                solved()
                return true
            }
            state = RunnerState.Reply
            hooks.onCorrect()
            later(opts.replyDelay) {
                if (state != RunnerState.Reply) return@later
                clearMarks()
                if (!playScripted()) return@later
                toUser()
            }
            return true
        }

        // Wrong: show it briefly in red, then take it back.
        val before = lastMove
        state = RunnerState.Wrong
        show(after.fen, m.from to m.to, check = after.state.check)
        highlights = listOf(Highlight(m.to, HighlightKind.Bad))
        badges = listOf(Badge(m.to, "miss"))
        sound("wrong")
        hooks.onWrong(uci)
        later(650) {
            if (state != RunnerState.Wrong) return@later
            clearMarks()
            show(g.fen, before, sounds = false, check = g.state.check)
            state = if (opts.allowRetry) RunnerState.User else RunnerState.Failed
        }
        return true
    }

    /** Two-stage hint: 1 = highlight the piece, 2 = also the arrow. Returns the stage reached (0 = n/a). */
    fun hint(): Int {
        if (state != RunnerState.User) return 0
        val exp = puzzle?.moves?.getOrNull(idx).orEmpty()
        if (exp.length < 4) return 0
        val from = exp.substring(0, 2)
        val to = exp.substring(2, 4)
        hintStage = minOf(2, hintStage + 1)
        highlights = listOf(Highlight(from, HighlightKind.Hint))
        arrows = if (hintStage >= 2) listOf(Arrow(from, to, BoardColors.arrowGreen)) else emptyList()
        return hintStage
    }

    /** Translation key of the piece the hint points at (`puzzles.pieces.n`, ...). */
    fun hintPieceKey(): String {
        val exp = puzzle?.moves?.getOrNull(idx).orEmpty()
        val sq = exp.takeIf { it.length >= 2 }?.let { Sq.of(it.substring(0, 2)) }
        val type = sq?.let { s -> game?.fen?.let { parsePlacement(it)[s]?.type } }
        return "puzzles.pieces.${if (type != null && type in "pnbrqk") type else "unknown"}"
    }

    /** Animates the remaining solution moves. */
    fun showSolution() {
        val p = puzzle ?: return
        if (state in setOf(RunnerState.Solution, RunnerState.Shown, RunnerState.Broken, RunnerState.Dead, RunnerState.Idle)) return
        clearTimers()
        clearMarks()
        if (state == RunnerState.Intro && !p.userFirst) {
            if (!playScripted()) return
        }
        // A wrong move still on the board goes back first.
        game?.let { g -> if (fen != g.fen) show(g.fen, g.lastMove?.let { it.from to it.to }, animate = false, sounds = false, check = g.state.check) }
        state = RunnerState.Solution
        fun step() {
            if (state != RunnerState.Solution) return
            if (idx >= p.moves.size) {
                state = RunnerState.Shown
                hooks.onSolutionDone()
                return
            }
            val isUser = (idx % 2 == 1) != p.userFirst
            if (!playScripted()) return
            clearMarks()
            val lm = lastMove
            if (isUser && lm != null) {
                arrows = listOf(Arrow(lm.first, lm.second, BoardColors.arrowGreen))
                highlights = listOf(Highlight(lm.second, HighlightKind.Good))
            }
            later(850) { step() }
        }
        later(350) { step() }
    }

    fun retry() {
        puzzle?.let { load(it) }
    }

    fun flip() {
        orientation = orientation.other
    }

    /** Stops everything (leaving the view, end of a rush run). */
    fun destroy() {
        state = RunnerState.Dead
        timers.cancel()
    }

    /** Stops pending timers and makes the board view-only (a new puzzle is being fetched). */
    fun pause() {
        clearTimers()
        if (state != RunnerState.Dead) state = RunnerState.Idle
    }
}
