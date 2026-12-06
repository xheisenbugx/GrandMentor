package io.github.xheisenbugx.grandmentor.ui.endgames

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.StartOffset
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.openings.Badge
import io.github.xheisenbugx.grandmentor.ui.openings.BoardFx
import io.github.xheisenbugx.grandmentor.ui.openings.BoardLayout
import io.github.xheisenbugx.grandmentor.ui.openings.Breadcrumbs
import io.github.xheisenbugx.grandmentor.ui.openings.Chip
import io.github.xheisenbugx.grandmentor.ui.openings.CompleteCard
import io.github.xheisenbugx.grandmentor.ui.openings.Dots
import io.github.xheisenbugx.grandmentor.ui.openings.EmptyState
import io.github.xheisenbugx.grandmentor.ui.openings.ErrorBlock
import io.github.xheisenbugx.grandmentor.ui.openings.Feedback
import io.github.xheisenbugx.grandmentor.ui.openings.FeedbackBox
import io.github.xheisenbugx.grandmentor.ui.openings.FxBox
import io.github.xheisenbugx.grandmentor.ui.openings.IconAction
import io.github.xheisenbugx.grandmentor.ui.openings.LevelPill
import io.github.xheisenbugx.grandmentor.ui.openings.LoadingBlock
import io.github.xheisenbugx.grandmentor.ui.openings.MiniBoard
import io.github.xheisenbugx.grandmentor.ui.openings.Panel
import io.github.xheisenbugx.grandmentor.ui.openings.ProgressBar
import io.github.xheisenbugx.grandmentor.ui.openings.SkeletonGrid
import io.github.xheisenbugx.grandmentor.ui.openings.htmlLite
import io.github.xheisenbugx.grandmentor.ui.openings.isWideWindow
import io.github.xheisenbugx.grandmentor.ui.openings.learnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.mdLite
import io.github.xheisenbugx.grandmentor.ui.openings.rememberPieceImages
import io.github.xheisenbugx.grandmentor.ui.openings.sanFormatter
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException

/** `#/endgames` and `#/endgames/:id` (web `pages/endgames.js`). */
@Composable
fun EndgamesScreen(match: Match) {
    val id = match.params["id"]
    if (id.isNullOrEmpty()) EndgamesList() else EndgameDrillScreen(id)
}

private sealed interface EgState {
    data object Loading : EgState
    data class Ready(val drills: List<EndgameDrill>, val prog: ProgressMap) : EgState
    data class Failed(val message: String?) : EgState
}

