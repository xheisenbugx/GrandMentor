package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.game.Avatar
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** `#/learn/:courseId/:lessonId` (web `pages/lesson.js`): the interactive lesson player. */
@Composable
fun LessonScreen(match: Match) {
    val courseId = match.params["courseId"].orEmpty()
    val lessonId = match.params["lessonId"].orEmpty()
    val services = LocalServices.current
    val lang = LocalI18n.current.language
    var state by remember { mutableStateOf<Load<Pair<Course, List<PreparedStep>>>>(Load.Loading) }
    var lessonMissing by remember { mutableStateOf(false) }
    LaunchedEffect(courseId, lessonId, lang) {
        state = Load.Loading
        state = try {
            val course = services.api.get<Course>("/api/courses/${encodeSeg(courseId)}")
            val lesson = course.lessons.firstOrNull { it.id == lessonId }
            if (lesson == null) {
                lessonMissing = true
                Load.NotFound
            } else {
                val raw = lesson.steps.ifEmpty { listOf(LessonStep(text = lesson.summary.ifEmpty { "" })) }
                val steps = withContext(Dispatchers.Default) { prepareSteps(raw) }
                Load.Ready(course to steps)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 404) Load.NotFound else Load.Failed(e.message)
        } catch (e: Exception) {
            Load.Failed(e.message)
        }
    }
    when (val s = state) {
        Load.Loading -> FixedPage { LoadingBlock(t("lesson.loading"), Modifier.padding(top = Space.s8)) }
        is Load.Failed -> FixedPage { Column(Modifier.verticalScroll(rememberScrollState())) { LearnErrorBlock(s.message, null) } }
        Load.NotFound -> FixedPage {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (lessonMissing) {
                    EmptyStateLink(t("lesson.notFound"), t("lesson.notFoundText"), emoji = "🔍", actionLabel = t("lesson.backToCourse"), href = "#/learn/${encodeSeg(courseId)}")
                } else {
                    EmptyStateLink(t("learn.course.notFound"), t("learn.course.notFoundText"), emoji = "🔍", actionLabel = t("learn.error.backToLearn"), href = "#/learn")
                }
            }
        }
        is Load.Ready -> {
            val (course, steps) = s.value
            val lesson = course.lessons.first { it.id == lessonId }
            LessonPlayerView(course, lesson, steps)
        }
    }
}

@Composable
private fun LessonPlayerView(course: Course, lesson: Lesson, steps: List<PreparedStep>) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val i18n by rememberUpdatedState(LocalI18n.current)
    val announcer by rememberUpdatedState(LocalAnnouncer.current)
    val player = remember(course, lesson, steps) { LessonPlayer(course, lesson, steps, services, scope, { i18n }, { announcer }) }
    DisposableEffect(player) {
        player.start()
        onDispose { player.dispose() }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val courseHref = "#/learn/${encodeSeg(course.id)}"
    BoardPanelLayout(
        modifier = Modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && lessonKey(player, e.key) }
            .focusable(),
        top = { PlayerTop(player, course, lesson, courseHref) },
        board = { side -> LessonBoard(player, side) },
        panel = { mod, wide -> LessonPanel(player, course, lesson, courseHref, mod, wide) },
        chrome = 0.dp,
    )
}

/** ← / → step, H hint, 1–9 answer (web keyboard shortcuts). */
private fun lessonKey(p: LessonPlayer, key: Key): Boolean {
    when (key) {
        Key.DirectionRight -> p.go(1)
        Key.DirectionLeft -> p.go(-1)
        Key.H -> if (!p.completed) p.showHint() else return false
        else -> {
            val n = when (key) {
                Key.One -> 1; Key.Two -> 2; Key.Three -> 3; Key.Four -> 4; Key.Five -> 5
                Key.Six -> 6; Key.Seven -> 7; Key.Eight -> 8; Key.Nine -> 9
                else -> return false
            }
            if (p.completed || p.solved) return false
            val tk = p.task ?: return false
            when (tk.kind) {
                TaskKind.Count -> tk.choices.sorted().getOrNull(n - 1)?.let { p.answerCount(it) } ?: return false
                TaskKind.Choice -> if (n - 1 < tk.options.size) p.answerChoice(n - 1) else return false
                else -> return false
            }
        }
    }
    return true
}

