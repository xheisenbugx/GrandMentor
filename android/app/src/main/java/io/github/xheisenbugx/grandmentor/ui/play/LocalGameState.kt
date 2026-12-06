package io.github.xheisenbugx.grandmentor.ui.play

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.ClockState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// Play a friend (web pages/local.js): models, storage and the game controller
// ---------------------------------------------------------------------------------------------

const val MAX_NAME = 40
const val MAX_FEN = 120
const val LOCAL_MAX_PLIES = 1000
private const val LOCAL_MAX_EVALS = 600

/** Web `cleanName`: whitespace collapsed, trimmed, at most 40 characters. */
fun cleanName(v: String?): String = v.orEmpty().replace(Regex("\\s+"), " ").trim().take(MAX_NAME)

/** Web `normalizeFen`: a 4/5-field FEN is completed; returns the full FEN, or null when invalid. */
fun normalizeFen(raw: String?, rules: Rules): String? {
    var fen = raw.orEmpty().trim().replace(Regex("\\s+"), " ")
    if (fen.isEmpty() || fen.length > MAX_FEN) return null
    when (fen.split(' ').size) {
        4 -> fen += " 0 1"
        5 -> fen += " 1"
    }
    val g = runCatching { Game.of(fen, rules = rules) }.getOrNull() ?: return null
    if (g.state.error != null) return null
    return g.fen
}

/** The custom-position message under the FEN box (web setup `refresh`). */
sealed interface FenCheck {
    data object Empty : FenCheck
    data object Invalid : FenCheck
    data object Over : FenCheck
    data class Ok(val fen: String, val blackToMove: Boolean) : FenCheck
}

fun checkLocalFen(text: String, rules: Rules): FenCheck {
    if (text.isBlank()) return FenCheck.Empty
    val norm = normalizeFen(text, rules) ?: return FenCheck.Invalid
    val over = runCatching { Game.of(norm, rules = rules)?.isGameOver }.getOrNull() ?: true
    if (over) return FenCheck.Over
    return FenCheck.Ok(norm, norm.split(' ').getOrNull(1) == "b")
}

@Serializable
data class LocalOpts(val autoFlip: Boolean = false, val showLegal: Boolean = true, val evalBar: Boolean = false)

/** `localStorage["grandmentor.local.prefs.v1"]`: `{white, black, tc, autoFlip, showLegal, evalBar}`. */
@Serializable
data class StoredLocalPrefs(
    val white: String? = null,
    val black: String? = null,
    val tc: String? = null,
    val autoFlip: Boolean? = null,
    val showLegal: Boolean? = null,
    val evalBar: Boolean? = null,
)

data class LocalPrefs(val stored: Boolean, val white: String, val black: String, val tc: String, val opts: LocalOpts)

/** Web `loadPrefs`. [touch]: auto-flip default (phones and tablets); [showLegal]: the global setting. */
fun loadLocalPrefs(local: LocalStore, touch: Boolean, showLegal: Boolean): LocalPrefs {
    val p = local.read(LOCAL_PREFS_KEY, StoredLocalPrefs.serializer())
    return LocalPrefs(
        stored = p != null,
        white = cleanName(p?.white),
        black = cleanName(p?.black),
        tc = p?.tc?.takeIf { tcById(it) != null } ?: "none",
        opts = LocalOpts(
            autoFlip = p?.autoFlip ?: touch,
            showLegal = p?.showLegal ?: showLegal,
            evalBar = p?.evalBar ?: false,
        ),
    )
}

/** `localStorage["grandmentor.local.current.v1"]` (web `persist`). */
@Serializable
data class SavedLocalGame(
    val v: Int = 0,
    val white: String = "",
    val black: String = "",
    val startFen: String = "",
    val moves: List<String> = emptyList(),
    val tcId: String = "none",
    val opts: LocalOpts? = null,
    val orientation: String = "white",
    val clocks: SavedClocks? = null,
    val takebacks: Int = 0,
    val updatedAt: String? = null,
)

fun loadSavedLocalGame(local: LocalStore, rules: Rules): SavedLocalGame? {
    val s = local.read(LOCAL_SAVE_KEY, SavedLocalGame.serializer()) ?: return null
    if (s.v != 1 || s.moves.isEmpty() || s.moves.size > LOCAL_MAX_PLIES) return null
    if (normalizeFen(s.startFen, rules) == null) return null
    return s
}

