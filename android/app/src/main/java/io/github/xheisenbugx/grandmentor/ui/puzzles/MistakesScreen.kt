package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.ApiException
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

/** Cards graduate after this many correct answers in a row. */
const val MASTERY_STEPS = 3

/** `??` for blunders, `?` for mistakes and misses. */
fun sanSuffix(cls: String): String = when (cls) {
    "blunder" -> "??"
    "mistake", "miss" -> "?"
    else -> ""
}

/** A mistake card as a puzzle (web `cardPuzzle`). */
fun cardPuzzle(card: MistakeCard): Puzzle {
    val sol = card.solution.ifEmpty { listOf(card.bestUci) }
    val prevFen = card.prevFen
    val prevUci = card.prevUci
    if (!prevFen.isNullOrEmpty() && !prevUci.isNullOrEmpty()) {
        return Puzzle(id = "mistake-${card.id}", fen = prevFen, moves = listOf(prevUci) + sol)
    }
    return Puzzle(id = "mistake-${card.id}", fen = card.fen, moves = sol, userFirst = true)
}

/** The views of the mistakes page. */
sealed interface MxView {
    data object Loading : MxView
    data class Error(val message: String, val isKey: Boolean) : MxView
    data object Empty : MxView
    data class CaughtUp(val next: MistakeCard) : MxView
    data class Solve(val session: CardSession) : MxView
}

