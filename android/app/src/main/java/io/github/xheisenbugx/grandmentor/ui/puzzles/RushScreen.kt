package io.github.xheisenbugx.grandmentor.ui.puzzles

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.formatClock
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Rush modes: run length (0 = survival, no clock) and icon. Labels: `puzzles.rush.modes.<key>.*`. */
enum class RushMode(val key: String, val ms: Long, val icon: String) {
    Three("3", 180_000, "timer"),
    Five("5", 300_000, "clock"),
    Survival("survival", 0, "shield"),
    ;

    companion object {
        fun of(key: String?): RushMode = entries.firstOrNull { it.key == key } ?: Three
    }
}

/** One attempted puzzle of a run. */
data class RushResult(val puzzle: Puzzle, val solved: Boolean)

/** How a run ended. */
enum class RushEnd(val key: String) {
    Time("puzzles.rush.end.reasonTime"),
    Strikes("puzzles.rush.end.reasonStrikes"),
    Empty("puzzles.rush.end.reasonEmpty"),
    Quit("puzzles.rush.end.reasonQuit"),
}

data class RushSummary(val mode: RushMode, val score: Int, val results: List<RushResult>, val reason: RushEnd, val isPb: Boolean, val modeBest: Int, val overall: Int)

/**
 * Keep difficulty climbing: new puzzles sorted by rating, preferring those at least as hard as the
 * last one queued minus 50 (when at least 5 qualify). Web `fetchMore`.
 */
fun rushPick(fetched: List<Puzzle>, seen: Set<String>, lastQueued: Int?, lastRating: Int): List<Puzzle> {
    val fresh = fetched.filter { validPuzzle(it) && it.id !in seen }.sortedBy { it.rating ?: 0 }
    if (fresh.isEmpty()) return emptyList()
    val floor = (lastQueued ?: lastRating) - 50
    val harder = fresh.filter { (it.rating ?: 0) >= floor }
    return if (harder.size >= 5) harder else fresh
}

/** The turn bar of a run. */
data class RushBar(val tone: Tone, val text: String, val icon: String? = null, val side: Side? = null, val spinner: Boolean = false)