/** How a local game starts (web `onPlay` / `onRematch` config, or a resumed game). */
data class LocalConfig(
    val white: String = "",
    val black: String = "",
    val startFen: String = START_FEN,
    val tcId: String = "none",
    val opts: LocalOpts = LocalOpts(),
    val resume: SavedLocalGame? = null,
)

/** A question one player asks the other (the clock is paused and the board locked meanwhile). */
sealed interface LocalAsk {
    data class Takeback(val decider: Side, val asker: Side, val san: String) : LocalAsk
    data class Draw(val decider: Side, val offerer: Side) : LocalAsk
    data class Resign(val first: Side) : LocalAsk
}

/**
 * The two-player game (web local.js `buildGame`): moves for both sides on one board, clocks,
 * captures, auto-flip, takeback / draw requests, per-side resignation, the optional eval bar,
 * game end, saving to the Library and the resumable unfinished game.
 */
@Stable
class LocalGameState(cfg: LocalConfig, private val env: GameEnv, private val animationMs: () -> Int = { 200 }) {
    private val resume = cfg.resume
    val names: Map<Side, String>
    val startFen: String
    val tc: TimeControl
    var opts by mutableStateOf(cfg.opts)
        private set

    var game: Game by mutableStateOf(Game.of(START_FEN, rules = env.rules)!!)
        private set
    var viewPly by mutableStateOf<Int?>(null)
        private set
    var orientation by mutableStateOf(Side.White)
        private set
    var result by mutableStateOf<String?>(null)
        private set
    var termination by mutableStateOf("")
        private set
    var takebacks by mutableIntStateOf(0)
        private set
    var ask by mutableStateOf<LocalAsk?>(null)
        private set
    var showGameOver by mutableStateOf(false)
    var evalScore by mutableStateOf<Score?>(null)
        private set
    var evalMateWinner by mutableStateOf<Side?>(null)
        private set
    var savedId by mutableStateOf<Long?>(null)
        private set

    val clock: ClockState?
    private var engine: LiveEngine? = null
    private val evals = LinkedHashMap<String, Triple<Score, Side?, Boolean>>() // score, mated side, final
    private var flipJob: Job? = null
    private var savePromise: Deferred<Long?>? = null
    private var ended = false
    private var discarded = false
    private var disposed = false
    private var lastEngineToast = 0L

    private fun t(key: String, vararg p: Pair<String, Any?>) = env.i18n().t(key, *p)

    init {
        val src = resume
        names = mapOf(
            Side.White to cleanName(src?.white ?: cfg.white),
            Side.Black to cleanName(src?.black ?: cfg.black),
        )
        startFen = normalizeFen(src?.startFen ?: cfg.startFen, env.rules) ?: START_FEN
        tc = tcById(src?.tcId ?: cfg.tcId) ?: TIME_CONTROLS.first()
        if (src != null) opts = src.opts ?: LocalOpts()
        takebacks = maxOf(0, src?.takebacks ?: 0)
        var g = Game.of(startFen, rules = env.rules) ?: Game.of(START_FEN, rules = env.rules)!!
        if (src != null) g = Game.of(startFen, src.moves.filter { UCI_RE.matches(it) }.take(LOCAL_MAX_PLIES), env.rules) ?: g
        game = g
        orientation = if (opts.autoFlip) g.turn else if (src?.orientation == "black") Side.Black else Side.White
        clock = if (tc.id != "none") {
            val rc = src?.clocks
            ClockState(maxOf(0, rc?.white ?: tc.initialMs), maxOf(0, rc?.black ?: tc.initialMs), tc.incMs, now = env.now).also { c ->
                c.onFlag = { side -> onFlag(side) }
                c.onLowTime = { env.sound("lowTime") }
            }
        } else {
            null
        }
    }

    // ---- Derived ------------------------------------------------------------------------------
    val plies: Int get() = game.ply
    val currentPly: Int get() = viewPly ?: plies
    val isLive: Boolean get() = viewPly == null
    val turn: Side get() = game.turn
    val customStart: Boolean get() = !isStandardStart(startFen)
    val asking: Boolean get() = ask != null
    val canMove: Boolean get() = isLive && result == null && !asking && plies < LOCAL_MAX_PLIES
    val canTakeback: Boolean get() = result == null && !asking && plies > 0
    val canDraw: Boolean get() = result == null && !asking && plies >= 2
    val canResign: Boolean get() = result == null && !asking