/** One card being solved (web `showCard`). */
@Stable
class CardSession(
    val card: MistakeCard,
    val practice: Boolean,
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val onSummary: (MistakeSummary) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    var feedback by mutableStateOf(Feedback.Loading)
        private set
    var failed by mutableStateOf(false)
        private set
    private var recorded = false
    var hintStage by mutableIntStateOf(0)
        private set
    var hintPiece by mutableStateOf("puzzles.pieces.unknown")
        private set
    var errorKey: String? by mutableStateOf(null)
        private set
    var outcome: MistakeOutcome? by mutableStateOf(null)
        private set
    /** The attempt that [outcome] answers was solved. */
    var outcomeSolved by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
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
            },
        ),
        RunnerOpts(),
        env.rules,
        env.sound,
        announceMove,
    )

    fun start() = runner.load(cardPuzzle(card))

    private fun markFailed() {
        if (failed) return
        failed = true
        record(false)
    }

    private fun record(solved: Boolean) {
        if (recorded) return
        recorded = true
        saving = true
        val ms = stopwatch.ms
        scope.launch {
            try {
                val res = withContext(NonCancellable) {
                    env.api.post<AttemptBody, MistakeOutcome>("/api/mistakes/${card.id}/attempt", AttemptBody(solved, ms))
                }
                if (!isActive) return@launch
                outcome = res
                outcomeSolved = solved
                res.summary?.let(onSummary)
                if (res.graduatedNow) env.sound("gameEnd")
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
        runner.retry()
    }

    fun dispose() {
        runner.destroy()
        stopwatch.stop()
    }
}

/** "My mistakes": spaced-repetition cards from the user's own reviewed games (web `mountMistakes`). */
@Stable
class MistakesModel(
    private val env: PuzzleEnv,
    private val scope: CoroutineScope,
    private val announceMove: (MoveInfo, Side, Boolean) -> Unit,
    private val toast: (String, ToastKind) -> Unit,
    private val i18n: () -> I18n,
) {
    var view by mutableStateOf<MxView>(MxView.Loading)
        private set
    var summary: MistakeSummary? by mutableStateOf(null)
        private set
    var confirmRemove: MistakeCard? by mutableStateOf(null)
    private var lastId: Long? = null
    private var practiceMode = false
    private var loadSeq = 0

    private fun swap(v: MxView) {
        (view as? MxView.Solve)?.session?.dispose()
        view = v
    }

    /** Backfill from reviewed games (bounded per call, up to 3 rounds), then the first card. */
    fun boot() {
        swap(MxView.Loading)
        scope.launch {
            for (i in 0 until 3) {
                try {
                    val r = env.api.post<EmptyBody, MistakeSync>("/api/mistakes/sync", EmptyBody())
                    r.summary?.let { summary = it }
                    if (r.added > 0) toast(i18n().t("puzzles.mistakes.addedToast", "count" to r.added), ToastKind.Success)
                    if (!r.more) break
                } catch (e: Throwable) {
                    if (e.isCancel()) return@launch
                    break
                }
            }
            loadNext()
        }
    }

    fun loadNext() {
        val seq = ++loadSeq
        scope.launch {
            val res = try {
                env.api.get<MistakeNext>("/api/mistakes/next" + (lastId?.let { "?exclude=$it" } ?: ""))
            } catch (e: Throwable) {
                if (e.isCancel() || seq != loadSeq) return@launch
                swap(if ((e as? ApiException)?.status == 404) MxView.Error("puzzles.mistakes.unavailable", true) else MxView.Error(e.text, false))
                return@launch
            }
            if (seq != loadSeq) return@launch
            res.summary?.let { summary = it }
            val card = res.card
            when {
                card == null -> swap(MxView.Empty)
                !res.due && !practiceMode -> swap(MxView.CaughtUp(card))
                else -> showCard(card, practice = !res.due)
            }
        }
    }

    fun practiceAnyway(card: MistakeCard) {
        practiceMode = true
        showCard(card, practice = true)
    }

    fun showCard(card: MistakeCard, practice: Boolean) {
        lastId = card.id
        val s = CardSession(card, practice, env, scope, announceMove, { summary = it }, toast, i18n)
        swap(MxView.Solve(s))
        s.start()
    }

    fun remove(card: MistakeCard) {
        confirmRemove = null
        scope.launch {
            try {
                val res = env.api.delete<SummaryOnly>("/api/mistakes/${card.id}")
                res.summary?.let { summary = it }
                toast(i18n().t("puzzles.mistakes.removedToast"), ToastKind.Info)
                lastId = null
                loadNext()
            } catch (e: Throwable) {
                if (!e.isCancel()) toast(e.text, ToastKind.Error)
            }
        }
    }

    fun dispose() {
        (view as? MxView.Solve)?.session?.dispose()
    }
}

@Composable
internal fun MistakesScreen() {
    val env = puzzleEnv()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val i18nNow by rememberUpdatedState(i18n())
    val announce = rememberMoveAnnouncer()
    val model = remember { MistakesModel(env, scope, announce, { s, k -> toaster.show(s, k) }, { i18nNow }) }
    LaunchedEffect(model) { model.boot() }
    DisposableEffect(model) { onDispose { model.dispose() } }
    when (val v = model.view) {
        MxView.Loading -> MxPage(t("puzzles.mistakes.subtitle")) { LoadingBlock(t("puzzles.mistakes.loading")) }
        is MxView.Error -> MxPage(null) {
            PzCard(Modifier.fillMaxWidth()) {
                EmptyState("alert", t("puzzles.mistakes.errorTitle"), if (v.isKey) t(v.message) else v.message, danger = true) {
                    GmButton(t("puzzles.solver.buttons.reload"), { model.boot() }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                }
            }
        }
        MxView.Empty -> MxPage(t("puzzles.mistakes.subtitle")) { EmptyDeck(model.summary) }
        is MxView.CaughtUp -> MxPage(t("puzzles.mistakes.subtitle")) { CaughtUp(model, v.next) }
        is MxView.Solve -> {
            StopwatchLifecycle(v.session.stopwatch)
            CardView(model, v.session)
        }
    }
    model.confirmRemove?.let { card ->
        ConfirmDialog(
            title = t("puzzles.mistakes.removeTitle"),
            message = t("puzzles.mistakes.removeText"),
            confirmLabel = t("puzzles.mistakes.removeConfirm"),
            danger = true,
            onConfirm = { model.remove(card) },
            onDismiss = { model.confirmRemove = null },
        )
    }
}

@Composable
private fun MxPage(subtitle: String?, content: @Composable () -> Unit) {
    ScrollPage {
        PzPageHeader(
            t("puzzles.mistakes.title"),
            subtitle,
            "target",
            listOf(t("puzzles.title") to "#/puzzles", t("puzzles.mistakes.title") to null),
        )
        content()
    }
}

/** Due / in deck / mastered counters (web `statsRow`). */
@Composable
internal fun MxStats(s: MistakeSummary?, modifier: Modifier = Modifier) {
    val c = gm
    val i18n = i18n()
    val sum = s ?: MistakeSummary()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        for ((value, label, color) in listOf(
            Triple(sum.due, t("puzzles.mistakes.statDue"), if (sum.due > 0) c.cls.miss else c.text),
            Triple(sum.total, t("puzzles.mistakes.statDeck"), c.text),
            Triple(sum.graduated, t("puzzles.mistakes.statMastered"), c.primaryText),
        )) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = Space.s3, vertical = Space.s2).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(formatNumber(i18n, value), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = color, lineHeight = 30.sp)
                StatLabel(label, align = TextAlign.Center)
            }
        }
    }
}