/** One run (web `startRun`): clock, score, three strikes, the result tiles and the puzzle queue. */
@Stable
class RushRun(
    val mode: RushMode,
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
    private val onEnd: (RushRun, RushEnd) -> Unit,
    private val onEmpty: () -> Unit,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    var score by mutableIntStateOf(0)
        private set
    var strikes by mutableIntStateOf(0)
        private set
    val results = mutableStateListOf<RushResult>()
    private val queue = ArrayDeque<Puzzle>()
    private val seen = HashSet<String>()
    private var fetching: Deferred<Unit>? = null
    private var exhausted = false
    private var lastRating = 0
    var ended by mutableStateOf(false)
        private set
    private var current: Puzzle? = null
    private var startedAt = 0L
    private var deadline = 0L
    private var clockJob: Job? = null
    /** Shown on the clock: time left (timed modes) or elapsed (survival). */
    var clockMs by mutableLongStateOf(mode.ms)
        private set
    var bar by mutableStateOf(RushBar(Tone.Neutral, i18n().t("puzzles.rush.getReady"), spinner = true))
        private set
    var bump by mutableIntStateOf(0)
        private set

    val runner: PuzzleRunner = PuzzleRunner(
        scope,
        RunnerHooks(
            onReady = { bar = RushBar(Tone.Neutral, toMove(i18n(), runnerColor()), side = runnerColor()) },
            onCorrect = { bar = RushBar(Tone.Good, i18n().t("puzzles.rush.correct"), icon = "check") },
            onSolved = {
                if (!ended) {
                    score++
                    bump++
                    addTile(true)
                    bar = RushBar(Tone.Good, i18n().t("puzzles.rush.solved"), icon = "check")
                    later(420) { nextPuzzle() }
                }
            },
            onWrong = {
                if (!ended) {
                    strikes++
                    addTile(false)
                    bar = RushBar(Tone.Bad, if (strikes >= 3) i18n().t("puzzles.rush.strikeThree") else i18n().t("puzzles.rush.strikeN", "n" to strikes), icon = "x-circle")
                    if (strikes >= 3) later(800) { endRun(RushEnd.Strikes) } else later(800) { nextPuzzle() }
                }
            },
            onError = { if (!ended) later(200) { nextPuzzle() } },
        ),
        RunnerOpts(firstMoveDelay = 320, replyDelay = 260, allowRetry = false),
        env.rules,
        env.sound,
        announceMove,
    )

    private val timers = mutableListOf<Job>()

    private fun runnerColor(): Side = runner.userColor

    private fun later(ms: Long, fn: () -> Unit) {
        timers.removeAll { !it.isActive }
        timers += scope.launch {
            delay(ms)
            fn()
        }
    }

    private fun addTile(ok: Boolean) {
        val p = current ?: return
        results.add(RushResult(p, ok))
    }

    private fun fetchMore(): Deferred<Unit>? {
        fetching?.let { return it }
        if (exhausted) return null
        val d = scope.async {
            try {
                val list = env.api.get<List<Puzzle>>("/api/puzzles/rush?count=40")
                val picked = rushPick(list, seen, queue.lastOrNull()?.rating, lastRating)
                if (picked.isEmpty()) {
                    exhausted = true
                } else {
                    for (p in picked) {
                        seen += p.id
                        queue.addLast(p)
                    }
                }
            } catch (e: Throwable) {
                if (e.isCancel()) throw e
                if (queue.isEmpty()) {
                    toast(i18n().t("puzzles.errors.loadPuzzlesFailed", "message" to e.text), ToastKind.Error)
                    exhausted = true
                }
            } finally {
                fetching = null
            }
        }
        fetching = d
        return d
    }

    fun nextPuzzle() {
        if (ended) return
        scope.launch {
            if (queue.size < 10) fetchMore()
            if (queue.isEmpty()) {
                runner.pause()
                fetching?.await()
                if (ended) return@launch
                if (queue.isEmpty()) {
                    endRun(RushEnd.Empty)
                    return@launch
                }
            }
            val p = queue.removeFirst()
            current = p
            lastRating = p.rating ?: lastRating
            bar = bar.copy(tone = Tone.Neutral)
            runner.load(p)
        }
    }

    private fun tick() {
        val now = clock()
        if (mode.ms > 0) {
            val left = maxOf(0L, deadline - now)
            clockMs = left
            if (left <= 0) endRun(RushEnd.Time)
        } else {
            clockMs = now - startedAt
        }
    }

    /** Fetch the first batch, then start the clock with the first puzzle. */
    fun boot() {
        scope.launch {
            fetchMore()?.await()
            if (ended) return@launch
            if (queue.isEmpty()) {
                onEmpty()
                return@launch
            }
            startedAt = clock()
            deadline = startedAt + mode.ms
            clockJob = scope.launch {
                while (isActive && !ended) {
                    tick()
                    delay(100)
                }
            }
            env.sound("notify")
            nextPuzzle()
        }
    }

    fun endRun(reason: RushEnd) {
        if (ended) return
        ended = true
        clockJob?.cancel()
        timers.forEach { it.cancel() }
        runner.destroy()
        env.sound("gameEnd")
        onEnd(this, reason)
    }

    fun dispose() {
        clockJob?.cancel()
        timers.forEach { it.cancel() }
        runner.destroy()
    }
}

sealed interface RushView {
    data object Select : RushView
    data class Run(val run: RushRun) : RushView
    data class End(val summary: RushSummary) : RushView
    data object Empty : RushView
}