    fun nameOf(side: Side): String = names[side]?.takeIf { it.isNotEmpty() } ?: sideLabel(side)
    private fun isDefaultName(side: Side): Boolean = names[side].isNullOrEmpty() || names[side] == sideLabel(side)
    fun sideLabel(side: Side): String = t(if (side == Side.White) "local.white" else "local.black")

    fun fenAt(p: Int): String = game.fenAt(p)
    fun lastMoveAt(p: Int): Pair<String, String>? = game.history.getOrNull(p - 1)?.let { it.from to it.to }
    fun checkAt(p: Int): Boolean = if (p == plies) game.state.check else game.history.getOrNull(p - 1)?.isCheck == true

    /** The live status line: `(titleKey, sub)` (web `renderTurn` live branch). */
    fun turnText(): Pair<String, String> {
        val c = turn
        val color = if (c == Side.White) "white" else "black"
        val title = t("local.turn.${if (game.state.check) "inCheck" else "toMove"}.$color")
        val sub = when {
            plies == 0 -> t("local.turn.start", "name" to nameOf(c))
            !isDefaultName(c) -> t("local.turn.pass", "name" to nameOf(c))
            else -> t("local.turn.passGeneric")
        }
        return title to sub
    }

    fun resultHeadline(): String = when (result) {
        "1-0" -> t("local.result.wins", "name" to nameOf(Side.White))
        "0-1" -> t("local.result.wins", "name" to nameOf(Side.Black))
        else -> t("local.result.draw")
    }

    val winner: Side? get() = when (result) {
        "1-0" -> Side.White
        "0-1" -> Side.Black
        else -> null
    }

    // ---- Lifecycle ----------------------------------------------------------------------------
    /** Starts the game (sounds, eval, clock of a resumed game). Call once. */
    fun start() {
        if (resume == null) env.sound("gameStart")
        if (opts.evalBar) enableEval(true)
        if (resume != null) env.toast(t("local.resume.restored"), ToastKind.Info)
        if (!checkEnd()) {
            if (plies > 0) clock?.start(turn)
            persist()
        }
    }

    fun dispose() {
        if (!ended) {
            persist()
            ended = true
        }
        disposed = true
        flipJob?.cancel()
        clock?.pause()
        engine?.close()
        engine = null
    }

    // ---- Eval bar -----------------------------------------------------------------------------
    private fun enableEval(on: Boolean) {
        opts = opts.copy(evalBar = on)
        if (on) {
            if (engine == null) engine = env.engine()
            evalScore = null
            evalMateWinner = null
            refreshEval()
        } else {
            engine?.close()
            engine = null
        }
    }

    fun toggleEval() {
        enableEval(!opts.evalBar)
        persist()
    }

    private fun rememberEval(fen: String, score: Score, mated: Side? = null, final: Boolean = false) {
        evals.remove(fen)
        evals[fen] = Triple(score, mated, final)
        if (evals.size > LOCAL_MAX_EVALS) evals.remove(evals.keys.first())
    }

    private fun refreshEval() {
        if (!opts.evalBar) return
        val fen = fenAt(currentPly)
        val hit = evals[fen]
        if (hit != null) {
            evalScore = hit.first
            evalMateWinner = hit.second?.other
        }
        val e = engine ?: return
        if (hit != null && (result != null || hit.third)) {
            e.stop()
            return
        }
        e.analyze(fen, 2500, { info, done ->
            val line = info.best ?: return@analyze
            rememberEval(fen, line.score, final = done)
            if (opts.evalBar && fenAt(currentPly) == fen) {
                evalScore = line.score
                evalMateWinner = null
            }
        }) { msg ->
            if (disposed) return@analyze
            val now = env.now()
            if (lastEngineToast == 0L || now - lastEngineToast >= 20_000) {
                lastEngineToast = now
                env.toast(msg, ToastKind.Warning)
            }
        }
    }

