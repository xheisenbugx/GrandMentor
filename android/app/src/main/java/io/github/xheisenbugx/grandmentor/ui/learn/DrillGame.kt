package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import io.github.xheisenbugx.grandmentor.AppServices
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.a11y.Announcer
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Circle
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The timed drill game of web/js/pages/drills.js (mountDrill) as a state holder.

enum class DrillPhase { Intro, Countdown, Play, Over }

/** What the board overlay shows. */
sealed interface DrillOverlay {
    data object None : DrillOverlay
    data object Intro : DrillOverlay
    data class Count(val n: Int) : DrillOverlay
    data object Go : DrillOverlay
    data class Coord(val square: String) : DrillOverlay
    data object Over : DrillOverlay
}

/** A run mistake, kept for the review list (web `addMistake`). */
sealed interface DrillMistake {
    data class Coord(val target: String, val got: String) : DrillMistake
    data class Hanging(val fen: String, val hanging: List<HangingPiece>, val got: String?) : DrillMistake
    data class Material(val fen: String, val got: Int, val answer: Int, val white: Int, val black: Int) : DrillMistake
    data class Checks(val fen: String, val answers: List<CheckAnswer>, val found: List<String>, val missed: List<String>, val wrongs: List<String>) : DrillMistake
    data class Knight(val fen: String, val start: String, val target: String, val path: List<String>, val blocked: List<String>, val hops: Int, val min: Int, val failed: Boolean) : DrillMistake
}

@Immutable
data class DrillResult(val pending: Boolean, val best: Int?, val isBest: Boolean, val previousBest: Int?, val failed: Boolean = false)

@Immutable
data class FloatMsg(val text: String, val bad: Boolean, val seq: Long)