/** The centred result card of the empty / caught-up views (`.pz-mx-done`). */
@Composable
private fun DoneCard(confetti: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = Space.s4), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            PzCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = Space.s5, vertical = Space.s7)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s4)) { content() }
            }
            if (confetti) ConfettiRain(Modifier.matchParentSize().clip(RoundedCornerShape(Radius.lg)))
        }
    }
}

@Composable
private fun DoneHead(emoji: String, title: String, text: String) {
    val c = gm
    Text(emoji, fontSize = 56.sp, lineHeight = 60.sp, modifier = Modifier.clearAndSetSemantics {})
    Text(title, fontSize = FontSize.x2l, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
    Text(text, fontSize = FontSize.md, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp))
}

@Composable
private fun EmptyDeck(s: MistakeSummary?) {
    val c = gm
    val allMastered = (s?.total ?: 0) > 0
    DoneCard(confetti = allMastered) {
        DoneHead(
            if (allMastered) "🏆" else "🌱",
            t(if (allMastered) "puzzles.mistakes.allMasteredTitle" else "puzzles.mistakes.emptyTitle"),
            t(if (allMastered) "puzzles.mistakes.allMasteredText" else "puzzles.mistakes.emptyText"),
        )
        if (allMastered) {
            MxStats(s, Modifier.widthIn(max = 420.dp))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                listOf("puzzles.mistakes.emptyStep1", "puzzles.mistakes.emptyStep2", "puzzles.mistakes.emptyStep3").forEachIndexed { i, k ->
                    Row {
                        Text("${i + 1}.", color = c.textMuted, fontSize = FontSize.md, modifier = Modifier.width(24.dp))
                        Text(t(k), color = c.textMuted, fontSize = FontSize.md)
                    }
                }
            }
        }
        WrapRow(Modifier.fillMaxWidth().padding(top = Space.s1), center = true) {
            LinkButton(t("puzzles.mistakes.playBot"), "#/play", ButtonKind.Primary, ButtonSize.Large, "play")
            LinkButton(t("puzzles.mistakes.reviewGame"), "#/library", ButtonKind.Secondary, icon = "library")
            LinkButton(t("puzzles.mistakes.ratedPuzzles"), "#/puzzles?play=1", ButtonKind.Ghost, icon = "puzzle")
        }
    }
}

@Composable
private fun CaughtUp(model: MistakesModel, next: MistakeCard) {
    val c = gm
    val i18n = i18n()
    val s = model.summary
    val secs = s?.nextDueInSecs ?: next.dueInSecs
    DoneCard(confetti = true) {
        DoneHead("🎉", t("puzzles.mistakes.caughtUpTitle"), t("puzzles.mistakes.caughtUpText"))
        if (secs != null) {
            Row(
                Modifier.clip(CircleShape).background(c.primarySoft).padding(horizontal = Space.s4, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                Icon(GmIcons.icon("clock"), null, tint = c.primaryText, modifier = Modifier.size(18.dp))
                Text(t("puzzles.mistakes.nextDue", "when" to relTime(i18n, secs)), color = c.primaryText, fontWeight = FontWeight.Bold, fontSize = FontSize.md)
            }
        }
        MxStats(s, Modifier.widthIn(max = 420.dp))
        WrapRow(Modifier.fillMaxWidth(), center = true) {
            LinkButton(t("puzzles.mistakes.ratedPuzzles"), "#/puzzles?play=1", ButtonKind.Primary, ButtonSize.Large, "puzzle")
            GmButton(t("puzzles.mistakes.practiceAnyway"), { model.practiceAnyway(next) }, kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"))
            LinkButton(t("puzzles.solver.allModes"), "#/puzzles", ButtonKind.Ghost, icon = "grid")
        }
    }
}

@Composable
private fun CardView(model: MistakesModel, s: CardSession) {
    val i18n = i18n()
    val runner = s.runner
    val fb = s.feedback
    val done = fb.done
    val color = runner.userColor
    PuzzleGameLayout(
        turnBar = { compact ->
            FeedbackTurnBar(fb, compact, color, t("puzzles.mistakes.bar.loading"), t("puzzles.mistakes.bar.solved"), t("puzzles.mistakes.bar.find", "side" to sideLabel(i18n, color)))
        },
        board = { mod -> RunnerBoard(runner, s.shake, mod) },
        toolbar = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlipButton { runner.flip() }
                Spacer(Modifier.weight(1f))
                StopwatchText(s.stopwatch)
                Spacer(Modifier.size(Space.s2))
                LinkButton(t("puzzles.solver.analyze"), analysisHref(s.card.fen), ButtonKind.Ghost, ButtonSize.Small, "analysis")
            }
        },
        onKey = { k ->
            when {
                k == 'f' -> { runner.flip(); true }
                k == 'h' && !done && fb != Feedback.Loading -> { s.hint(); true }
                k == 'r' && done -> { s.retry(); true }
                k == 'n' && done -> { model.loadNext(); true }
                else -> false
            }
        },
    ) { mod, info ->
        SidePanel(
            icon = "target",
            title = t("puzzles.mistakes.title"),
            modifier = mod,
            scrollBody = info.wide,
            trailing = { AllModesLink() },
            footer = {
                when {
                    fb == Feedback.Loading -> HintSolutionButtons(false, {}, {})
                    fb == Feedback.Error -> ActionRow {
                        ActionButton(t("puzzles.mistakes.buttons.remove"), "trash", ButtonKind.Ghost) { model.confirmRemove = s.card }
                        ActionButton(t("puzzles.mistakes.buttons.skip"), "arrow-right", ButtonKind.Primary, grow = true) { model.loadNext() }
                    }
                    done -> ActionRow {
                        ActionButton(t("puzzles.solver.buttons.retry"), "refresh", ButtonKind.Ghost) { s.retry() }
                        ActionButton(t("puzzles.mistakes.buttons.remove"), "trash", ButtonKind.Ghost) { model.confirmRemove = s.card }
                        ActionButton(t("puzzles.mistakes.buttons.next"), "arrow-right", ButtonKind.Primary, grow = true) { model.loadNext() }
                    }
                    else -> HintSolutionButtons(true, { s.hint() }, { s.solution() })
                }
            },
        ) {
            MxStats(model.summary)
            CardContext(s)
            CardStatus(s)
            RunnerMoveInput(runner)
            if (done) After(s)
        }
    }
}

