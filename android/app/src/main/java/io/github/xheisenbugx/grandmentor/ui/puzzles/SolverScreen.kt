package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One puzzle of the session (web `st.history`). */
data class SessionEntry(val puzzle: Puzzle, val solved: Boolean)

/**
 * The rated solver and the daily puzzle (web `mountSolver`): rating with animated delta, streak,
 * stopwatch, theme filter chips, session history, hints, solution and retry.
 */
@Stable
class SolverModel(
    val daily: Boolean,
    initialTheme: String,
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    announceMove: (MoveInfo, Side, Boolean) -> Unit,
    /** Shows a toast (already translated text). */
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    var theme by mutableStateOf(initialTheme)
        private set
    var puzzle: Puzzle? by mutableStateOf(null)
        private set
    var rated by mutableStateOf(!daily)
        private set
    var failed by mutableStateOf(false)
        private set
    private var recorded = false
    var rating: Int? by mutableStateOf(null)
        private set
    var ratingFrom: Int? by mutableStateOf(null)
        private set
    var delta: Int? by mutableStateOf(null)
        private set
    var deltaSeq by mutableIntStateOf(0)
        private set
    var streak by mutableIntStateOf(0)
        private set
    var bestStreak by mutableIntStateOf(0)
        private set
    val history = mutableStateListOf<SessionEntry>()
    var feedback by mutableStateOf(Feedback.Loading)
        private set
    /** Error text: a translation key (`isKey`) or the server's message. */
    var error: Pair<String, Boolean>? by mutableStateOf(null)
        private set
    var hintStage by mutableIntStateOf(0)
        private set
    var hintPiece by mutableStateOf("puzzles.pieces.unknown")
        private set
    var shake by mutableIntStateOf(0)
        private set
    var themes by mutableStateOf<List<ThemeCount>>(emptyList())
        private set
    var dailyStreak: Int? by mutableStateOf(null)
        private set
    var dailyDone by mutableStateOf(env.local?.string(dailyKey(env.now())) == "1")
        private set
    val stopwatch = Stopwatch()
    private var fetchSeq = 0

    val runner = PuzzleRunner(
        scope,
        RunnerHooks(
            onReady = {
                stopwatch.run()
                if (feedback == Feedback.Loading || feedback == Feedback.Error) feedback = Feedback.Ready
                hintStage = 0
            },
            onCorrect = {
                feedback = Feedback.Correct
                hintStage = 0
            },
            onWrong = {
                feedback = Feedback.Wrong
                hintStage = 0
                markFailed()
                shake++
            },
            onSolved = {
                stopwatch.stop()
                feedback = if (failed) Feedback.SolvedLate else Feedback.Solved
                if (!failed) {
                    streak++
                    bestStreak = maxOf(bestStreak, streak)
                    if (rated) record(true)
                    pushHistory(true)
                }
                if (daily) {
                    env.local?.putString(dailyKey(env.now()), "1")
                    dailyDone = true
                    toast(i18n().t("puzzles.solver.dailyToast"), ToastKind.Success)
                }
            },
            onSolutionDone = { feedback = Feedback.Solution },
            onError = { key ->
                stopwatch.stop()
                feedback = Feedback.Error
                error = key to true
            },
        ),
        RunnerOpts(),
        env.rules,
        env.sound,
        announceMove,
    )

    private fun markFailed() {
        if (failed) return
        failed = true
        streak = 0
        if (rated) record(false)
        pushHistory(false)
    }

    private fun pushHistory(solved: Boolean) {
        val p = puzzle ?: return
        if (!rated) return
        history.add(SessionEntry(p, solved))
        while (history.size > 30) history.removeAt(0)
    }

    private fun record(solved: Boolean) {
        val p = puzzle ?: return
        if (recorded) return
        recorded = true
        val ms = stopwatch.ms
        scope.launch {
            try {
                // Like the web's keepalive: the attempt is saved even if the page is left meanwhile.
                val res = withContext(NonCancellable) {
                    env.api.post<AttemptBody, RatingResult>("/api/puzzles/${java.net.URLEncoder.encode(p.id, "UTF-8")}/attempt", AttemptBody(solved, ms))
                }
                if (!isActive) return@launch
                val from = rating ?: Math.round(res.rating - res.delta).toInt()
                ratingFrom = from
                rating = Math.round(res.rating).toInt()
                delta = Math.round(res.delta).toInt()
                deltaSeq++
            } catch (e: Throwable) {
                if (e.isCancel() || !isActive) return@launch
                toast(i18n().t("puzzles.errors.saveFailed", "message" to e.text), ToastKind.Warning)
            }
        }
    }

    fun start(p: Puzzle, rated: Boolean = !daily) {
        puzzle = p
        this.rated = rated
        failed = false
        recorded = false
        feedback = Feedback.Loading
        hintStage = 0
        delta = null
        stopwatch.reset()
        runner.load(p)
    }

    fun nextPuzzle() {
        if (daily) return
        val seq = ++fetchSeq
        runner.pause()
        feedback = Feedback.Loading
        puzzle = null
        stopwatch.reset()
        val prevId = history.lastOrNull()?.puzzle?.id
        val path = "/api/puzzles/next" + if (theme.isNotEmpty()) "?theme=" + java.net.URLEncoder.encode(theme, "UTF-8") else ""
        scope.launch {
            try {
                var p = env.api.get<Puzzle>(path)
                if (validPuzzle(p) && p.id == prevId) {
                    val again = runCatching { env.api.get<Puzzle>(path) }.getOrNull()
                    if (validPuzzle(again)) p = again!!
                }
                if (seq != fetchSeq) return@launch
                if (!validPuzzle(p)) {
                    feedback = Feedback.Error
                    error = "puzzles.errors.noPuzzleForTheme" to true
                    return@launch
                }
                start(p, rated = true)
            } catch (e: Throwable) {
                if (e.isCancel() || seq != fetchSeq) return@launch
                feedback = Feedback.Error
                error = if ((e as? ApiException)?.status == 404) "puzzles.errors.noThemeMatch" to true else e.text to false
            }
        }
    }

    fun loadDaily() {
        feedback = Feedback.Loading
        scope.launch {
            try {
                val p = env.api.get<Puzzle>("/api/puzzles/daily")
                if (!validPuzzle(p)) {
                    feedback = Feedback.Error
                    error = "puzzles.errors.dailyUnavailable" to true
                    return@launch
                }
                start(p, rated = false)
            } catch (e: Throwable) {
                if (e.isCancel()) return@launch
                feedback = Feedback.Error
                error = e.text to false
            }
        }
    }

    fun hint() {
        val stage = runner.hint()
        if (stage == 0) return
        if (rated) markFailed()
        hintStage = stage
        hintPiece = runner.hintPieceKey()
    }

    fun solution() {
        if (rated) markFailed()
        stopwatch.stop()
        hintStage = 0
        runner.showSolution()
        feedback = Feedback.Solution
    }

    fun retry() {
        if (puzzle == null) return
        val keepFailed = failed
        feedback = Feedback.Loading
        hintStage = 0
        runner.retry()
        failed = keepFailed || rated // a retried rated puzzle never counts again
        if (rated) recorded = true
    }

    fun pickTheme(value: String) {
        if (theme == value) return
        theme = value
        nextPuzzle()
    }

    fun boot() {
        if (daily) {
            loadDaily()
            scope.launch { runCatching { env.api.get<PuzzleProfile>("/api/profile") }.getOrNull()?.let { dailyStreak = it.streakDays } }
        } else {
            scope.launch {
                val pr = runCatching { env.api.get<PuzzleProfile>("/api/profile") }.getOrNull()
                val r = pr?.puzzleRating
                if (r != null && r.isFinite() && rating == null) rating = Math.round(r).toInt()
            }
            scope.launch { themes = runCatching { env.api.get<List<ThemeCount>>("/api/puzzles/themes") }.getOrDefault(emptyList()) }
            nextPuzzle()
        }
    }

    /** Chip themes: the 14 most common, the current one first if it isn't among them. */
    fun chipThemes(): List<String> {
        val top = filterThemes(themes).take(14).map { it.theme }.toMutableList()
        if (theme.isNotEmpty() && theme !in top) top.add(0, theme)
        return top
    }
}