@Stable
class DrillGame(
    val id: String,
    private val services: AppServices,
    private val scope: CoroutineScope,
    private val i18n: () -> I18n,
    private val announcer: () -> Announcer?,
) {
    val meta: DrillMeta = DRILL_META.getValue(id)

    var prefs by mutableStateOf(readDrillPrefs(services.local, id)); private set
    var stats by mutableStateOf<DrillStats?>(null); private set
    var phase by mutableStateOf(DrillPhase.Intro); private set
    var overlay by mutableStateOf<DrillOverlay>(DrillOverlay.Intro); private set
    var loadFailed by mutableStateOf(false); private set

    // board
    var fen by mutableStateOf(EMPTY_FEN); private set
    var orientation by mutableStateOf(Side.White); private set
    var highlights by mutableStateOf<List<Highlight>>(emptyList()); private set
    var arrows by mutableStateOf<List<Arrow>>(emptyList()); private set
    var circles by mutableStateOf<List<Circle>>(emptyList()); private set
    var interactiveSide by mutableStateOf<Side?>(null); private set
    var lastMove by mutableStateOf<Pair<String, String>?>(null); private set
    var boardKey by mutableIntStateOf(0); private set

    // run
    var score by mutableIntStateOf(0); private set
    var correct by mutableIntStateOf(0); private set
    var wrong by mutableIntStateOf(0); private set
    var streak by mutableIntStateOf(0); private set
    var bestStreak by mutableIntStateOf(0); private set
    var scoreBump by mutableIntStateOf(0); private set
    var mistakes by mutableStateOf<List<DrillMistake>>(emptyList()); private set
    var item by mutableStateOf<DrillItem?>(null); private set
    var coordSquare by mutableStateOf<String?>(null); private set
    var options by mutableStateOf<List<String>>(emptyList()); private set // coordinate names
    var answerMarks by mutableStateOf<Map<String, AnswerState>>(emptyMap()); private set
    var found by mutableStateOf<List<String>>(emptyList()); private set // hanging squares / checks UCIs
    var knightHops by mutableIntStateOf(0); private set
    var waiting by mutableStateOf(false); private set
    var remainingMs by mutableLongStateOf(meta.seconds * 1000L); private set
    var floatMsg by mutableStateOf<FloatMsg?>(null); private set
    var shake by mutableIntStateOf(0); private set
    var confetti by mutableIntStateOf(0); private set
    var result by mutableStateOf<DrillResult?>(null); private set
    var activeMistake by mutableIntStateOf(-1); private set
    var typed by mutableStateOf(""); private set

    private var variant = drillVariant(id, prefs)
    private var runVariant = variant
    private var queue = ArrayDeque<DrillItem>()
    private var busy = false
    private var refilling = false
    private var startedAt = 0L
    private var endsAt = 0L
    private var lastSquare: String? = null
    private var checksWrongs = ArrayList<String>()
    private var checksRecorded = false
    private var knightCur = ""
    private var knightFen = ""
    private var knightRoute = ArrayList<String>()
    private var pool: List<DrillItem> = emptyList()
    private var poolVariant: String? = null
    private var poolJob: Deferred<Unit>? = null
    private val timers = ArrayList<Job>()
    private var runJob: Job? = null
    private var floatSeq = 0L
    private var runSeq = 0

    private fun t(key: String, vararg p: Pair<String, Any?>) = i18n().t(key, *p)
    private fun sound(name: String) = services.playSound(name)
    private fun announce(msg: String) = announcer()?.announce(msg, dedupe = false)

    private fun later(ms: Long, fn: () -> Unit) {
        val j = scope.launch {
            delay(ms)
            fn()
        }
        timers.add(j)
        j.invokeOnCompletion { timers.remove(j) }
    }

    fun boot() {
        showSample()
        loadStats()
        preparePool()
    }

    fun dispose() {
        timers.toList().forEach { it.cancel() }
        runJob?.cancel()
    }

    val variantStats: DrillVariantStats? get() = stats?.variants?.firstOrNull { it.id == drillVariant(id, prefs) }

    private fun loadStats() {
        scope.launch {
            stats = try {
                services.api.get<DrillsResponse>("/api/drills").drills.firstOrNull { it.id == id }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun fetchBatch(v: String): List<DrillItem> =
        services.api.get<DrillBatch>("/api/drills/$id/batch?n=$DRILL_BATCH&variant=${encodeSeg(v)}").items

    /** Prefetches a batch for the selected variant (start screen sample + the first questions). */
    private fun preparePool(): Deferred<Unit>? {
        if (!meta.server) return null
        val v = drillVariant(id, prefs)
        if (poolVariant == v && (pool.isNotEmpty() || poolJob?.isActive == true)) return poolJob
        poolVariant = v
        pool = emptyList()
        val job = scope.async {
            try {
                val items = fetchBatch(v)
                if (poolVariant == v) {
                    pool = items
                    if (phase == DrillPhase.Intro) showSample()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (poolVariant == v) poolVariant = null
                throw e
            }
        }
        poolJob = job
        return job
    }

    /** What the board shows on the start screen. */
    private fun showSample() {
        highlights = emptyList(); arrows = emptyList(); circles = emptyList(); lastMove = null
        if (id == "coordinates") { orientation = Side.of(prefs.color); fen = EMPTY_FEN; return }
        val sample = pool.firstOrNull()
        if (sample != null && sample.fen.isNotEmpty()) {
            orientation = if (id == "checks") Side.of(sideToMoveName(sample.fen)) else Side.White
            fen = sample.fen
        } else {
            orientation = Side.White
            fen = io.github.xheisenbugx.grandmentor.chess.START_FEN
        }
    }

    fun updatePrefs(p: DrillPrefs) {
        prefs = p
        saveDrillPrefs(services.local, id, p)
        loadFailed = false
        if (id == "coordinates") { boardKey++; showSample() }
        runCatching { preparePool() }
    }

    fun kbdKind(): String = when {
        id == "material" || (id == "coordinates" && prefs.mode == "name") -> "options"
        id == "checks" -> "moves"
        else -> "squares"
    }

    // ------------------------------------------------------------------------------ run

    fun startRun() {
        if (phase == DrillPhase.Countdown || phase == DrillPhase.Play) return
        runVariant = drillVariant(id, prefs)
        score = 0; correct = 0; wrong = 0; streak = 0; bestStreak = 0; mistakes = emptyList()
        queue = ArrayDeque(); item = null; busy = false; waiting = false; refilling = false
        lastSquare = null; result = null; activeMistake = -1; typed = ""; loadFailed = false
        answerMarks = emptyMap(); options = emptyList(); found = emptyList(); coordSquare = null
        remainingMs = meta.seconds * 1000L
        phase = DrillPhase.Countdown
        interactiveSide = null
        showSample()
        val seq = ++runSeq
        runJob?.cancel()
        runJob = scope.launch {
            val ready = if (meta.server) runCatching { preparePool() }.getOrNull() else null
            for (n in 3 downTo 1) {
                overlay = DrillOverlay.Count(n)
                announce(n.toString())
                sound("move")
                delay(650)
                if (phase != DrillPhase.Countdown || seq != runSeq) return@launch
            }
            val err = ready?.let { runCatching { it.await() }.exceptionOrNull() }
            if (phase != DrillPhase.Countdown || seq != runSeq) return@launch
            if (meta.server) {
                if (err != null || pool.isEmpty()) {
                    phase = DrillPhase.Intro
                    overlay = DrillOverlay.Intro
                    loadFailed = true
                    poolVariant = null
                    return@launch
                }
                queue = ArrayDeque(pool)
                pool = emptyList()
                poolVariant = null
            }
            overlay = DrillOverlay.Go
            later(450) { if (phase == DrillPhase.Play && overlay == DrillOverlay.Go) overlay = DrillOverlay.None }
            sound("notify")
            phase = DrillPhase.Play
            startedAt = System.currentTimeMillis()
            endsAt = startedAt + meta.seconds * 1000L
            nextQuestion()
            refill()
            while (phase == DrillPhase.Play && seq == runSeq) {
                val now = withFrameMillis { System.currentTimeMillis() }
                remainingMs = maxOf(0L, endsAt - now)
                if (now >= endsAt) { endRun(); break }
            }
        }
    }

    /** "End run" (or cancel the countdown). */
    fun endNow() {
        if (phase == DrillPhase.Play) endRun() else if (phase == DrillPhase.Countdown) {
            runSeq++
            runJob?.cancel()
            phase = DrillPhase.Intro
            overlay = DrillOverlay.Intro
            showSample()
        }
    }

    private fun refill() {
        if (refilling || !meta.server || queue.size >= DRILL_REFILL_AT || phase != DrillPhase.Play) return
        refilling = true
        val seq = runSeq
        scope.launch {
            try {
                val items = fetchBatch(runVariant)
                if (seq != runSeq) return@launch
                queue.addAll(items)
                while (queue.size > DRILL_MAX_QUEUE) queue.removeLast()
                if (waiting) { waiting = false; nextQuestion() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // retried on the next question
            } finally {
                refilling = false
            }
        }
    }

    private fun addMistake(m: DrillMistake) {
        if (mistakes.size < DRILL_MAX_MISTAKES) mistakes = mistakes + m
    }

    private fun markCorrect(points: Int = 1, playSound: Boolean = true) {
        score += points
        correct++
        streak++
        bestStreak = maxOf(bestStreak, streak)
        if (playSound) sound("correct")
        scoreBump++
    }

    private fun markWrong() {
        wrong++
        streak = 0
        sound("wrong")
        shake++
    }

    private fun floatText(text: String, bad: Boolean = false) {
        floatMsg = FloatMsg(text, bad, ++floatSeq)
    }

    private fun nextQuestion() {
        if (phase != DrillPhase.Play) return
        busy = false
        typed = ""
        arrows = emptyList(); circles = emptyList(); highlights = emptyList(); answerMarks = emptyMap()
        if (id == "coordinates") { nextCoordinate(); return }
        val it = queue.removeFirstOrNull()
        refill()
        if (it == null) {
            waiting = true
            item = null
            return
        }
        item = it
        found = emptyList()
        when (id) {
            "hanging" -> startHanging(it)
            "material" -> startMaterial(it)
            "checks" -> startChecks(it)
            "knight" -> startKnight(it)
        }
    }

    private fun endRun() {
        if (phase != DrillPhase.Play) return
        if (id == "checks") finishChecksPosition(true)
        val elapsed = minOf(meta.seconds * 1000L, System.currentTimeMillis() - startedAt)
        phase = DrillPhase.Over
        remainingMs = 0
        interactiveSide = null
        highlights = emptyList(); arrows = emptyList(); circles = emptyList()
        overlay = DrillOverlay.Over
        sound("gameEnd")
        val prev = stats?.variants?.firstOrNull { it.id == runVariant }
        result = DrillResult(pending = true, best = prev?.best, isBest = false, previousBest = prev?.best)
        runCatching { preparePool() }
        val seq = runSeq
        val body = DrillScoreBody(runVariant, score, correct, correct + wrong, elapsed)
        val finalScore = score
        keepAliveScope.launch {
            val res = try {
                val r = services.api.post<DrillScoreBody, DrillScoreResult>("/api/drills/$id/score", body)
                DrillResult(false, r.best, r.isBest, r.previousBest).also {
                    stats = stats?.let { s ->
                        s.copy(variants = s.variants.map { v -> if (v.id == runVariant) v.copy(best = r.best, plays = r.plays, recent = (v.recent + finalScore).takeLast(10)) else v })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                DrillResult(false, prev?.best, false, prev?.best, failed = true)
            }
            if (seq != runSeq || phase != DrillPhase.Over) return@launch
            result = res
            if (res.isBest && finalScore > 0) {
                sound("promote")
                confetti++
            }
        }
    }

    /** Back to the start screen with the options (web "Options"). */
    fun changeOptions() {
        runSeq++
        phase = DrillPhase.Intro
        overlay = DrillOverlay.Intro
        result = null
        activeMistake = -1
        boardKey++
        showSample()
    }

    // ------------------------------------------------------------------------------ input

    fun onSquareClick(sq: String) {
        if (phase != DrillPhase.Play || busy) return
        when {
            id == "coordinates" && prefs.mode == "find" -> answerCoordinate(sq)
            id == "hanging" -> tapHanging(sq)
            id == "knight" -> tapKnight(sq)
        }
    }

    fun onBoardMove(mv: MoveInfo) {
        if (phase != DrillPhase.Play || id != "checks") return
        tryChecksMove(mv.from, mv.to, mv.san)
    }

    /** Hardware keyboard (web `onKey`): squares, moves, 1–4, Enter. True when handled. */
    fun onKey(ch: Char?, enter: Boolean, escape: Boolean, backspace: Boolean): Boolean {
        if (phase == DrillPhase.Intro || phase == DrillPhase.Over) {
            if (enter || ch == ' ') { startRun(); return true }
            return false
        }
        if (phase != DrillPhase.Play) return false
        if (escape) { typed = ""; return true }
        val optionsMode = kbdKind() == "options"
        if (optionsMode) {
            val n = ch?.digitToIntOrNull() ?: return false
            if (n !in 1..4) return false
            if (id == "material") item?.options?.getOrNull(n - 1)?.let { answerMaterial(it) }
            else options.getOrNull(n - 1)?.let { answerCoordinate(it) }
            return true
        }
        if (id == "checks" && (enter || ((ch == 'n' || ch == 'N') && typed.isEmpty()))) { skipChecks(); return true }
        val lower = ch?.lowercaseChar()
        if (lower != null && lower in FILES) {
            typed = (if (typed.length % 2 == 0) typed else typed.dropLast(1)) + lower
            return true
        }
        if (ch != null && ch in '1'..'8' && typed.length % 2 == 1) {
            typed += ch
            val sq = typed.takeLast(2)
            if (id == "checks") {
                if (typed.length >= 4) {
                    val from = typed.take(2)
                    typed = ""
                    highlights = emptyList()
                    tryChecksMove(from, sq, null)
                } else {
                    highlights = listOf(Highlight(sq, HighlightKind.Selected))
                }
            } else {
                typed = ""
                onSquareClick(sq)
            }
            return true
        }
        if (backspace && typed.isNotEmpty()) { typed = typed.dropLast(1); if (typed.isEmpty() && id == "checks") highlights = emptyList(); return true }
        return false
    }

    // ------------------------------------------------------------------------------ coordinates

    private fun nextCoordinate() {
        val sq = randomSquare(lastSquare)
        lastSquare = sq
        coordSquare = sq
        if (prefs.mode == "find") {
            overlay = DrillOverlay.Coord(sq)
            announce(t("drills.coordinates.findSpoken", "square" to sq))
        } else {
            overlay = DrillOverlay.None
            highlights = listOf(Highlight(sq, HighlightKind.Target))
            circles = listOf(Circle(sq, BoardColors.arrowBlue))
            options = squareOptions(sq)
            announce(t("drills.coordinates.nameSpoken"))
        }
    }

    fun answerCoordinate(sq: String) {
        if (busy || phase != DrillPhase.Play) return
        val target = coordSquare ?: return
        if (sq == target) {
            markCorrect(1)
            highlights = listOf(Highlight(sq, HighlightKind.Good))
            answerMarks = mapOf(sq to AnswerState.Right)
            busy = true
            later(if (prefs.mode == "find") 140 else 260) { if (phase == DrillPhase.Play) nextQuestion() }
        } else {
            markWrong()
            addMistake(DrillMistake.Coord(target, sq))
            highlights = listOf(Highlight(sq, HighlightKind.Bad), Highlight(target, HighlightKind.Good))
            answerMarks = mapOf(sq to AnswerState.Wrong, target to AnswerState.Right)
            busy = true
            later(650) { if (phase == DrillPhase.Play) nextQuestion() }
        }
    }

    // ------------------------------------------------------------------------------ hanging

    private fun startHanging(it: DrillItem) {
        orientation = Side.White
        fen = it.fen
        lastMove = null
        announce(t("drills.hanging.spoken", "count" to it.hanging.size))
    }

    private fun tapHanging(sq: String) {
        val it = item ?: return
        if (sq in found) return
        val hit = it.hanging.firstOrNull { p -> p.square == sq }
        if (hit != null) {
            found = found + sq
            markCorrect(1)
            highlights = found.map { s -> Highlight(s, HighlightKind.Good) }
            if (found.size == it.hanging.size) {
                floatText(t("drills.nice"))
                busy = true
                later(450) { if (phase == DrillPhase.Play) nextQuestion() }
            }
            return
        }
        if (fenGrid(it.fen)[sqIndex(sq)] == null) return // only pieces count as answers
        markWrong()
        addMistake(DrillMistake.Hanging(it.fen, it.hanging, sq))
        highlights = it.hanging.map { p -> Highlight(p.square, if (p.square in found) HighlightKind.Good else HighlightKind.Hint) } + Highlight(sq, HighlightKind.Bad)
        busy = true
        later(1100) { if (phase == DrillPhase.Play) nextQuestion() }
    }

    // ------------------------------------------------------------------------------ material

    private fun startMaterial(it: DrillItem) {
        orientation = Side.White
        fen = it.fen
        lastMove = null
        announce(t("drills.material.prompt"))
    }

    fun answerMaterial(d: Int) {
        if (busy || phase != DrillPhase.Play) return
        val it = item ?: return
        busy = true
        if (d == it.diff) {
            markCorrect(1)
            answerMarks = mapOf(d.toString() to AnswerState.Right)
            later(280) { if (phase == DrillPhase.Play) nextQuestion() }
        } else {
            markWrong()
            answerMarks = mapOf(d.toString() to AnswerState.Wrong, it.diff.toString() to AnswerState.Right)
            addMistake(DrillMistake.Material(it.fen, d, it.diff, it.white, it.black))
            later(900) { if (phase == DrillPhase.Play) nextQuestion() }
        }
    }

    // ------------------------------------------------------------------------------ checks

    private fun startChecks(it: DrillItem) {
        checksWrongs = ArrayList()
        checksRecorded = false
        val side = Side.of(sideToMoveName(it.fen))
        orientation = side
        fen = it.fen
        lastMove = null
        interactiveSide = side
        announce(t("drills.checks.spoken.$runVariant", "side" to t(if (side == Side.White) "common.whiteLower" else "common.blackLower")))
    }

    private fun tryChecksMove(from: String, to: String, san: String?) {
        if (busy || phase != DrillPhase.Play) return
        val it = item ?: return
        val ans = it.answers.firstOrNull { a -> a.uci.take(4) == from + to }
        if (ans != null) {
            if (ans.uci in found) { sound("illegal"); return }
            found = found + ans.uci
            markCorrect(1)
            arrows = found.map { u -> Arrow(u.take(2), u.substring(2, 4), BoardColors.arrowGreen) }
            if (found.size == it.answers.size) {
                score += 1 // completeness bonus
                scoreBump++
                floatText(t("drills.checks.complete"))
                finishChecksPosition(true)
                busy = true
                interactiveSide = null
                later(600) { if (phase == DrillPhase.Play) nextQuestion() }
            }
            return
        }
        // Typed moves must at least be legal to count.
        val label = san ?: chessAt(it.fen)?.legal?.firstOrNull { m -> m.from == from && m.to == to }?.san
        if (label == null) { sound("illegal"); return }
        checksWrongs.add(label)
        markWrong()
        highlights = listOf(Highlight(to, HighlightKind.Bad))
        later(500) { if (phase == DrillPhase.Play && item == it) highlights = emptyList() }
    }

    private fun finishChecksPosition(complete: Boolean) {
        val it = item ?: return
        if (checksRecorded) return
        checksRecorded = true
        val missed = if (complete) emptyList() else it.answers.filter { a -> a.uci !in found }.map { a -> a.san }
        if (missed.isNotEmpty() || checksWrongs.isNotEmpty()) {
            addMistake(DrillMistake.Checks(it.fen, it.answers, found.toList(), missed, checksWrongs.toList()))
        }
    }

    fun skipChecks() {
        if (busy || phase != DrillPhase.Play) return
        val it = item ?: return
        val missing = it.answers.filter { a -> a.uci !in found }
        if (missing.isNotEmpty()) {
            wrong++
            streak = 0
            sound("wrong")
            arrows = it.answers.map { a -> Arrow(a.uci.take(2), a.uci.substring(2, 4), if (a.uci in found) BoardColors.arrowGreen else BoardColors.arrowYellow) }
            floatText(t("drills.checks.missed", "count" to missing.size), bad = true)
        }
        finishChecksPosition(false)
        interactiveSide = null
        busy = true
        later(if (missing.isNotEmpty()) 1200 else 200) { if (phase == DrillPhase.Play) nextQuestion() }
    }

    // ------------------------------------------------------------------------------ knight

    private fun startKnight(it: DrillItem) {
        knightCur = it.start
        knightHops = 0
        knightFen = it.fen
        knightRoute = ArrayList()
        orientation = Side.White
        fen = it.fen
        lastMove = null
        paintKnight()
        announce(t("drills.knight.spoken", "from" to it.start, "to" to it.target, "count" to it.minMoves))
    }

    private fun paintKnight() {
        val it = item ?: return
        highlights = it.blocked.map { s -> Highlight(s, HighlightKind.Bad) } + Highlight(it.target, HighlightKind.Target)
        circles = listOf(Circle(it.target, BoardColors.arrowGreen))
        val hops = listOf(it.start) + knightRoute
        arrows = hops.drop(1).mapIndexed { i, to -> Arrow(hops[i], to, BoardColors.arrowBlue) }
    }

    private fun tapKnight(sq: String) {
        val it = item ?: return
        if (sq == knightCur) return
        if (!isKnightHop(knightCur, sq) || sq in it.blocked) {
            markWrong()
            highlights = it.blocked.map { s -> Highlight(s, HighlightKind.Bad) } + Highlight(it.target, HighlightKind.Target) + Highlight(sq, HighlightKind.Bad)
            later(350) { if (phase == DrillPhase.Play && item == it) paintKnight() }
            if (sq in it.blocked) floatText(t("drills.knight.blocked"), bad = true)
            return
        }
        knightFen = moveKnight(knightFen, knightCur, sq)
        knightCur = sq
        knightHops++
        knightRoute.add(sq)
        fen = knightFen
        sound("move")
        paintKnight()
        if (sq == it.target) {
            val perfect = knightHops == it.minMoves
            markCorrect(if (perfect) 2 else 1)
            floatText(if (perfect) t("drills.knight.perfect") else t("drills.knight.reached"))
            if (!perfect) addMistake(DrillMistake.Knight(it.fen, it.start, it.target, it.path, it.blocked, knightHops, it.minMoves, false))
            busy = true
            later(500) { if (phase == DrillPhase.Play) nextQuestion() }
            return
        }
        if (knightHops >= it.minMoves + 3) {
            markWrong()
            addMistake(DrillMistake.Knight(it.fen, it.start, it.target, it.path, it.blocked, knightHops, it.minMoves, true))
            fen = it.fen
            val hops = listOf(it.start) + it.path
            arrows = hops.drop(1).mapIndexed { i, to -> Arrow(hops[i], to, BoardColors.arrowYellow) }
            floatText(t("drills.knight.tooLong"), bad = true)
            busy = true
            later(1300) { if (phase == DrillPhase.Play) nextQuestion() }
        }
    }

    // ------------------------------------------------------------------------------ review

    fun mistakeTitle(m: DrillMistake): String = when (m) {
        is DrillMistake.Coord -> t("drills.review.coord", "target" to m.target, "got" to m.got)
        is DrillMistake.Hanging -> if (m.got != null) t("drills.review.hangingWrong", "got" to m.got) else t("drills.review.hangingSkipped")
        is DrillMistake.Material -> t("drills.review.material", "got" to diffLabel(m.got), "answer" to diffLabel(m.answer))
        is DrillMistake.Checks -> t("drills.review.${if (runVariant == "captures") "captures" else "checks"}", "missed" to m.missed.size, "wrong" to m.wrongs.size)
        is DrillMistake.Knight -> if (m.failed) t("drills.review.knightFailed", "min" to m.min) else t("drills.review.knight", "hops" to m.hops, "min" to m.min)
    }

    fun mistakeSub(m: DrillMistake): String = when (m) {
        is DrillMistake.Coord -> t("drills.review.coordSub")
        is DrillMistake.Hanging -> t("drills.review.hangingSub", "list" to m.hanging.joinToString(", ") { "${pieceName(it.piece)} ${it.square}" })
        is DrillMistake.Material -> t("drills.review.materialSub", "white" to m.white, "black" to m.black)
        is DrillMistake.Checks -> if (m.missed.isNotEmpty()) t("drills.review.missedList", "list" to m.missed.joinToString(", ")) else t("drills.review.wrongList", "list" to m.wrongs.joinToString(", "))
        is DrillMistake.Knight -> t("drills.review.knightSub", "route" to (listOf(m.start) + m.path).joinToString(" → "))
    }

    fun diffLabel(d: Int): String = diffLabelKey(d).let { (k, n) -> t(k, "n" to n) }

    private fun pieceName(code: String): String {
        val role = code.drop(1).lowercase()
        return t("drills.pieces.${if (role in listOf("p", "n", "b", "r", "q", "k")) role else "p"}")
    }

    fun showMistake(i: Int) {
        if (phase != DrillPhase.Over) return
        val m = mistakes.getOrNull(i) ?: return
        activeMistake = i
        overlay = DrillOverlay.None
        arrows = emptyList(); circles = emptyList(); lastMove = null
        when (m) {
            is DrillMistake.Coord -> {
                fen = EMPTY_FEN
                highlights = listOf(Highlight(m.target, HighlightKind.Good)) + (if (m.got != m.target) listOf(Highlight(m.got, HighlightKind.Bad)) else emptyList())
            }
            is DrillMistake.Hanging -> {
                orientation = Side.White
                fen = m.fen
                highlights = m.hanging.map { Highlight(it.square, HighlightKind.Good) } + listOfNotNull(m.got?.let { Highlight(it, HighlightKind.Bad) })
            }
            is DrillMistake.Material -> {
                orientation = Side.White
                fen = m.fen
                highlights = emptyList()
            }
            is DrillMistake.Checks -> {
                orientation = Side.of(sideToMoveName(m.fen))
                fen = m.fen
                highlights = emptyList()
                arrows = m.answers.map { a -> Arrow(a.uci.take(2), a.uci.substring(2, 4), if (a.uci in m.found) BoardColors.arrowGreen else BoardColors.arrowYellow) }
            }
            is DrillMistake.Knight -> {
                orientation = Side.White
                fen = m.fen
                highlights = m.blocked.map { Highlight(it, HighlightKind.Bad) } + Highlight(m.target, HighlightKind.Target)
                val hops = listOf(m.start) + m.path
                arrows = hops.drop(1).mapIndexed { j, to -> Arrow(hops[j], to, BoardColors.arrowGreen) }
            }
        }
        announce(mistakeTitle(m))
    }

    /** The result headline key (web `cheerKey`). */
    fun cheer(): String = cheerKey(correct, wrong, score, result?.best)
}
