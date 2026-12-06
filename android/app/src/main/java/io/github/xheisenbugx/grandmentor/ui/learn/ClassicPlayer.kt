package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.AppServices
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

/** A classic game replayed once: SAN, FEN and the move per ply (index 0 = start). */
class ClassicLine(val sans: List<String>, val fens: List<String>, val moves: List<MoveInfo>) {
    val n: Int get() = sans.size

    companion object {
        /** Replays [ucis] from the start, stopping at the first illegal move (web loop). */
        fun of(ucis: List<String>): ClassicLine {
            var g = Game.of(START_FEN) ?: return ClassicLine(emptyList(), listOf(START_FEN), emptyList())
            val fens = arrayListOf(g.fen)
            val sans = ArrayList<String>()
            val moves = ArrayList<MoveInfo>()
            for (u in ucis) {
                val (ng, mv) = applyUci(g, u) ?: break
                g = ng
                sans.add(mv.san)
                moves.add(mv)
                fens.add(g.fen)
            }
            return ClassicLine(sans, fens, moves)
        }
    }
}

/** The open "pause and think" question (web `activeQ`). */
data class ClassicQ(
    val q: ClassicQuestion,
    val tries: Int = 0,
    val revealed: Boolean = false,
    val done: Boolean = false,
    val resumePlay: Boolean = false,
    val feedback: Pair<FbKind, String>? = null,
    val hintShown: Boolean = false,
)

/** A key-moment / question chip (web `renderChips`). */
data class ClassicChip(val ply: Int, val label: String, val question: ClassicQuestion?)

/**
 * The narrated classic-game player (web `pages/classics.js` mountPlayer): stepping, auto-play
 * with note-length pauses, "pause and think" questions, the optional eval bar, and progress
 * saving (debounced ply, completion, first answers).
 */