@Composable
fun SolverScreen(daily: Boolean, initialTheme: String) {
    val env = puzzleEnv()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val i18nNow by rememberUpdatedState(i18n())
    val announce = rememberMoveAnnouncer()
    val model = remember(daily, initialTheme) {
        SolverModel(daily, initialTheme, env, scope, announce, { s, k -> toaster.show(s, k) }, { i18nNow })
    }
    LaunchedEffect(model) { model.boot() }
    DisposableEffect(model) { onDispose { model.runner.destroy() } }
    StopwatchLifecycle(model.stopwatch)
    SolverView(model)
}

@Composable
private fun SolverView(m: SolverModel) {
    val c = gm
    val i18n = i18n()
    val nav = LocalNavigator.current
    val runner = m.runner
    val fb = m.feedback
    val done = fb.done
    val color = runner.userColor
    val goMore = { nav.go("#/puzzles?play=1") }
    PuzzleGameLayout(
        turnBar = { compact -> FeedbackTurnBar(fb, compact, color, t("puzzles.solver.bar.loading"), t("puzzles.solver.bar.solved"), toMove(i18n, color)) },
        board = { mod -> RunnerBoard(runner, m.shake, mod) },
        toolbar = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlipButton { runner.flip() }
                Spacer(Modifier.weight(1f))
                if (m.theme.isNotEmpty()) {
                    Text(t("puzzles.solver.currentTheme", "theme" to themeLabel(i18n, m.theme)), fontSize = FontSize.sm, color = c.textSubtle, maxLines = 1, modifier = Modifier.padding(end = Space.s2))
                }
                val p = m.puzzle
                val href = if (p != null) analysisHref(solveFen(p, puzzleEnv().rules)) else "#/analysis"
                LinkButton(t("puzzles.solver.analyze"), href, ButtonKind.Ghost, ButtonSize.Small, "analysis")
            }
        },
        onKey = { k ->
            when {
                k == 'f' -> { runner.flip(); true }
                k == 'h' && !done -> { m.hint(); true }
                k == 'r' && (done || m.failed) -> { m.retry(); true }
                k == 'n' && (done || (m.failed && !m.daily)) -> { if (m.daily) goMore() else m.nextPuzzle(); true }
                else -> false
            }
        },
    ) { mod, info ->
        SidePanel(
            icon = if (m.daily) "calendar" else "puzzle",
            title = if (m.daily) t("puzzles.dailyTitle") else t("puzzles.title"),
            modifier = mod,
            scrollBody = info.wide,
            trailing = { AllModesLink() },
            footer = { SolverActions(m, goMore) },
        ) {
            if (m.daily) DailyHead(m) else Scoreboard(m)
            SolverStatus(m)
            RunnerMoveInput(runner)
            PuzzleInfo(m)
            if (!m.daily) {
                LabelledGroup(t("puzzles.solver.theme")) {
                    WrapRow {
                        Chip(t("puzzles.solver.all"), m.theme.isEmpty()) { m.pickTheme("") }
                        for (x in m.chipThemes()) Chip(themeLabel(i18n, x), m.theme == x) { m.pickTheme(x) }
                    }
                }
                LabelledGroup(t("puzzles.solver.thisSession")) { SessionHistory(m) }
            }
        }
    }
}

