package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plain-words reason a focus theme was chosen (web `reasonText`). */
fun weeklyReason(i18n: I18n, f: FocusTheme): String = when {
    f.reason == "games" && f.gameMisses > 0 -> i18n.t("weekly.reason.games", "count" to f.gameMisses)
    f.reason == "puzzles" && f.puzzleAttempts > 0 -> i18n.t("weekly.reason.puzzles", "fails" to f.puzzleFails, "attempts" to f.puzzleAttempts)
    else -> i18n.t("weekly.reason.starter")
}

/** Index of the first item without a result, or null. */
fun firstOpen(set: WeeklySet): Int? = set.items.indexOfFirst { it.result == null }.takeIf { it >= 0 }

/** The next unanswered item after [index], wrapping around, or null when all are done. */
fun nextOpen(set: WeeklySet, index: Int): Int? {
    val n = set.items.size
    for (k in 1..n) {
        val j = (index + k) % n
        if (set.items[j].result == null) return j
    }
    return null
}

/** Per-theme and own-game solve counts for the summary (web `showSummary`). */
data class WeeklyRow(val theme: String?, val own: Boolean, val solved: Int, val total: Int)

fun weeklySummaryRows(set: WeeklySet): List<WeeklyRow> {
    val byTheme = LinkedHashMap<String, IntArray>()
    var ownTotal = 0
    var ownSolved = 0
    for (it in set.items) {
        val ok = it.result == "solved"
        if (it.kind == "mistake") {
            ownTotal++
            if (ok) ownSolved++
            continue
        }
        val cur = byTheme.getOrPut(it.theme) { IntArray(2) }
        cur[0]++
        if (ok) cur[1]++
    }
    val rows = byTheme.filterKeys { it.isNotEmpty() }.map { (k, v) -> WeeklyRow(k, false, v[1], v[0]) }.toMutableList()
    byTheme[""]?.let { rows += WeeklyRow(null, false, it[1], it[0]) }
    if (ownTotal > 0) rows += WeeklyRow(null, true, ownSolved, ownTotal)
    return rows
}

sealed interface WkView {
    data object Loading : WkView
    data class Error(val message: String, val isKey: Boolean) : WkView
    data object Overview : WkView
    data object Summary : WkView
    data class Solve(val session: WeeklyItemSession) : WkView
}