@Composable
private fun MasteryPips(streak: Int) {
    val c = gm
    val n = streak.coerceIn(0, MASTERY_STEPS)
    val label = t("puzzles.mistakes.masteryAria", "n" to n, "total" to MASTERY_STEPS)
    Row(Modifier.clearAndSetSemantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(MASTERY_STEPS) { i ->
            val on = i < n
            Box(
                Modifier
                    .scale(if (on) 1.1f else 1f)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (on) c.primary else c.surface)
                    .border(1.dp, if (on) c.primary else c.borderStrong, CircleShape),
            )
        }
    }
}

@Composable
private fun clsColor(key: String): Color = gm.cls[key.lowercase()] ?: gm.cls.good

@Composable
private fun clsLabel(key: String): String {
    val k = key.lowercase()
    val i18n = i18n()
    return if (i18n.has("ui.cls.$k.label")) i18n.t("ui.cls.$k.label") else k.replaceFirstChar { it.uppercase() }
}

@Composable
private fun CardContext(s: CardSession) {
    val c = gm
    val card = s.card
    val opp = card.opponent.trim()
    val fromLine = listOfNotNull(
        if (opp.isNotEmpty()) t("puzzles.mistakes.fromGame", "opponent" to opp) else t("puzzles.mistakes.fromAGame"),
        if (card.moveNumber > 0) t("puzzles.mistakes.moveN", "n" to card.moveNumber).replace(' ', ' ') else null,
    ).joinToString(" · ")
    val streak = s.outcome?.card?.streak ?: card.streak
    val clsC = clsColor(card.classification)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.md))
                .background(c.surface2)
                .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
                .padding(Space.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            IconTile(if (card.botId != null) "robot" else "swords", c.surface, c.textMuted, 38.dp, 20.dp, CircleShape)
            Column(Modifier.weight(1f)) {
                Text(fromLine, fontSize = FontSize.sm, color = c.textSubtle)
                WrapRow(Modifier.padding(top = 2.dp)) {
                    Text(t("puzzles.mistakes.youPlayed"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
                    Text(card.playedSan.ifEmpty { card.playedUci } + sanSuffix(card.classification), fontWeight = FontWeight.Black, fontSize = FontSize.lg, color = clsC)
                    Badge(clsLabel(card.classification), clsC.copy(alpha = 0.16f), clsC)
                }
            }
            MasteryPips(streak)
        }
        if (card.phase.isNotEmpty() || s.practice) {
            WrapRow {
                if (card.phase.isNotEmpty()) {
                    val ph = if (card.phase in setOf("opening", "middlegame", "endgame")) card.phase else "middlegame"
                    Badge(t("puzzles.mistakes.phase.$ph"))
                }
                if (s.practice) Badge(t("puzzles.mistakes.practiceBadge"), c.infoSoft, c.infoText)
            }
        }
    }
}

