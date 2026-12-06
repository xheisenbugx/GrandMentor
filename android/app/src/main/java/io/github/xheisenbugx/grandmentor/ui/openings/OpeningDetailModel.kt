package io.github.xheisenbugx.grandmentor.ui.openings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Badge
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Learn (play through the main line), Explore (book moves) and Train (from memory). */
enum class OpeningMode { Learn, Explore, Train }

/** One run of Train mode. `results` per user move: true = right first time. */
data class TrainRun(
    val ply: Int = 0,
    val fen: String = START_FEN,
    val results: List<Boolean> = emptyList(),
    val misses: Int = 0,
    val userPlies: List<Int> = emptyList(),
    val busy: Boolean = false,
    val done: Boolean = false,
)

/** The finished run (web `trainFinish`). */
data class TrainSummary(val perfect: Boolean, val pct: Int, val ok: Int, val total: Int, val record: TrainRecord)

/** Text the page shows, as translation keys + params (so the model stays UI-free and testable). */
data class Msg(val kind: FeedbackKind, val key: String, val params: Map<String, Any?> = emptyMap(), val seq: Long = nextSeq()) {
    companion object {
        private var counter = 0L
        private fun nextSeq(): Long = synchronized(this) { ++counter }
    }
}

/**
 * State and behaviour of the opening detail page (web `mountDetail`). The page renders from the
 * observable fields; board moves and buttons call the methods. Timers run in [scope].
 */
