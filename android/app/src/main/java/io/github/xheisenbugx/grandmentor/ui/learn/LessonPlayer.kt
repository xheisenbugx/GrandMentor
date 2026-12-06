package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.AppServices
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.a11y.Announcer
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Badge
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

// The lesson step flow of web/js/pages/lesson.js as a state holder: the screen renders its state
// and forwards board moves, square taps and button presses. Chess rules go through [Game] (native).

private const val REPLY_DELAY_MS = 550L
private const val GUESS_REVEAL_MS = 650L
private const val GUESS_REPLY_MS = 1100L

/** Game at [fen] (`"start"` / empty = initial position), or null when the FEN is invalid. */
fun chessAt(fen: String?): Game? = runCatching { Game.of(if (fen.isNullOrBlank() || fen == "start") START_FEN else fen) }.getOrNull()

/** Plays a UCI move (also king-takes-rook castling); the new game and the move, or null. */
fun applyUci(g: Game?, uci: String?): Pair<Game, MoveInfo>? {
    if (g == null || uci == null || uci.length < 4) return null
    val u = uci.lowercase()
    val ng = g.play(u) ?: run {
        val from = Sq.of(u.substring(0, 2)) ?: return null
        val piece = parsePlacement(g.fen)[from]
        val alt = CASTLE_ALT[u.take(4)]
        if (piece?.type == 'k' && alt != null) g.play(alt) else null
    } ?: return null
    return ng to (ng.lastMove ?: return null)
}

/** FENs along a UCI line from [fen] (stops at the first illegal move). */
fun playLine(fen: String, ucis: List<String>): List<String> {
    var g = chessAt(fen) ?: return listOf(START_FEN)
    val out = arrayListOf(g.fen)
    for (u in ucis) {
        val (ng, _) = applyUci(g, u) ?: break
        g = ng
        out.add(g.fen)
    }
    return out
}

/** Does playing [expected] from [fenBefore] lead to [fenAfter]? (robust to castling/promo notation) */
fun isSameMove(fenBefore: String, expected: String, fenAfter: String): Boolean {
    val r = applyUci(chessAt(fenBefore), expected) ?: return false
    return fenKey(r.first.fen) == fenKey(fenAfter)
}

@Immutable
data class PreparedStep(
    val text: String,
    val fen: String,
    val orientation: Side,
    val arrows: List<Arrow>,
    val highlights: List<Highlight>,
    val task: Task?,
    val endFen: String,
)

fun arrowColor(key: String): androidx.compose.ui.graphics.Color = when (key) {
    "red" -> BoardColors.arrowRed
    "blue" -> BoardColors.arrowBlue
    "yellow" -> BoardColors.arrowYellow
    else -> BoardColors.arrowGreen
}

fun stepArrows(list: List<StepArrow>): List<Arrow> =
    list.filter { it.from.isNotEmpty() && it.to.isNotEmpty() }.map { Arrow(it.from, it.to, arrowColor(if (it.color in ARROW_KEYS) it.color else "green")) }

/** Each step's start FEN / orientation (steps without a FEN continue from the previous step's end). */
fun prepareSteps(steps: List<LessonStep>): List<PreparedStep> {
    val out = ArrayList<PreparedStep>(steps.size)
    var prevEnd = START_FEN
    var prevOrient = Side.White
    for (s in steps) {
        val fen = s.fen?.let { f -> chessAt(f)?.fen } ?: prevEnd
        val orientation = when (s.orientation) { "black" -> Side.Black; "white" -> Side.White; else -> prevOrient }
        val task = normalizeTask(s.task)
        val end = if (task != null && (task.kind == TaskKind.Moves || task.kind == TaskKind.Guess)) playLine(fen, task.solution).last() else fen
        out.add(
            PreparedStep(
                s.text, fen, orientation, stepArrows(s.arrows),
                s.highlights.filter(::isSquare).map { Highlight(it, HighlightKind.Hint) }, task, end,
            ),
        )
        prevEnd = end
        prevOrient = orientation
    }
    return out
}