@Composable
private fun DailyHead(m: SolverModel) {
    val c = gm
    val i18n = i18n()
    val now = puzzleEnv().now()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
        CalendarTile(now, m.dailyDone)
        Column {
            Text(t("puzzles.dailyTitle"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text)
            Text(formatDate(i18n, now, "EEEEMMMMd"), fontSize = FontSize.sm, color = c.textMuted)
            Row(Modifier.padding(top = Space.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Icon(GmIcons.icon("fire"), null, tint = c.warningText, modifier = Modifier.size(18.dp))
                Text(m.dailyStreak?.let { t("puzzles.dayStreak", "count" to it) } ?: "—", fontSize = FontSize.sm, color = c.text)
            }
        }
    }
}

@Composable
private fun Scoreboard(m: SolverModel) {
    val c = gm
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        ScoreBox(t("puzzles.solver.rating"), Modifier.weight(1.4f)) {
            WrapRow(gap = Space.s2) {
                AnimatedNumber(m.ratingFrom, m.rating, m.deltaSeq) { s ->
                    Text(s, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, lineHeight = 30.sp)
                }
                m.delta?.let { DeltaPill(it, m.deltaSeq) }
            }
        }
        ScoreBox(t("puzzles.solver.streak"), Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.padding(vertical = 4.dp)) {
                Icon(GmIcons.icon("fire"), null, tint = c.warningText, modifier = Modifier.size(18.dp))
                Text("${m.streak}", fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text)
            }
        }
        ScoreBox(t("puzzles.solver.time"), Modifier.weight(1f)) {
            Box(Modifier.padding(vertical = 4.dp)) { StopwatchText(m.stopwatch, fontSize = FontSize.lg, color = c.text) }
        }
    }
}