    // ---- Moves --------------------------------------------------------------------------------
    /** A move from the board or the typed box. Returns false when it is not accepted. */
    fun onMove(mv: MoveInfo): Boolean {
        if (!canMove) return false
        val mover = turn
        val next = game.play(mv.uci) ?: return false
        game = next
        viewPly = null
        next.lastMove?.let { env.announceMove(it, mover, false) }
        pressClock(mover)
        if (checkEnd()) return true
        refreshEval()
        persist()
        scheduleAutoFlip(animationMs().toLong() + 450)
        return true
    }

    private fun pressClock(mover: Side) {
        val c = clock ?: return
        if (result != null) return
        if (c.running == null) c.start(mover.other) else c.press()
    }

    /** With auto-flip on, turn the board to the side to move once the move has landed. */
    private fun scheduleAutoFlip(delayMs: Long) {
        if (!opts.autoFlip || result != null) return
        flipJob?.cancel()
        flipJob = env.scope.launch {
            delay(delayMs)
            if (disposed || result != null || !isLive) return@launch
            orientation = turn
        }
    }

    fun goto(p: Int) {
        val target = p.coerceIn(0, plies)
        val next = if (target == plies) null else target
        if (next == viewPly) return
        viewPly = next
        refreshEval()
    }

    fun flip() {
        orientation = orientation.other
        persist()
    }

    fun openAnalysis() = env.navigate("#/analysis?fen=" + encodeQuery(game.fen))

    // ---- Requests between players -------------------------------------------------------------
    private fun beginAsk(a: LocalAsk) {
        ask = a
        clock?.pause()
    }

    private fun endAsk() {
        ask = null
        if (disposed || result != null) return
        val c = clock
        if (c != null && plies > 0 && c.flagged == null) c.start(turn)
    }

    fun onTakeback() {
        if (result != null || asking) return
        if (plies == 0) {
            env.toast(t("local.takeback.nothing"), ToastKind.Info)
            return
        }
        if (!isLive) goto(plies)
        val decider = turn
        beginAsk(LocalAsk.Takeback(decider, decider.other, game.history.last().san))
        env.sound("notify")
    }

    fun answerTakeback(allow: Boolean) {
        val a = ask as? LocalAsk.Takeback ?: return
        if (result != null) return
        if (!allow) {
            endAsk()
            env.toast(t("local.takeback.declined"), ToastKind.Info)
            return
        }
        game = game.undo(1)
        takebacks++
        viewPly = null
        endAsk()
        if (plies == 0) clock?.pause()
        if (opts.autoFlip) orientation = turn
        refreshEval()
        persist()
        if (plies == 0) env.local.remove(LOCAL_SAVE_KEY)
        env.toast(t("local.takeback.done", "name" to nameOf(a.asker)), ToastKind.Success)
    }

    fun onOfferDraw() {
        if (result != null || asking || plies < 2) return
        val offerer = turn
        beginAsk(LocalAsk.Draw(offerer.other, offerer))
        env.sound("notify")
    }

    fun answerDraw(accept: Boolean) {
        if (ask !is LocalAsk.Draw || result != null) return
        if (accept) {
            ask = null
            endGame("1/2-1/2", "agreement")
            return
        }
        endAsk()
        env.toast(t("local.draw.declined"), ToastKind.Info)
    }

    fun onResign() {
        if (result != null || asking) return
        beginAsk(LocalAsk.Resign(turn))
    }

    /** [who] resigns, or null to keep playing. */
    fun answerResign(who: Side?) {
        if (ask !is LocalAsk.Resign || result != null) return
        if (who != null) {
            ask = null
            endGame(if (who == Side.White) "0-1" else "1-0", "resignation")
        } else {
            endAsk()
        }
    }

    /** "New game": true when the unfinished game needs a confirmation first. */
    val newGameNeedsConfirm: Boolean get() = result == null && plies >= 1

    /** Leaving for a new game: an unfinished game is discarded (web `onNew`). */
    fun discardForNewGame() {
        if (result == null) {
            discarded = true
            env.local.remove(LOCAL_SAVE_KEY)
        }
    }

    private fun onFlag(side: Side) {
        if (result != null) return
        val winner = side.other
        if (!hasMatingMaterial(game.fen, winner)) endGame("1/2-1/2", "timeout vs insufficient material")
        else endGame(if (winner == Side.White) "1-0" else "0-1", "timeout")
    }

