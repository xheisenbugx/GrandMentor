package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.game.Avatar
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.EvalGraph
import io.github.xheisenbugx.grandmentor.ui.game.ListedMove
import io.github.xheisenbugx.grandmentor.ui.game.MoveList
import io.github.xheisenbugx.grandmentor.ui.game.PlayerBar
import io.github.xheisenbugx.grandmentor.ui.game.formatSan
import io.github.xheisenbugx.grandmentor.ui.game.formatScore
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.play.GamePage
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import java.util.Locale
import kotlin.math.exp
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private sealed interface ReviewLoad {
    data object Game : ReviewLoad
    data class Failed(val title: String, val text: String?) : ReviewLoad
    data object Empty : ReviewLoad
    data class Running(val record: GameRecord, val attempt: Int) : ReviewLoad
    data class ReviewFailed(val record: GameRecord, val message: String, val attempt: Int) : ReviewLoad
    data class Ready(val record: GameRecord, val review: GameReview) : ReviewLoad
}

/**
 * `#/review/:gameId[?ply=n]` (web `pages/review.js`): loads the game, its cached review or runs
 * `POST /api/review` behind the coach's loading card, then shows the report and the
 * walk-through (badges, arrows, show line, retry, "why", explore your own lines, coach chat).
 */
@Composable
fun ReviewScreen(match: Match) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val idText = match.params["gameId"].orEmpty().trim()
    val gameId = if (Regex("^\\d{1,18}$").matches(idText)) idText.toLongOrNull() else null
    var state by remember { mutableStateOf<ReviewLoad>(ReviewLoad.Game) }
    var myAvatar by remember { mutableStateOf("♟️") }
    var botAvatar by remember { mutableStateOf("🤖") }

    if (gameId == null) {
        ReviewError(t("review.error.badLinkTitle"), t("review.error.badLinkText"))
        return
    }

    LaunchedEffect(gameId) {
        val g = try {
            services.api.get<GameRecord>("/api/games/$gameId")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val nf = (e as? ApiException)?.status == 404
            state = ReviewLoad.Failed(
                i18n.t(if (nf) "review.error.notFoundTitle" else "review.error.loadTitle"),
                if (nf) i18n.t("review.error.notFoundText") else e.message,
            )
            return@LaunchedEffect
        }
        if (g.moves.isEmpty()) {
            state = ReviewLoad.Empty
            return@LaunchedEffect
        }
        val cached = parseCachedReview(g.reviewJson)
        state = if (cached != null) ReviewLoad.Ready(g, cached) else ReviewLoad.Running(g, 0)
    }
    // Avatars: best effort, non-blocking.
    LaunchedEffect(gameId) {
        runCatching { services.api.get<JsonObject>("/api/profile") }.getOrNull()
            ?.get("avatar")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { myAvatar = it }
    }
    val botId = (state as? ReviewLoad.Ready)?.record?.botId
    LaunchedEffect(botId) {
        if (botId.isNullOrEmpty()) return@LaunchedEffect
        runCatching { services.api.get<List<Bot>>("/api/bots") }.getOrNull()
            ?.firstOrNull { it.id == botId }?.avatar?.takeIf { it.isNotEmpty() }?.let { botAvatar = it }
    }

    when (val s = state) {
        ReviewLoad.Game -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Spinner(size = 36.dp)
                Text(t("review.loading.game"), color = gm.textMuted)
            }
        }
        is ReviewLoad.Failed -> ReviewError(s.title, s.text)
        ReviewLoad.Empty -> {
            val nav = LocalNavigator.current
            Box(Modifier.fillMaxSize().padding(Space.s4), contentAlignment = Alignment.Center) {
                EmptyState(t("review.error.emptyTitle"), text = t("review.error.emptyText"), emoji = "♟") {
                    GmButton(t("review.error.playBot"), { nav.go("#/play") }, kind = ButtonKind.Primary, icon = GmIcons.icon("play"))
                }
            }
        }
        is ReviewLoad.Running -> ReviewLoading(
            s.record, gameId, s.attempt,
            onDone = { state = ReviewLoad.Ready(s.record, it) },
            onError = { state = ReviewLoad.ReviewFailed(s.record, it, s.attempt) },
        )
        is ReviewLoad.ReviewFailed -> ReviewFailedCard(s.message, gameId) { state = ReviewLoad.Running(s.record, s.attempt + 1) }
        is ReviewLoad.Ready -> ReviewView(gameId, s.record, s.review, match.params["ply"]?.toIntOrNull(), myAvatar, botAvatar)
    }
}

@Composable
private fun ReviewError(title: String, text: String?) {
    val nav = LocalNavigator.current
    Box(Modifier.fillMaxSize().padding(Space.s4), contentAlignment = Alignment.Center) {
        EmptyState(title, text = text, icon = "alert") {
            GmButton(t("review.error.goLibrary"), { nav.go("#/library") }, kind = ButtonKind.Primary, icon = GmIcons.icon("library"))
        }
    }
}