@Composable
private fun SolverStatus(m: SolverModel) {
    val i18n = i18n()
    val color = m.runner.userColor
    var tone = Tone.Neutral
    var icon = "target"
    var head = ""
    var sub = ""
    when (m.feedback) {
        Feedback.Loading -> { icon = "clock"; head = t("puzzles.solver.status.loadingHead"); sub = t("puzzles.solver.status.loadingSub") }
        Feedback.Ready -> { head = toMove(i18n, color); sub = t("puzzles.solver.status.readySub", "side" to sideLabel(i18n, color)) }
        Feedback.Correct -> { tone = Tone.Good; icon = "check-circle"; head = t("puzzles.solver.status.correctHead"); sub = t("puzzles.solver.status.correctSub") }
        Feedback.Wrong -> { tone = Tone.Bad; icon = "x-circle"; head = t("puzzles.solver.status.wrongHead"); sub = if (m.rated) t("puzzles.solver.status.wrongSubRated") else t("puzzles.solver.status.wrongSub") }
        Feedback.Solved -> {
            tone = Tone.Good; icon = "trophy"
            head = if (m.daily) t("puzzles.solver.status.dailySolvedHead") else t("puzzles.solver.status.solvedHead")
            sub = if (m.daily) t("puzzles.solver.status.dailySolvedSub") else t("puzzles.solver.status.solvedSub")
        }
        Feedback.SolvedLate -> { tone = Tone.Good; icon = "check-circle"; head = t("puzzles.solver.status.lateHead"); sub = if (m.rated) t("puzzles.solver.status.lateSubRated") else t("puzzles.solver.status.lateSub") }
        Feedback.Solution -> { icon = "eye"; head = t("puzzles.solver.status.solutionHead"); sub = t("puzzles.solver.status.solutionSub") }
        Feedback.Error -> {
            tone = Tone.Bad; icon = "alert"; head = t("puzzles.solver.status.errorHead")
            sub = m.error?.let { (s, key) -> if (key) t(s) else s } ?: t("puzzles.solver.status.errorSub")
        }
    }
    if (m.hintStage > 0 && m.feedback == Feedback.Ready) sub = hintText(m.hintStage, m.hintPiece)
    if (!m.rated && !m.daily && m.puzzle != null && m.feedback == Feedback.Ready) sub = t("puzzles.solver.practiceSuffix", "text" to sub)
    StatusCard(tone, icon, head, sub)
}