@Composable
private fun CardStatus(s: CardSession) {
    val i18n = i18n()
    val color = s.runner.userColor
    val o = s.outcome
    var tone = Tone.Neutral
    var icon = "target"
    var head = ""
    var sub = ""
    when (s.feedback) {
        Feedback.Loading -> { icon = "clock"; head = t("puzzles.solver.status.loadingHead"); sub = t("puzzles.mistakes.status.loadingSub") }
        Feedback.Ready -> { head = t("puzzles.mistakes.status.readyHead"); sub = t("puzzles.mistakes.status.readySub", "side" to sideLabel(i18n, color)) }
        Feedback.Correct -> { tone = Tone.Good; icon = "check-circle"; head = t("puzzles.solver.status.correctHead"); sub = t("puzzles.solver.status.correctSub") }
        Feedback.Wrong -> { tone = Tone.Bad; icon = "x-circle"; head = t("puzzles.solver.status.wrongHead"); sub = t("puzzles.mistakes.status.wrongSub") }
        Feedback.Solved -> {
            tone = Tone.Good; icon = "trophy"
            head = if (o?.graduatedNow == true) t("puzzles.mistakes.status.masteredHead") else t("puzzles.mistakes.status.solvedHead")
            sub = if (o?.graduatedNow == true) t("puzzles.mistakes.status.masteredSub") else t("puzzles.mistakes.status.solvedSub")
        }
        Feedback.SolvedLate -> { tone = Tone.Good; icon = "check-circle"; head = t("puzzles.mistakes.status.lateHead"); sub = t("puzzles.mistakes.status.lateSub") }
        Feedback.Solution -> { icon = "eye"; head = t("puzzles.mistakes.status.solutionHead"); sub = t("puzzles.mistakes.status.solutionSub") }
        Feedback.Error -> { tone = Tone.Bad; icon = "alert"; head = t("puzzles.solver.status.errorHead"); sub = s.errorKey?.let { t(it) } ?: t("puzzles.solver.status.errorSub") }
    }
    if (s.hintStage > 0 && s.feedback == Feedback.Ready) sub = hintText(s.hintStage, s.hintPiece)
    StatusCard(tone, icon, head, sub, gold = o?.graduatedNow == true && s.feedback == Feedback.Solved)
}

/** After solving: best move, the coach's explanation, the schedule, a link to the review. */
@Composable
private fun After(s: CardSession) {
    val c = gm
    val i18n = i18n()
    val card = s.card
    val o = s.outcome
    val next = o?.card
    val schedule = when {
        s.saving -> t("puzzles.mistakes.saving")
        o != null && !s.outcomeSolved -> t("puzzles.mistakes.schedule.again", "when" to relTime(i18n, next?.dueInSecs))
        o?.graduatedNow == true -> t("puzzles.mistakes.schedule.graduated")
        o != null && !o.counted -> t("puzzles.mistakes.schedule.practice")
        next != null -> t("puzzles.mistakes.schedule.next", "when" to relTime(i18n, next.dueInSecs))
        else -> ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        WrapRow {
            Icon(GmIcons.icon("star"), null, tint = c.primaryText, modifier = Modifier.size(18.dp))
            Text(t("puzzles.mistakes.bestWas"), color = c.text, fontSize = FontSize.md)
            Text(card.bestSan.ifEmpty { card.bestUci }, fontWeight = FontWeight.Black, fontSize = FontSize.lg, color = c.primaryText)
            Text(t("puzzles.mistakes.insteadOf", "san" to card.playedSan.ifEmpty { card.playedUci }), color = c.textSubtle, fontSize = FontSize.md)
        }
        val explanation = card.explanation.trim()
        if (explanation.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.md))
                    .background(c.accentSoft)
                    .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
                    .padding(Space.s3),
                horizontalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                IconTile("mentor", c.accent, Color.White, 34.dp, 18.dp, CircleShape)
                Column(Modifier.weight(1f)) {
                    StatLabel(t("puzzles.mistakes.coachSays"))
                    Text(explanation, color = c.text, fontSize = FontSize.md, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        if (schedule.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Icon(GmIcons.icon("calendar"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
                Text(schedule, color = c.textSubtle, fontSize = FontSize.sm)
            }
        }
        card.gameId?.let { id -> LinkButton(t("puzzles.mistakes.openReview"), "#/review/$id", ButtonKind.Ghost, ButtonSize.Small, "analysis") }
    }
}
