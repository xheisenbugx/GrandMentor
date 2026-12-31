package io.github.xheisenbugx.grandmentor.ui.play

import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Premove
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.Badge
import io.github.xheisenbugx.grandmentor.ui.board.Highlight
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.ClockState
import io.github.xheisenbugx.grandmentor.ui.game.looksLikeMove
import io.github.xheisenbugx.grandmentor.ui.game.parseMoveText
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.serializer

private const val MAX_THINK_MS = 6000L
private const val BOT_CHAT_MS = 4500L
private const val MAX_EVALS = 600
private const val DRAW_OFFER_COOLDOWN_PLIES = 10
private val NOTABLE_CLS = setOf("brilliant", "great", "best", "excellent", "good", "book", "inaccuracy", "mistake", "miss", "blunder", "forced")
private val GOOD_CLS = setOf("brilliant", "great", "best", "excellent", "book", "forced")

/** Side effects of a game screen; the app passes the real services, tests pass fakes. */
class GameEnv(
    val api: Api,
    val local: LocalStore,
    val scope: CoroutineScope,
    val i18n: () -> I18n,
    /** Outlives the screen: saving a finished game must not stop when the user leaves. */
    val bgScope: CoroutineScope = scope,
    val rules: Rules = NativeRules,
    val toast: (String, ToastKind) -> Unit = { _, _ -> },
    val sound: (String) -> Unit = {},
    val announce: (String, Boolean) -> Unit = { _, _ -> },
    val announceMove: (MoveInfo, Side, Boolean) -> Unit = { _, _, _ -> },
    val navigate: (String) -> Unit = {},
    /** Live engine for the eval bar (null: none, e.g. in tests). */
    val engine: (() -> LiveEngine?) = { null },
    val profile: () -> Profile? = { null },
    val now: () -> Long = SystemClock::elapsedRealtime,
    val speak: (String) -> Unit = {},
    val silence: () -> Unit = {},
    val nowIso: () -> String = { java.time.Instant.now().toString() },
)

/** A move waiting for Confirm / Undo (option "confirmMove"). */
data class PendingMove(val fenBefore: String, val uci: String, val ply: Int)

data class HintState(val fen: String? = null, val stage: Int = 0, val move: MoveInfo? = null, val loading: Boolean = false)

data class CoachMsg(val text: String, val cls: String? = null, val seq: Int = 0)

/** Typed-move feedback: [kind] is `ok` or `error`. */
data class Feedback(val text: String, val kind: String)