@Composable
private fun PuzzleInfo(m: SolverModel) {
    val c = gm
    val i18n = i18n()
    val p = m.puzzle ?: return
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Text(t("puzzles.solver.puzzleRating"), fontSize = FontSize.sm, color = c.textSubtle)
            Text(p.rating?.toString() ?: "?", fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
            if (!m.rated && !m.daily) Badge(t("puzzles.solver.practice"))
        }
        // Themes only after finishing, to avoid spoilers.
        val tags = p.themes.filter { it !in HIDDEN_FILTER_THEMES }.take(6)
        if (m.feedback.done && tags.isNotEmpty()) {
            WrapRow(gap = Space.s1) { for (x in tags) Badge(themeLabel(i18n, x)) }
        }
    }
}

@Composable
private fun SessionHistory(m: SolverModel) {
    val c = gm
    if (m.history.isEmpty()) {
        Text(t("puzzles.solver.historyEmpty"), fontSize = FontSize.sm, color = c.textSubtle)
        return
    }
    val i18n = i18n()
    WrapRow(gap = 6.dp, modifier = Modifier.semantics { contentDescription = i18n.t("puzzles.solver.sessionHistory") }) {
        m.history.forEachIndexed { i, e ->
            val label = i18n.t(if (e.solved) "puzzles.solver.historyAriaSolved" else "puzzles.solver.historyAriaMissed", "n" to i + 1, "rating" to (e.puzzle.rating ?: "?"))
            val current = e.puzzle === m.puzzle
            Box(
                Modifier
                    .size(if (current) 30.dp else 26.dp)
                    .then(if (current) Modifier.clip(CircleShape).background(c.textMuted).padding(2.dp).clip(CircleShape).background(c.surface).padding(2.dp) else Modifier)
                    .clip(CircleShape)
                    .background(if (e.solved) c.success else c.danger)
                    .clickable(role = Role.Button, onClickLabel = null) { m.start(e.puzzle, rated = false) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(GmIcons.icon(if (e.solved) "check" else "x"), null, tint = c.textInverse, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun SolverActions(m: SolverModel, goMore: () -> Unit) {
    val fb = m.feedback
    when {
        fb == Feedback.Loading -> HintSolutionButtons(false, {}, {})
        fb == Feedback.Error -> ActionRow {
            if (!m.daily) {
                ActionButton(t("puzzles.solver.buttons.tryAnother"), "refresh", ButtonKind.Primary, grow = true) { m.nextPuzzle() }
            } else {
                ActionButton(t("puzzles.solver.buttons.reload"), "refresh", ButtonKind.Primary, grow = true) { m.loadDaily() }
            }
        }
        fb.done -> ActionRow {
            ActionButton(t("puzzles.solver.buttons.retry"), "refresh", ButtonKind.Ghost) { m.retry() }
            ActionButton(
                if (m.daily) t("puzzles.solver.buttons.morePuzzles") else t("puzzles.solver.buttons.nextPuzzle"),
                "arrow-right",
                ButtonKind.Primary,
                grow = true,
            ) { if (m.daily) goMore() else m.nextPuzzle() }
        }
        else -> ActionRow {
            ActionButton(t("puzzles.solver.buttons.hint"), "hint", ButtonKind.Secondary) { m.hint() }
            ActionButton(t("puzzles.solver.buttons.solution"), "eye", ButtonKind.Ghost) { m.solution() }
            if (m.failed && fb != Feedback.Correct) {
                ActionButton(t("puzzles.solver.buttons.retry"), "refresh", ButtonKind.Ghost) { m.retry() }
                if (!m.daily) ActionButton(t("puzzles.solver.buttons.next"), "arrow-right", ButtonKind.Primary, grow = true) { m.nextPuzzle() }
            }
        }
    }
}