// ---- Loading ------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewLoading(record: GameRecord, gameId: Long, attempt: Int, onDone: (GameReview) -> Unit, onError: (String) -> Unit) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val nav = LocalNavigator.current
    val c = gm
    val plies = record.moves.size
    val estMs = 2500f + plies * 260f
    val steps = remember(i18n) { i18n.list("review.loading.steps") }
    val tips = remember(i18n) { i18n.list("review.loading.tips") }
    var progress by remember(attempt) { mutableFloatStateOf(0f) }
    var done by remember(attempt) { mutableStateOf(false) }
    var tipIdx by remember { mutableIntStateOf(if (tips.isEmpty()) 0 else (Math.random() * tips.size).toInt()) }
    val currentDone by rememberUpdatedState(onDone)
    val currentError by rememberUpdatedState(onError)

    LaunchedEffect(attempt) {
        val t0 = System.nanoTime()
        while (isActive && !done) {
            val elapsed = (System.nanoTime() - t0) / 1e6f / estMs
            progress = min(0.96f, 1f - exp(-2.2f * elapsed))
            delay(180)
        }
    }
    LaunchedEffect(attempt, tips.size) {
        while (isActive && tips.isNotEmpty()) {
            delay(5000)
            tipIdx = (tipIdx + 1) % tips.size
        }
    }
    LaunchedEffect(attempt) {
        try {
            val res: GameReview = services.api.post("/api/review", ReviewRequest(gameId))
            done = true
            progress = 1f
            val r = normalizeReview(res) ?: throw IllegalStateException(i18n.t("review.error.reviewEmpty"))
            delay(350)
            currentDone(r)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            done = true
            currentError(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("review.error.generic"))
        }
    }

    val pct = (progress * 100).toInt()
    val finished = done && progress >= 1f
    val stepText = if (finished) t("review.loading.done") else steps.getOrNull(min(steps.size - 1, (progress * steps.size).toInt())).orEmpty()
    val anim by animateFloatAsState(progress, tween(180), label = "progress")
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.s4), contentAlignment = Alignment.Center) {
        GmCard(Modifier.widthIn(max = 520.dp).fillMaxWidth(), padding = PaddingValues(horizontal = Space.s6, vertical = Space.s8)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                LoadingCoach()
                Text(t("review.loading.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(
                    t("review.loading.subtitle", "white" to record.white, "black" to record.black, "moves" to t("review.loading.moves", "count" to (plies + 1) / 2)),
                    color = c.textMuted, textAlign = TextAlign.Center,
                )
                val dots = min(plies, 60)
                val lit = if (finished) dots else (progress * dots).toInt()
                FlowRow(
                    Modifier.widthIn(max = 360.dp).padding(vertical = Space.s2),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in 0 until dots) {
                        val col = when {
                            i >= lit -> c.surface3
                            i % 11 == 4 -> c.cls.brilliant
                            i % 7 == 2 -> c.cls.great
                            else -> c.primary
                        }
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(col))
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(c.surface3).semantics { contentDescription = "$pct%" }) {
                        Box(Modifier.fillMaxWidth(anim.coerceIn(0.02f, 1f)).height(10.dp).clip(CircleShape).background(c.primary))
                    }
                    Text("$pct%", fontWeight = FontWeight.Bold, color = c.textMuted, modifier = Modifier.widthIn(min = 42.dp), textAlign = TextAlign.End)
                }
                Text(stepText, fontWeight = FontWeight.SemiBold, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                tips.getOrNull(tipIdx)?.let { tip ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(Space.s3),
                        horizontalArrangement = Arrangement.spacedBy(Space.s2),
                    ) {
                        Icon(GmIcons.icon("hint"), null, tint = c.gold, modifier = Modifier.size(18.dp))
                        Text(tip, fontSize = FontSize.sm, color = c.textMuted)
                    }
                }
                GmButton(t("review.loading.cancel"), { nav.go("#/library") }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
            }
        }
    }
}