/** Puzzle Rush (web `mountRush`): mode select → run → end screen. Bests live on the server. */
@Stable
class RushModel(
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    private val announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    var view by mutableStateOf<RushView>(RushView.Select)
        private set
    val bests = mutableStateMapOf<String, Int>()
    var serverBest by mutableIntStateOf(0)
        private set

    fun best(mode: RushMode): Int = bests[mode.key]?.takeIf { it > 0 } ?: 0

    private fun setBests(map: Map<String, Int>?) {
        map?.forEach { (k, v) -> bests[k] = v }
    }

    /** Older builds kept bests on the device only; they are merged once (server keeps the max) and removed. */
    fun loadBests() {
        scope.launch {
            try {
                var res = env.api.get<RushBests>("/api/puzzles/rush/bests")
                setBests(res.bests)
                val legacy = RushMode.entries.mapNotNull { m ->
                    env.local?.string("gm.puzzles.rush.best.${m.key}")?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 }?.let { m.key to minOf(it, 10000) }
                }.toMap()
                if (legacy.isNotEmpty()) {
                    res = env.api.post<RushBestsBody, RushBests>("/api/puzzles/rush/bests", RushBestsBody(legacy))
                    setBests(res.bests)
                    for (k in legacy.keys) env.local?.remove("gm.puzzles.rush.best.$k")
                }
                serverBest = maxOf(serverBest, res.overall)
            } catch (e: Throwable) {
                if (e.isCancel()) throw e
            }
        }
    }

    fun showSelect() {
        (view as? RushView.Run)?.run?.dispose()
        view = RushView.Select
    }

    fun start(mode: RushMode) {
        (view as? RushView.Run)?.run?.dispose()
        val run = RushRun(mode, env, scope, announceMove, toast, i18n, ::finish, { view = RushView.Empty })
        view = RushView.Run(run)
        run.boot()
    }

    private fun finish(run: RushRun, reason: RushEnd) {
        val mode = run.mode
        val score = run.score
        val results = run.results.toList()
        scope.launch {
            var prevBest = best(mode)
            var best = maxOf(serverBest, score)
            try {
                val res = withContext(NonCancellable) { env.api.post<RushScoreBody, RushScoreResult>("/api/puzzles/rush", RushScoreBody(score, mode.key)) }
                res.best?.let { best = it }
                res.previousModeBest?.let { prevBest = it }
            } catch (e: Throwable) {
                if (e.isCancel()) return@launch
            }
            if (!isActive) return@launch
            val isPb = score > prevBest && score > 0
            val modeBest = maxOf(prevBest, score)
            bests[mode.key] = modeBest
            serverBest = maxOf(serverBest, best)
            view = RushView.End(RushSummary(mode, score, results, reason, isPb, modeBest, serverBest))
        }
    }

    fun dispose() {
        (view as? RushView.Run)?.run?.dispose()
    }
}

@Composable
internal fun RushScreen() {
    val env = puzzleEnv()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val i18nNow by rememberUpdatedState(i18n())
    val announce = rememberMoveAnnouncer()
    val model = remember { RushModel(env, scope, announce, { s, k -> toaster.show(s, k) }, { i18nNow }) }
    LaunchedEffect(model) { model.loadBests() }
    DisposableEffect(model) { onDispose { model.dispose() } }
    when (val v = model.view) {
        RushView.Select -> RushSelect(model)
        is RushView.Run -> RushRunView(v.run)
        is RushView.End -> RushEndView(model, v.summary)
        RushView.Empty -> ScrollPage {
            PzCard(Modifier.fillMaxWidth()) {
                EmptyState("puzzle", t("puzzles.rush.emptyTitle"), t("puzzles.rush.emptyText")) {
                    LinkButton(t("puzzles.rush.backToPuzzles"), "#/puzzles", ButtonKind.Primary)
                }
            }
        }
    }
}