@Stable
class OpeningDetailModel(
    val opening: Opening,
    val main: Line,
    private val deps: LearnDeps,
    private val scope: CoroutineScope,
    private val lang: () -> String,
    /** A move landed (announce it). `mine` = the user's own move. */
    private val onMoveLanded: (MoveInfo, Side, Boolean) -> Unit = { _, _, _ -> },
    private val fx: BoardFx? = null,
) {
    val userSide: Side = opening.userSide
    private val memory = TrainMemory(deps.local)

    var mode by mutableStateOf(OpeningMode.Learn)
        private set
    var line by mutableStateOf(main)
        private set
    var ply by mutableIntStateOf(main.size)
        private set
    var playing by mutableStateOf(false)
        private set
    var orientation by mutableStateOf(userSide)
    var train by mutableStateOf<TrainRun?>(null)
        private set
    var summary by mutableStateOf<TrainSummary?>(null)
        private set
    var feedback by mutableStateOf<Msg?>(null)
        private set
    var record by mutableStateOf(memory.get(opening.id))
        private set

    /** Book data for the shown position: [lookupLoading] while it loads, null = out of book. */
    var lookup by mutableStateOf<OpeningMatch?>(null)
        private set
    var lookupLoading by mutableStateOf(true)
        private set

    var arrows by mutableStateOf<List<Arrow>>(emptyList())
        private set
    var highlights by mutableStateOf<List<Highlight>>(emptyList())
        private set
    var badges by mutableStateOf<List<Badge>>(emptyList())
        private set
    /** Whether the next position change plays the landing sound (forward steps only). */
    var sound by mutableStateOf(false)
        private set

    private val timers = ArrayList<Job>()
    private var lookupJob: Job? = null
    private var lookupToken = 0

    // ------------------------------------------------------------------ derived
    val fen: String get() = if (mode == OpeningMode.Train) train?.fen ?: START_FEN else line.fens.getOrElse(ply) { START_FEN }

    val lastMove: Pair<String, String>?
        get() = if (mode == OpeningMode.Train) trainLast else line.ucis.getOrNull(ply - 1)?.let { it.substring(0, 2) to it.substring(2, 4) }
    private var trainLast by mutableStateOf<Pair<String, String>?>(null)

    /** Who may move on the board now (null = nobody). */
    val movable: Boolean
        get() = when (mode) {
            OpeningMode.Train -> train?.let { !it.busy && !it.done && sideToMove(it.fen) == userSide && it.userPlies.isNotEmpty() } ?: false
            else -> true
        }

    val canBack: Boolean get() = mode != OpeningMode.Train && ply > 0
    val canForward: Boolean get() = mode != OpeningMode.Train && ply < line.size
    val canPlay: Boolean get() = mode == OpeningMode.Learn

    // ------------------------------------------------------------------ links
    fun analysisHref(): String = "#/analysis?fen=" + java.net.URLEncoder.encode(fen, "UTF-8").replace("+", "%20")

    /** Main line by default; in Explore, the explored line up to the cursor when it differs. */
    fun practiceUrl(): String {
        val color = if (userSide == Side.Black) "b" else "w"
        if (mode == OpeningMode.Explore && ply > 0) {
            val ucis = line.ucis.take(ply)
            val onMain = ucis.size <= main.size && ucis.indices.all { ucis[it] == main.ucis[it] }
            if (!onMain) return practiceHref(line = ucis, color = color)
        }
        return practiceHref(opening = opening.id, color = color)
    }

    /** What "Add to my repertoire" adds: the main line, or in Explore the line up to the cursor. */
    fun repertoirePick(): Triple<List<String>, List<String>, String> =
        if (mode == OpeningMode.Explore && ply > 0) Triple(line.ucis.take(ply), line.sans.take(ply), "") else Triple(main.ucis, main.sans, opening.name)

    // ------------------------------------------------------------------ timers
    private fun later(ms: Long, block: () -> Unit) {
        timers.removeAll { !it.isActive }
        timers += scope.launch {
            delay(ms)
            block()
        }
    }

    private fun clearTimers() {
        timers.forEach { it.cancel() }
        timers.clear()
    }

    fun dispose() {
        clearTimers()
        lookupJob?.cancel()
    }

    // ------------------------------------------------------------------ modes
    fun start(initial: String?) {
        when (initial) {
            "train" -> changeMode(OpeningMode.Train)
            "explore" -> changeMode(OpeningMode.Explore)
            else -> refreshLookup()
        }
    }

    fun changeMode(m: OpeningMode) {
        if (m == mode && m != OpeningMode.Train) return
        stopPlay()
        clearTimers()
        train = null
        summary = null
        feedback = null
        mode = m
        arrows = emptyList(); highlights = emptyList(); badges = emptyList()
        when (m) {
            OpeningMode.Learn -> {
                line = main
                setPly(minOf(ply, line.size), force = true)
            }
            OpeningMode.Explore -> {
                // Explore starts from wherever the cursor is on the current line.
                line = line.take(ply)
                setPly(ply, force = true)
            }
            OpeningMode.Train -> startTrain()
        }
    }

    // ------------------------------------------------------------------ navigation
    fun setPly(p: Int, force: Boolean = false) {
        if (mode == OpeningMode.Train) return
        val np = p.coerceIn(0, line.size)
        if (np == ply && !force) return
        val forward = np == ply + 1
        ply = np
        sound = forward
        arrows = emptyList()
        if (forward) landed(line.fens[np - 1], line.ucis[np - 1], mine = false)
        refreshLookup()
    }

    fun first() { stopPlay(); setPly(0) }
    fun prev() { stopPlay(); setPly(ply - 1) }
    fun next() { stopPlay(); setPly(ply + 1) }
    fun last() { stopPlay(); setPly(line.size) }
    fun flip() { orientation = orientation.other }

    fun togglePlay() {
        if (mode != OpeningMode.Learn) return
        if (playing) { stopPlay(); return }
        playing = true
        if (ply >= line.size) setPly(0)
        later(450) { tick() }
    }

    private fun tick() {
        if (!playing || mode != OpeningMode.Learn) return
        if (ply >= line.size) { stopPlay(); return }
        setPly(ply + 1)
        if (ply >= line.size) stopPlay() else later(800) { tick() }
    }

    fun stopPlay() {
        if (!playing) return
        playing = false
        clearTimers()
    }

    fun backToMain() {
        line = main
        setPly(main.size, force = true)
    }

    // ------------------------------------------------------------------ board moves
    /** A move on the board. Returns false when the page rejects it (the piece goes back). */
    fun onBoardMove(mv: MoveInfo): Boolean {
        if (mode == OpeningMode.Train) return onTrainMove(mv)
        stopPlay()
        val before = fen
        val after = Game.of(before, emptyList(), deps.rules)?.play(mv.uci)?.fen ?: return false
        // Following the existing line? Just advance.
        if (ply < line.size && isSameMove(deps.rules, line.fens[ply], line.ucis[ply], after)) {
            ply++
            sound = true
            onMoveLanded(mv, sideToMove(before), true)
            refreshLookup()
            return true
        }
        // Otherwise branch: switch to Explore with the new move appended.
        if (mode == OpeningMode.Learn) mode = OpeningMode.Explore
        line = line.branch(ply, mv.uci, mv.san, after)
        ply = line.size
        sound = true
        arrows = emptyList()
        onMoveLanded(mv, sideToMove(before), true)
        refreshLookup()
        return true
    }

    /** Clicking a book move in the explorer. */
    fun playBookMove(uci: String) {
        val before = line.fens[ply]
        val g = Game.of(before, emptyList(), deps.rules) ?: return
        val mv = g.findLegal(uci) ?: return
        val after = g.play(mv.uci)?.fen ?: return
        stopPlay()
        if (mode == OpeningMode.Learn) mode = OpeningMode.Explore
        line = line.branch(ply, mv.uci, mv.san, after)
        ply = line.size
        sound = true
        arrows = emptyList()
        onMoveLanded(mv, sideToMove(before), false)
        refreshLookup()
    }

    /** The explorer's "hover" preview: an arrow for a book move while it is pressed. */
    fun previewArrow(uci: String?) {
        arrows = if (uci == null || uci.length < 4) emptyList() else listOf(Arrow(uci.substring(0, 2), uci.substring(2, 4), BoardColors.arrowBlue))
    }

    private fun landed(fenBefore: String, uci: String, mine: Boolean) {
        val mv = Game.of(fenBefore, emptyList(), deps.rules)?.findLegal(uci) ?: return
        onMoveLanded(mv, sideToMove(fenBefore), mine)
    }

    // ------------------------------------------------------------------ lookup
    fun refreshLookup() {
        val f = fen
        val token = ++lookupToken
        val key = "${lang()}|${fenKey(f)}"
        OpeningBook.cached(key)?.let {
            lookup = it.getOrNull()
            lookupLoading = false
            return
        }
        lookupLoading = true
        lookupJob?.cancel()
        lookupJob = scope.launch {
            val v = runCatching { OpeningBook.lookup(deps.api, deps.rules, f, lang()) }.getOrNull()
            if (token != lookupToken) return@launch
            lookup = v
            lookupLoading = false
        }
    }

    // ------------------------------------------------------------------ train
    fun startTrain() {
        clearTimers()
        summary = null
        val plies = userPlies(main, userSide)
        train = TrainRun(fen = main.fens[0], userPlies = plies)
        trainLast = null
        orientation = userSide
        arrows = emptyList(); highlights = emptyList(); badges = emptyList()
        feedback = null
        record = memory.get(opening.id)
        refreshLookup()
        if (plies.isEmpty()) {
            feedback = Msg(FeedbackKind.Info, "openings.train.noMoves")
            return
        }
        trainAdvance()
    }

    private fun trainAdvance() {
        val tr = train ?: return
        if (tr.done) return
        if (tr.ply >= main.size) { trainFinish(); return }
        if (sideToMove(tr.fen) == userSide) {
            train = tr.copy(busy = false)
            if (tr.results.isEmpty() && tr.ply == 0) feedback = Msg(FeedbackKind.Info, "openings.train.yourMove")
            return
        }
        train = tr.copy(busy = true)
        later(if (tr.ply == 0) 600 else 450) {
            val cur = train ?: return@later
            if (cur.done) return@later
            val g = Game.of(cur.fen, emptyList(), deps.rules)
            val mv = g?.findLegal(main.ucis[cur.ply])
            val after = mv?.let { g.play(it.uci)?.fen }
            if (mv == null || after == null) { trainFinish(); return@later }
            val nextPly = cur.ply + 1
            train = cur.copy(fen = after, ply = nextPly)
            trainLast = mv.from to mv.to
            sound = true
            highlights = emptyList(); badges = emptyList()
            onMoveLanded(mv, sideToMove(cur.fen), false)
            refreshLookup()
            if (nextPly < main.size) feedback = Msg(FeedbackKind.Info, "openings.train.opponentPlayed", mapOf("san" to mv.san))
            trainAdvance()
        }
    }

    private fun onTrainMove(mv: MoveInfo): Boolean {
        val tr = train ?: return false
        if (tr.busy || tr.done) return false
        val expected = main.ucis[tr.ply]
        val after = Game.of(tr.fen, emptyList(), deps.rules)?.play(mv.uci)?.fen ?: return false
        if (isSameMove(deps.rules, tr.fen, expected, after)) {
            train = tr.copy(results = tr.results + (tr.misses == 0), misses = 0, fen = after, ply = tr.ply + 1)
            trainLast = mv.from to mv.to
            sound = true
            arrows = emptyList()
            highlights = listOf(Highlight(mv.to, HighlightKind.Good))
            badges = listOf(Badge(mv.to, "book"))
            deps.sound("correct")
            feedback = Msg(FeedbackKind.Good, "openings.train.correct", mapOf("san" to mv.san))
            onMoveLanded(mv, sideToMove(tr.fen), true)
            refreshLookup()
            trainAdvance()
            return true
        }
        val misses = tr.misses + 1
        train = tr.copy(misses = misses)
        deps.sound("wrong")
        fx?.shake()
        fx?.flash(BoardColors.bad)
        highlights = listOf(Highlight(mv.to, HighlightKind.Bad))
        val bookSan = main.sans[tr.ply]
        if (misses >= 2) {
            arrows = listOf(Arrow(expected.substring(0, 2), expected.substring(2, 4), BoardColors.arrowGreen))
            feedback = Msg(FeedbackKind.Bad, "openings.train.wrongShow", mapOf("san" to bookSan))
        } else {
            feedback = Msg(FeedbackKind.Bad, "openings.train.wrong")
        }
        return false
    }

    fun trainHint() {
        val tr = train ?: return
        if (tr.done || tr.busy) return
        val expected = main.ucis.getOrNull(tr.ply) ?: return
        train = tr.copy(misses = maxOf(tr.misses, 1))
        arrows = listOf(Arrow(expected.substring(0, 2), expected.substring(2, 4), BoardColors.arrowGreen))
        feedback = Msg(FeedbackKind.Warn, "openings.train.hint", mapOf("san" to main.sans[tr.ply]))
    }

    private fun trainFinish() {
        val tr = train ?: return
        if (tr.done) return
        train = tr.copy(done = true, busy = false)
        val total = tr.results.size
        val ok = tr.results.count { it }
        val pct = if (total > 0) Math.round(ok * 100.0 / total).toInt() else 100
        val perfect = ok == total
        val rec = memory.save(opening.id, perfect, pct, deps.now())
        record = rec
        summary = TrainSummary(perfect, pct, ok, total, rec)
        feedback = null
        if (perfect) {
            fx?.confetti()
            deps.sound("gameEnd")
        }
    }

    /** "Explore from here" after a run: the full main line in Explore. */
    fun exploreFromEnd() {
        line = main
        ply = main.size
        changeMode(OpeningMode.Explore)
    }
}