@Composable
private fun LoadingCoach() {
    val c = gm
    val tr = rememberInfiniteTransition(label = "coach")
    val rot by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "rot")
    val bob by tr.animateFloat(0f, -6f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "bob")
    val ring = c.primary
    val track = c.surface3
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val sw = 4.dp.toPx()
            val tl = Offset(sw / 2, sw / 2)
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(sw))
            drawArc(ring, rot, 90f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Box(
            Modifier.size(84.dp).graphicsLayer { translationY = bob * density }.clip(CircleShape).background(c.primarySoft),
            contentAlignment = Alignment.Center,
        ) {
            Text("🎓", fontSize = 44.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewFailedCard(message: String, gameId: Long, onRetry: () -> Unit) {
    val nav = LocalNavigator.current
    val c = gm
    Box(Modifier.fillMaxSize().padding(Space.s4), contentAlignment = Alignment.Center) {
        GmCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(c.dangerSoft), contentAlignment = Alignment.Center) {
                    Icon(GmIcons.icon("alert"), null, tint = c.dangerText, modifier = Modifier.size(36.dp))
                }
                Text(t("review.error.failedTitle"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(message, color = c.textMuted, textAlign = TextAlign.Center)
                FlowRow(
                    Modifier.padding(top = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Space.s2),
                ) {
                    GmButton(t("review.error.tryAgain"), onRetry, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                    GmButton(t("review.error.openAnalysis"), { nav.go("#/analysis?game=$gameId") }, kind = ButtonKind.Ghost, icon = GmIcons.icon("analysis"))
                }
            }
        }
    }
}

// ---- Review -------------------------------------------------------------------------------

@Composable
private fun ReviewView(gameId: Long, record: GameRecord, review: GameReview, startPly: Int?, myAvatar: String, botAvatar: String) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val settings by services.settings.flow.collectAsStateWithLifecycle()
    val currentI18n by rememberUpdatedState(i18n)
    val notation = LocalBoardPrefs.current.notation
    val currentNotation by rememberUpdatedState(notation)
    val s = remember(review) {
        ReviewSession(
            gameId, record, review, scope, services.api,
            i18n = { currentI18n },
            notation = { currentNotation },
            playSound = { services.playSound(it) },
            newEngine = { LiveEngine(scope) },
        ).also { it.start(startPly) }
    }
    DisposableEffect(s) { onDispose { s.dispose() } }
    BackHandler(enabled = s.inQuiz) { s.exitQuiz() }
    val mentor = remember { MentorState(i18n.t("review.mentor.greeting")) }
    val suggestions = remember(i18n) { i18n.list("review.mentor.suggestions") }

    val legal = remember(s.boardFen, s.movable) {
        if (s.movable == Movable.None) {
            emptyList()
        } else {
            val turn = s.boardFen.split(' ').getOrNull(1)
            val ok = when (s.movable) {
                Movable.White -> turn == "w"
                Movable.Black -> turn == "b"
                else -> true
            }
            if (ok) runCatching { Game.of(s.boardFen)?.legal }.getOrNull().orEmpty() else emptyList()
        }
    }
    val inCheck = remember(s.boardFen) { runCatching { Game.of(s.boardFen)?.state?.check }.getOrNull() == true }
    val listed = remember(review) { review.moves.map { ListedMove(it.san, it.classification) } }
    val classes = remember(review) { review.moves.map { it.classification } }
    val sans = remember(review) { review.moves.map { it.san } }

    val board: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            ChessBoard(
                fen = s.boardFen,
                modifier = Modifier.fillMaxSize(),
                orientation = s.orientation,
                legalMoves = legal,
                onMove = if (s.movable == Movable.None) null else { mv -> s.onBoardMove(mv) },
                lastMove = s.lastMove,
                inCheck = inCheck,
                arrows = s.arrows,
                highlights = s.highlights,
                badges = s.badges,
                animate = s.animate,
                sounds = settings.sounds,
            )
            s.lineSans?.let { LineBanner(s, it, notation) }
        }
    }
    val question = s.retry
    if (s.inQuiz && question != null) {
        GamePage(
            orientation = s.orientation, score = null, mateWinner = null, showEval = false,
            detailsKey = question.text, onBack = { s.exitQuiz() }, allowFocus = false,
            player = { side, _, _ -> ReviewPlayerBar(s, side, myAvatar, botAvatar) },
            board = { size, _ -> board(Modifier.size(size)) },
            details = { RetryCard(s, question) },
            history = {},
            controls = { QuizActions(s, question) },
            widePanel = {
                GmButton(t("review.retry.backToGame"), { s.exitQuiz() }, icon = GmIcons.icon("undo"))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { RetryCard(s, question) }
                QuizActions(s, question)
            },
        )
        return
    }

    // Leave room for both player rows when the report offers two review modes.
    val scrollTools = s.tab == "review" && s.mode == ReviewMode.Report && s.questions.isNotEmpty()
    val tools: @Composable () -> Unit = {
        NavToolbar {
            ToolButton("first", t("review.nav.first")) { s.goTo(0) }
            ToolButton("chevron-left", t("review.nav.prev"), enabled = s.canStepBack) { s.stepBack() }
            ToolButton("chevron-right", t("review.nav.next"), enabled = s.canStepForward) { s.stepForward() }
            ToolButton("last", t("review.nav.last")) { s.goTo(s.n) }
            ToolButton("flip", t("review.nav.flip")) { s.flip() }
            ToolButton("analysis", t("review.nav.analyse")) { nav.go(s.analyseHref()) }
            ToolButton("robot", t("review.nav.playFromHere")) { nav.go(s.playHref()) }
        }
    }
    BoardPageLayout(
        showEval = settings.showEvalBar,
        evalBar = { m, horizontal -> EvalBar(s.evalScore, m, orientation = s.orientation, mateWinner = s.mateWinner(), horizontal = horizontal) },
        top = { ReviewPlayerBar(s, s.orientation.other, myAvatar, botAvatar) },
        board = { m, _ ->
            board(m)
        },
        bottom = { ReviewPlayerBar(s, s.orientation, myAvatar, botAvatar) },
        panel = { m ->
            // Narrow pages scroll as a whole (see narrowScroll), so nothing in the panel may fill.
            Panel((if (m.wide) Modifier.weight(1f) else Modifier).fillMaxWidth()) {
                PanelTabs(
                    listOf(Triple("review", "chart", t("review.tabs.review")), Triple("chat", "chat", t("review.tabs.coach"))),
                    s.tab,
                    { s.tab = it },
                )
                if (s.tab == "review") {
                    Box(Modifier.padding(start = Space.s3, end = Space.s3, top = Space.s2)) {
                        EvalGraph(
                            review.evals,
                            s.explore?.basePly ?: s.ply,
                            { s.selectFromGraph(it) },
                            compact = !m.wide,
                            classifications = classes,
                            labels = sans,
                        )
                    }
                    val scroll = rememberScrollState()
                    LaunchedEffect(s.cardVersion, s.mode) { scroll.scrollTo(0) }
                    Column((if (m.wide) Modifier.weight(1f).verticalScroll(scroll) else Modifier).fillMaxWidth().padding(Space.s3)) {
                        if (s.mode == ReviewMode.Report) {
                            if (!m.wide && scrollTools) tools()
                            ReportView(s)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                                WalkCard(s, notation)
                                if (s.explore == null) {
                                    MoveList(
                                        listed,
                                        s.ply,
                                        { s.goTo(it) },
                                        // A lazy list inside the scrolling card column needs a bounded height.
                                        Modifier.fillMaxWidth().heightIn(max = 260.dp),
                                        startColorBlack = s.ply0 % 2 == 1,
                                        startMoveNumber = s.ply0 / 2 + 1,
                                    )
                                }
                            }
                        }
                    }
                    if (m.wide) ReviewFooter(s)
                } else {
                    MentorPanel(
                        mentor,
                        context = { s.mentorContext() },
                        modifier = (if (m.wide) Modifier.weight(1f) else Modifier.height(480.dp)).fillMaxWidth().padding(start = Space.s3, end = Space.s3, top = Space.s2, bottom = Space.s3),
                        suggestions = suggestions,
                    )
                }
            }
        },
        toolbar = { m ->
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                // On phones the Prev / Next footer stays on screen under the scrolling page.
                if (!m.wide && s.tab == "review") Panel(Modifier.fillMaxWidth()) { ReviewFooter(s, hairline = false) }
                if (m.wide || !scrollTools) tools()
            }
        },
        panelWidth = 420.dp,
        narrowScroll = true,
    )
}