/** Solving one item of the set (web `showItem`). An item already answered is practice only. */
@Stable
class WeeklyItemSession(
    val index: Int,
    private val model: WeeklyModel,
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    val item: WeeklyItem = model.set!!.items[index]
    var feedback by mutableStateOf(Feedback.Loading)
        private set
    var failed by mutableStateOf(item.result != null)
        private set
    private var recorded = item.result != null
    var hintStage by mutableIntStateOf(0)
        private set
    var hintPiece by mutableStateOf("puzzles.pieces.unknown")
        private set
    var errorKey: String? by mutableStateOf(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var ratingMsg: Pair<Int, Int>? by mutableStateOf(null)
        private set
    var shake by mutableIntStateOf(0)
        private set
    val stopwatch = Stopwatch()

    val runner = PuzzleRunner(
        scope,
        RunnerHooks(
            onReady = {
                stopwatch.run()
                if (feedback == Feedback.Loading) feedback = Feedback.Ready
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
                if (!failed) record(true)
            },
            onSolutionDone = { feedback = Feedback.Solution },
            onError = { key ->
                stopwatch.stop()
                feedback = Feedback.Error
                errorKey = key
                markFailed()
            },
        ),
        RunnerOpts(),
        env.rules,
        env.sound,
        announceMove,
    )

    fun start() = runner.load(item.puzzle)

    private fun markFailed() {
        if (failed) return
        failed = true
        record(false)
    }

    private fun record(solved: Boolean) {
        if (recorded) return
        recorded = true
        saving = true
        val set = model.set ?: return
        val ms = stopwatch.ms
        scope.launch {
            try {
                val res = withContext(NonCancellable) {
                    env.api.post<WeeklyAttemptBody, WeeklyAttemptResult>("/api/weekly/attempt", WeeklyAttemptBody(set.setId, item.index, solved, ms))
                }
                model.applyAttempt(index, res)
                if (!isActive) return@launch
                res.rating?.let { r -> if (r.rating.isFinite()) ratingMsg = Math.round(r.rating).toInt() to Math.round(r.delta).toInt() }
                if (res.finished) env.sound("gameEnd")
            } catch (e: Throwable) {
                if (e.isCancel() || !isActive) return@launch
                toast(i18n().t("puzzles.errors.saveFailed", "message" to e.text), ToastKind.Warning)
            } finally {
                saving = false
            }
        }
    }

    fun hint() {
        val stage = runner.hint()
        if (stage == 0) return
        markFailed()
        hintStage = stage
        hintPiece = runner.hintPieceKey()
    }

    fun solution() {
        markFailed()
        stopwatch.stop()
        hintStage = 0
        runner.showSolution()
        feedback = Feedback.Solution
    }

    fun retry() {
        feedback = Feedback.Loading
        hintStage = 0
        failed = true // a retry never counts
        runner.retry()
    }

    val done: Boolean get() = feedback.done || feedback == Feedback.Error

    fun dispose() {
        runner.destroy()
        stopwatch.stop()
    }
}

/** "Your weekly set" (web `pages/puzzles-weekly.js`): overview → solver → summary. */
@Stable
class WeeklyModel(
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    private val announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    var set: WeeklySet? by mutableStateOf(null)
        private set
    var view by mutableStateOf<WkView>(WkView.Loading)
        private set
    var confirmNew by mutableStateOf(false)

    private fun swap(v: WkView) {
        (view as? WkView.Solve)?.session?.dispose()
        view = v
    }

    fun boot() {
        swap(WkView.Loading)
        scope.launch {
            try {
                set = env.api.get<WeeklySet>("/api/weekly")
            } catch (e: Throwable) {
                if (e.isCancel()) return@launch
                swap(WkView.Error(e.text, false))
                return@launch
            }
            showOverview()
        }
    }

    fun showOverview() {
        val s = set
        when {
            s == null || s.items.isEmpty() -> swap(WkView.Error("weekly.empty", true))
            s.finished -> swap(WkView.Summary)
            else -> swap(WkView.Overview)
        }
    }

    fun showSummary() = swap(WkView.Summary)

    fun showItem(index: Int) {
        val s = set ?: return
        if (index !in s.items.indices) {
            showOverview()
            return
        }
        val session = WeeklyItemSession(index, this, env, scope, announceMove, toast, i18n)
        swap(WkView.Solve(session))
        session.start()
    }

    fun goNext(from: Int) {
        val s = set ?: return
        val j = nextOpen(s, from)
        if (j == null) {
            set = s.copy(finished = true)
            showSummary()
        } else {
            showItem(j)
        }
    }

    fun applyAttempt(index: Int, res: WeeklyAttemptResult) {
        val s = set ?: return
        val items = s.items.toMutableList()
        res.item?.let { if (index in items.indices) items[index] = it }
        set = s.copy(items = items, progress = res.progress ?: s.progress, finished = res.finished)
    }

    fun newSet() {
        confirmNew = false
        scope.launch {
            try {
                set = env.api.post<EmptyBody, WeeklySet>("/api/weekly/regenerate", EmptyBody())
                toast(i18n().t("weekly.newSetDone"), ToastKind.Success)
                showOverview()
            } catch (e: Throwable) {
                if (!e.isCancel()) toast(e.text, ToastKind.Error)
            }
        }
    }

    fun dispose() {
        (view as? WkView.Solve)?.session?.dispose()
    }
}

@Composable
internal fun WeeklyScreen() {
    val env = puzzleEnv()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val i18nNow by rememberUpdatedState(i18n())
    val announce = rememberMoveAnnouncer()
    val model = remember { WeeklyModel(env, scope, announce, { s, k -> toaster.show(s, k) }, { i18nNow }) }
    LaunchedEffect(model) { model.boot() }
    DisposableEffect(model) { onDispose { model.dispose() } }
    when (val v = model.view) {
        WkView.Loading -> WkPage(model) { LoadingBlock(t("weekly.loading")) }
        is WkView.Error -> WkPage(model) {
            PzCard(Modifier.fillMaxWidth()) {
                EmptyState("alert", t("weekly.errorTitle"), if (v.isKey) t(v.message) else v.message, danger = true) {
                    GmButton(t("weekly.retry"), { model.boot() }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                }
            }
        }
        WkView.Overview -> WkPage(model) { Overview(model) }
        WkView.Summary -> WkPage(model) { Summary(model) }
        is WkView.Solve -> {
            StopwatchLifecycle(v.session.stopwatch)
            ItemView(model, v.session)
        }
    }
    if (model.confirmNew) {
        ConfirmDialog(
            title = t("weekly.newSetTitle"),
            message = t("weekly.newSetText"),
            confirmLabel = t("weekly.newSetConfirm"),
            onConfirm = { model.newSet() },
            onDismiss = { model.confirmNew = false },
        )
    }
}

/** "Week of Oct 5" from a `YYYY-MM-DD` Monday. */
@Composable
private fun weekOf(start: String): String {
    val i18n = i18n()
    val ms = dayMillis(start) ?: return ""
    return t("weekly.weekOf", "date" to formatDate(i18n, ms, "MMMMd", utc = true))
}

@Composable
private fun WkPage(model: WeeklyModel, content: @Composable () -> Unit) {
    val start = model.set?.weekStart.orEmpty()
    ScrollPage {
        PzPageHeader(
            t("weekly.title"),
            if (start.isNotEmpty()) weekOf(start).ifEmpty { t("weekly.subtitle") } else t("weekly.subtitle"),
            "calendar",
            listOf(t("puzzles.title") to "#/puzzles", t("weekly.title") to null),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) { content() }
    }
}

@Composable
private fun ProgressBlock(set: WeeklySet) {
    val c = gm
    val i18n = i18n()
    val p = set.progress ?: WeeklyProgress()
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        WrapRow(gap = 0.dp) {
            Text(t("weekly.progress", "done" to formatNumber(i18n, p.done), "total" to formatNumber(i18n, p.total)), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
            DotSep()
            Text(t("weekly.solvedCount", "count" to p.solved), color = c.textSubtle, fontSize = FontSize.md)
        }
        ProgressBar(if (p.total > 0) p.done.toFloat() / p.total else 0f)
    }
}

/** One dot per item: solved / missed / to do / current; own-game items are squares (web `dots`). */
@Composable
private fun Dots(set: WeeklySet, current: Int = -1) {
    val c = gm
    val i18n = i18n()
    WrapRow(gap = 6.dp, modifier = Modifier.semantics { contentDescription = i18n.t("weekly.title") }) {
        set.items.forEachIndexed { i, it ->
            val state = when {
                i == current -> "current"
                it.result == "solved" -> "solved"
                it.result == "failed" -> "failed"
                else -> "todo"
            }
            val label = i18n.t("weekly.itemDot", "n" to i + 1, "state" to i18n.t("weekly.state.$state"))
            val shape = if (it.kind == "mistake") RoundedCornerShape(4.dp) else CircleShape
            val bg = when (state) {
                "solved" -> c.cls.best
                "failed" -> c.cls.mistake
                "current" -> c.surface2
                else -> c.surface3
            }
            Box(
                Modifier
                    .size(14.dp)
                    .clip(shape)
                    .background(bg)
                    .border(2.dp, if (state == "current") c.text else Color.Transparent, shape)
                    .clearAndSetSemantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun Overview(model: WeeklyModel) {
    val c = gm
    val i18n = i18n()
    val set = model.set ?: return
    val next = firstOpen(set)
    val started = (set.progress?.done ?: 0) > 0
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val w = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) {
            PzCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    ProgressBlock(set)
                    Dots(set)
                    WrapRow {
                        GmButton(if (started) t("weekly.continue") else t("weekly.start"), { model.showItem(next ?: 0) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"))
                        GmButton(t("weekly.newSet"), { model.confirmNew = true }, kind = ButtonKind.Ghost, icon = GmIcons.icon("refresh"))
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Column {
                    Text(t("weekly.focusTitle"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
                    Text(t("weekly.focusText"), color = c.textMuted, fontSize = FontSize.md, modifier = Modifier.padding(top = Space.s1))
                }
                val cols = maxOf(1, ((w.value + 12) / (240 + 12)).toInt())
                CardGrid(set.focus, cols, gap = Space.s3) { f, m ->
                    val items = set.items.filter { it.theme == f.theme }
                    val done = items.count { it.result != null }
                    val border = when (f.reason) {
                        "games" -> androidx.compose.ui.graphics.lerp(c.border, c.cls.mistake, 0.45f)
                        "puzzles" -> androidx.compose.ui.graphics.lerp(c.border, c.info, 0.45f)
                        else -> null
                    }
                    PzCard(m, border = border) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Text(themeEmoji(f.theme), fontSize = 26.sp, lineHeight = 28.sp, modifier = Modifier.clearAndSetSemantics {})
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                                Text(themeLabel(i18n, f.theme), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
                                Text(weeklyReason(i18n, f), color = c.textMuted, fontSize = FontSize.sm)
                                if (items.isNotEmpty()) Text(t("weekly.progress", "done" to done, "total" to items.size), color = c.textSubtle, fontSize = FontSize.sm)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(model: WeeklyModel) {
    val c = gm
    val i18n = i18n()
    val set = model.set ?: return
    val p = set.progress ?: WeeklyProgress()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val narrow = maxWidth < 560.dp
    PzCard(Modifier.fillMaxWidth(), padding = if (narrow) PaddingValues(horizontal = Space.s4, vertical = Space.s6) else PaddingValues(horizontal = Space.s6, vertical = Space.s8)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Text("🏆", fontSize = 48.sp, lineHeight = 52.sp, modifier = Modifier.clearAndSetSemantics {})
            Text(t("weekly.summary.title"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
            Text(t("weekly.summary.text", "count" to p.solved, "total" to p.total), color = c.textMuted, fontSize = FontSize.md, textAlign = TextAlign.Center)
            Dots(set)
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                StatLabel(t("weekly.summary.byTheme"))
                for (r in weeklySummaryRows(set)) {
                    val label = when {
                        r.own -> t("weekly.summary.ownGames")
                        r.theme == null -> t("weekly.summary.mixed")
                        else -> themeLabel(i18n, r.theme)
                    }
                    val emoji = when {
                        r.own -> "🎯"
                        r.theme == null -> "♟"
                        else -> themeEmoji(r.theme)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Text(emoji, Modifier.width(24.dp).clearAndSetSemantics {}, fontSize = FontSize.md)
                        Text(label, Modifier.weight(1f), color = c.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.width(if (narrow) 56.dp else 100.dp)) { ProgressBar(if (r.total > 0) r.solved.toFloat() / r.total else 0f, height = 4.dp) }
                        Text("${r.solved}/${r.total}", Modifier.width(44.dp), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, textAlign = TextAlign.End)
                    }
                }
            }
            Text(t("weekly.summary.again"), color = c.textSubtle, fontSize = FontSize.sm, textAlign = TextAlign.Center)
            WrapRow(Modifier.fillMaxWidth(), center = true) {
                GmButton(t("weekly.newSet"), { model.confirmNew = true }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                LinkButton(t("weekly.summary.insights"), "#/insights", ButtonKind.Secondary, icon = "chart")
                LinkButton(t("weekly.summary.backToPuzzles"), "#/puzzles", ButtonKind.Ghost, icon = "grid")
            }
        }
    }
    }
}

@Composable
private fun ItemView(model: WeeklyModel, s: WeeklyItemSession) {
    val c = gm
    val i18n = i18n()
    val runner = s.runner
    val fb = s.feedback
    val done = s.done
    val color = runner.userColor
    val set = model.set ?: return
    val item = s.item
    PuzzleGameLayout(
        turnBar = { compact -> FeedbackTurnBar(fb, compact, color, t("weekly.bar.loading"), t("weekly.bar.solved"), t("weekly.bar.find", "side" to sideLabel(i18n, color))) },
        board = { mod -> RunnerBoard(runner, s.shake, mod) },
        toolbar = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlipButton { runner.flip() }
                Spacer(Modifier.weight(1f))
                StopwatchText(s.stopwatch)
            }
        },
        onKey = { k ->
            when {
                k == 'f' -> { runner.flip(); true }
                k == 'h' && !done && fb != Feedback.Loading -> { s.hint(); true }
                k == 'r' && done && fb != Feedback.Error -> { s.retry(); true }
                k == 'n' && done -> { model.goNext(s.index); true }
                else -> false
            }
        },
    ) { mod, info ->
        SidePanel(
            icon = "calendar",
            title = t("weekly.title"),
            modifier = mod,
            scrollBody = info.wide,
            trailing = { GmButton(t("weekly.overview"), { model.showOverview() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("grid")) },
            footer = {
                when {
                    fb == Feedback.Loading -> HintSolutionButtons(false, {}, {})
                    done -> ActionRow {
                        if (fb != Feedback.Error) ActionButton(t("puzzles.solver.buttons.retry"), "refresh", ButtonKind.Ghost) { s.retry() }
                        val last = nextOpen(set, s.index) == null
                        ActionButton(if (last) t("weekly.finish") else t("weekly.next"), if (last) "trophy" else "arrow-right", ButtonKind.Primary, grow = true) { model.goNext(s.index) }
                    }
                    else -> HintSolutionButtons(true, { s.hint() }, { s.solution() })
                }
            },
        ) {
            // Head: "Puzzle 3 of 12", own-game / theme tags, dots, the game it comes from.
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(t("weekly.itemOf", "n" to s.index + 1, "total" to set.items.size), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, modifier = Modifier.weight(1f))
                    if (item.kind == "mistake") Badge(t("weekly.ownTag"), c.warningSoft, c.warningBadge)
                    if (item.theme.isNotEmpty()) Badge("${themeEmoji(item.theme)} ${themeLabel(i18n, item.theme)}", c.infoSoft, c.infoBadge)
                }
                Dots(set, s.index)
                if (item.kind == "mistake") {
                    val opp = item.game?.opponent?.trim().orEmpty()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Icon(GmIcons.icon(if (item.game?.gameRef != null) "swords" else "target"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
                        Text(if (opp.isNotEmpty()) t("weekly.fromGameVs", "opponent" to opp) else t("weekly.fromYourGame"), color = c.textSubtle, fontSize = FontSize.sm)
                    }
                }
            }
            WeeklyStatus(s)
            RunnerMoveInput(runner)
            WeeklyAfter(s, set, done)
        }
    }
}

@Composable
private fun WeeklyStatus(s: WeeklyItemSession) {
    val i18n = i18n()
    val item = s.item
    val readySub = when {
        item.kind == "mistake" && !item.game?.playedSan.isNullOrEmpty() -> t("weekly.ownHint", "played" to item.game!!.playedSan)
        item.theme.isNotEmpty() -> t("weekly.status.readySub", "theme" to themeLabel(i18n, item.theme))
        else -> t("weekly.status.readySubAny")
    }
    var tone = Tone.Neutral
    var icon = "target"
    var head = ""
    var sub = ""
    when (s.feedback) {
        Feedback.Loading -> { icon = "clock"; head = t("puzzles.solver.status.loadingHead"); sub = t("weekly.loading") }
        Feedback.Ready -> { head = t("weekly.status.readyHead"); sub = readySub }
        Feedback.Correct -> { tone = Tone.Good; icon = "check-circle"; head = t("puzzles.solver.status.correctHead"); sub = t("puzzles.solver.status.correctSub") }
        Feedback.Wrong -> { tone = Tone.Bad; icon = "x-circle"; head = t("puzzles.solver.status.wrongHead"); sub = t("weekly.status.wrongSub") }
        Feedback.Solved -> { tone = Tone.Good; icon = "trophy"; head = t("weekly.status.solvedHead"); sub = t("weekly.status.solvedSub") }
        Feedback.SolvedLate -> { tone = Tone.Good; icon = "check-circle"; head = t("weekly.status.lateHead"); sub = t("weekly.status.lateSub") }
        Feedback.Solution -> { icon = "eye"; head = t("weekly.status.solutionHead"); sub = t("weekly.status.solutionSub") }
        Feedback.Error -> { tone = Tone.Bad; icon = "alert"; head = t("puzzles.solver.status.errorHead"); sub = s.errorKey?.let { t(it) } ?: t("puzzles.solver.status.errorSub") }
    }
    if (s.hintStage > 0 && s.feedback == Feedback.Ready) sub = hintText(s.hintStage, s.hintPiece)
    StatusCard(tone, icon, head, sub)
}

@Composable
private fun WeeklyAfter(s: WeeklyItemSession, set: WeeklySet, done: Boolean) {
    val c = gm
    val i18n = i18n()
    val item = s.item
    val game = item.game
    if (done && item.kind == "mistake" && !game?.bestSan.isNullOrEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Icon(GmIcons.icon("star"), null, tint = c.gold, modifier = Modifier.size(16.dp))
            Text(t("weekly.bestWas", "best" to game!!.bestSan), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
        }
    }
    val ref = game?.gameRef
    if (done && item.kind == "mistake" && ref != null) {
        LinkButton(t("puzzles.mistakes.openReview"), "#/review/$ref", ButtonKind.Ghost, ButtonSize.Small, "analysis")
    }
    s.ratingMsg?.let { (r, d) ->
        Text(t("weekly.ratingChange", "rating" to formatNumber(i18n, r), "delta" to if (d > 0) "+$d" else "$d"), color = c.textSubtle, fontSize = FontSize.sm)
    }
    if (done || s.saving) ProgressBlock(set)
}