@Stable
class ClassicPlayer(
    val game: Classic,
    val line: ClassicLine,
    private val services: AppServices,
    private val scope: CoroutineScope,
    private val i18n: () -> I18n,
    private val toaster: () -> Toaster,
    private val notation: () -> String,
) {
    val n = line.n
    private val notes: Map<Int, ClassicAnnotation> = game.annotations.filter { it.ply <= n }.associateBy { it.ply }
    val questions: Map<Int, ClassicQuestion> = game.questions.filter { it.ply in 1..n }.associateBy { it.ply }
    private val progress0 = game.progress
    val firstAnswers = mutableStateMapOf<Int, Boolean>().apply { progress0?.answers?.forEach { put(it.ply, it.correct) } }
    private var completedBefore = progress0?.completed == true
    private val resolved = mutableStateMapOf<Int, Boolean>()

    var speed by mutableStateOf("normal")
        private set
    var evalOn by mutableStateOf(false)
        private set
    var orientation by mutableStateOf(if (game.orientation == "black") Side.Black else Side.White)
        private set

    var cur by mutableIntStateOf(0)
        private set
    var playing by mutableStateOf(false)
        private set
    var activeQ by mutableStateOf<ClassicQ?>(null)
        private set
    /** The board may briefly show the learner's alternative move before the game move. */
    var boardFen by mutableStateOf(START_FEN)
        private set
    var boardLast by mutableStateOf<MoveInfo?>(null)
        private set
    var score by mutableStateOf<Score?>(null)
        private set
    var nextGameId by mutableStateOf<String?>(null)
        private set

    private var playJob: Job? = null
    private var saveJob: Job? = null
    private var evalJob: Job? = null
    private var altJob: Job? = null
    private var engine: EngineSession? = null
    private var engineCollector: Job? = null
    private var evalFen: String? = null
    private var disposed = false

    init {
        val (sp, ev) = readClassicPrefs(services.local)
        speed = sp
        evalOn = ev
    }

    // ------------------------------------------------------------------ derived

    val blocked: Boolean get() = activeQ?.done == false
    val fen: String get() = line.fens[cur]
    val exactNote: ClassicAnnotation? get() = if (activeQ != null) null else notes[cur]
    val note: ClassicAnnotation? get() = exactNote ?: (cur downTo 0).firstNotNullOfOrNull { notes[it] }
    val resumePly: Int get() = if (progress0 != null && !progress0.completed) minOf(n, progress0.lastPly) else 0
    val interactiveSide: Side? get() = activeQ?.takeIf { !it.done }?.let { sideToMove(line.fens[it.q.ply - 1]) }

    fun san(ply: Int): String = io.github.xheisenbugx.grandmentor.ui.game.formatSan(line.sans.getOrElse(ply - 1) { "" }, notation())
    fun moveLabel(ply: Int): String = classicMoveLabel(ply, san(ply))

    val arrows: List<Arrow>
        get() = exactNote?.arrows.orEmpty()
            .filter { isSquare(it.from) && isSquare(it.to) }
            .map { Arrow(it.from, it.to, arrowColor(it.color.takeIf { c -> c in ARROW_KEYS } ?: "green")) }
    val highlights: List<Highlight>
        get() = exactNote?.highlights.orEmpty().filter { isSquare(it) }.map { Highlight(it, HighlightKind.Hint) }

    val chips: List<ClassicChip>
        get() {
            val items = ArrayList<ClassicChip>()
            for (a in game.annotations) if (!a.label.isNullOrEmpty() && a.ply <= n) items.add(ClassicChip(a.ply, a.label, null))
            for (q in questions.values) items.add(ClassicChip(q.ply - 1, i18n().t("classics.player.pauseChip"), q))
            return items.sortedWith(compareBy<ClassicChip> { it.ply }.thenBy { if (it.question != null) 1 else 0 })
        }

    fun isAnswered(q: ClassicQuestion) = resolved.containsKey(q.ply) || firstAnswers.containsKey(q.ply)
    fun chipActive(c: ClassicChip): Boolean {
        val a = activeQ
        return if (c.question != null) a != null && a.q.ply - 1 == c.ply else a == null && c.ply == cur
    }

    val firstCorrect: Int get() = questions.keys.count { firstAnswers[it] == true }

    val playHref: String
        get() {
            val f = fen
            return "#/play?fen=${encodeSeg(f)}&color=${if (sideToMove(f) == Side.Black) "b" else "w"}"
        }
    val analysisHref: String get() = "#/analysis?pgn=${encodeSeg(classicPgn(game, line.sans))}"

    // ------------------------------------------------------------------ lifecycle

    fun start() {
        show(0)
        // Next game for the completion card (best effort).
        scope.launch {
            try {
                val list = services.api.get<List<Classic>>("/api/classics")
                val i = list.indexOfFirst { it.id == game.id }
                val rest = list.drop(i + 1) + list.take(maxOf(0, i))
                nextGameId = (rest.firstOrNull { it.progress?.completed != true } ?: rest.firstOrNull())?.id
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun dispose() {
        disposed = true
        playJob?.cancel()
        evalJob?.cancel()
        altJob?.cancel()
        engineCollector?.cancel()
        engine?.close()
        engine = null
        // A pending debounced save still goes out (the web's keepalive timer would be cleared,
        // but the last position is worth keeping; it is a no-op on the server otherwise).
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            postPly(cur)
        }
    }

    // ------------------------------------------------------------------ navigation

    private fun show(ply: Int) {
        cur = ply.coerceIn(0, n)
        boardFen = line.fens[cur]
        boardLast = line.moves.getOrNull(cur - 1)
        altJob?.cancel()
        scheduleEval()
        scheduleSave()
        if (cur == n && n > 0) markCompleted()
    }

    /** Jump requested by the user (move list, buttons, chips): leaves any open question. */
    fun userGo(ply: Int) {
        stopPlay()
        if (activeQ != null) activeQ = null
        show(ply.coerceIn(0, n))
    }

    /** One move forward; stops for a "pause and think" question first. */
    fun stepForward(): Boolean {
        val a = activeQ
        if (a != null && !a.done) return false
        if (a != null) { continueAfterQuestion(); return true }
        if (cur >= n) return false
        val q = questions[cur + 1]
        if (q != null && !resolved.containsKey(q.ply)) { openQuestion(q, resumePlay = playing); return false }
        show(cur + 1)
        services.playSound(if (line.moves.getOrNull(cur - 1)?.isCapture == true) "capture" else "move")
        return true
    }

    fun next() { stepForward() }

    fun togglePlay() {
        if (playing) { stopPlay(); return }
        if (cur >= n) return
        playing = true
        if (stepForward()) scheduleNext() else if (activeQ == null) stopPlay()
    }

    private fun scheduleNext() {
        playJob?.cancel()
        if (!playing) return
        if (cur >= n) { stopPlay(); return }
        val wait = CLASSIC_SPEEDS.getValue(speed) + noteExtraMs(notes[cur]?.text)
        playJob = scope.launch {
            delay(wait)
            if (!playing || disposed) return@launch
            if (stepForward()) scheduleNext() else if (activeQ == null) stopPlay()
        }
    }

    fun stopPlay() {
        playJob?.cancel()
        playJob = null
        playing = false
    }

    fun changeSpeed(k: String) {
        if (k !in CLASSIC_SPEEDS) return
        speed = k
        writeClassicPrefs(services.local, speed = k)
        if (playing) scheduleNext()
    }

    fun flip() {
        orientation = orientation.other
    }

    // ------------------------------------------------------------------ pause and think

    fun openQuestion(q: ClassicQuestion, resumePlay: Boolean = false) {
        playJob?.cancel()
        playing = false
        activeQ = ClassicQ(q, resumePlay = resumePlay)
        cur = q.ply - 1
        boardFen = line.fens[cur]
        boardLast = line.moves.getOrNull(cur - 1)
        altJob?.cancel()
        scheduleEval()
        services.playSound("notify")
    }

    fun showHint() {
        val a = activeQ ?: return
        if (a.done) return
        activeQ = a.copy(hintShown = true)
    }

    private fun recordAnswer(ply: Int, correct: Boolean) {
        if (firstAnswers.containsKey(ply)) return
        firstAnswers[ply] = correct
        keepAliveScope.launch {
            runCatching { services.api.post<ClassicAnswerBody, JsonElement>("/api/classics/${encodeSeg(game.id)}/progress", ClassicAnswerBody(ClassicAnswer(ply, correct))) }
        }
    }

    /** A move on the board during a question; true when it was accepted. */
    fun onUserMove(mv: MoveInfo): Boolean {
        val a = activeQ ?: return false
        if (a.done) return false
        val q = a.q
        val accept = q.accept.ifEmpty { listOf(q.answerUci) }
        if (mv.uci in accept) {
            val exact = mv.uci == q.answerUci
            recordAnswer(q.ply, a.tries == 0)
            resolved[q.ply] = true
            val text = if (exact) i18n().t("classics.question.correct") else i18n().t("classics.question.correctAlt", "move" to moveLabel(q.ply))
            activeQ = a.copy(done = true, feedback = FbKind.Good to text)
            cur = q.ply
            if (exact) {
                boardFen = line.fens[cur]
                boardLast = line.moves.getOrNull(cur - 1)
            } else {
                // Show the learner's move, then the game move.
                applyUci(chessAt(line.fens[cur - 1]), mv.uci)?.let { (g, m) -> boardFen = g.fen; boardLast = m }
                altJob?.cancel()
                altJob = scope.launch {
                    delay(650)
                    boardFen = line.fens[cur]
                    boardLast = line.moves.getOrNull(cur - 1)
                }
            }
            services.playSound("correct")
            scheduleEval()
            scheduleSave()
            return true
        }
        val tries = a.tries + 1
        if (tries == 1) recordAnswer(q.ply, false)
        activeQ = a.copy(tries = tries, feedback = FbKind.Bad to i18n().t(if (tries >= 2) "classics.question.wrongTwice" else "classics.question.wrong"))
        services.playSound("wrong")
        return false
    }

    fun reveal() {
        val a = activeQ ?: return
        if (a.done) return
        val q = a.q
        recordAnswer(q.ply, false)
        resolved[q.ply] = true
        activeQ = a.copy(done = true, revealed = true, feedback = FbKind.Info to i18n().t("classics.question.revealed", "move" to moveLabel(q.ply)))
        cur = q.ply
        boardFen = line.fens[cur]
        boardLast = line.moves.getOrNull(cur - 1)
        scheduleEval()
        scheduleSave()
    }

    fun continueAfterQuestion() {
        val a = activeQ ?: return
        activeQ = null
        show(cur)
        if (a.resumePlay && cur < n) {
            playing = true
            scheduleNext()
        }
    }

    // ------------------------------------------------------------------ eval bar

    fun changeEval(on: Boolean) {
        evalOn = on
        writeClassicPrefs(services.local, eval = on)
        if (on) scheduleEval() else {
            evalJob?.cancel()
            engine?.stop()
        }
    }

    private fun scheduleEval() {
        if (!evalOn) return
        evalJob?.cancel()
        evalJob = scope.launch {
            delay(180)
            val f = line.fens[cur]
            val g = withContext(Dispatchers.Default) { chessAt(f) }
            val st = g?.state
            if (st?.checkmate == true) { score = Score(mate = 0); return@launch }
            if (st != null && (st.stalemate || st.insufficient || st.threefold || st.fifty)) { score = Score(cp = 0); return@launch }
            val e = engine ?: withContext(Dispatchers.IO) { EngineSession.open() }?.also { opened ->
                engine = opened
                engineCollector = scope.launch {
                    opened.messages.collect { msg ->
                        val info = runCatching { SearchInfo.of(msg) }.getOrNull() ?: return@collect
                        if (info.type == "error" || info.error != null) {
                            engineError(info.error)
                            return@collect
                        }
                        if (evalFen != line.fens[cur]) return@collect
                        val best = info.best ?: return@collect
                        score = best.score // White's point of view, as the bar expects
                    }
                }
            }
            if (e == null) { engineError(null); return@launch }
            evalFen = f
            withContext(Dispatchers.IO) { e.analyze(f, multipv = 1, movetimeMs = 700) }
        }
    }

    private var lastEngineToast = 0L
    private fun engineError(message: String?) {
        if (disposed) return
        val now = System.currentTimeMillis()
        if (now - lastEngineToast < 20_000) return
        lastEngineToast = now
        toaster().show(message ?: i18n().t("android.learn.engineBusy"), ToastKind.Warning)
    }

    // ------------------------------------------------------------------ progress

    private fun postPly(ply: Int) {
        keepAliveScope.launch {
            runCatching { services.api.post<ClassicPlyBody, JsonElement>("/api/classics/${encodeSeg(game.id)}/progress", ClassicPlyBody(ply)) }
        }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1200)
            postPly(cur)
        }
    }

    private fun markCompleted() {
        stopPlay()
        saveJob?.cancel()
        saveJob = null
        keepAliveScope.launch {
            try {
                services.api.post<ClassicPlyBody, JsonElement>("/api/classics/${encodeSeg(game.id)}/progress", ClassicPlyBody(n, true))
                if (disposed || completedBefore) return@launch
                completedBefore = true
                services.playSound("gameEnd")
                toaster().show(i18n().t("classics.done.toast"), ToastKind.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
}