@Composable
private fun ReviewPlayerBar(s: ReviewSession, color: Side, myAvatar: String, botAvatar: String) {
    val c = gm
    val g = s.game
    val isUser = (color == Side.White && g.userColor == "white") || (color == Side.Black && g.userColor == "black")
    val avatar = when {
        isUser -> myAvatar
        !g.botId.isNullOrEmpty() -> botAvatar
        color == Side.White -> "♔"
        else -> "♚"
    }
    val stats = if (color == Side.White) s.rv.white else s.rv.black
    val locale = Locale.forLanguageTag(LocalI18n.current.language.locale)
    val acc = c.cls[accClass(stats.accuracy)] ?: c.primary
    PlayerBar(
        name = if (color == Side.White) g.white else g.black,
        avatar = { Avatar(avatar) },
        rating = "· " + t(if (color == Side.White) "review.side.white" else "review.side.black"),
        trailing = {
            Box(Modifier.clip(CircleShape).background(acc.copy(alpha = .15f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                Text("${fmtAcc(stats.accuracy, locale)}%", color = acc, fontWeight = FontWeight.Bold, fontSize = FontSize.sm)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineBanner(s: ReviewSession, sans: List<String>, notation: String) {
    val c = gm
    val best = c.cls.best
    Row(
        Modifier
            .padding(8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface.copy(alpha = .94f))
            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(GmIcons.icon("play-circle"), null, tint = best, modifier = Modifier.size(16.dp))
            Text(t("review.walk.bestLine"), color = best, fontWeight = FontWeight.Bold, fontSize = FontSize.sm, maxLines = 1)
        }
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            sans.forEachIndexed { i, san ->
                val abs = s.lineStartPly + i
                if (abs % 2 == 0 || i == 0) Text(moveNumberLabel(abs), fontSize = FontSize.xs, color = c.textSubtle)
                val on = i == s.lineOn
                Text(
                    formatSan(san, notation),
                    fontSize = FontSize.sm,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) Color.White else c.text,
                    modifier = Modifier.clip(RoundedCornerShape(Radius.xs)).background(if (on) best else Color.Transparent).padding(horizontal = 4.dp),
                )
            }
        }
        GmButton(null, { s.stopLineAndRestore() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("close"), contentDescription = t("review.walk.stop"))
    }
}

// ---- Report ----------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportView(s: ReviewSession) {
    val c = gm
    val i18n = LocalI18n.current
    val locale = Locale.forLanguageTag(i18n.language.locale)
    val rv = s.rv
    val g = s.game
    val notation = LocalBoardPrefs.current.notation
    Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        var reveal by remember(s) { mutableStateOf(false) }
        if (!reveal && s.questions.isNotEmpty() && s.solvedCount == null) {
            GmButton(t("play.mentorLab.reveal"), { reveal = true }, icon = GmIcons.icon("eye"), block = true)
        } else Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            CoachAvatar(size = 44.dp)
            val ua = if (g.userColor == "black") rv.black.accuracy else rv.white.accuracy
            Bubble(Modifier.weight(1f)) {
                MdText(rv.summary.ifBlank { i18n.t("review.report.defaultSummary", "accuracy" to fmtAcc(ua, locale)) })
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 340.dp
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                AccCard(g.white, rv.white, Side.White, Modifier.weight(1f), if (narrow) 72.dp else 84.dp, locale)
                if (!narrow) Text(t("review.report.vs"), color = c.textSubtle, fontWeight = FontWeight.Bold, fontSize = FontSize.sm)
                AccCard(g.black, rv.black, Side.Black, Modifier.weight(1f), if (narrow) 72.dp else 84.dp, locale)
            }
        }
        val opening = rv.opening?.name?.takeIf { it.isNotEmpty() } ?: g.openingName?.takeIf { it.isNotEmpty() }
        if (opening != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(lerpColor(c.surface2, c.cls.book, .12f)).padding(horizontal = Space.s3, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                Icon(GmIcons.icon("book"), null, tint = c.cls.book, modifier = Modifier.size(16.dp))
                Text(opening, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.text)
            }
        }
        ClsTable(s)
        val keys = rv.keyMoments.filter { it in 1..s.n }.take(12)
        if (keys.isNotEmpty()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = Space.s2)) {
                    Icon(GmIcons.icon("target"), null, tint = c.warningText, modifier = Modifier.size(16.dp))
                    Text(t("review.report.keyMoments"), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text, modifier = Modifier.semantics { heading() })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in keys) {
                        val m = s.moves[p - 1]
                        val label = s.moveLabel(p, formatSan(m.san, notation))
                        Chip(onClick = { s.openKeyMoment(p) }, contentDescription = "$label, ${i18n.t("ui.cls.${m.classification}.label")}") {
                            ClsBadge(m.classification)
                            Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccCard(name: String, stats: SideStats, side: Side, modifier: Modifier, ring: Dp, locale: Locale) {
    val c = gm
    val acc = c.cls[accClass(stats.accuracy)] ?: c.primary
    val top = if (side == Side.White) BoardColors.evalWhite else BoardColors.evalBlack
    val shape = RoundedCornerShape(Radius.lg)
    val label = t("review.report.accuracy")
    Column(
        modifier
            .clip(shape)
            .background(c.surface2)
            .border(1.dp, c.divider, shape)
            .drawBehind { drawRect(top, Offset.Zero, Size(size.width, 3.dp.toPx())) }
            .padding(horizontal = Space.s2, vertical = Space.s3)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(name, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val value = stats.accuracy.coerceIn(0f, 100f)
        val track = c.surface3
        Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val sw = 7.dp.toPx()
                val tl = Offset(sw / 2, sw / 2)
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(sw))
                drawArc(acc, -90f, 360f * value / 100f, false, tl, sz, style = Stroke(sw))
            }
            Text(fmtAcc(stats.accuracy, locale), fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text)
        }
        Text(label.uppercase(locale), fontSize = FontSize.xs, color = c.textSubtle, letterSpacing = 0.6.sp)
        if (stats.estimatedElo > 0) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("review.report.gameRating"), fontSize = FontSize.xs, color = c.textSubtle)
                Text(stats.estimatedElo.toString(), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text)
            }
        }
    }
}