    // ---- Game end -----------------------------------------------------------------------------
    private fun checkEnd(): Boolean {
        if (result != null) return true
        gameEnd(game)?.let { (r, term) -> endGame(r, term) }
        return result != null
    }

    fun endGame(r: String, term: String) {
        if (result != null) return
        result = r
        termination = term
        ask = null
        clock?.pause()
        flipJob?.cancel()
        viewPly = null
        env.local.remove(LOCAL_SAVE_KEY)
        if (r == "1/2-1/2") rememberEval(game.fen, Score(cp = 0))
        else if (term == "checkmate") rememberEval(game.fen, Score(mate = 0), if (r == "1-0") Side.Black else Side.White)
        refreshEval()
        env.announce(t(if (r == "1-0") "a11y.result.whiteWins" else if (r == "0-1") "a11y.result.blackWins" else "a11y.result.draw"), true)
        env.sound("gameEnd")
        savePromise = env.bgScope.async { saveGame() }
        env.scope.launch {
            delay(if (term == "checkmate") 650 else 250)
            if (!disposed) showGameOver = true
        }
    }

    /** "white" / "black" when exactly one player's name is the profile name (web `userColor`). */
    fun userColor(): String? {
        val me = cleanName(env.profile()?.name)
        if (me.isEmpty()) return null
        val w = names[Side.White]
        val b = names[Side.Black]
        if (w == me && b != me) return "white"
        if (b == me && w != me) return "black"
        return null
    }

    fun saveBody(): NewGame = NewGame(
        white = nameOf(Side.White),
        black = nameOf(Side.Black),
        result = result ?: "*",
        termination = termination,
        startFen = startFen,
        moves = game.moves,
        botId = null,
        userColor = userColor(),
        timeControl = if (tc.id == "none") null else tc.id,
        openingName = null,
        notes = if (takebacks > 0) t("local.notes.takebacks", "count" to takebacks) else "",
        tags = listOf("local"),
    )

    private suspend fun saveGame(): Long? {
        savedId?.let { return it }
        if (plies < 2) return null // aborted games are not saved
        return try {
            val rec: SavedRecord = withTimeout(20_000) { env.api.post("/api/games", saveBody()) }
            val id = rec.id ?: return null
            savedId = id
            if (!disposed) env.toast(t("local.save.saved"), ToastKind.Success)
            id
        } catch (e: TimeoutCancellationException) {
            if (!disposed) env.toast(t("local.save.failed", "message" to t("common.errors.timeout")), ToastKind.Error)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!disposed) env.toast(t("local.save.failed", "message" to (e.message?.takeIf { it.isNotBlank() } ?: t("local.save.serverError"))), ToastKind.Error)
            null
        }
    }

    suspend fun goReview(): Boolean {
        var id = savePromise?.await()
        if (id == null && plies >= 2) {
            val p = env.bgScope.async { saveGame() }
            savePromise = p
            id = p.await()
        }
        if (id == null) {
            if (plies < 2) env.toast(t("local.save.tooShort"), ToastKind.Info)
            return false
        }
        env.navigate("#/review/$id")
        return true
    }

    /** Rematch: same settings, the players swap colours. */
    fun rematchConfig(): LocalConfig = LocalConfig(
        white = names[Side.Black].orEmpty(),
        black = names[Side.White].orEmpty(),
        startFen = startFen,
        tcId = tc.id,
        opts = opts,
    )

    // ---- Persistence --------------------------------------------------------------------------
    fun persist() {
        if (result != null || ended || discarded || plies == 0) return
        val times = clock?.times()
        env.local.write(
            LOCAL_SAVE_KEY,
            SavedLocalGame.serializer(),
            SavedLocalGame(
                v = 1,
                white = names[Side.White].orEmpty(),
                black = names[Side.Black].orEmpty(),
                startFen = startFen,
                moves = game.moves,
                tcId = tc.id,
                opts = opts,
                orientation = if (orientation == Side.Black) "black" else "white",
                clocks = times?.let { SavedClocks(it.first, it.second) },
                takebacks = takebacks,
                updatedAt = env.nowIso(),
            ),
        )
    }
}