@Composable
private fun PlayerTop(p: LessonPlayer, course: Course, lesson: Lesson, courseHref: String) {
    val c = gm
    val nav = LocalNavigator.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 560.dp
        val wide = maxWidth >= 600.dp
        Row(Modifier.fillMaxWidth().padding(bottom = Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Box(Modifier.weight(1f)) {
                if (narrow) {
                    Text(lesson.title, fontSize = FontSize.sm, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Breadcrumbs(listOf(Crumb(t("learn.title"), "#/learn"), Crumb(course.title, courseHref), Crumb(lesson.title)))
                }
            }
            Text(
                if (p.completed) t("lesson.completed") else t("lesson.stepCount", "n" to p.cur + 1, "total" to p.steps.size),
                fontSize = FontSize.sm, color = c.textSubtle, maxLines = 1,
            )
            if (wide) {
                val label = t("lesson.progressAria")
                ProgressBar(p.progress, Modifier.width(200.dp).semantics { contentDescription = label }, height = 4.dp)
            }
            GmButton(null, { nav.go(courseHref) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("close"), contentDescription = t("lesson.closeAria"))
        }
        if (!wide) ProgressBar(p.progress, Modifier.padding(top = 44.dp), height = 3.dp)
    }
}

/** The board with the web's shake / flash ring / confetti effects. */
@Composable
private fun LessonBoard(p: LessonPlayer, side: Dp) {
    val c = gm
    val game = remember(p.curFen) { chessAt(p.curFen) }
    val legal = remember(game, p.interactiveSide) {
        val s = p.interactiveSide
        if (s == null || game == null || game.turn != s) emptyList() else game.legal
    }
    val reduced = rememberReducedMotion()
    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(p.shake) {
        if (p.shake == 0 || reduced) return@LaunchedEffect
        for (x in listOf(-8f, 7f, -5f, 3f, 0f)) shakeX.animateTo(x, tween(70))
    }
    var ring by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(p.flash) {
        val (dir, seq) = p.flash
        if (seq == 0L) return@LaunchedEffect
        ring = if (dir > 0) c.primary else c.danger
        kotlinx.coroutines.delay(if (dir > 0) 900 else 650)
        ring = null
    }
    val prefs = LocalBoardPrefs.current
    Box(
        Modifier
            .size(side)
            .offset { IntOffset(shakeX.value.dp.roundToPx(), 0) }
            .then(if (ring != null) Modifier.border(4.dp, ring!!, RoundedCornerShape(Radius.xs)) else Modifier),
    ) {
        ChessBoard(
            fen = p.curFen,
            modifier = Modifier.fillMaxSize(),
            orientation = p.orientation,
            legalMoves = legal,
            onMove = { mv -> p.handleMove(mv) },
            lastMove = p.lastMove,
            inCheck = game?.state?.check == true,
            arrows = p.arrows,
            highlights = p.highlights,
            badges = p.badges,
            onSquareClick = { sq -> p.handleSquareClick(sq) },
            prefs = if (p.blind) prefs.copy(showCoords = false) else prefs,
        )
        ConfettiBurst(p.confetti, count = p.confettiCount)
    }
}

@Composable
private fun LessonPanel(p: LessonPlayer, course: Course, lesson: Lesson, courseHref: String, modifier: Modifier, wide: Boolean) {
    val c = gm
    val cat = CATEGORIES.firstOrNull { it.key == course.category }
    Panel(modifier) {
        PanelHeader {
            Text(course.icon.ifEmpty { cat?.emoji ?: "♟️" }, fontSize = 18.sp)
            Text(lesson.title, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        val scroll = rememberScrollState()
        LaunchedEffect(p.cur) { scroll.scrollTo(0) }
        Column(
            (if (wide) Modifier.weight(1f).verticalScroll(scroll) else Modifier).padding(horizontal = Space.s4, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            if (p.completed) {
                CompleteCard(p, course, courseHref)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Avatar("🎓", size = 32)
                    MdText(p.step.text, Modifier.weight(1f))
                }
                p.task?.let { TaskBox(p, it) }
                p.feedback?.let { FeedbackView(it) }
                val legal = remember(p.curFen, p.interactiveSide) {
                    val s = p.interactiveSide
                    val g = chessAt(p.curFen)
                    if (s == null || g == null || g.turn != s) emptyList() else g.legal
                }
                MoveInput(legal, { mv -> p.handleMove(mv) }, enabled = legal.isNotEmpty())
            }
        }
        if (!p.completed) {
            HorizontalDivider(color = c.divider, thickness = 1.dp)
            NavFooter(p)
        }
    }
}

@Composable
private fun NavFooter(p: LessonPlayer) {
    Row(Modifier.fillMaxWidth().padding(Space.s3), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        GmButton(t("lesson.back"), { p.go(-1) }, Modifier.weight(1f), icon = GmIcons.icon("chevron-left"), enabled = p.cur > 0)
        if (p.hasHint) GmButton(t("lesson.hint"), { p.showHint() }, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("hint"), enabled = !p.busy)
        if (p.task != null && p.solved) GmButton(t("lesson.retry"), { p.retry() }, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("refresh"))
        val needsSolve = !p.canGoNext
        val label = if (p.isLast) t("lesson.finish") else t("lesson.next")
        val next = t("lesson.solveToContinue")
        GmButton(
            label, { p.go(1) },
            Modifier.weight(1f).then(if (needsSolve) Modifier.semantics { contentDescription = "$label. $next" } else Modifier),
            kind = ButtonKind.Primary,
            icon = GmIcons.icon(if (p.isLast) "check" else "chevron-right"),
            enabled = !needsSolve,
        )
    }
}

@Composable
private fun FeedbackView(fb: Feedback) {
    val c = gm
    FeedbackBox(fb.kind, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        for (part in fb.parts) {
            when (part) {
                is FbPart.Rich -> MdText(part.text, fontWeight = FontWeight.Medium)
                is FbPart.Muted -> MdText(part.text, color = c.textMuted, fontSize = FontSize.sm)
                is FbPart.Spinner -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Spinner(14.dp, c.accent, c.accentSoft)
                    Text(part.text, color = c.text, fontWeight = FontWeight.Medium)
                }
                is FbPart.Material -> MaterialTable(part.fen)
                is FbPart.Summary -> Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surface).padding(horizontal = Space.s3, vertical = Space.s2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s2),
                ) {
                    Icon(GmIcons.icon("trophy"), null, tint = c.gold, modifier = Modifier.size(18.dp))
                    Column {
                        Text(t("lesson.guess.final", "score" to part.score, "max" to part.max), fontWeight = FontWeight.Bold, color = c.text)
                        Text(t("lesson.guess.verdict.${part.verdict}"), fontSize = FontSize.sm, color = c.textMuted)
                    }
                }
            }
        }
    }
}

/** Per-side material breakdown shown after a correct `count` answer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialTable(fen: String) {
    val c = gm
    val (w, b) = remember(fen) { materialOf(fen) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((white, side) in listOf(true to w, false to b)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(c.surface).padding(horizontal = Space.s2, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                TurnSquare(white)
                Text(t(if (white) "lesson.count.whiteSide" else "lesson.count.blackSide"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.width(56.dp))
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (pc in PIECE_ORDER) {
                        val n = side.counts[pc] ?: 0
                        if (n <= 0) continue
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PieceImage((if (white) "w" else "b") + pc.uppercaseChar(), 22.dp)
                            Text("×$n", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted)
                        }
                    }
                }
                Text(t("lesson.count.points", "count" to side.total), fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.text)
            }
        }
    }
}

/** `.lrn-task`: label row, prompt and the kind's controls. */
@Composable
private fun TaskBox(p: LessonPlayer, task: Task) {
    val c = gm
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface2)
            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
            .padding(horizontal = Space.s4, vertical = Space.s3),
    ) {
        TaskLabel(p, task)
        when (task.kind) {
            TaskKind.Moves -> MdText(task.prompt.ifEmpty { t("lesson.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
            TaskKind.Guess -> GuessTask(p, task)
            TaskKind.Count -> CountTask(p, task)
            TaskKind.Hanging -> HangingTask(p, task)
            TaskKind.Choice -> ChoiceTask(p, task)
            TaskKind.Square -> SquareTask(p, task)
        }
    }
}

@Composable
private fun TaskLabel(p: LessonPlayer, task: Task) {
    val c = gm
    Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        Icon(GmIcons.icon(task.kind.icon), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
        val label = if (task.kind == TaskKind.Moves) t("lesson.yourTurn") else t("lesson.kinds.${task.kind.key}")
        Text(label.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = c.textSubtle)
        if (task.kind == TaskKind.Moves || task.kind == TaskKind.Guess) {
            val white = sideToMoveName(p.step.fen) == "white"
            TurnSquare(white)
            Text(t(if (white) "lesson.whiteToMove" else "lesson.blackToMove").uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = c.textSubtle)
        }
        if (task.kind == TaskKind.Square && task.blind) {
            Spacer(Modifier.weight(1f))
            Pill(t("lesson.square.blind"), icon = GmIcons.icon("eye-off"))
        }
    }
}

@Composable
private fun GuessTask(p: LessonPlayer, task: Task) {
    val c = gm
    if (!task.game.isNullOrEmpty()) {
        Row(Modifier.padding(bottom = Space.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(GmIcons.icon("book"), null, tint = c.gold, modifier = Modifier.size(14.dp))
            Text(task.game, fontSize = FontSize.sm, color = c.textMuted, fontStyle = FontStyle.Italic)
        }
    }
    MdText(task.prompt.ifEmpty { t("lesson.guess.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically) {
        Text(t("lesson.guess.progress", "n" to minOf(p.guessN + 1, p.guessTotal), "total" to p.guessTotal), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.weight(1f))
        Row(
            Modifier.clip(CircleShape).background(c.surface3).padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(GmIcons.icon("star"), null, tint = c.gold, modifier = Modifier.size(14.dp))
            Text(t("lesson.guess.score", "score" to p.guessScore, "max" to p.guessMax), fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.text)
        }
    }
    if (p.guessLog.isNotEmpty()) {
        val label = t("lesson.guess.logAria")
        Column(Modifier.padding(top = Space.s2).heightIn(max = 210.dp).verticalScroll(rememberScrollState(Int.MAX_VALUE)).semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (row in p.guessLog) GuessLogRow(row)
        }
    }
}

@Composable
private fun GuessLogRow(row: GuessRow) {
    val c = gm
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(c.surface).padding(horizontal = Space.s2, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) {
            Text("${row.no}", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted)
        }
        Text(row.san, fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.sm)
        Box(Modifier.weight(1f)) {
            if (row.exact) {
                Icon(GmIcons.icon("check"), null, tint = c.primaryText, modifier = Modifier.size(14.dp))
            } else {
                Text(t("lesson.guess.you", "san" to row.you.orEmpty()), fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val (bg, fg) = when {
            row.exact -> c.primarySoft to c.primaryText
            row.pts > 0 -> c.accentSoft to c.accentText
            else -> c.surface3 to c.textSubtle
        }
        Text(
            t("lesson.guess.points", "count" to row.pts),
            fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = fg,
            modifier = Modifier.clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun CountTask(p: LessonPlayer, task: Task) {
    MdText(task.prompt.ifEmpty { t("lesson.count.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
    val answers = remember(task) { task.choices.sorted() }
    val i18n = LocalI18n.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = Space.s3)) {
        val cols = gridColumns(maxWidth, 104.dp, Space.s2).coerceAtMost(answers.size.coerceAtLeast(1))
        val label = t("lesson.count.aria")
        Column(Modifier.semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            answers.withIndex().toList().chunked(cols).forEach { row ->
                GridRow(row, cols, Space.s2) { (i, n) ->
                    val text = when {
                        n > 0 -> i18n.t("lesson.count.white", "n" to n)
                        n < 0 -> i18n.t("lesson.count.black", "n" to -n)
                        else -> i18n.t("lesson.count.equal")
                    }
                    AnswerButton(
                        text, "${i + 1}",
                        state = when { p.correctAnswer == n -> AnswerState.Right; n in p.answered -> AnswerState.Wrong; else -> AnswerState.Idle },
                        enabled = !p.solved && n !in p.answered,
                    ) { p.answerCount(n) }
                }
            }
        }
    }
}

enum class AnswerState { Idle, Right, Wrong }

/** `.lrn-answer` / `.drl-answer`: a secondary button that turns green / red (struck through). */
@Composable
fun AnswerButton(text: String, key: String?, state: AnswerState, enabled: Boolean, modifier: Modifier = Modifier, mono: Boolean = false, onClick: () -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    val (bg, border) = when (state) {
        AnswerState.Right -> c.primarySoft to c.primary
        AnswerState.Wrong -> c.dangerSoft to c.danger
        AnswerState.Idle -> c.surface3 to Color.Transparent
    }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .then(if (enabled) Modifier.pointerInput(onClick) { detectTapGestures(onTap = { onClick() }) } else Modifier)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) onClick { onClick(); true }
            }
            .padding(horizontal = Space.s3, vertical = Space.s2),
        contentAlignment = Alignment.Center,
    ) {
        if (key != null) Text(key, fontSize = 10.sp, color = c.textSubtle, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopStart).offset(y = (-4).dp))
        Text(
            text,
            fontWeight = FontWeight.Bold,
            color = if (state == AnswerState.Wrong) c.textMuted else c.text,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontSize = FontSize.md,
            textDecoration = if (state == AnswerState.Wrong) TextDecoration.LineThrough else null,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HangingTask(p: LessonPlayer, task: Task) {
    val c = gm
    MdText(task.prompt.ifEmpty { t("lesson.hanging.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically) {
        Text(t("lesson.hanging.selected", "count" to p.selected.size), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.weight(1f))
        GmButton(t("lesson.hanging.check"), { p.checkHanging() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("check"), enabled = p.selected.isNotEmpty() && !p.solved && !p.busy)
    }
}

@Composable
private fun ChoiceTask(p: LessonPlayer, task: Task) {
    val c = gm
    MdText(task.prompt.ifEmpty { t("lesson.choice.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
    val label = t("lesson.choice.aria")
    Column(Modifier.padding(top = Space.s3).semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        task.options.forEachIndexed { i, opt ->
            val state = when { p.correctAnswer == i -> AnswerState.Right; i in p.answered -> AnswerState.Wrong; else -> AnswerState.Idle }
            val enabled = !p.solved && i !in p.answered
            val shape = RoundedCornerShape(Radius.md)
            val border = when (state) { AnswerState.Right -> c.primary; AnswerState.Wrong -> c.danger; else -> if (p.preview == i) c.borderStrong else c.border }
            val bg = when (state) { AnswerState.Right -> c.primarySoft; AnswerState.Wrong -> c.dangerSoft; else -> c.surface }
            val optLabel = Md.plain(opt.text)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(bg)
                    .border(2.dp, border, shape)
                    .then(
                        if (enabled) {
                            Modifier.pointerInput(i, task) {
                                detectTapGestures(
                                    onPress = {
                                        p.previewOption(i)
                                        tryAwaitRelease()
                                        p.previewOption(-1)
                                    },
                                    onTap = { p.answerChoice(i) },
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "${'A' + i}. $optLabel"
                        if (enabled) onClick { p.answerChoice(i); true }
                    }
                    .padding(horizontal = Space.s3, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(arrowColor(OPTION_COLORS[i % OPTION_COLORS.size]).copy(alpha = 1f)), contentAlignment = Alignment.Center) {
                    Text("${'A' + i}", fontWeight = FontWeight.Black, fontSize = FontSize.sm, color = Color.White)
                }
                MdText(opt.text, Modifier.weight(1f), color = if (state == AnswerState.Wrong) c.textMuted else c.text)
            }
        }
    }
    Text(t("android.learn.choiceTip"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = Space.s2))
}

@Composable
private fun SquareTask(p: LessonPlayer, task: Task) {
    val c = gm
    MdText(task.prompt.ifEmpty { t("lesson.square.defaultPrompt") }, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            val done = p.squareDone
            if (done != null) {
                Icon(GmIcons.icon("check-circle"), null, tint = c.primaryText, modifier = Modifier.size(18.dp))
                Text(done, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
            } else {
                Text(t("lesson.square.find"), color = c.textMuted, fontWeight = FontWeight.SemiBold)
                Text(task.squares.getOrNull(p.idx).orEmpty(), fontSize = FontSize.x3l, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = c.text)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            task.squares.indices.forEach { i ->
                val (col, s) = when {
                    i < p.idx -> c.primary to 10.dp
                    i == p.idx -> c.gold to 12.dp
                    else -> c.surface3 to 10.dp
                }
                Box(Modifier.size(s).clip(CircleShape).background(col).align(Alignment.CenterVertically))
            }
        }
    }
}

@Composable
private fun CompleteCard(p: LessonPlayer, course: Course, courseHref: String) {
    val c = gm
    val nav = LocalNavigator.current
    val next = p.nextLesson
    Column(Modifier.fillMaxWidth().padding(vertical = Space.s5, horizontal = Space.s3), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        val gold = p.finishMax > 0 && p.finishScore.toDouble() / p.finishMax >= 0.85
        Box(Modifier.size(84.dp).clip(CircleShape).background(if (gold) c.gold else c.primaryFill), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon(if (p.finishMax > 0) "trophy" else "check"), null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Text(t("lesson.complete"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center)
        if (p.finishMax > 0) {
            Row(
                Modifier.clip(CircleShape).background(c.surface2).padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(GmIcons.icon("star"), null, tint = c.gold, modifier = Modifier.size(16.dp))
                Text(t("lesson.guess.lessonScore", "score" to p.finishScore, "max" to p.finishMax), fontWeight = FontWeight.Bold, color = c.text)
            }
        }
        Text(
            if (next != null) t("lesson.upNext", "title" to next.title) else t("lesson.finishedCourse", "course" to course.title),
            color = c.text, textAlign = TextAlign.Center,
        )
        Text(
            when (p.saveState) {
                SaveState.Saving -> t("lesson.saving")
                SaveState.Saved -> t("lesson.saved")
                SaveState.Failed -> t("lesson.saveFailed")
            },
            fontSize = FontSize.sm,
            color = if (p.saveState == SaveState.Failed) c.dangerText else c.textSubtle,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            if (next != null) {
                GmButton(t("lesson.nextLesson"), { nav.replace("#/learn/${encodeSeg(course.id)}/${encodeSeg(next.id)}") }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("chevron-right"), block = true)
                GmButton(t("lesson.backToCourse"), { nav.go(courseHref) }, icon = GmIcons.icon("list"), block = true)
            } else {
                GmButton(t("lesson.backToCourse"), { nav.go(courseHref) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("trophy"), block = true)
                GmButton(t("lesson.moreCourses"), { nav.go("#/learn") }, icon = GmIcons.icon("learn"), block = true)
            }
            GmButton(t("lesson.replay"), { p.replay() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("refresh"), block = true)
        }
    }
}