@Composable
private fun StrikeBox(on: Boolean, large: Boolean) {
    val c = gm
    val size: Dp = if (large) 44.dp else 30.dp
    val (bg, fg, border) = when {
        large -> Triple(c.dangerSoft, c.dangerText, Color.Transparent)
        on -> Triple(c.dangerFill, Color.White, c.danger)
        else -> Triple(c.surface3, c.textSubtle, c.border)
    }
    val s = if (on && !large) popIn(on) else 1f
    Box(
        Modifier.scale(s).size(size).clip(RoundedCornerShape(Radius.sm)).background(bg).border(1.dp, border, RoundedCornerShape(Radius.sm)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(GmIcons.icon("x"), null, tint = fg, modifier = Modifier.size(if (large) 24.dp else 18.dp).alpha(if (large || on) 1f else 0.35f))
    }
}

@Composable
private fun RushSelect(model: RushModel) {
    val c = gm
    ScrollPage {
        PzPageHeader(t("puzzles.rushTitle"), t("puzzles.rush.subtitle"), "bolt", listOf(t("puzzles.title") to "#/puzzles", t("puzzles.rushTitle") to null))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth
            Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                PzCard(Modifier.fillMaxWidth()) {
                    WrapRow(gap = Space.s5) {
                        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(Space.s2)) { repeat(3) { StrikeBox(on = true, large = true) } }
                        Column(Modifier.widthIn(min = 200.dp, max = if (w > 700.dp) w - 420.dp else w)) {
                            Text(t("puzzles.rush.strikesTitle"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
                            Text(t("puzzles.rush.strikesText"), color = c.textMuted, fontSize = FontSize.sm, modifier = Modifier.padding(top = Space.s1))
                        }
                        Column(horizontalAlignment = if (w >= 700.dp) Alignment.End else Alignment.Start) {
                            StatLabel(t("puzzles.rush.allTimeBest"))
                            Text("${model.serverBest}", fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
                        }
                    }
                }
                CardGrid(RushMode.entries, grid3Columns(w)) { m, mod ->
                    val (bg, fg) = when (m) {
                        RushMode.Three -> c.warningSoft to c.warningText
                        RushMode.Five -> c.infoSoft to c.infoText
                        RushMode.Survival -> c.accentSoft to c.accentText
                    }
                    PzCard(mod, onClick = { model.start(m) }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            IconTile(m.icon, bg, fg)
                            Text(t("puzzles.rush.modes.${m.key}.label"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
                            Text(t("puzzles.rush.modes.${m.key}.desc"), fontSize = FontSize.sm, color = c.textMuted)
                            Spacer(Modifier.weight(1f))
                        }
                        Row(
                            Modifier.padding(top = Space.s2).fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = Space.s3, vertical = Space.s2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(t("puzzles.rush.best"), fontSize = FontSize.sm, color = c.textSubtle, modifier = Modifier.weight(1f))
                            Text("${model.best(m)}", fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RushTiles(results: List<RushResult>, min: Dp, end: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = i18n()
    val env = puzzleEnv()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = maxOf(1, ((maxWidth.value + 6) / (min.value + 6)).toInt())
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((ri, row) in results.chunked(cols).withIndex()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { ci, r ->
                        val n = ri * cols + ci + 1
                        val rating = r.puzzle.rating
                        val label = if (end) {
                            i18n.t(if (r.solved) "puzzles.rush.end.tileSolved" else "puzzles.rush.end.tileMissed", "n" to n, "rating" to (rating ?: ""))
                        } else {
                            i18n.t(if (r.solved) "puzzles.rush.tileSolved" else "puzzles.rush.tileMissed", "rating" to (rating ?: ""))
                        }
                        val s = if (end) 1f else popIn(n)
                        Row(
                            Modifier
                                .weight(1f)
                                .scale(s)
                                .height(34.dp)
                                .clip(RoundedCornerShape(Radius.sm))
                                .background(if (r.solved) c.success else c.danger)
                                .clickable(role = Role.Button) { nav.go(analysisHref(solveFen(r.puzzle, env.rules))) }
                                .clearAndSetSemantics { contentDescription = label },
                            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(GmIcons.icon(if (r.solved) "check" else "x"), null, tint = c.textInverse, modifier = Modifier.size(13.dp))
                            Text(rating?.toString() ?: "", color = c.textInverse, fontSize = FontSize.xs, fontWeight = FontWeight.Bold)
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RushRunView(run: RushRun) {
    val c = gm
    val bar = run.bar
    AnnounceOnChange(bar.text)
    PuzzleGameLayout(
        turnBar = { compact ->
            TurnBar(bar.tone, compact) { TurnBarContent(bar.text, icon = bar.icon, side = bar.side, spinner = bar.spinner) }
        },
        board = { mod -> RunnerBoard(run.runner, 0, mod) },
        toolbar = { Text(t("puzzles.rush.harder"), fontSize = FontSize.sm, color = c.textSubtle) },
        onKey = { k -> if (k == 'f') { run.runner.flip(); true } else false },
    ) { mod, info ->
        SidePanel(
            icon = "bolt",
            title = t("puzzles.rush.panelTitle", "mode" to t("puzzles.rush.modes.${run.mode.key}.short")),
            modifier = mod,
            scrollBody = info.wide,
            footer = {
                GmButton(t("puzzles.rush.endRun"), { run.endRun(RushEnd.Quit) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("flag"), enabled = !run.ended)
            },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    StatLabel(if (run.mode.ms > 0) t("puzzles.rush.timeLeft") else t("puzzles.rush.time"))
                    val left = run.clockMs
                    val low = run.mode.ms > 0 && left < 15_000 && !run.ended
                    Text(
                        formatClock(left, tenths = run.mode.ms > 0 && left < 10_000),
                        fontSize = FontSize.x3l,
                        fontWeight = FontWeight.Black,
                        color = if (low) c.dangerText else c.text,
                        lineHeight = 36.sp,
                        modifier = Modifier.alpha(pulseAlpha(low && !reducedMotion())),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    StatLabel(t("puzzles.rush.score"))
                    val bump = remember { Animatable(1f) }
                    val reduced = reducedMotion()
                    LaunchedEffect(run.bump) {
                        if (run.bump == 0 || reduced) return@LaunchedEffect
                        bump.animateTo(1.18f, tween(140))
                        bump.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 600f))
                    }
                    Text(
                        "${run.score}",
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .scale(bump.value)
                            .clip(RoundedCornerShape(Radius.lg))
                            .background(c.primarySoft)
                            .widthIn(min = 84.dp)
                            .padding(horizontal = Space.s3, vertical = Space.s1),
                        color = c.primaryText,
                        fontSize = FontSize.x4l,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        lineHeight = 48.sp,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatLabel(t("puzzles.rush.strikes"), Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) { for (i in 0 until 3) StrikeBox(on = i < run.strikes, large = false) }
            }
            RunnerMoveInput(run.runner)
            StatLabel(t("puzzles.rush.results"))
            RushTiles(run.results, 56.dp, end = false)
        }
    }
}

@Composable
private fun RushEndView(model: RushModel, s: RushSummary) {
    val c = gm
    val modeLabel = t("puzzles.rush.modes.${s.mode.key}.label")
    val solved = s.results.count { it.solved }
    val hardest = s.results.filter { it.solved }.maxOfOrNull { it.puzzle.rating ?: 0 } ?: 0
    val title = t(if (s.isPb) "puzzles.rush.end.newBest" else if (s.score > 0) "puzzles.rush.end.niceRun" else "puzzles.rush.end.keepPractising")
    AnnounceOnChange("${s.score}. $title", assertive = true)
    ScrollPage(maxWidth = 720.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = Space.s2)) {
            val narrow = maxWidth < 520.dp
            PzCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                    Column(Modifier.fillMaxWidth().padding(top = Space.s2, bottom = Space.s3), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("puzzles.rush.end.header", "mode" to modeLabel, "reason" to t(s.reason.key)), color = c.textSubtle, fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, textAlign = TextAlign.Center)
                        Text(
                            "${s.score}",
                            modifier = Modifier.scale(popIn(s)).padding(vertical = Space.s2),
                            fontSize = if (narrow) 64.sp else 88.sp,
                            lineHeight = if (narrow) 68.sp else 92.sp,
                            fontWeight = FontWeight.Black,
                            color = c.primaryText,
                            letterSpacing = (-2).sp,
                        )
                        Text(title, fontSize = FontSize.x3l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center, lineHeight = 40.sp, modifier = Modifier.semantics { heading() })
                        Text(
                            if (s.isPb) t("puzzles.rush.end.beatBest") else t("puzzles.rush.end.modeBest", "mode" to t("puzzles.rush.modes.${s.mode.key}.short"), "best" to s.modeBest),
                            color = c.textMuted,
                            fontSize = FontSize.md,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        for ((label, value) in listOf(
                            t("puzzles.rush.end.solved") to "$solved",
                            t("puzzles.rush.end.hardest") to (if (hardest > 0) "$hardest" else "—"),
                            t("puzzles.rush.allTimeBest") to "${s.overall}",
                        )) {
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(Space.s3).semantics(mergeDescendants = true) {},
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                StatLabel(label, align = TextAlign.Center)
                                Text(value, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
                            }
                        }
                    }
                    if (s.results.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            StatLabel(t("puzzles.rush.end.review"))
                            RushTiles(s.results, 64.dp, end = true)
                        }
                    }
                    WrapRow(Modifier.fillMaxWidth().padding(bottom = Space.s1), center = true) {
                        GmButton(t("puzzles.rush.end.playAgain"), { model.start(s.mode) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("refresh"))
                        GmButton(t("puzzles.rush.end.changeMode"), { model.showSelect() }, kind = ButtonKind.Secondary, icon = GmIcons.icon("grid"))
                        LinkButton(t("puzzles.rush.end.allPuzzles"), "#/puzzles", ButtonKind.Ghost, icon = "puzzle")
                    }
                }
            }
            if (s.isPb) ConfettiRain(Modifier.matchParentSize().clip(RoundedCornerShape(Radius.lg)))
        }
    }
}