/** One piece of a feedback box. */
sealed interface FbPart {
    /** Markdown-lite / trusted translation markup. */
    data class Rich(val text: String) : FbPart
    data class Muted(val text: String) : FbPart
    data class Spinner(val text: String) : FbPart
    data class Material(val fen: String) : FbPart
    data class Summary(val score: Int, val max: Int, val verdict: String) : FbPart
}

@Immutable
data class Feedback(val kind: FbKind, val parts: List<FbPart>, val seq: Long)

@Immutable
data class GuessRow(val no: Int, val san: String, val you: String?, val pts: Int, val exact: Boolean)

enum class SaveState { Saving, Saved, Failed }

@Stable
class LessonPlayer(
    val course: Course,
    val lesson: Lesson,
    val steps: List<PreparedStep>,
    private val services: AppServices,
    private val scope: CoroutineScope,
    private val i18n: () -> I18n,
    private val announcer: () -> Announcer?,
) {
    var cur by mutableIntStateOf(0); private set
    var curFen by mutableStateOf(steps[0].fen); private set
    var idx by mutableIntStateOf(0); private set
    var busy by mutableStateOf(false); private set
    var solved by mutableStateOf(false); private set
    var hintStage by mutableIntStateOf(0); private set
    var completed by mutableStateOf(false); private set
    var orientation by mutableStateOf(steps[0].orientation); private set
    var arrows by mutableStateOf(steps[0].arrows); private set
    var highlights by mutableStateOf(steps[0].highlights); private set
    var badges by mutableStateOf<List<Badge>>(emptyList()); private set
    var lastMove by mutableStateOf<Pair<String, String>?>(null); private set
    var interactiveSide by mutableStateOf<Side?>(null); private set
    var feedback by mutableStateOf<Feedback?>(null); private set

    /** Board border flash: +n good, -n bad (changes restart the effect). */
    var flash by mutableStateOf(0 to 0L); private set
    var shake by mutableIntStateOf(0); private set
    var confetti by mutableIntStateOf(0); private set
    var confettiCount by mutableIntStateOf(28); private set

    // per-kind state
    var guessScore by mutableIntStateOf(0); private set
    var guessMax by mutableIntStateOf(0); private set
    var guessN by mutableIntStateOf(0); private set
    var guessTotal by mutableIntStateOf(0); private set
    var guessLog by mutableStateOf<List<GuessRow>>(emptyList()); private set
    var answered by mutableStateOf<Set<Int>>(emptySet()); private set // count values / choice indexes tried
    var correctAnswer by mutableStateOf<Int?>(null); private set
    var selected by mutableStateOf<Set<String>>(emptySet()); private set
    var found by mutableStateOf<Set<String>>(emptySet()); private set
    var squareDone by mutableStateOf<String?>(null); private set
    var preview by mutableIntStateOf(-1); private set

    // finish card
    var finishScore by mutableIntStateOf(0); private set
    var finishMax by mutableIntStateOf(0); private set
    var saveState by mutableStateOf(SaveState.Saving); private set

    private var squareStarted = 0L
    private val guessScores = HashMap<Int, Pair<Int, Int>>()
    private val timers = ArrayList<Job>()
    private var stepJob: Job? = null
    private var fbSeq = 0L
    private var flashSeq = 0L

    val step: PreparedStep get() = steps[cur]
    val task: Task? get() = steps[cur].task
    val nextLesson: Lesson? get() = course.lessons.getOrNull(course.lessons.indexOfFirst { it.id == lesson.id } + 1)
    val progress: Float get() = if (completed) 1f else lessonProgress(cur, steps.size, task != null, solved)
    val isLast: Boolean get() = cur == steps.size - 1
    val canGoNext: Boolean get() = task == null || solved
    val hasHint: Boolean get() = task != null && (task?.kind != TaskKind.Choice || task?.hint != null) && !solved
    val blind: Boolean get() = task?.kind == TaskKind.Square && task?.blind == true

    private fun t(key: String, vararg p: Pair<String, Any?>) = i18n().t(key, *p)

    private fun later(ms: Long, fn: () -> Unit) {
        val j = scope.launch {
            delay(ms)
            fn()
        }
        timers.add(j)
        j.invokeOnCompletion { timers.remove(j) }
    }

    private fun clearTimers() {
        for (j in timers.toList()) j.cancel()
        timers.clear()
    }

    private fun sfx(name: String) = services.playSound(name)

    private fun setFb(kind: FbKind?, vararg parts: FbPart) {
        feedback = if (kind == null) null else Feedback(kind, parts.toList(), ++fbSeq)
    }

    private fun flashBoard(good: Boolean) {
        flash = (if (good) 1 else -1) to ++flashSeq
    }

    fun start() {
        rememberLesson(services.local, course.id, lesson.id, 0)
        enterStep(0)
    }

    fun enterStep(i: Int) {
        clearTimers()
        stepJob?.cancel()
        cur = i.coerceIn(0, steps.size - 1)
        val s = steps[cur]
        completed = false
        idx = 0; busy = false; solved = false; hintStage = 0
        curFen = s.fen
        orientation = s.orientation
        lastMove = null
        arrows = s.arrows
        highlights = s.highlights
        badges = emptyList()
        feedback = null
        guessScore = 0; guessMax = 0; guessN = 0; guessTotal = 0; guessLog = emptyList()
        answered = emptySet(); correctAnswer = null; selected = emptySet(); found = emptySet(); squareDone = null; preview = -1
        squareStarted = 0L
        val tk = s.task
        interactiveSide = if (tk != null && (tk.kind == TaskKind.Moves || tk.kind == TaskKind.Guess)) Side.of(sideToMoveName(s.fen)) else null
        when (tk?.kind) {
            TaskKind.Guess -> {
                guessTotal = learnerMoves(tk.solution.size)
                guessMax = guessTotal * GUESS_EXACT
            }
            TaskKind.Choice -> arrows = s.arrows + allOptionArrows(tk)
            else -> {}
        }
        rememberLesson(services.local, course.id, lesson.id, cur)
    }

    fun go(delta: Int) {
        if (completed) return
        if (delta > 0) {
            if (task != null && !solved) return
            if (cur >= steps.size - 1) { finish(); return }
            enterStep(cur + 1)
        } else if (cur > 0) {
            enterStep(cur - 1)
        }
    }

    fun retry() = enterStep(cur)

    private fun wrongFlash(square: String?) {
        sfx("wrong")
        shake++
        flashBoard(false)
        if (square != null) highlights = currentMarks() + Highlight(square, HighlightKind.Bad)
    }

    private fun currentMarks(): List<Highlight> =
        if (task?.kind == TaskKind.Hanging) selected.map { Highlight(it, HighlightKind.Selected) } else emptyList()

    private fun onSolved(vararg parts: FbPart) {
        solved = true
        busy = false
        interactiveSide = null
        val body = if (parts.isEmpty()) arrayOf<FbPart>(FbPart.Rich(task?.success?.ifEmpty { null } ?: t("lesson.wellDone"))) else parts
        setFb(FbKind.Good, *body)
        sfx("correct")
        flashBoard(true)
        confettiCount = 28
        confetti++
    }

    // ------------------------------------------------------------------------------ moves / guess

    private fun matchesExpected(mv: MoveInfo, expected: String, isLast: Boolean): Pair<String?, Boolean> {
        val after = applyUci(chessAt(curFen), mv.uci)?.first ?: return null to false
        val mateOk = isLast && run {
            val em = applyUci(chessAt(curFen), expected)
            em != null && em.first.state.checkmate && after.state.checkmate
        }
        return after.fen to (mateOk || isSameMove(curFen, expected, after.fen))
    }

    /** A move made on the board (or typed). True when it was accepted. */
    fun handleMove(mv: MoveInfo): Boolean {
        val tk = task ?: return false
        if (solved || busy || completed) return false
        if (tk.kind == TaskKind.Guess) return handleGuess(mv)
        if (tk.kind != TaskKind.Moves) return false
        val sol = tk.solution
        val expected = sol[idx]
        val (after, ok) = matchesExpected(mv, expected, idx == sol.size - 1)
        if (ok && after != null) {
            announcer()?.announceMove(mv, Side.of(sideToMoveName(curFen)), mine = true)
            curFen = after
            lastMove = mv.from to mv.to
            idx++
            hintStage = 0
            arrows = emptyList()
            highlights = listOf(Highlight(mv.to, HighlightKind.Good))
            badges = listOf(Badge(mv.to, "best"))
            if (idx >= sol.size) {
                onSolved()
            } else {
                busy = true
                interactiveSide = null
                setFb(FbKind.Good, FbPart.Rich(t("lesson.correctWatch")))
                sfx("correct")
                later(REPLY_DELAY_MS) { playReply() }
            }
            return true
        }
        wrongFlash(null)
        highlights = listOf(Highlight(mv.to, HighlightKind.Bad))
        later(650) { if (!solved) highlights = if (idx == 0) step.highlights else emptyList() }
        setFb(FbKind.Bad, FbPart.Rich(t("lesson.wrong")))
        return false
    }

    /** Auto-plays the scripted reply at [idx]; the move or null. */
    private fun autoReply(): MoveInfo? {
        val tk = task ?: return null
        val (g, m) = applyUci(chessAt(curFen), tk.solution.getOrNull(idx)) ?: return null
        val mover = Side.of(sideToMoveName(curFen))
        curFen = g.fen
        idx++
        lastMove = m.from to m.to
        announcer()?.announceMove(m, mover, mine = false)
        return m
    }

    private fun playReply() {
        val tk = task ?: return
        if (completed) return
        val mover = Side.of(sideToMoveName(curFen))
        val m = autoReply()
        if (m == null) { arrows = emptyList(); onSolved(); return }
        highlights = emptyList()
        badges = emptyList()
        busy = false
        if (idx >= tk.solution.size) { onSolved(); return }
        interactiveSide = Side.of(sideToMoveName(curFen))
        setFb(FbKind.Info, FbPart.Rich(t(if (mover == Side.White) "lesson.whiteReplied" else "lesson.blackReplied", "san" to m.san)))
    }

    private suspend fun evalAfter(fenAfter: String, moverWhite: Boolean): Int? {
        val g = chessAt(fenAfter) ?: return null
        if (g.state.checkmate) return 100000
        if (g.state.stalemate || g.state.insufficient || g.state.threefold || g.state.fifty) return 0
        val info = services.api.post<AnalyzeBody, SearchInfo>("/api/engine/analyze", AnalyzeBody(fenAfter, 700, 14))
        val cp = scoreCp(info.lines.firstOrNull()?.score) ?: return null
        return if (moverWhite) cp else -cp
    }

    private data class Master(val san: String, val from: String, val to: String, val fen: String, val move: MoveInfo)

    private fun handleGuess(mv: MoveInfo): Boolean {
        val tk = task ?: return false
        val sol = tk.solution
        val expected = sol[idx]
        val (after, ok) = matchesExpected(mv, expected, idx == sol.size - 1)
        if (after == null) return false
        val before = curFen
        val cap = guessCap(hintStage)
        val note = tk.notes.getOrNull(idx / 2).orEmpty()
        val guessSan = applyUci(chessAt(before), mv.uci)?.second?.san.orEmpty()
        val master = applyUci(chessAt(before), expected)?.let { (g, m) -> Master(m.san, m.from, m.to, g.fen, m) }
        if (master == null) { onSolved(); return false }
        busy = true
        interactiveSide = null
        val mover = Side.of(sideToMoveName(before))
        if (ok) {
            announcer()?.announceMove(mv, mover, mine = true)
            curFen = after
            lastMove = mv.from to mv.to
            arrows = emptyList()
            highlights = listOf(Highlight(mv.to, HighlightKind.Good))
            badges = listOf(Badge(mv.to, "best"))
            sfx("correct")
            recordGuess(guessSan, master, cap, exact = true, quality = null, note = note)
            return true
        }
        // Not the master's move: keep the learner's move visible while the engine compares both.
        arrows = listOf(Arrow(mv.from, mv.to, BoardColors.arrowBlue))
        setFb(FbKind.Info, FbPart.Spinner(t("lesson.guess.checking", "san" to guessSan)))
        val stepAt = cur
        stepJob = scope.launch {
            val (pts, quality) = try {
                coroutineScope {
                    val mine = async { evalAfter(after, mover == Side.White) }
                    val theirs = async { evalAfter(master.fen, mover == Side.White) }
                    guessPoints(mine.await(), theirs.await())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                0 to GuessQuality.Unknown
            }
            if (cur != stepAt || completed) return@launch
            revealMaster(guessSan, master, minOf(pts, cap), quality, note)
        }
        return false
    }

    private fun revealMaster(guessSan: String, master: Master, pts: Int, quality: GuessQuality, note: String) {
        sfx(if (pts > 0) "correct" else "wrong")
        later(GUESS_REVEAL_MS) {
            announcer()?.announceMove(master.move, Side.of(sideToMoveName(curFen)), mine = false)
            curFen = master.fen
            lastMove = master.from to master.to
            arrows = listOf(Arrow(master.from, master.to, BoardColors.arrowGreen))
            highlights = emptyList()
            recordGuess(guessSan, master, pts, exact = false, quality = quality, note = note)
        }
    }

    private fun recordGuess(guessSan: String, master: Master, pts: Int, exact: Boolean, quality: GuessQuality?, note: String) {
        val tk = task ?: return
        guessScore += pts
        guessN++
        idx++
        hintStage = 0
        guessLog = guessLog + GuessRow(guessLog.size + 1, master.san, if (exact) null else guessSan, pts, exact)
        val ptsLabel = t("lesson.guess.points", "count" to pts)
        val head = if (exact) {
            t("lesson.guess.exact", "san" to master.san, "pts" to ptsLabel)
        } else {
            t("lesson.guess.${quality?.key ?: "miss"}", "san" to guessSan, "master" to master.san, "pts" to ptsLabel)
        }
        val parts = buildList<FbPart> {
            add(FbPart.Rich(head))
            if (note.isNotEmpty()) add(FbPart.Rich(note))
        }
        val kind = if (exact) FbKind.Good else if (pts > 0) FbKind.Info else FbKind.Warn
        if (idx >= tk.solution.size) { finishGuess(parts); return }
        setFb(kind, *parts.toTypedArray())
        later(if (exact) GUESS_REPLY_MS - 400 else GUESS_REPLY_MS) {
            if (completed) return@later
            val mover = Side.of(sideToMoveName(curFen))
            val m = autoReply()
            arrows = emptyList()
            highlights = emptyList()
            badges = emptyList()
            if (m == null || idx >= tk.solution.size) { finishGuess(parts); return@later }
            busy = false
            interactiveSide = Side.of(sideToMoveName(curFen))
            val next = t(if (mover == Side.White) "lesson.guess.whiteReplied" else "lesson.guess.blackReplied", "san" to m.san)
            setFb(kind, *(parts + FbPart.Muted(next)).toTypedArray())
        }
    }

    private fun finishGuess(last: List<FbPart>) {
        val tk = task ?: return
        guessScores[cur] = guessScore to guessMax
        val parts = last + FbPart.Summary(guessScore, guessMax, guessVerdict(guessScore, guessMax)) +
            (if (tk.success.isNotEmpty()) listOf(FbPart.Rich(tk.success)) else emptyList())
        onSolved(*parts.toTypedArray())
    }

    // ------------------------------------------------------------------------------ count

    fun answerCount(n: Int) {
        val tk = task ?: return
        if (solved || completed || n in answered) return
        if (n == tk.answer) {
            correctAnswer = n
            onSolved(FbPart.Rich(tk.success.ifEmpty { t("lesson.wellDone") }), FbPart.Material(step.fen))
        } else {
            answered = answered + n
            wrongFlash(null)
            setFb(FbKind.Bad, FbPart.Rich(t("lesson.count.wrong")))
        }
    }

    // ------------------------------------------------------------------------------ hanging

    private fun syncHanging() {
        highlights = currentMarks() + found.map { Highlight(it, HighlightKind.Good) }
    }

    fun checkHanging() {
        val tk = task ?: return
        if (solved || busy) return
        val want = tk.squares.toSet()
        val picked = selected.toList()
        val wrong = picked.filter { it !in want }
        val right = picked.filter { it in want }
        val missing = want.filter { it !in selected }
        if (wrong.isEmpty() && missing.isEmpty()) {
            highlights = picked.map { Highlight(it, HighlightKind.Good) }
            onSolved()
            return
        }
        found = found + right
        val parts = buildList {
            if (wrong.isNotEmpty()) add(t("lesson.hanging.wrongPicks", "count" to wrong.size))
            if (missing.isNotEmpty()) add(t("lesson.hanging.missing", "count" to missing.size))
        }
        setFb(if (wrong.isNotEmpty()) FbKind.Bad else FbKind.Warn, FbPart.Rich(parts.joinToString(" ")))
        sfx("wrong")
        flashBoard(false)
        highlights = right.map { Highlight(it, HighlightKind.Good) } + wrong.map { Highlight(it, HighlightKind.Bad) }
        busy = true
        later(900) {
            busy = false
            selected = selected - wrong.toSet()
            syncHanging()
        }
    }

    // ------------------------------------------------------------------------------ square taps

    fun handleSquareClick(sq: String) {
        val tk = task ?: return
        if (solved || completed || busy) return
        if (tk.kind == TaskKind.Hanging) {
            val has = Sq.of(sq)?.let { parsePlacement(curFen)[it] } != null
            if (!has && sq !in selected) return
            if (sq in selected) { selected = selected - sq; found = found - sq } else selected = selected + sq
            feedback = null
            syncHanging()
            return
        }
        if (tk.kind != TaskKind.Square) return
        if (squareStarted == 0L) squareStarted = System.nanoTime()
        val target = tk.squares[idx]
        val stepAt = cur
        if (sq == target) {
            idx++
            hintStage = 0
            highlights = listOf(Highlight(sq, HighlightKind.Good))
            later(500) { if (!solved && cur == stepAt) highlights = emptyList() }
            if (idx >= tk.squares.size) {
                val secs = maxOf(0.1, (System.nanoTime() - squareStarted) / 1e9)
                val nf = NumberFormat.getInstance(Locale.forLanguageTag(i18n().language.locale)).apply { maximumFractionDigits = 1 }
                val stats = t("lesson.square.done", "count" to tk.squares.size, "secs" to nf.format(secs))
                squareDone = stats
                onSolved(FbPart.Rich(tk.success.ifEmpty { t("lesson.wellDone") }), FbPart.Muted(stats))
                return
            }
            sfx("correct")
            feedback = null
        } else {
            wrongFlash(sq)
            later(650) { if (!solved && cur == stepAt) highlights = emptyList() }
            setFb(FbKind.Bad, FbPart.Rich(t("lesson.square.wrong", "clicked" to sq, "sq" to target)))
        }
    }

    // ------------------------------------------------------------------------------ choice

    fun optionArrows(i: Int, colorOverride: String? = null): List<Arrow> {
        val opt = task?.options?.getOrNull(i) ?: return emptyList()
        val color = arrowColor(colorOverride ?: OPTION_COLORS[i % OPTION_COLORS.size])
        return opt.arrows.filter { isSquare(it.from) && isSquare(it.to) }.map { Arrow(it.from, it.to, color) }
    }

    private fun allOptionArrows(tk: Task): List<Arrow> = tk.options.indices.flatMap { i ->
        tk.options[i].arrows.filter { isSquare(it.from) && isSquare(it.to) }.map { Arrow(it.from, it.to, arrowColor(OPTION_COLORS[i % OPTION_COLORS.size])) }
    }

    /** Shows only option [i]'s arrows (-1 = all options again). */
    fun previewOption(i: Int) {
        val tk = task ?: return
        if (tk.kind != TaskKind.Choice || solved) return
        preview = i
        arrows = if (i < 0) step.arrows + allOptionArrows(tk) else optionArrows(i)
    }

    fun answerChoice(i: Int) {
        val tk = task ?: return
        if (solved || completed || i in answered) return
        val opt = tk.options[i]
        preview = -1
        if (opt.correct) {
            correctAnswer = i
            arrows = optionArrows(i, "green")
            val parts = buildList<FbPart> {
                if (opt.explain.isNotEmpty()) add(FbPart.Rich(opt.explain))
                if (tk.success.isNotEmpty()) add(FbPart.Rich(tk.success))
            }
            if (parts.isEmpty()) onSolved(FbPart.Rich(t("lesson.wellDone"))) else onSolved(*parts.toTypedArray())
        } else {
            answered = answered + i
            arrows = optionArrows(i, "red")
            wrongFlash(null)
            val parts = buildList<FbPart> {
                if (opt.explain.isNotEmpty()) add(FbPart.Rich(opt.explain))
                add(FbPart.Rich(t("lesson.choice.tryAgain")))
            }
            setFb(FbKind.Bad, *parts.toTypedArray())
        }
    }

    // ------------------------------------------------------------------------------ hints

    fun showHint() {
        val tk = task ?: return
        if (solved || busy) return
        val authored = tk.hint?.takeIf { hintStage == 0 && (idx == 0 || tk.kind != TaskKind.Moves) }
        when (tk.kind) {
            TaskKind.Moves, TaskKind.Guess -> {
                val expected = tk.solution.getOrNull(idx) ?: return
                val from = expected.substring(0, 2)
                val to = expected.substring(2, 4)
                if (hintStage == 0) {
                    hintStage = 1
                    highlights = listOf(Highlight(from, HighlightKind.Hint))
                    val parts = buildList<FbPart> {
                        add(FbPart.Rich(authored ?: t("lesson.hintPiece")))
                        if (tk.kind == TaskKind.Guess) add(FbPart.Muted(t("lesson.guess.hintCost")))
                    }
                    setFb(FbKind.Warn, *parts.toTypedArray())
                } else {
                    hintStage = 2
                    highlights = listOf(Highlight(from, HighlightKind.Hint))
                    arrows = listOf(Arrow(from, to, BoardColors.arrowGreen))
                    setFb(FbKind.Warn, FbPart.Rich(t("lesson.hintArrow")))
                }
            }
            TaskKind.Count -> {
                hintStage = 1
                setFb(FbKind.Warn, FbPart.Rich(authored ?: t("lesson.count.hint")))
            }
            TaskKind.Hanging -> {
                if (hintStage == 0) {
                    hintStage = 1
                    setFb(FbKind.Warn, FbPart.Rich(authored ?: t("lesson.hanging.hint")))
                } else {
                    val missing = tk.squares.firstOrNull { it !in selected } ?: return
                    highlights = currentMarks() + Highlight(missing, HighlightKind.Hint)
                    setFb(FbKind.Warn, FbPart.Rich(t("lesson.hanging.hintSquare")))
                }
            }
            TaskKind.Square -> {
                val target = tk.squares.getOrNull(idx) ?: return
                if (hintStage == 0) {
                    hintStage = 1
                    setFb(FbKind.Warn, FbPart.Rich(authored ?: t("lesson.square.hint", "file" to target[0].toString(), "rank" to target[1].toString())))
                } else {
                    hintStage = 2
                    highlights = listOf(Highlight(target, HighlightKind.Hint))
                    setFb(FbKind.Warn, FbPart.Rich(t("lesson.square.hintShown")))
                }
            }
            TaskKind.Choice -> tk.hint?.let { setFb(FbKind.Warn, FbPart.Rich(it)) }
        }
    }

    // ------------------------------------------------------------------------------ finish

    fun finish() {
        if (completed) return
        completed = true
        clearTimers()
        stepJob?.cancel()
        interactiveSide = null
        rememberLesson(services.local, course.id, lesson.id, 0)
        finishScore = guessScores.values.sumOf { it.first }
        finishMax = guessScores.values.sumOf { it.second }
        saveState = SaveState.Saving
        sfx("gameEnd")
        confettiCount = 48
        confetti++
        keepAliveScope.launch {
            saveState = try {
                services.api.post<ProgressBody, kotlinx.serialization.json.JsonElement>("/api/progress", ProgressBody(course.id, lesson.id, true))
                SaveState.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SaveState.Failed
            }
        }
    }

    fun replay() {
        completed = false
        guessScores.clear()
        enterStep(0)
    }

    fun dispose() {
        clearTimers()
        stepJob?.cancel()
    }
}