/** `/api/endgames` + `/api/training` (progress is best effort). */
@Composable
private fun rememberEndgames(): EgState {
    val deps = learnDeps()
    var state by remember { mutableStateOf<EgState>(EgState.Loading) }
    LaunchedEffect(Unit) {
        state = try {
            kotlinx.coroutines.coroutineScope {
                val raw = async { EndgamesApi.drills(deps.api) }
                val prog = async {
                    try { EndgamesApi.progress(deps.api) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                }
                EgState.Ready(validDrills(raw.await(), deps.rules), progressMap(prog.await()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EgState.Failed(e.message)
        }
    }
    return state
}

fun categoryLabel(i18n: I18n, c: String) = if (isKnownCategory(c)) i18n.t("endgames.categories.$c.label") else c

// =============================================================================================
// List
// =============================================================================================

@Composable
private fun EndgamesList() {
    val nav = LocalNavigator.current
    val header: @Composable () -> Unit = {
        PageHeader(t("endgames.listTitle"), t("endgames.subtitle"), GmIcons.icon("endgames"), Modifier.padding(bottom = 0.dp))
    }
    when (val s = rememberEndgames()) {
        EgState.Loading -> ScrollPage {
            header()
            Spacer(Modifier.height(Space.s6))
            SkeletonGrid(6, if (isWideWindow()) 200.dp else 150.dp, 260.dp)
        }
        is EgState.Failed -> ScrollPage { ErrorBlock(s.message, onBack = { nav.go("#/learn") }) }
        is EgState.Ready -> if (s.drills.isEmpty()) {
            ScrollPage {
                header()
                EmptyState(t("endgames.noDrills.title"), t("endgames.noDrills.text"), emoji = "🏁")
            }
        } else {
            DrillGrid(s.drills, s.prog, header)
        }
    }
}

@Composable
private fun DrillGrid(drills: List<EndgameDrill>, prog: ProgressMap, header: @Composable () -> Unit) {
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val map = prog.map
    val cats = remember(drills) { drills.map { it.category }.distinct().sortedBy { categoryRank(it) } }
    var active by rememberSaveable { mutableStateOf("all") }
    val density = LocalDensity.current
    val images = rememberPieceImages(with(density) { 30.dp.roundToPx() })
    val open = { d: EndgameDrill -> nav.go("#/endgames/" + encodeUriComponent(d.id)) }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val pad = pagePad(maxWidth)
        val wide = isWideWindow()
        val gap = if (wide) Space.s4 else Space.s3
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        val narrow = maxWidth < 640.dp
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 200.dp else 150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = pad, end = pad, top = pad, bottom = pad + Space.s6),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            item(key = "header", span = full) { header() }
            if (!prog.ok) item(key = "offline", span = full) { OfflineNote() }
            item(key = "hero", span = full) { Hero(drills, map, open) }
            item(key = "chips", span = full) {
                Row(Modifier.fillMaxWidth().padding(top = Space.s3).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Chip(t("endgames.all"), active == "all") { active = "all" }
                    for (c in cats) Chip("${categoryEmoji(c)} ${categoryLabel(i18n, c)}", active == c) { active = c }
                }
            }
            for (c in cats.filter { active == "all" || it == active }) {
                val list = drills.filter { it.category == c }
                val done = list.count { map[it.id]?.mastered == true }
                item(key = "sec-$c", span = full) { GroupHead(c, done, list.size, narrow) }
                items(list, key = { "d-" + it.id }) { d -> DrillCard(d, map[d.id], prog.need, images) { open(d) } }
            }
        }
    }
}

@Composable
private fun OfflineNote() {
    val c = gm
    Text(
        t("endgames.progressOffline"),
        fontSize = FontSize.sm,
        color = c.text,
        modifier = Modifier.fillMaxWidth().padding(top = Space.s4).clip(RoundedCornerShape(Radius.md)).background(c.warningSoft)
            .padding(horizontal = Space.s4, vertical = Space.s3).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** `.lrn-hero`: next drill (or "all mastered") with overall progress. */
@Composable
private fun Hero(drills: List<EndgameDrill>, map: Map<String, DrillProgress>, open: (EndgameDrill) -> Unit) {
    val c = gm
    val wide = isWideWindow()
    val done = drills.count { map[it.id]?.mastered == true }
    val pct = done.toFloat() / drills.size
    val next = nextDrill(drills, map)
    val shape = RoundedCornerShape(Radius.xl)
    val content: @Composable RowScope.() -> Unit = {
        Box(
            Modifier.size(if (wide) 72.dp else 56.dp).clip(RoundedCornerShape(Radius.lg)).background(c.surface2),
            contentAlignment = Alignment.Center,
        ) { Text(if (next != null) "🏁" else "🏆", fontSize = if (wide) 36.sp else 28.sp) }
        Column(Modifier.weight(1f)) {
            Text(
                (if (next != null) (if ((map[next.id]?.attempts ?: 0) > 0) t("endgames.keepPractising") else t("endgames.nextDrill")) else t("endgames.allMastered")).uppercase(),
                fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = c.primaryText,
            )
            Text(next?.title ?: t("endgames.masteredAll"), fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            Text(t("endgames.masteredCount", "done" to done, "total" to drills.size), color = c.textMuted, fontSize = FontSize.md)
            ProgressBar(pct, Modifier.padding(top = Space.s3).widthIn(max = 420.dp), height = 6.dp)
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = Space.s4).clip(shape)
            .background(Brush.linearGradient(listOf(c.primarySoft, c.surface, c.surface)))
            .border(1.dp, c.divider, shape)
            .padding(horizontal = if (wide) Space.s6 else Space.s4, vertical = if (wide) Space.s5 else Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) Space.s5 else Space.s4)) {
            content()
            if (wide && next != null) GmButton(t("endgames.startDrill"), { open(next) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"))
        }
        if (!wide && next != null) GmButton(t("endgames.startDrill"), { open(next) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"), block = true)
    }
}

@Composable
private fun GroupHead(cat: String, done: Int, total: Int, narrow: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    val blurb = if (isKnownCategory(cat)) t("endgames.categories.$cat.blurb") else ""
    val progress: @Composable (Modifier) -> Unit = { m ->
        Column(m, horizontalAlignment = if (narrow) Alignment.Start else Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("endgames.groupMastered", "done" to done, "total" to total), fontSize = FontSize.sm, color = c.textMuted)
            ProgressBar(done.toFloat() / total, Modifier.fillMaxWidth())
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = Space.s6, bottom = Space.s1), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Text(categoryEmoji(cat), fontSize = 22.sp)
            Column(Modifier.weight(1f)) {
                Text(categoryLabel(i18n, cat), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
                if (blurb.isNotEmpty()) Text(blurb, fontSize = FontSize.sm, color = c.textMuted)
            }
            if (!narrow) progress(Modifier.width(160.dp))
        }
        if (narrow) progress(Modifier.fillMaxWidth())
    }
}

/** Progress dots ●●○ towards mastery (gold when mastered). */
@Composable
fun MasteryDots(p: DrillProgress?, need: Int) {
    val c = gm
    val streak = minOf(need, p?.streak ?: 0)
    val mastered = p?.mastered == true
    Dots(
        if (mastered) need else streak,
        need,
        if (mastered) c.gold else c.primary,
        size = 10.dp,
        gap = 4.dp,
        description = if (mastered) t("endgames.masteredAria") else t("endgames.dotsAria", "count" to streak, "need" to need),
    )
}

@Composable
private fun MasteredBadge() {
    val c = gm
    Badge(t("endgames.mastered"), c.gold.copy(alpha = 0.16f), c.gold, Modifier.border(1.dp, c.gold.copy(alpha = 0.45f), CircleShape), GmIcons.icon("medal"))
}

@Composable
fun GoalBadge(draw: Boolean) {
    val c = gm
    Text(
        (if (draw) t("endgames.goal.draw") else t("endgames.goal.win")).uppercase(),
        fontSize = FontSize.xs,
        fontWeight = FontWeight.Black,
        letterSpacing = 0.7.sp,
        color = if (draw) c.accentText else c.primaryText,
        modifier = Modifier.clip(CircleShape).background(if (draw) c.accentSoft else c.primarySoft).padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrillCard(d: EndgameDrill, p: DrillProgress?, need: Int, images: Map<String, ImageBitmap>, onClick: () -> Unit) {
    val c = gm
    val mastered = p?.mastered == true
    val attempts = p?.attempts ?: 0
    GmCard(
        Modifier.fillMaxWidth().then(if (mastered) Modifier.border(1.dp, c.gold.copy(alpha = 0.45f), RoundedCornerShape(Radius.lg)) else Modifier),
        padding = PaddingValues(Space.s3),
        onClick = onClick,
    ) {
        val masteredDesc = t("endgames.masteredAria")
        Box {
            MiniBoard(d.fen, sideToMove(d.fen), images)
            if (mastered) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(c.gold).semantics { contentDescription = masteredDesc },
                    contentAlignment = Alignment.Center,
                ) { Icon(GmIcons.icon("medal"), null, tint = c.textInverse, modifier = Modifier.size(16.dp)) }
            }
        }
        Spacer(Modifier.height(Space.s3))
        // Fixed line counts keep cards of a grid row the same height (the web grid stretches them).
        Text(d.title, fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.md, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(mdLite(d.description), color = c.textMuted, fontSize = FontSize.sm, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Space.s2))
        Spacer(Modifier.height(Space.s3))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            GoalBadge(d.isDraw)
            LevelPill(d.level)
        }
        Spacer(Modifier.height(Space.s3))
        HorizontalDivider(color = c.divider)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = Space.s2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(Space.s1),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            MasteryDots(p, need)
            Text(if (attempts > 0) t("endgames.attempts", "count" to attempts) else t("endgames.notTried"), fontSize = FontSize.xs, color = c.textSubtle)
        }
    }
}

// =============================================================================================
// Drill
// =============================================================================================

@Composable
private fun EndgameDrillScreen(id: String) {
    val nav = LocalNavigator.current
    when (val s = rememberEndgames()) {
        EgState.Loading -> ScrollPage { LoadingBlock(t("endgames.loading")) }
        is EgState.Failed -> ScrollPage { ErrorBlock(s.message, onBack = { nav.go("#/learn") }) }
        is EgState.Ready -> {
            val i = s.drills.indexOfFirst { it.id == id }
            if (i < 0) {
                ScrollPage {
                    EmptyState(t("endgames.notFound.title"), t("endgames.notFound.text"), emoji = "🔍") {
                        GmButton(t("endgames.allDrills"), { nav.go("#/endgames") })
                    }
                }
            } else {
                DrillPage(s.drills[i], s.drills.getOrNull(i + 1), s.prog)
            }
        }
    }
}

@Composable
private fun DrillPage(drill: EndgameDrill, next: EndgameDrill?, prog: ProgressMap) {
    val deps = learnDeps()
    val scope = rememberCoroutineScope()
    val announcer = LocalAnnouncer.current
    val fx = remember { BoardFx() }
    val model = remember(drill.id) {
        EndgameDrillModel(drill, next, prog.map[drill.id], prog.need, deps, scope, fx) { mv, side, mine -> announcer?.announceMove(mv, side, mine) }
    }
    LaunchedEffect(model) { model.start() }
    DisposableEffect(model) { onDispose { model.dispose() } }
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val game = model.game
    BoardLayout(
        chrome = 120.dp,
        panelWidth = 420.dp,
        above = { PlayerBar(engine = true, model) },
        below = { PlayerBar(engine = false, model) },
        board = { mod ->
            FxBox(fx, mod) {
                ChessBoard(
                    fen = model.boardFen,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = model.orientation,
                    legalMoves = if (model.myTurn) game?.legal.orEmpty() else emptyList(),
                    onMove = { mv -> model.onUserMove(mv) },
                    lastMove = model.lastMove,
                    inCheck = model.phase == DrillPhase.Practice && game?.state?.check == true,
                    arrows = model.arrows,
                    highlights = model.highlights,
                    sounds = model.phase == DrillPhase.Practice,
                )
            }
        },
    ) {
        Breadcrumbs(
            listOf(
                t("endgames.title") to { nav.go("#/endgames") },
                categoryLabel(i18n, drill.category) to null,
                drill.title to null,
            ),
        )
        DrillPanel(model)
        MoveInput(
            legal = game?.legal.orEmpty(),
            onMove = { mv -> model.onUserMove(mv) },
            blocked = { if (!model.myTurn) i18n.t("a11y.moveInput.notYourTurn") else null },
        )
    }
}

/** `.player-bar`: avatar, name, colour; the engine's bar shows thinking dots. */
@Composable
private fun PlayerBar(engine: Boolean, model: EndgameDrillModel) {
    val c = gm
    val side = if (engine) model.engine else model.user
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) {
            Text(if (engine) "🤖" else "🙂", fontSize = 18.sp)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (engine) t("endgames.engine") else t("endgames.you"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, maxLines = 1)
                if (engine) Text(" " + t("endgames.fullStrength"), color = c.textSubtle, fontSize = FontSize.sm, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (side == Side.White) t("endgames.white") else t("endgames.black"), color = c.textSubtle, fontSize = FontSize.xs)
        }
        if (engine && model.busy) ThinkingDots()
    }
}

@Composable
private fun ThinkingDots() {
    val c = gm
    val desc = t("endgames.thinkingAria")
    val tr = rememberInfiniteTransition(label = "thinking")
    Row(Modifier.semantics { contentDescription = desc }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { i ->
            val a by tr.animateFloat(0.3f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse, StartOffset(i * 150)), label = "dot$i")
            Box(Modifier.size(6.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(c.textSubtle))
        }
    }
}

@Composable
private fun DrillPanel(model: EndgameDrillModel) {
    val drill = model.drill
    val lesson = model.phase == DrillPhase.Lesson
    val last = model.lessonIdx == model.lessonSteps.size - 1
    Panel(
        header = {
            Text(categoryEmoji(drill.category).takeIf { isKnownCategory(drill.category) } ?: "🏁", fontSize = FontSize.lg)
            Text(drill.title, fontWeight = FontWeight.Bold, color = gm.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
            LevelPill(drill.level)
        },
        footer = if (lesson) {
            {
                GmButton(t("endgames.lesson.back"), { model.showLesson(model.lessonIdx - 1) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-left"), enabled = model.lessonIdx > 0)
                Spacer(Modifier.weight(1f))
                if (!last) GmButton(t("endgames.lesson.skip"), { model.startPractice(true) }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                if (last) {
                    GmButton(t("endgames.lesson.start"), { model.startPractice(true) }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
                } else {
                    GmButton(t("endgames.lesson.next"), { model.showLesson(model.lessonIdx + 1) }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"))
                }
            }
        } else {
            {
                GmButton(t("endgames.hint"), { model.showHint() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("hint"), enabled = model.hintEnabled && !model.hintLoading)
                IconAction("undo", t("endgames.undo"), model.undoEnabled) { model.undo() }
                IconAction("refresh", t("endgames.reset"), model.resetEnabled) { model.newAttempt(false) }
                Spacer(Modifier.weight(1f))
                if (model.lessonSteps.isNotEmpty()) IconAction("book", t("endgames.lesson.review")) { model.showLesson(0) }
                IconAction("flip", t("endgames.flip")) { model.flip() }
            }
        },
    ) {
        Banner(model)
        if (lesson) LessonBody(model) else PracticeBody(model)
    }
}

@Composable
private fun Banner(model: EndgameDrillModel) {
    val c = gm
    val draw = model.goalDraw
    val title = t("endgames.banner.${if (model.user == Side.White) "white" else "black"}${if (draw) "Draw" else "Win"}")
    val edge = if (draw) c.accent.copy(alpha = 0.4f) else c.primary.copy(alpha = 0.4f)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(if (draw) c.accentSoft else c.primarySoft)
            .border(1.dp, edge, RoundedCornerShape(Radius.md)).padding(horizontal = Space.s4, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        GoalBadge(draw)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Black, fontSize = FontSize.lg, color = c.text)
            Text(t("endgames.successKind.${model.success.kind}", "count" to model.success.moves), color = c.textMuted, fontSize = FontSize.sm)
        }
    }
}

@Composable
private fun PhaseRow(kicker: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Text(kicker.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = gm.primaryText)
        content()
    }
}

@Composable
private fun MasteryRow(model: EndgameDrillModel) {
    val c = gm
    val p = model.progress
    Row(Modifier.padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        MasteryDots(p, model.need)
        if (p?.mastered == true) MasteredBadge()
        else Text(if ((p?.attempts ?: 0) > 0) t("endgames.attempts", "count" to p!!.attempts) else t("endgames.notTried"), fontSize = FontSize.xs, color = c.textSubtle)
    }
}

@Composable
private fun ColumnScope.LessonBody(model: EndgameDrillModel) {
    val c = gm
    val steps = model.lessonSteps
    val step = steps.getOrNull(model.lessonIdx) ?: return
    PhaseRow(t("endgames.lesson.kicker")) {
        Text(t("endgames.lesson.step", "n" to model.lessonIdx + 1, "total" to steps.size), fontSize = FontSize.xs, color = c.textSubtle)
    }
    Row(Modifier.fillMaxWidth().padding(top = Space.s2, bottom = Space.s4), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.indices.forEach { k ->
            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (k <= model.lessonIdx) c.primary else c.surface3))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) { Text("🎓", fontSize = 16.sp) }
        Text(mdLite(step.text.orEmpty()), color = c.text, fontSize = FontSize.md, lineHeight = 22.sp, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (model.lessonIdx == 0 && model.drill.description.isNotBlank()) {
        Text(mdLite(model.drill.description), color = c.textMuted, fontSize = FontSize.sm, modifier = Modifier.padding(top = Space.s3))
    }
    MasteryRow(model)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.PracticeBody(model: EndgameDrillModel) {
    val c = gm
    val nav = LocalNavigator.current
    val fmt = sanFormatter()
    PhaseRow(t("endgames.practice.kicker")) {
        if (model.fens.size > 1) Text(t("endgames.practice.position", "n" to model.variantIdx + 1, "total" to model.fens.size), fontSize = FontSize.xs, color = c.textSubtle)
        Spacer(Modifier.weight(1f))
        val (key, n) = model.counter
        Text(t(key, "count" to n, "total" to model.success.moves), fontSize = FontSize.xs, color = c.textSubtle)
    }
    MasteryRow(model)
    Column(Modifier.padding(top = Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        model.feedback?.let { EgFeedback(model, it) }
        model.result?.let { ResultCard(model, it) }
        if (model.technique.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                BlockTitle("hint", t("endgames.technique"))
                model.technique.forEachIndexed { i, s ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted)
                        }
                        Text(mdLite(s), fontSize = FontSize.sm, color = c.text, modifier = Modifier.weight(1f).padding(top = 2.dp))
                    }
                }
            }
        }
        BlockTitle("list", t("endgames.moves"))
        val tokens = moveListTokens(model.startFen, model.sans, fmt)
        val movesDesc = t("endgames.movesAria")
        FlowRow(
            Modifier.fillMaxWidth().heightIn(min = 22.dp).semantics { contentDescription = movesDesc },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (tokens.isEmpty()) Text(t("endgames.goodLuck"), fontSize = FontSize.sm, color = c.textSubtle)
            tokens.forEachIndexed { i, (text, isNo) ->
                Text(
                    text,
                    fontSize = FontSize.sm,
                    fontWeight = if (isNo) FontWeight.Normal else FontWeight.SemiBold,
                    color = when {
                        isNo -> c.textSubtle
                        i == tokens.lastIndex -> c.primaryText
                        else -> c.text
                    },
                )
            }
        }
        if (model.result == null) {
            FlowRow(Modifier.padding(top = Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                GmButton(t("endgames.playBot"), { nav.go(playHref(model.startFen, model.user)) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("robot"))
            }
        }
    }
}

@Composable
private fun BlockTitle(icon: String, text: String) {
    val c = gm
    Row(Modifier.padding(top = Space.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(GmIcons.icon(icon), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
        Text(text.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = c.textSubtle)
    }
}

private fun renderEgParam(i18n: I18n, v: Any?, fmt: (String) -> String): Any? = when (v) {
    is SanParam -> fmt(v.san)
    is ErrorParam -> v.key?.let { i18n.t(it) } ?: v.raw?.takeIf { it.isNotBlank() } ?: i18n.t("endgames.unknownError")
    else -> v
}

/** Reason sentences joined by a space. */
fun reasonText(i18n: I18n, r: Reason): String = r.parts.joinToString(" ") { (k, p) -> i18n.t(k, p) }

@Composable
private fun EgFeedback(model: EndgameDrillModel, m: EgMsg) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    val main: AnnotatedString = when {
        m.md != null -> mdLite(m.md)
        m.key != null -> htmlLite(i18n.t(m.key, m.params.mapValues { (_, v) -> renderEgParam(i18n, v, fmt) }))
        else -> AnnotatedString("")
    }
    val text = if (m.subtleKey == null) main else buildAnnotatedString {
        append(main)
        append(" ")
        withStyle(SpanStyle(color = c.textSubtle)) { append(i18n.t(m.subtleKey)) }
    }
    FeedbackBox(Feedback(m.kind, text, m.seq)) {
        if (m.retry) GmButton(t("endgames.retry"), { model.retryEngine() }, size = ButtonSize.Small)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ResultCard(model: EndgameDrillModel, r: DrillResult) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val reason = reasonText(i18n, r.reason)
    val title = when {
        r.justMastered -> t("endgames.justMastered")
        r.won -> t("endgames.complete")
        else -> t("endgames.notQuite")
    }
    // Web: resultBox.scrollIntoView({ block: 'nearest' }).
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(r.won, r.fen, r.moves) { runCatching { bring.bringIntoView() } }
    CompleteCard(
        modifier = Modifier.bringIntoViewRequester(bring),
        icon = if (r.won) "trophy" else "x",
        badge = if (r.won) c.primaryFill else c.danger,
        badgeEdge = if (r.won) c.primaryShadow else c.dangerShadow,
        title = title,
        text = if (r.won) reason + " " + t("endgames.summary", "count" to r.moves) else reason,
        extra = {
            if (!r.won && model.drill.pitfall.isNotBlank()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.dangerSoft)
                        .border(1.dp, c.danger.copy(alpha = 0.35f), RoundedCornerShape(Radius.md)).padding(horizontal = Space.s4, vertical = Space.s3),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(GmIcons.icon("alert"), null, tint = c.dangerText, modifier = Modifier.size(16.dp))
                        Text(t("endgames.whatWentWrong"), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.dangerText)
                    }
                    Text(mdLite(model.drill.pitfall), fontSize = FontSize.sm, color = c.text, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (r.assisted) Text(t("endgames.practice.assisted"), fontSize = FontSize.sm, color = c.textSubtle)
            if (r.justMastered) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), itemVerticalAlignment = Alignment.CenterVertically) {
                    MasteredBadge()
                    Text(t("endgames.masteredText"), fontWeight = FontWeight.Medium, color = c.text, fontSize = FontSize.md)
                }
            } else if (r.streak != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), itemVerticalAlignment = Alignment.CenterVertically) {
                    MasteryDots(model.progress, model.need)
                    Text(t("endgames.streakText", "count" to r.streak, "left" to maxOf(0, model.need - r.streak)), fontWeight = FontWeight.Medium, color = c.text, fontSize = FontSize.md)
                }
            }
        },
    ) {
        val multi = model.fens.size > 1
        GmButton(
            if (multi) t("endgames.newPosition") else t("endgames.tryAgain"),
            { model.newAttempt(true) },
            kind = ButtonKind.Primary,
            size = ButtonSize.Large,
            icon = GmIcons.icon("refresh"),
            block = true,
        )
        if (r.showNext) {
            val next = model.nextDrill
            if (next != null) GmButton(t("endgames.nextDrill"), { nav.go("#/endgames/" + encodeUriComponent(next.id)) }, icon = GmIcons.icon("chevron-right"), block = true)
        }
        if (multi) GmButton(t("endgames.samePosition"), { model.newAttempt(false) }, icon = GmIcons.icon("undo"), block = true)
        if (r.canUndo && model.sans.isNotEmpty()) GmButton(t("endgames.undoLast"), { model.undo() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("undo"), block = true)
        GmButton(t("endgames.playBot"), { nav.go(playHref(r.fen, model.user)) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("robot"), block = true)
        GmButton(t("endgames.study"), { nav.go(analysisHref(r.fen)) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("analysis"), block = true)
    }
}