@Composable
private fun ClsTable(s: ReviewSession) {
    val c = gm
    val rv = s.rv
    fun count(st: SideStats, k: String) = st.counts[k] ?: 0
    val order = TABLE_ORDER + if (count(rv.white, "forced") + count(rv.black, "forced") > 0) listOf("forced") else emptyList()
    val shape = RoundedCornerShape(Radius.md)
    val tableLabel = t("review.report.classifications")
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.divider, shape).semantics { contentDescription = tableLabel }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 30.dp).background(c.surfaceSunken).padding(horizontal = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            Text(s.game.white, Modifier.width(72.dp), fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Text(s.game.black, Modifier.width(72.dp), fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        order.forEachIndexed { i, k ->
            val col = c.cls[k] ?: c.text
            val w = count(rv.white, k)
            val b = count(rv.black, k)
            val label = t("ui.cls.$k.label")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 34.dp)
                    .background(if (i % 2 == 1) c.surface2.copy(alpha = .55f) else Color.Transparent)
                    .padding(horizontal = Space.s2)
                    .semantics(mergeDescendants = true) { contentDescription = "$label: ${s.game.white} $w, ${s.game.black} $b" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountCell(w, col)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    ClsBadge(k)
                    Text(label, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = col, modifier = Modifier.widthIn(min = 84.dp), maxLines = 1)
                }
                CountCell(b, col)
            }
        }
    }
}

@Composable
private fun CountCell(n: Int, col: Color) {
    Text(
        n.toString(),
        Modifier.width(72.dp),
        textAlign = TextAlign.Center,
        fontWeight = if (n > 0) FontWeight.Black else FontWeight.Medium,
        fontSize = FontSize.md,
        color = if (n > 0) col else gm.textSubtle.copy(alpha = .5f),
    )
}

// ---- Walk-through card ------------------------------------------------------------------------

@Composable
private fun CoachRow(accent: Color?, bg: Color = gm.surface2, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        CoachAvatar(size = 44.dp)
        Bubble(Modifier.weight(1f), bg = bg, accent = accent, content = content)
    }
}

@Composable
private fun PhraseTitle(cls: String, move: String, color: Color) {
    val c = gm
    val parts = phraseParts(LocalI18n.current, cls)
    val text = buildAnnotatedString {
        if (parts == null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.text)) { append(move) }
        } else {
            parts.forEachIndexed { i, p ->
                if (i > 0) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.text)) { append(move) }
                append(p)
            }
        }
    }
    Text(text, fontSize = FontSize.md, color = color)
}