internal fun encodeQuery(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

/**
 * The game against a bot (web play.js `buildGame`): moves, the bot's replies over
 * `POST /api/bot/move`, clocks, hints, takebacks, draw offers, coach explanations, the eval bar,
 * opening practice notes, game end, saving and the resumable unfinished game.
 *
 * State is Compose snapshot state, read by [PlayGameScreen]. All API and engine work runs in
 * [GameEnv.scope] coroutines; nothing blocks the main thread except the native move rules.
 */
@Stable
class PlayGameState(cfg: PlayConfig, private val env: GameEnv) {
    private val resume = cfg.resume
    val training = if (resume != null) resume.training else cfg.training
    val career get() = training?.fixture != null
    val bot: Bot = if (training?.double != null) cfg.bot.copy(name = t("play.mentorLab.twin"), greeting = "", avatar = "🪞") else cfg.bot
    val careerLabel = if (career) env.local.progress().score(env.i18n()) else ""
    var careerUpdate by mutableStateOf<String?>(null)
        private set
    var voice by mutableStateOf(env.local.read(VOICE_COACH, Boolean.serializer()) == true)
        private set
    val userSide: Side = Side.of(cfg.userColor)
    val botSide: Side = userSide.other
    val colorChoice: String = cfg.colorChoice
    val opts: HelpOpts = cfg.opts
    val extras: Extras = cfg.extras
    val tc: TimeControl = tcById(cfg.tcId) ?: TIME_CONTROLS.first()
    var practice: Practice? = cfg.practice?.takeIf { it.moves.isNotEmpty() }
        private set
    val startFen: String
    val customStart: Boolean

    /** Plies on the board before the game began (an opening practice's moves). */
    var prefill = 0
        private set

    var game: Game by mutableStateOf(Game.of(START_FEN, rules = env.rules)!!)
        private set
    var viewPly by mutableStateOf<Int?>(null)
        private set
    var orientation by mutableStateOf(userSide)
        private set
    var botPending by mutableStateOf(false)
        private set
    var botError by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<String?>(null)
        private set
    var termination by mutableStateOf("")
        private set
    val cls = mutableStateMapOf<Int, String>()
    var hint by mutableStateOf(HintState())
        private set
    var pending by mutableStateOf<PendingMove?>(null)
        private set
    var premove by mutableStateOf<Premove?>(null)
    var botChat by mutableStateOf<String?>(null)
        private set
    var coach by mutableStateOf<CoachMsg?>(null)
        private set
    var openingName by mutableStateOf<String?>(null)
        private set
    var practiceNote by mutableStateOf("")
        private set
    var feedback by mutableStateOf<Feedback?>(null)
    var peeking by mutableStateOf(false)
    var evalScore by mutableStateOf<Score?>(Score(cp = 0))
        private set
    var evalMateWinner by mutableStateOf<Side?>(null)
        private set
    var hintsUsed by mutableIntStateOf(resume?.hintsUsed ?: 0)
        private set
    var takebacksUsed by mutableIntStateOf(resume?.takebacksUsed ?: 0)
        private set
    var drawLoading by mutableStateOf(false)
        private set
    var showGameOver by mutableStateOf(false)
    var ratingUpdate by mutableStateOf<AdaptiveResult?>(null)
        internal set
    var savedId by mutableStateOf<Long?>(null)
        private set

    val clock: ClockState?
    private var drawOfferPly = resume?.drawOfferPly ?: -99
    private var outOfBookPly = 0
    private var botToken = 0
    private var botJob: Job? = null
    private var chatJob: Job? = null
    private var openingJob: Job? = null
    private var hintJob: Job? = null
    private var savePromise: Deferred<Long?>? = null
    private var analysis: Analysis = Analysis()
    private val evals = LinkedHashMap<String, Pair<Score, Side?>>()
    private val engine: LiveEngine? = if (opts.evalBar) env.engine() else null
    private var ended = false
    private var discarded = false
    private var disposed = false
    private var coachSeq = 0

    private data class Analysis(val fen: String? = null, val best: String? = null, val score: Score? = null, val depth: Int = 0)

    private fun t(key: String, vararg p: Pair<String, Any?>) = env.i18n().t(key, *p)

    init {
        var sf = (resume?.startFen ?: cfg.startFen).takeIf { it.isNotBlank() } ?: START_FEN
        if (practice != null) sf = START_FEN
        var g = Game.of(sf, rules = env.rules)?.takeIf { it.state.error == null }
        if (g == null) {
            g = Game.of(START_FEN, rules = env.rules)!!
            sf = START_FEN
        }
        startFen = sf
        customStart = !isStandardStart(startFen)
        if (resume != null) {
            g = Game.of(startFen, resume.moves, env.rules) ?: g
            resume.cls.forEachIndexed { i, c -> if (c != null && i in 1..g.ply) cls[i] = c }
            openingName = resume.openingName
            prefill = practice?.moves?.size ?: 0
            if (practice != null && g.ply < prefill) {
                practice = null
                prefill = 0
            }
        } else if (practice != null) {
            g = Game.of(START_FEN, practice!!.moves, env.rules) ?: g
            prefill = g.ply
            if (prefill == 0) practice = null
        }
        game = g
        clock = if (tc.id != "none") {
            val rc = resume?.clocks
            ClockState(rc?.white ?: tc.initialMs, rc?.black ?: tc.initialMs, tc.incMs, now = env.now).also { c ->
                c.onFlag = { side -> onFlag(side) }
                c.onLowTime = { side -> if (side == userSide) env.sound("lowTime") }
            }
        } else {
            null
        }
    }

    // ---- Derived state ------------------------------------------------------------------------
    val plies: Int get() = game.ply
    val playedPlies: Int get() = plies - prefill
    val currentPly: Int get() = viewPly ?: plies
    val isLive: Boolean get() = viewPly == null
    val userToMove: Boolean get() = game.turn == userSide
    val showEntry: Boolean get() = extras.typeMoves || extras.blindfold
    val blindfoldOn: Boolean get() = extras.blindfold && result == null && !peeking

    fun fenAt(p: Int): String = game.fenAt(p)

    fun lastMoveAt(p: Int): Pair<String, String>? = game.history.getOrNull(p - 1)?.let { it.from to it.to }

    /** True when the position at ply [p] has the side to move in check. */
    fun checkAt(p: Int): Boolean = if (p == plies) game.state.check else game.history.getOrNull(p - 1)?.isCheck == true

    val canMove: Boolean get() = isLive && result == null && !botPending && pending == null && userToMove
    val premoveSide: Side? get() = if (extras.premoves && isLive && result == null && pending == null) userSide else null

    fun plyColor(p: Int): Side {
        val first = Side.of(startFen.trim().split(' ').getOrNull(1) ?: "w")
        return if (p % 2 == 1) first else first.other
    }

    val highlights: List<Highlight>
        get() {
            val h = hint
            if (!isLive || h.move == null || h.fen != game.fen || result != null || h.stage < 1) return emptyList()
            return listOf(Highlight(h.move.from, HighlightKind.Hint))
        }

    val arrows: List<Arrow>
        get() {
            val h = hint
            if (!isLive || h.move == null || h.fen != game.fen || result != null || h.stage < 2) return emptyList()
            return listOf(Arrow(h.move.from, h.move.to, BoardColors.arrowGreen))
        }

    /** The coach badge on the user's latest move visible at this ply (web `renderBadge`). */
    val badges: List<Badge>
        get() {
            val d = currentPly
            for (u in listOf(d, d - 1)) {
                if (u < 1) continue
                val c = cls[u] ?: continue
                if (plyColor(u) != userSide) continue
                val lm = lastMoveAt(u) ?: continue
                if (u == d - 1) {
                    val later = lastMoveAt(d)
                    if (later != null && (later.first == lm.second || later.second == lm.second)) continue
                }
                return listOf(Badge(lm.second, c))
            }
            return emptyList()
        }

    fun listedClassification(ply: Int): String? = cls[ply]?.takeIf { it in NOTABLE_CLS }

    // ---- Takebacks ----------------------------------------------------------------------------
    private fun minPly(): Int = if (plyColor(prefill + 1) == userSide) prefill else prefill + 1
    private fun takebackCount(): Int = if (botPending) 1 else if (userToMove) 2 else 1
    val canTakeback: Boolean get() = opts.takebacks && result == null && plies > 0 && plies - takebackCount() >= minPly()

    // ---- Start / stop -------------------------------------------------------------------------
    /** Starts the game (sounds, greeting, bot's first move or the eval). Call once. */
    fun start() {
        if (resume == null) env.sound("gameStart")
        if (practice != null) {
            lookupOpening()
            renderPracticeNote()
        }
        if (resume != null) {
            if (practice == null) lookupOpening()
            env.toast(t("play.resume.restored", "name" to bot.name), ToastKind.Info)
        }
        if (!checkEnd()) {
            training?.challenge?.let {
                if (opts.coach && plies < it.targetPly) coachSay(t(if (it.id == starter.id) "play.mentorLab.threat" else "play.mentorLab.goal"))
            }
            if (!userToMove) {
                if (resume == null) botSay(bot.greeting.ifBlank { t("play.botChat.greetingBotFirst", "name" to bot.name) })
                if (playedPlies > 0) clock?.start(botSide)
                requestBotMove()
            } else {
                if (resume == null) botSay(bot.greeting.ifBlank { t("play.botChat.greetingUserFirst", "name" to bot.name) })
                if (playedPlies > 0) clock?.start(userSide)
                analyzeLive()
                if (opts.coach && playedPlies == 0 && training?.challenge == null) coachSay(t("play.coach.intro", "name" to bot.name))
            }
        }
    }

    /** Leaving the screen: keep the unfinished game (with clock times) and stop all work. */
    fun dispose() {
        if (!ended) {
            persist()
            ended = true
        }
        setForeground(false)
        disposed = true
        botToken++
        botJob?.cancel()
        chatJob?.cancel()
        openingJob?.cancel()
        hintJob?.cancel()
        clock?.pause()
        engine?.close()
    }

    // ---- Coach / bot chat ---------------------------------------------------------------------
    private var foreground = true
    private var readManually = false

    fun toggleVoice() {
        voice = !voice
        env.local.write(VOICE_COACH, Boolean.serializer(), voice)
        if (voice) speakCoach() else env.silence()
    }

    fun setForeground(active: Boolean) {
        foreground = active
        if (!active && (readManually || voice && opts.coach)) env.silence()
    }

    private fun speakCoach() {
        if (voice && opts.coach && result == null) readTip()
    }

    fun readTip() {
        if (!foreground) return
        coach?.let {
            readManually = !voice
            env.speak(spokenTip(it.text, env.i18n()))
        }
    }

    private fun coachSay(text: String, c: String? = null) {
        coach = CoachMsg(text, c, ++coachSeq)
        speakCoach()
    }

    private fun botSay(text: String?) {
        if (text.isNullOrBlank()) return
        botChat = text
        chatJob?.cancel()
        chatJob = env.scope.launch {
            delay(BOT_CHAT_MS)
            botChat = null
        }
    }

    // ---- Eval bar -----------------------------------------------------------------------------
    private fun rememberEval(fen: String, score: Score, mated: Side? = null) {
        evals.remove(fen)
        evals[fen] = score to mated
        if (evals.size > MAX_EVALS) evals.remove(evals.keys.first())
    }

    private fun showEval(fen: String): Boolean {
        val hit = evals[fen] ?: return false
        evalScore = hit.first
        evalMateWinner = hit.second?.other
        return true
    }

    private fun setEval(s: Score) {
        evalScore = s
        evalMateWinner = null
    }

    private fun engineError(msg: String) {
        if (!disposed) engineToast(msg)
    }

    private fun engineToast(msg: String) {
        val now = env.now()
        if (now - lastEngineToast < 20_000 && lastEngineToast != 0L) return
        lastEngineToast = now
        env.toast(msg, ToastKind.Warning)
    }

    private var lastEngineToast = 0L

    fun analyzeLive() {
        if (!opts.evalBar || result != null) return
        if (!isLive) {
            analyzeViewed()
            return
        }
        val e = engine ?: return
        if (!userToMove) {
            e.stop()
            return
        }
        val fen = game.fen
        showEval(fen)
        e.analyze(fen, 3000, { info, _ ->
            if (fen != game.fen || result != null) return@analyze
            val line = info.best ?: return@analyze
            analysis = Analysis(fen, line.moves.firstOrNull() ?: analysis.best, line.score, info.depth)
            rememberEval(fen, line.score)
            if (isLive) setEval(line.score)
        }, ::engineError)
    }

    private fun analyzeViewed() {
        if (!opts.evalBar) return
        val fen = fenAt(currentPly)
        if (showEval(fen)) {
            engine?.stop()
            return
        }
        val e = engine ?: return
        e.analyze(fen, 1500, { info, _ ->
            val line = info.best ?: return@analyze
            rememberEval(fen, line.score)
            if (fenAt(currentPly) == fen) setEval(line.score)
        }, ::engineError)
    }

    private fun refreshEval() {
        if (!opts.evalBar) return
        if (isLive && result == null && !botPending && userToMove) analyzeLive() else analyzeViewed()
    }

    private suspend fun bestMoveFor(fen: String): Pair<String, Score?> {
        val a = analysis
        if (a.fen == fen && a.best != null && a.depth >= 8) return a.best to a.score
        val info: SearchInfo = withTimeout(15_000) { env.api.post("/api/engine/analyze", AnalyzeReq(fen, 900, 1)) }
        val line = info.best
        val uci = line?.moves?.firstOrNull() ?: throw IllegalStateException(t("play.hint.noMove"))
        if (fen == game.fen && (analysis.fen != fen || info.depth >= analysis.depth)) {
            analysis = Analysis(fen, uci, line.score, info.depth)
        }
        return uci to line.score
    }

    // ---- Opening name / practice --------------------------------------------------------------
    private fun lookupOpening() {
        if (plies > 30 || plies == 0 || customStart) return
        openingJob?.cancel()
        val fen = game.fen
        val atPly = plies
        openingJob = env.scope.launch {
            val m: OpeningMatch? = try {
                withTimeout(8000) { env.api.get<OpeningMatch?>("/api/openings/lookup?fen=" + encodeQuery(fen)) }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) return@launch else throw e
            } catch (_: Exception) {
                return@launch
            }
            if (disposed) return@launch
            if (m == null && practice != null && outOfBookPly == 0 && atPly == plies && fenAt(atPly) == fen) {
                outOfBookPly = atPly
                renderPracticeNote()
            }
            val name = m?.opening?.name
            if (!name.isNullOrBlank()) openingName = name
        }
    }

    private fun bookDeviation(): Int {
        val pr = practice ?: return 0
        val n = minOf(pr.book.size, plies)
        for (i in prefill until n) if (game.moves[i] != pr.book[i]) return i + 1
        return 0
    }

    private fun renderPracticeNote() {
        val pr = practice ?: return
        if (outOfBookPly > plies) outOfBookPly = 0
        val dev = bookDeviation()
        practiceNote = when {
            dev > 0 && plyColor(dev) == userSide -> {
                val san = runCatching { Game.of(START_FEN, pr.book.take(dev), env.rules)?.history?.getOrNull(dev - 1)?.san }.getOrNull()
                if (!san.isNullOrBlank()) t("practice.game.leftBookUser", "san" to san) else t("practice.game.leftBookUserPlain")
            }
            dev > 0 -> t("practice.game.leftBookBot", "name" to bot.name)
            outOfBookPly > 0 -> t("practice.game.outOfBook")
            else -> ""
        }
    }

    /** The panel title: opening name, practice name, or a generic label. */
    fun openingTitle(): String = training?.challenge?.let { it.topic ?: t("play.mentorLab.starter") }
        ?: openingName ?: practice?.name?.takeIf { it.isNotBlank() }
        ?: if (customStart) t("play.custom.inGame") else if (plies > 0) t("play.game.inProgress") else t("play.game.startingPosition")

    // ---- Moves --------------------------------------------------------------------------------
    private fun record(next: Game) {
        game = next
        cls.keys.filter { it > next.ply }.forEach { cls.remove(it) }
        viewPly = null
    }

    /** A move from the board or the typed box. Returns false when it is not accepted. */
    fun onUserMove(mv: MoveInfo, isPremove: Boolean = false): Boolean {
        if (!isLive || result != null || botPending || pending != null || !userToMove) return false
        val fenBefore = game.fen
        val next = game.play(mv.uci) ?: return false
        record(next)
        next.lastMove?.let { env.announceMove(it, userSide, true) }
        val ply = plies
        val uci = next.moves[ply - 1]
        clearHint()
        if (extras.confirmMove && !isPremove) {
            pending = PendingMove(fenBefore, uci, ply)
            return true
        }
        pressClock(userSide)
        afterMove(fenBefore, uci, ply, byUser = true)
        return true
    }

    fun confirmPending() {
        val pc = pending ?: return
        if (result != null) return
        pending = null
        pressClock(userSide)
        afterMove(pc.fenBefore, pc.uci, pc.ply, byUser = true)
    }

    fun undoPending() {
        if (pending == null) return
        pending = null
        record(game.undo(1))
    }

    private fun pressClock(mover: Side) {
        val c = clock ?: return
        if (result != null) return
        if (c.running == null) c.start(mover.other) else c.press()
    }

    private fun afterMove(fenBefore: String, uci: String, ply: Int, byUser: Boolean) {
        lookupOpening()
        renderPracticeNote()
        if (byUser) training?.challenge?.takeIf { it.targetPly == ply }?.let { goal ->
            val solution = Game.of(fenBefore, rules = env.rules)?.legal?.find { it.uci == goal.answer }
            if (solution != null) {
                if (uci == goal.answer) {
                    val p = env.local.progress()
                    env.local.saveProgress(p.copy(solved = (p.solved - goal.id + goal.id).takeLast(100)))
                    env.toast(t("play.mentorLab.success"), ToastKind.Info)
                } else {
                    env.toast(t("play.mentorLab.miss", "move" to solution.san), ToastKind.Info)
                }
            }
        }
        if (checkEnd()) return
        if (byUser) {
            if (opts.coach) coachExplain(fenBefore, uci, ply)
            requestBotMove()
        } else {
            analyzeLive()
        }
        persist()
    }

    fun requestBotMove() {
        if (result != null || disposed) return
        val token = ++botToken
        botJob?.cancel()
        botPending = true
        botError = null
        engine?.stop()
        val moves = game.moves
        botJob = env.scope.launch {
            val t0 = env.now()
            try {
                val bm: BotMoveResp = training?.move(game)?.let { BotMoveResp(uci = it, thinkMs = 650) }
                    ?: withTimeout(30_000) { env.api.post("/api/bot/move", BotMoveReq(bot.id, startFen, moves)) }
                if (token != botToken || disposed || result != null) return@launch
                var wait = bm.thinkMs.coerceIn(0, MAX_THINK_MS) - (env.now() - t0)
                clock?.let { c -> wait = minOf(wait, c.timeOf(botSide) / 40) }
                if (wait > 0) delay(wait)
                if (token != botToken || disposed || result != null) return@launch
                applyBotMove(bm)
            } catch (e: TimeoutCancellationException) {
                failBot(token, t("common.errors.timeout"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failBot(token, e.message?.takeIf { it.isNotBlank() } ?: t("play.status.networkError"))
            }
        }
    }

    private fun failBot(token: Int, message: String) {
        if (token != botToken || disposed) return
        botPending = false
        botError = message
    }

    private fun applyBotMove(bm: BotMoveResp) {
        val fenBefore = game.fen
        val next = if (UCI_RE.matches(bm.uci)) game.play(bm.uci) else null
        botPending = false
        if (next == null) {
            botError = t("play.status.illegalMove")
            return
        }
        record(next)
        next.lastMove?.let { env.announceMove(it, botSide, false) }
        pressClock(botSide)
        if (training?.double == null) bm.chat?.let { botSay(it) }
        afterMove(fenBefore, next.moves[plies - 1], plies, byUser = false)
        runPremove()
    }

    /** Plays the queued premove now that it is the user's turn (dropped if it became illegal). */
    private fun runPremove() {
        val pm = premove ?: return
        premove = null
        if (result != null || !isLive || botPending || !userToMove) return
        val mv = game.legal.firstOrNull { it.from == pm.from && it.to == pm.to && it.promotion == pm.promotion }
            ?: game.legal.firstOrNull { it.from == pm.from && it.to == pm.to && pm.promotion == null && (it.promotion == null || it.promotion == 'q') }
        if (mv == null || !onUserMove(mv, isPremove = true)) {
            if (showEntry) feedback = Feedback(t("play.premove.dropped"), "error")
        }
    }

    // ---- Typed moves --------------------------------------------------------------------------
    /** The typed-move box (web `onTypedMove`). Returns true when the text was used (clear the box). */
    fun onTypedMove(text: String): Boolean {
        val typed = text.trim()
        if (typed.isEmpty() || result != null) return false
        if (pending != null) {
            feedback = Feedback(t("play.typed.confirmFirst"), "error")
            return false
        }
        if (!isLive) goto(plies)
        if (!userToMove || botPending) {
            if (!extras.premoves) {
                feedback = Feedback(t("play.typed.wait", "name" to bot.name), "error")
                return false
            }
            val parts = game.fen.split(' ').toMutableList()
            if (parts.size >= 4) {
                parts[1] = userSide.code.toString()
                parts[3] = "-"
            }
            val probe = Game.of(parts.joinToString(" "), rules = env.rules)?.takeIf { it.state.error == null }
            val pm = probe?.let { parseMoveText(it.legal, typed) }
            if (pm == null) {
                feedback = Feedback(t("play.typed.wait", "name" to bot.name), "error")
                return false
            }
            premove = Premove(pm.from, pm.to, pm.promotion)
            feedback = Feedback(t("play.typed.premoved", "san" to pm.san), "ok")
            return true
        }
        val mv = parseMoveText(game.legal, typed)
        if (mv == null) {
            feedback = Feedback(
                if (looksLikeMove(typed)) t("play.typed.illegal", "move" to typed) else t("play.typed.unknown", "move" to typed),
                "error",
            )
            return false
        }
        if (!onUserMove(mv)) {
            feedback = Feedback(t("play.typed.illegal", "move" to typed), "error")
            return false
        }
        feedback = Feedback(t("play.typed.played", "san" to mv.san), "ok")
        return true
    }

    // ---- Coach mode ---------------------------------------------------------------------------
    private fun coachExplain(fenBefore: String, uci: String, ply: Int) {
        env.scope.launch {
            try {
                val r: ExplainResp = withTimeout(20_000) { env.api.post("/api/mentor/explain", ExplainReq(fenBefore, uci)) }
                if (disposed || game.moves.getOrNull(ply - 1) != uci || fenAt(ply - 1) != fenBefore) return@launch
                val c = r.classification
                if (c != null) cls[ply] = c else cls.remove(ply)
                val san = game.history.getOrNull(ply - 1)?.san.orEmpty()
                var text = r.explanation.ifBlank {
                    if (c != null) t("play.coach.classified", "san" to san, "label" to clsLabel(c)) else t("play.coach.played", "san" to san)
                }
                if (c != null && c !in GOOD_CLS && r.bestMoveSan.isNotBlank() && r.bestMoveSan != san && !text.contains(r.bestMoveSan)) {
                    text += "\n\n" + t("play.coach.betterWas", "san" to r.bestMoveSan)
                }
                coachSay(text, c)
                r.evalAfter?.let { rememberEval(fenAt(ply), it) }
                if (opts.evalBar && r.evalAfter != null && plies == ply && isLive && result == null) setEval(r.evalAfter)
                persist()
            } catch (e: TimeoutCancellationException) {
                coachUnavailable(ply, uci)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                coachUnavailable(ply, uci)
            }
        }
    }

    /** The mentor did not answer: say so quietly in the coach bubble (the game goes on). */
    private fun coachUnavailable(ply: Int, uci: String) {
        if (disposed || game.moves.getOrNull(ply - 1) != uci) return
        coachSay(t("android.play.coachUnavailable"))
    }

    private fun clsLabel(c: String): String = env.i18n().let { if (it.has("ui.cls.$c.label")) it.t("ui.cls.$c.label") else c }

    // ---- Hints --------------------------------------------------------------------------------
    private fun clearHint() {
        hintJob?.cancel()
        hint = HintState()
    }

    val hintEnabled: Boolean get() = result == null && isLive && !botPending && pending == null && userToMove && !hint.loading
    val hintStage2: Boolean get() = hint.fen == game.fen && hint.stage >= 1

    fun onHint() {
        if (!opts.hints || result != null || botPending || !userToMove || hint.loading) return
        if (!isLive) goto(plies)
        val fen = game.fen
        if (hint.fen != fen) hint = HintState(fen)
        if (hint.stage >= 2) return
        if (hint.move != null) {
            advanceHint()
            return
        }
        hint = hint.copy(loading = true)
        hintJob = env.scope.launch {
            try {
                val (uci, _) = bestMoveFor(fen)
                if (disposed || game.fen != fen) return@launch
                val mv = game.legal.firstOrNull { it.uci == uci } ?: throw IllegalStateException(t("play.hint.none"))
                hint = hint.copy(move = mv, loading = false)
                advanceHint()
            } catch (e: TimeoutCancellationException) {
                hintFailed()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                hintFailed()
            }
        }
    }

    private fun hintFailed() {
        if (disposed) return
        hint = hint.copy(loading = false)
        env.toast(t("play.hint.failed"), ToastKind.Warning)
    }

    private fun advanceHint() {
        val mv = hint.move ?: return
        if (hint.fen != game.fen) return
        val stage = hint.stage + 1
        hint = hint.copy(stage = stage)
        if (stage == 1) {
            hintsUsed++
            val pieceKey = "play.pieces.${mv.piece}"
            coachSay(
                t(
                    "play.hint.stage1",
                    "piece" to t(if (env.i18n().has(pieceKey)) pieceKey else "play.pieces.generic"),
                    "square" to mv.from,
                    "hint" to t("play.actions.hint"),
                ),
            )
        } else {
            coachSay(t("play.hint.stage2", "san" to mv.san, "from" to mv.from, "to" to mv.to))
        }
        persist()
    }

    // ---- Takeback -----------------------------------------------------------------------------
    fun onTakeback() {
        if (!canTakeback) {
            env.toast(t("play.takeback.nothing"), ToastKind.Info)
            return
        }
        val n = takebackCount()
        premove = null
        botToken++
        botJob?.cancel()
        botPending = false
        record(game.undo(n))
        takebacksUsed++
        if (plies == 0) openingName = null
        clearHint()
        renderPracticeNote()
        val c = clock
        if (c != null && c.running != null && result == null) c.start(game.turn)
        if (coach != null) coachSay(t("play.takeback.coach"))
        if (!userToMove) requestBotMove() else analyzeLive()
        persist()
    }

    // ---- Browsing -----------------------------------------------------------------------------
    fun goto(p: Int) {
        val target = p.coerceIn(0, plies)
        val next = if (target == plies) null else target
        if (next == viewPly) return
        viewPly = next
        refreshEval()
    }

    fun flip() {
        orientation = orientation.other
    }

    /** "Analyze": the current position on the analysis board. */
    fun openAnalysis() = env.navigate("#/analysis?fen=" + encodeQuery(game.fen))

    // ---- Resign, draw, new game ---------------------------------------------------------------
    fun resign() {
        if (result != null) return
        endGame(if (userSide == Side.White) "0-1" else "1-0", "resignation")
    }

    val canOfferDraw: Boolean get() = result == null && playedPlies >= 2

    fun offerDraw() {
        if (result != null || playedPlies < 2 || drawLoading) return
        if (plies - drawOfferPly < DRAW_OFFER_COOLDOWN_PLIES) {
            env.toast(t("play.draw.cooldown", "name" to bot.name), ToastKind.Info)
            return
        }
        drawOfferPly = plies
        drawLoading = true
        env.scope.launch {
            var score: Score? = null
            try {
                val fen = game.fen
                score = if (analysis.fen == fen && analysis.score != null) analysis.score else bestMoveFor(fen).second
            } catch (e: TimeoutCancellationException) {
                score = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                score = null
            } finally {
                drawLoading = false
            }
            if (disposed || result != null) return@launch
            val nearZero = score?.cp != null && kotlin.math.abs(score.cp!!) <= 50
            val moveNo = fenAt(plies).split(' ').getOrNull(5)?.toIntOrNull() ?: ((plies + 1) / 2)
            if (nearZero && moveNo > 30) {
                botSay(t("play.draw.accept"))
                endGame("1/2-1/2", "agreement")
            } else {
                botSay(if (moveNo <= 30) t("play.draw.tooEarly") else t("play.draw.decline"))
                env.toast(t("play.draw.declined", "name" to bot.name), ToastKind.Info)
                persist()
            }
        }
    }

    /** "New game" needs a resignation first (web `onNewGame`). */
    val newGameNeedsResign: Boolean get() = result == null && playedPlies >= 2

    /** Leave this game for a new one: resign (counted) or drop a barely started game. */
    fun abandonForNewGame() {
        if (result != null) return
        if (playedPlies >= 2) {
            endGame(if (userSide == Side.White) "0-1" else "1-0", "resignation", silent = true)
        } else {
            discarded = true
            env.local.remove(PLAY_SAVE_KEY)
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

    fun userOutcome(): String = when (val r = result) {
        null, "1/2-1/2" -> "draw"
        else -> if ((r == "1-0") == (userSide == Side.White)) "win" else "loss"
    }

    fun resultHeadline(): String = when (userOutcome()) {
        "win" -> t("play.result.youWon")
        "loss" -> t("play.result.botWon", "name" to bot.name)
        else -> t("play.result.draw")
    }

    fun endGame(r: String, term: String, silent: Boolean = false) {
        if (result != null) return
        if (pending != null) {
            pending = null
            record(game.undo(1))
        }
        premove = null
        result = r
        termination = term
        botToken++
        botJob?.cancel()
        botPending = false
        clock?.pause()
        engine?.stop()
        clearHint()
        viewPly = null
        env.local.remove(PLAY_SAVE_KEY)
        if (r == "1/2-1/2") rememberEval(game.fen, Score(cp = 0))
        else if (term == "checkmate") rememberEval(game.fen, Score(mate = 0), if (r == "1-0") Side.Black else Side.White)
        showEval(game.fen)
        val o = userOutcome()
        if (readManually || voice && opts.coach) env.silence()
        training?.fixture?.let { fixture ->
            val before = env.local.progress()
            val after = before.finish(fixture, bot.id, o)
            env.local.saveProgress(after)
            careerUpdate = when {
                after.cups > before.cups -> t("play.mentorLab.champion")
                after.season > before.season -> t("play.mentorLab.retryCup")
                else -> after.score(env.i18n())
            }
        }
        if (!silent) {
            env.announce(
                when (o) {
                    "win" -> t(if (term == "checkmate") "a11y.result.youWinMate" else "a11y.result.youWin")
                    "loss" -> t("a11y.result.youLose")
                    else -> t("a11y.result.draw")
                },
                true,
            )
            env.sound("gameEnd")
            botSay(t(if (o == "win") "play.botChat.userWon" else if (o == "loss") "play.botChat.userLost" else "play.botChat.draw"))
        }
        savePromise = env.bgScope.async { saveGame() }
        if (!silent) {
            env.scope.launch {
                delay(if (term == "checkmate") 650 else 250)
                if (!disposed) showGameOver = true
            }
        }
    }

    /** The `POST /api/games` body (web `saveGame`). */
    fun saveBody(): NewGame {
        val userName = env.profile()?.name?.takeIf { it.isNotBlank() } ?: t("play.you")
        val tags = mutableListOf("vs-bot")
        if (career) tags += "career"
        if (training?.double != null) tags += "double"
        if (training?.challenge != null) tags += "training"
        if (hintsUsed > 0 || takebacksUsed > 0) tags += "assisted"
        if (opts.coach) tags += "coach"
        if (customStart) tags += "custom-position"
        if (practice != null) tags += "opening-practice"
        if (extras.blindfold) tags += "blindfold"
        val notes = mutableListOf<String>()
        if (hintsUsed > 0) notes += t("play.notes.hints", "count" to hintsUsed)
        if (takebacksUsed > 0) notes += t("play.notes.takebacks", "count" to takebacksUsed)
        practice?.let { notes += t("practice.notes", "name" to it.name.ifBlank { t("practice.yourLine") }) }
        return NewGame(
            white = if (userSide == Side.White) userName else bot.name,
            black = if (userSide == Side.Black) userName else bot.name,
            result = result ?: "*",
            termination = termination,
            startFen = startFen,
            moves = game.moves,
            botId = if (training?.double != null) null else bot.id,
            userColor = if (userSide == Side.White) "white" else "black",
            timeControl = if (tc.id == "none") null else tc.id,
            openingName = openingName,
            notes = notes.joinToString(" · "),
            tags = tags,
        )
    }

    private suspend fun saveGame(): Long? {
        savedId?.let { return it }
        if (playedPlies < 2) return null // aborted games are not saved (like chess.com)
        return try {
            val rec: SavedRecord = withTimeout(20_000) { env.api.post("/api/games", saveBody()) }
            val id = rec.id ?: return null
            savedId = id
            if (!disposed) env.toast(t("play.save.saved"), ToastKind.Success)
            if (training == null) env.bgScope.launch { reportResult(id) }
            id
        } catch (e: TimeoutCancellationException) {
            if (!disposed) env.toast(t("play.save.failed", "message" to t("common.errors.timeout")), ToastKind.Error)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!disposed) env.toast(t("play.save.failed", "message" to (e.message?.takeIf { it.isNotBlank() } ?: t("play.save.serverError"))), ToastKind.Error)
            null
        }
    }

    /** Callback for a fresh rating estimate (the setup screen shows it). */
    var onEstimate: ((AdaptiveEstimate) -> Unit)? = null

    private suspend fun reportResult(gameId: Long) {
        try {
            val r: AdaptiveResult = withTimeout(15_000) { env.api.post("/api/adaptive/result", mapOf("game_id" to gameId)) }
            r.estimate?.let { onEstimate?.invoke(it) }
            if (disposed) return
            ratingUpdate = r
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
        } catch (_: Exception) {
            // The estimate is a bonus: stay quiet.
        }
    }

    /** Waits for the saved game and opens its review (web `goReview`). */
    suspend fun goReview(): Boolean {
        var id = savePromise?.await()
        if (id == null && playedPlies >= 2) {
            val p = env.bgScope.async { saveGame() }
            savePromise = p
            id = p.await()
        }
        if (id == null) {
            if (playedPlies < 2) env.toast(t("play.save.tooShort"), ToastKind.Info)
            return false
        }
        env.navigate("#/review/$id")
        return true
    }

    /** The next game's setup: same options, colour swapped when it was random (web `rematch`). */
    fun rematchConfig(): PlayConfig {
        val nextColor = if (colorChoice == "random") userSide.other else userSide
        val lvl = ratingUpdate?.estimate?.botLevel
        val nextBot = if (bot.id == ADAPTIVE_ID && lvl != null) bot.copy(elo = lvl) else bot
        return PlayConfig(nextBot, nextColor.code, colorChoice, opts, extras, tc.id, startFen, practice, training = training?.takeUnless { career })
    }

    // ---- Persistence --------------------------------------------------------------------------
    /** Keeps the unfinished game (web `persist`). */
    fun persist() {
        if (result != null || ended || discarded || playedPlies <= 0) return
        val moves = if (pending != null) game.moves.dropLast(1) else game.moves
        if (moves.isEmpty()) return
        val times = clock?.times()
        val clsList = (0..plies).map { cls[it] }
        env.local.write(
            PLAY_SAVE_KEY,
            SavedPlayGame.serializer(),
            SavedPlayGame(
                v = 1,
                training = training,
                bot = bot,
                userColor = userSide.code.toString(),
                colorChoice = colorChoice,
                startFen = startFen,
                moves = moves,
                opts = opts,
                extras = extras,
                tcId = tc.id,
                clocks = times?.let { SavedClocks(it.first, it.second) },
                hintsUsed = hintsUsed,
                takebacksUsed = takebacksUsed,
                cls = clsList,
                openingName = openingName,
                drawOfferPly = drawOfferPly,
                practice = practice?.let { SavedPractice(it.id, it.name, it.moves, it.book, it.color) },
                updatedAt = env.nowIso(),
            ),
        )
    }
}