@Composable
private fun BestWas(move: String, extra: String? = null) {
    val c = gm
    val best = c.cls.best
    val parts = LocalI18n.current.t("review.walk.bestWas").split("{move}")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(best.copy(alpha = .14f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(best))
        Text(
            buildAnnotatedString {
                parts.forEachIndexed { i, p ->
                    if (i > 0) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = best)) { append(move) }
                    append(p)
                }
                if (extra != null) withStyle(SpanStyle(color = c.textSubtle)) { append(" $extra") }
            },
            fontSize = FontSize.sm,
            color = c.text,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) { content() }
}

@Composable
private fun WalkCard(s: ReviewSession, notation: String) {
    val r = s.retry
    val ex = s.explore
    when {
        r != null -> RetryCard(s, r)
        ex != null -> ExploreCard(s, ex, notation)
        s.ply == 0 -> IntroCard(s)
        else -> MoveCard(s, notation)
    }
}

@Composable
private fun IntroCard(s: ReviewSession) {
    val i18n = LocalI18n.current
    val opening = s.rv.opening?.name?.takeIf { it.isNotEmpty() } ?: s.game.openingName?.takeIf { it.isNotEmpty() }
    CoachRow(accent = gm.primary) {
        Text(t("review.walk.introTitle"), fontWeight = FontWeight.Bold, color = gm.text)
        MdText(i18n.t("review.walk.intro") + (if (opening != null) "\n\n" + i18n.t("review.walk.opening", "name" to escapeMd(opening)) else ""))
    }
}

@Composable
private fun MoveCard(s: ReviewSession, notation: String) {
    val c = gm
    val i18n = LocalI18n.current
    val p = s.ply
    val m = s.moves[p - 1]
    val cls = m.classification
    val col = c.cls[cls] ?: c.primary
    val showBest = m.bestMoveSan.isNotEmpty() && m.bestMoveUci != m.uci && cls in SHOW_BEST
    CoachRow(accent = col) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            ClsBadge(cls, large = true)
            Box(Modifier.weight(1f)) { PhraseTitle(cls, s.moveLabel(p, formatSan(m.san, notation)), col) }
            ScoreChip(m.evalAfter, minWidth = 44.dp, fontSize = FontSize.xs)
        }
        if (p in s.keySet) Badge(t("review.walk.keyMoment"), bg = c.warningSoft, fg = c.warningText, icon = GmIcons.icon("target"))
        MdText(m.explanation.ifBlank { i18n.t("ui.cls.$cls.description") }, color = c.textMuted)
        s.why?.takeIf { it.move === m }?.let { WhyBox(s, it, notation) }
        if (cls == "book" && !m.openingName.isNullOrEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(GmIcons.icon("book"), null, tint = c.cls.book, modifier = Modifier.size(15.dp))
                Text(m.openingName, color = c.cls.book, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm)
            }
        }
        if (showBest) BestWas(formatSan(m.bestMoveSan, notation), i18n.t("review.walk.evalBefore", "eval" to formatScore(s.rv.evals.getOrNull(p - 1))))
        val nextKey = s.nextKey(p)
        if (s.canShowLine(m) || s.canRetry(m) || nextKey != null) {
            Actions {
                if (s.canShowLine(m)) GmButton(t("review.walk.showLine"), { s.playLine() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("play-circle"))
                if (s.canRetry(m)) GmButton(t("review.walk.retry"), { s.startRetry() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
                if (nextKey != null) GmButton(t("review.walk.nextKey"), { s.goTo(nextKey) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("target"))
            }
        }
        TryTip()
    }
}

@Composable
private fun TryTip() {
    val c = gm
    Row(Modifier.padding(top = Space.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(GmIcons.icon("hint"), null, tint = c.cls.great, modifier = Modifier.size(14.dp))
        Text(t("review.walk.tryTip"), fontSize = FontSize.xs, color = c.textSubtle)
    }
}

@Composable
private fun QuizActions(s: ReviewSession, r: RetryState) {
    if (r.solved) {
        GmButton(t(if (s.question + 1 < s.questions.size) "review.retry.continue" else "play.mentorLab.finish"),
            s::nextQuestion, kind = ButtonKind.Primary, icon = GmIcons.icon("chevron-right"), block = true)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("review.retry.hint"), s::retryHint, icon = GmIcons.icon("hint"), enabled = !r.busy)
            GmButton(t("review.retry.showAnswer"), s::retryAnswer, Modifier.weight(1f), enabled = !r.busy, block = true)
        }
    }
}

@Composable
private fun RetryCard(s: ReviewSession, r: RetryState) {
    val c = gm
    val (bg, accent, iconTint) = when (r.kind) {
        RetryKind.Success -> Triple(c.primarySoft, c.primary, c.primaryText)
        RetryKind.Error -> Triple(c.dangerSoft, c.danger, c.dangerText)
        RetryKind.Info -> Triple(c.surface2, c.primary, c.accentText)
    }
    CoachRow(accent = accent, bg = bg) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Icon(
                GmIcons.icon(when (r.kind) { RetryKind.Success -> "check-circle"; RetryKind.Error -> "x-circle"; else -> "target" }),
                null, tint = iconTint, modifier = Modifier.size(20.dp),
            )
            Text(
                t(when {
                    r.kind == RetryKind.Success -> "review.retry.titleSuccess"
                    r.kind == RetryKind.Error -> "review.retry.titleError"
                    r.solved -> "puzzles.solver.bar.solution"
                    else -> "review.retry.titleTurn"
                }),
                fontWeight = FontWeight.Bold, color = c.text,
            )
            if (r.busy) Spinner(size = 14.dp)
        }
        MdText(r.text, color = c.textMuted)
        if (s.inQuiz && r.solved) {
            val original = phrase(LocalI18n.current, r.move.classification, "**${escapeMd(r.move.san)}**", "played")
            MdText("$original. ${r.move.explanation}".trim(), color = c.text)
        }
        if (!s.inQuiz) Actions {
            if (!r.solved && !r.busy) {
                GmButton(t("review.retry.hint"), { s.retryHint() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("hint"))
                GmButton(t("review.retry.showAnswer"), { s.retryAnswer() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("eye"))
            }
            GmButton(t("review.retry.backToGame"), { s.stopRetry() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("undo"))
            if (r.solved && s.ply < s.n) GmButton(t("review.retry.continue"), { s.goTo(s.ply + 1) }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreCard(s: ReviewSession, ex: ExploreState, notation: String) {
    val c = gm
    val great = c.cls.great
    val cur = ex.current
    CoachRow(accent = great) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Icon(GmIcons.icon("analysis"), null, tint = great, modifier = Modifier.size(18.dp))
            Text(t("review.explore.title"), fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f))
            Badge(t("review.explore.notInGame"), bg = great.copy(alpha = .18f), fg = great)
        }
        Text(
            if (ex.basePly == 0) t("review.explore.fromStart")
            else t("review.explore.fromMove", "move" to s.moveLabel(ex.basePly, formatSan(s.moves[ex.basePly - 1].san, notation))),
            fontSize = FontSize.xs, color = c.textSubtle,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            ex.line.forEachIndexed { i, m ->
                val abs = s.ply0 + ex.basePly + i
                if (abs % 2 == 0 || i == 0) Text(moveNumberLabel(abs), fontSize = FontSize.xs, color = c.textSubtle)
                val on = i == ex.idx - 1
                Row(
                    Modifier
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(if (on) lerpColor(c.surface2, great, .3f) else c.surface3)
                        .then(if (on) Modifier.border(1.dp, great, RoundedCornerShape(Radius.xs)) else Modifier)
                        .clickable(role = Role.Button) { s.exploreGo(i + 1) }
                        .semantics { selected = on }
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    m.cls?.let { ClsBadge(it) }
                    Text(formatSan(m.san, notation), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                }
            }
        }
        if (cur != null) {
            val cls = cur.cls
            when {
                cur.pending -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spinner(size = 14.dp)
                    Text(t("review.explore.checking"), fontSize = FontSize.sm, color = c.textSubtle)
                }
                cls != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        ClsBadge(cls, large = true)
                        PhraseTitle(cls, formatSan(cur.san, notation), c.cls[cls] ?: c.text)
                    }
                    if (cur.expl.isNotBlank()) MdText(cur.expl, color = c.textMuted)
                    if (cur.best.isNotEmpty() && cls !in GOOD_RETRY && cls != "book" && cls != "forced") BestWas(formatSan(cur.best, notation))
                }
            }
        }
        ExploreEngine(s, ex, notation)
        Actions {
            GmButton(t("review.explore.undo"), { s.exploreUndo() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("undo"))
            GmButton(t("review.explore.backToGame"), { s.exitExplore() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("arrow-left"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreEngine(s: ReviewSession, ex: ExploreState, notation: String) {
    val c = gm
    val info = ex.info
    val top = info?.lines?.firstOrNull()
    val err = ex.engineError
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 34.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface3.copy(alpha = .6f)).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            top == null && err != null -> Text(err, fontSize = FontSize.sm, color = c.textSubtle)
            top == null -> {
                Spinner(size = 14.dp)
                Text(t("review.explore.thinking"), fontSize = FontSize.sm, color = c.textSubtle)
            }
            else -> {
                ScoreChip(top.score, minWidth = 44.dp, fontSize = FontSize.xs)
                Text(numberedLine(top.san, s.ply0 + ex.basePly + ex.idx, notation, 8), fontSize = FontSize.sm, color = c.text)
                Text(t("review.explore.depth", "depth" to info.depth), fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
    }
}

// ---- "Why?" box (web components/whyline.js) -----------------------------------------------

@Composable
private fun WhyBox(s: ReviewSession, w: WhyState, notation: String) {
    val c = gm
    val i18n = LocalI18n.current
    val r = w.move.reason ?: return
    val kind = if (r.kind in WHY_KINDS) r.kind else "positional"
    val accent = when {
        kind.startsWith("missed") -> c.cls.miss
        kind == "positional" -> c.cls.inaccuracy
        else -> c.cls.blunder
    }
    val showText = r.text.isNotBlank() && r.text.trim() != w.move.explanation.trim()
    val shape = RoundedCornerShape(Radius.md)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(accent.copy(alpha = .09f)).border(1.dp, accent.copy(alpha = .35f), shape).padding(Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(GmIcons.icon(if (kind.startsWith("missed")) "target" else "alert"), null, tint = accent, modifier = Modifier.size(16.dp))
            Text(t("why.title"), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text, modifier = Modifier.weight(1f))
            Box(Modifier.clip(CircleShape).background(accent.copy(alpha = .16f)).padding(horizontal = 8.dp, vertical = 1.dp)) {
                Text(t("why.kind.$kind"), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = accent)
            }
        }
        if (showText) Text(r.text, fontSize = FontSize.sm, color = c.text, lineHeight = FontSize.sm * 1.45f)
        if (w.refutation.isNotEmpty() || w.better.isNotEmpty()) {
            Actions {
                if (w.refutation.isNotEmpty()) {
                    Box(if (w.mode == "refutation") Modifier.border(2.dp, accent, RoundedCornerShape(Radius.sm)) else Modifier) {
                        GmButton(t("why.showMe"), { s.whyStart(w, "refutation") }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("eye"), contentDescription = i18n.t("why.showMeTip"))
                    }
                }
                if (w.better.isNotEmpty()) {
                    Box(if (w.mode == "better") Modifier.border(2.dp, accent, RoundedCornerShape(Radius.sm)) else Modifier) {
                        GmButton(
                            t("why.better", "move" to formatSan(w.better[0].san, notation)), { s.whyStart(w, "better") },
                            kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("play-circle"), contentDescription = i18n.t("why.betterTip"),
                        )
                    }
                }
            }
        }
        if (w.mode != null) WhyPlayer(s, w, accent, notation)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhyPlayer(s: ReviewSession, w: WhyState, accent: Color, notation: String) {
    val c = gm
    val i18n = LocalI18n.current
    val line = w.line()
    val better = w.mode == "better"
    val key = if (better) w.move.reason?.betterKey else w.move.reason?.refutationKey
    val start = s.whyStartAbsPly(w)
    val status = line.getOrNull(w.idx - 1)?.let { i18n.t("why.step", "move" to it.san, "n" to w.idx, "total" to line.size) } ?: i18n.t("why.stepStart")
    val playerLabel = i18n.t("why.playerLabel")
    Column(Modifier.fillMaxWidth().semantics { contentDescription = playerLabel }, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(
            t(if (better) "why.betterLabel" else "why.refutationLabel").uppercase(Locale.forLanguageTag(i18n.language.locale)),
            fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
            color = if (better) c.cls.best else c.cls.blunder,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            line.forEachIndexed { i, m ->
                val abs = start + i
                if (abs % 2 == 0 || i == 0) Text(moveNumberLabel(abs), fontSize = FontSize.xs, color = c.textSubtle)
                val on = w.idx == i + 1
                val isKey = i == key
                val desc = if (isKey) "${m.san} — ${i18n.t("why.keyMove")}" else m.san
                Box(
                    Modifier
                        .heightIn(min = 28.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(if (on) accent else Color.Transparent)
                        .then(if (isKey) Modifier.border(1.dp, accent.copy(alpha = .6f), RoundedCornerShape(Radius.xs)) else Modifier)
                        .clickable(role = Role.Button) { s.whyStep(w, i + 1) }
                        .semantics { contentDescription = desc; selected = on }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(formatSan(m.san, notation), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else c.text)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GmButton(null, { s.whyStep(w, w.idx - 1) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-left"), enabled = w.idx > 0, contentDescription = t("why.prev"))
            GmButton(null, { s.whyTogglePlay(w) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon(if (w.playing) "pause" else "play"), contentDescription = t(if (w.playing) "why.pause" else "why.play"))
            GmButton(null, { s.whyStep(w, w.idx + 1) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"), enabled = w.idx < line.size, contentDescription = t("why.next"))
            Spacer(Modifier.weight(1f))
            GmButton(t("why.back"), { s.stopWhy(w, true) }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("undo"))
        }
        // Screen-reader status of the line (web `.sr-only[aria-live]`).
        Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = status })
    }
}

// ---- Footer -------------------------------------------------------------------------------------

@Composable
private fun ReviewFooter(s: ReviewSession, hairline: Boolean = true) {
    if (hairline) Hairline()
    Row(
        Modifier.fillMaxWidth().padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        if (s.mode == ReviewMode.Report) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                if (s.questions.isNotEmpty()) {
                    s.solvedCount?.let {
                        Text(t("play.mentorLab.progress", "done" to it, "total" to s.questions.size), color = gm.primaryText)
                    }
                    GmButton(t("play.mentorLab.quiz"), s::nextQuestion, kind = ButtonKind.Primary,
                        icon = GmIcons.icon("target"), block = true)
                }
                GmButton(t("review.footer.start"), { s.startWalk() }, Modifier.fillMaxWidth(),
                    kind = if (s.questions.isEmpty()) ButtonKind.Primary else ButtonKind.Secondary,
                    size = if (s.questions.isEmpty()) ButtonSize.Large else ButtonSize.Medium, icon = GmIcons.icon("play"), block = true)
            }
        } else {
            if (s.explore != null) {
                GmButton(null, { s.exitExplore() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("undo"), contentDescription = t("review.footer.backToGame"))
            } else {
                GmButton(null, { s.switchMode(ReviewMode.Report) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("chart"), contentDescription = t("review.footer.backToReport"))
            }
            GmButton(t("review.footer.prev"), { s.stepBack() }, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("chevron-left"), enabled = s.canStepBack)
            GmButton(t("review.footer.next"), { s.stepForward() }, Modifier.weight(1f), kind = ButtonKind.Primary, icon = GmIcons.icon("chevron-right"), enabled = s.canStepForward)
        }
    }
}
