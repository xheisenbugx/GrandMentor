package io.github.xheisenbugx.grandmentor.ui.repertoire

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.openings.Badge
import io.github.xheisenbugx.grandmentor.ui.openings.BoardFx
import io.github.xheisenbugx.grandmentor.ui.openings.CompleteCard
import io.github.xheisenbugx.grandmentor.ui.openings.EmptyState
import io.github.xheisenbugx.grandmentor.ui.openings.Feedback
import io.github.xheisenbugx.grandmentor.ui.openings.FeedbackBox
import io.github.xheisenbugx.grandmentor.ui.openings.FxBox
import io.github.xheisenbugx.grandmentor.ui.openings.LoadingBlock
import io.github.xheisenbugx.grandmentor.ui.openings.MAX_LINE_PLIES
import io.github.xheisenbugx.grandmentor.ui.openings.Msg
import io.github.xheisenbugx.grandmentor.ui.openings.Panel
import io.github.xheisenbugx.grandmentor.ui.openings.PanelTitle
import io.github.xheisenbugx.grandmentor.ui.openings.SideSquare
import io.github.xheisenbugx.grandmentor.ui.openings.StatLabel
import io.github.xheisenbugx.grandmentor.ui.openings.StatValue
import io.github.xheisenbugx.grandmentor.ui.openings.ToolButton
import io.github.xheisenbugx.grandmentor.ui.openings.Toolbar
import io.github.xheisenbugx.grandmentor.ui.openings.gridColumns
import io.github.xheisenbugx.grandmentor.ui.openings.htmlLite
import io.github.xheisenbugx.grandmentor.ui.openings.isWideWindow
import io.github.xheisenbugx.grandmentor.ui.openings.learnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.practiceHref
import io.github.xheisenbugx.grandmentor.ui.openings.rememberPieceImages
import io.github.xheisenbugx.grandmentor.ui.openings.sanFormatter
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import java.time.Instant

/** `#/repertoire` and `#/repertoire/:side` (web `pages/repertoire.js`). Query: `?node=`, `?drill=1`. */
@Composable
fun RepertoireScreen(match: Match) {
    val deps = learnDeps()
    val scope = rememberCoroutineScope()
    val announcer = LocalAnnouncer.current
    val fx = remember { BoardFx() }
    val model = remember(match.params["side"]) {
        RepertoireModel(match.params["side"], deps, scope, { mv, side, mine -> announcer?.announceMove(mv, side, mine) }, fx)
    }
    LaunchedEffect(model) { model.load(match.params["node"], match.params["drill"] == "1" || match.params["drill"] == "true") }
    DisposableEffect(model) { onDispose { model.dispose() } }
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    val nav = LocalNavigator.current
    model.toast?.let { tm ->
        LaunchedEffect(tm.seq) {
            val kind = when (tm.kind) {
                "success" -> ToastKind.Success
                "warning" -> ToastKind.Warning
                "error" -> ToastKind.Error
                else -> ToastKind.Info
            }
            toaster.show(tm.raw ?: i18n.t(tm.key, tm.params), kind)
            model.consumeToast()
        }
    }
    model.navigate?.let { href ->
        LaunchedEffect(href) {
            model.consumeNavigate()
            nav.go(href)
        }
    }
    model.confirm?.let { req ->
        ConfirmDialog(
            title = msgString(i18n, req.title, fmt),
            message = msgString(i18n, req.message, fmt),
            confirmLabel = t(req.confirm),
            danger = req.danger,
            onConfirm = { req.answer.complete(true) },
            onDismiss = { req.answer.complete(false) },
        )
    }
    RepertoirePage(model, fx)
}

/** A [Msg] as plain text, with move / side params rendered; key "" = raw text in `params["raw"]`. */
fun msgString(i18n: I18n, m: Msg, fmt: (String) -> String): String {
    if (m.key.isEmpty()) return m.params["raw"]?.toString() ?: ""
    return i18n.t(m.key, m.params.mapValues { (_, v) -> renderParam(i18n, v, fmt) })
}

private fun renderParam(i18n: I18n, v: Any?, fmt: (String) -> String): Any? = when (v) {
    is MoveText -> moveLabel(v.ply, v.san, fmt)
    is SanText -> fmt(v.san)
    is SideInline -> i18n.t(sideInlineKey(v.side))
    is SideName -> i18n.t(sideNameKey(v.side))
    else -> v
}

@Composable
private fun MsgFeedback(m: Msg) {
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    FeedbackBox(Feedback(m.kind, htmlLite(msgString(i18n, m, fmt)), m.seq))
}

@Composable
private fun RepertoirePage(model: RepertoireModel, fx: BoardFx) {
    val nav = LocalNavigator.current
    val wide = isWideWindow()
    val scroll = rememberScrollState()
    var workspaceY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(model.scrollToWorkspace) {
        if (model.scrollToWorkspace > 0) scroll.animateScrollTo(workspaceY.toInt())
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val pad = pagePad(maxWidth)
        val viewportH = maxHeight
        val contentW = maxWidth - pad * 2
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(top = pad, bottom = pad + Space.s6),
            verticalArrangement = Arrangement.spacedBy(if (wide) Space.s5 else Space.s4),
        ) {
            val padded = Modifier.padding(horizontal = pad)
            Header(model, padded)
            if (model.loading) {
                LoadingBlock(t("repertoire.loading"))
                return@Column
            }
            val err = model.error
            if (err != null) {
                EmptyState(t("repertoire.error.title"), err, icon = "alert", danger = true) {
                    GmButton(t("repertoire.error.retry"), { model.load(null, false) }, icon = GmIcons.icon("refresh"))
                }
                return@Column
            }
            SideSwitch(model, padded, nav::replace)
            StatsRow(model, padded)
            val empty = model.tree.nodes.isEmpty()
            if (empty) Starters(model, padded, true)
            Box(Modifier.fillMaxWidth().onGloballyPositioned { workspaceY = it.positionInParent().y }) {
                if (model.drill != null) DrillWorkspace(model, fx, wide, pad, contentW, viewportH) else BuildWorkspace(model, fx, wide, pad, contentW, viewportH)
            }
            RecentGames(model, padded)
            if (!empty) Starters(model, padded, false)
        }
    }
}

@Composable
private fun Header(model: RepertoireModel, modifier: Modifier) {
    val nav = LocalNavigator.current
    val wide = isWideWindow()
    Column(modifier.fillMaxWidth()) {
        PageHeader(t("repertoire.title"), t("repertoire.subtitle"), GmIcons.icon("book"))
        val st = model.sideStats(model.side)
        val drillLabel = if (st.due > 0) t("repertoire.drill.startDue", "count" to st.due) else t("repertoire.drill.start")
        Row(
            Modifier.fillMaxWidth().padding(top = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(Space.s2, if (wide) Alignment.End else Alignment.Start),
        ) {
            val m = if (wide) Modifier else Modifier.weight(1f)
            GmButton(t("repertoire.browseOpenings"), { nav.go("#/openings") }, m, icon = GmIcons.icon("openings"))
            GmButton(
                drillLabel,
                { model.startDrill(false) },
                m,
                kind = ButtonKind.Primary,
                icon = GmIcons.icon("target"),
                enabled = !model.loading && st.cards > 0,
            )
        }
    }
}

/** `.rep-side-switch`: White / Black tabs with line counts and a due bubble. */
@Composable
private fun SideSwitch(model: RepertoireModel, modifier: Modifier, go: (String) -> Unit) {
    val c = gm
    val narrow = LocalConfiguration.current.screenWidthDp < 560
    Row(
        modifier
            .then(if (narrow) Modifier.fillMaxWidth() else Modifier)
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surfaceSunken)
            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (s in listOf("white", "black")) {
            val on = s == model.side
            val st = model.sideStats(s)
            val dueDesc = if (st.due > 0) t("repertoire.dueCount", "count" to st.due) else ""
            Row(
                Modifier
                    .then(if (narrow) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(if (on) c.surface3 else Color.Transparent)
                    .clickable(role = Role.Tab) { if (!on) go("#/repertoire/$s") }
                    .semantics { selected = on }
                    .padding(horizontal = if (narrow) 6.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally),
            ) {
                SideSquare(if (s == "black") Side.Black else Side.White, 14.dp, 7.dp)
                Text(t(sideNameKey(s)), fontWeight = FontWeight.SemiBold, color = if (on) c.text else c.textMuted, fontSize = FontSize.md)
                Text(t("repertoire.linesCount", "count" to st.lines), color = c.textSubtle, fontSize = FontSize.sm, fontWeight = FontWeight.Medium, maxLines = 1)
                if (st.due > 0) {
                    Box(
                        Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CircleShape).background(c.warning).padding(horizontal = 6.dp)
                            .semantics { contentDescription = dueDesc },
                        contentAlignment = Alignment.Center,
                    ) { Text(st.due.toString(), color = Color(0xFF1B1A17), fontSize = FontSize.xs, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

private data class StatTile(val label: String, val value: Int, val icon: String, val kind: Int)

@Composable
private fun StatsRow(model: RepertoireModel, modifier: Modifier) {
    val c = gm
    val st = model.tree.stats
    val narrow = !isWideWindow()
    val tiles = listOf(
        StatTile(t("repertoire.stats.lines"), st.lines, "openings", 0),
        StatTile(t("repertoire.stats.moves"), st.cards, "knight", 0),
        StatTile(t("repertoire.stats.due"), st.due, "clock", if (st.due > 0) 1 else 0),
        StatTile(t("repertoire.stats.learned"), st.learned, "check-circle", 2),
    )
    val rows = if (narrow) tiles.chunked(2) else listOf(tiles)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        for (row in rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                for (tile in row) {
                    val (bg, fg) = when (tile.kind) {
                        1 -> c.warningSoft to c.warningText
                        2 -> c.primarySoft to c.primaryText
                        else -> c.surface2 to c.textMuted
                    }
                    GmCard(Modifier.weight(1f), padding = PaddingValues(horizontal = Space.s3, vertical = if (narrow) Space.s2 else Space.s3)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) Space.s2 else Space.s3)) {
                            Box(Modifier.size(if (narrow) 32.dp else 40.dp).clip(RoundedCornerShape(Radius.md)).background(bg), contentAlignment = Alignment.Center) {
                                Icon(GmIcons.icon(tile.icon), null, tint = fg, modifier = Modifier.size(if (narrow) 18.dp else 22.dp))
                            }
                            Column {
                                StatLabel(tile.label)
                                StatValue(tile.value.toString(), size = if (narrow) FontSize.lg else FontSize.xl)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Starters(model: RepertoireModel, modifier: Modifier, empty: Boolean) {
    val c = gm
    val mine = model.starters.filter { it.side == model.side }
    if (mine.isEmpty()) return
    val density = LocalDensity.current
    val images = rememberPieceImages(with(density) { 34.dp.roundToPx() })
    Column(modifier.fillMaxWidth()) {
        Text(
            if (empty) t("repertoire.starters.titleEmpty") else t("repertoire.starters.title"),
            fontSize = FontSize.xl,
            fontWeight = FontWeight.Bold,
            color = c.text,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            if (empty) t("repertoire.starters.subEmpty", "side" to t(sideInlineKey(model.side))) else t("repertoire.starters.sub"),
            fontSize = FontSize.sm,
            color = c.textMuted,
            modifier = Modifier.padding(top = Space.s1, bottom = Space.s3),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = gridColumns(maxWidth, 300.dp, Space.s3)
            val w = (maxWidth - Space.s3 * (cols - 1)) / cols
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                for (s in mine) StarterCard(model, s, images, Modifier.width(w))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterCard(model: RepertoireModel, s: Starter, images: Map<String, ImageBitmap>, modifier: Modifier) {
    val c = gm
    val edge = if (s.side == "black") c.accent else c.primary
    GmCard(modifier, padding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().drawBehind { drawRect(edge, Offset.Zero, Size(4.dp.toPx(), size.height)) }) {
            Column(Modifier.weight(1f).padding(start = Space.s4 + 4.dp, end = Space.s4, top = Space.s4, bottom = Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface2), contentAlignment = Alignment.Center) {
                        images[if (s.side == "white") "wN" else "bN"]?.let { Image(it, null, Modifier.size(34.dp)) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t("repertoire.starters.packs.${s.id}.title"), fontWeight = FontWeight.Bold, fontSize = FontSize.lg, color = c.text)
                        Text(t("repertoire.starters.packs.${s.id}.blurb"), fontSize = FontSize.sm, color = c.textMuted)
                    }
                }
                val names = s.openings.map { it.name }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in names.take(4)) Badge(n, c.surface3, c.textMuted)
                    if (names.size > 4) Badge(t("repertoire.starters.more", "count" to names.size - 4), c.accentSoft, c.accentText)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("repertoire.linesCount", "count" to s.lines), fontSize = FontSize.xs, color = c.textSubtle, modifier = Modifier.weight(1f))
                    GmButton(
                        if (model.starterBusy == s.id) "…" else t("repertoire.starters.add"),
                        { model.applyStarter(s) },
                        size = ButtonSize.Small,
                        icon = GmIcons.icon("plus"),
                        enabled = !model.busy,
                    )
                }
            }
        }
    }
}

// =============================================================================================
// Build workspace
// =============================================================================================

private fun wideBoardSize(content: Dp, viewportH: Dp, chrome: Dp, minPanel: Dp): Dp =
    minOf(content - Space.s6 - minPanel, viewportH - chrome).coerceAtLeast(260.dp)

@Composable
private fun BuildWorkspace(model: RepertoireModel, fx: BoardFx, wide: Boolean, pad: Dp, content: Dp, viewportH: Dp) {
    val deps = learnDeps()
    val fen = model.fen
    val game = remember(fen) { Game.of(fen, emptyList(), deps.rules) }
    val legal = game?.legal.orEmpty()
    val board: @Composable (Modifier) -> Unit = { m ->
        FxBox(fx, m) {
            ChessBoard(
                fen = fen,
                modifier = Modifier.fillMaxWidth(),
                orientation = model.orientation,
                legalMoves = if (model.busy) emptyList() else legal,
                onMove = { mv -> model.onBuildMove(mv) },
                lastMove = model.lastMove,
                inCheck = game?.state?.check == true,
                arrows = model.arrows,
            )
        }
    }
    val toolbar: @Composable () -> Unit = {
        Toolbar {
            ToolButton("first", t("repertoire.nav.start"), model.selected != 0L) { model.select(0) }
            ToolButton("chevron-left", t("repertoire.nav.back"), model.selected != 0L) { model.back() }
            ToolButton("chevron-right", t("repertoire.nav.forward"), model.idx.children(model.selected).isNotEmpty()) { model.forward() }
            ToolButton("flip", t("repertoire.nav.flip")) { model.flip() }
        }
    }
    val input: @Composable () -> Unit = {
        val i18n = LocalI18n.current
        MoveInput(legal = legal, onMove = { mv -> model.onBuildMove(mv) }, blocked = { if (model.busy) i18n.t("a11y.moveInput.notYourTurn") else null })
    }
    if (wide) {
        val size = wideBoardSize(content, viewportH, 150.dp, 300.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(Space.s6)) {
            Column(Modifier.width(size), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                PathBar(model)
                board(Modifier.size(size))
                toolbar()
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                TreePanel(model, (size - 120.dp).coerceAtLeast(240.dp))
                input()
                Details(model)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Box(Modifier.padding(horizontal = pad)) { PathBar(model) }
            board(Modifier.fillMaxWidth())
            Column(Modifier.padding(horizontal = pad), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                toolbar()
                TreePanel(model, viewportH * 0.6f)
                input()
                Details(model)
            }
        }
    }
}

/** `.rep-pathbar`: Start › 1. e4 e5 2. Nf3 … (scrolled to the end). */
@Composable
private fun PathBar(model: RepertoireModel) {
    val fmt = sanFormatter()
    val scroll = rememberScrollState()
    val path = model.idx.pathTo(model.selected)
    LaunchedEffect(model.selected, path.size) { scroll.scrollTo(scroll.maxValue) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PathItem(t("repertoire.nav.startShort"), model.selected == 0L, false) { model.select(0) }
        path.forEachIndexed { i, n ->
            PathItem((if (n.ply % 2 == 1 || i == 0) moveNo(n.ply) + " " else "") + fmt(n.san), n.id == model.selected, n.mine) { model.select(n.id) }
        }
    }
}

@Composable
private fun PathItem(text: String, current: Boolean, mine: Boolean, onClick: () -> Unit) {
    val c = gm
    Text(
        text,
        fontSize = FontSize.sm,
        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
        color = if (current || mine) c.text else c.textMuted,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.xs))
            .background(if (current) c.surface3 else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun TreePanel(model: RepertoireModel, maxHeight: Dp) {
    val c = gm
    val i18n = LocalI18n.current
    Panel(
        header = {
            PanelTitle(t("repertoire.tree.title", "side" to i18n.t(sideInlineKey(model.side))), icon = "openings")
            Spacer(Modifier.weight(1f))
            if (model.tree.nodes.isNotEmpty()) {
                GmButton(null, { model.clearSide() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"), contentDescription = t("repertoire.tree.clear"))
            }
        },
        bodyPadding = false,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(Space.s3)) {
            val roots = model.idx.children(0)
            if (roots.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = Space.s6, horizontal = Space.s3),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.s2),
                ) {
                    Text(if (model.side == "white") "♘" else "♞", fontSize = 44.sp, color = c.text.copy(alpha = 0.8f))
                    Text(t("repertoire.tree.emptyTitle"), fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(
                        t(if (model.side == "white") "repertoire.tree.emptyWhite" else "repertoire.tree.emptyBlack"),
                        fontSize = FontSize.sm,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 300.dp),
                    )
                }
            } else {
                Legend()
                Spacer(Modifier.height(Space.s3))
                if (roots.size == 1) TreeLine(model, roots[0]) else TreeBranches(model, roots)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    val c = gm
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        for ((label, kind) in listOf(t("repertoire.tree.legendMine") to 0, t("repertoire.tree.legendTheirs") to 1, t("repertoire.tree.legendDue") to 2)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val shape = if (kind == 2) CircleShape else RoundedCornerShape(3.dp)
                Box(
                    Modifier.size(10.dp).clip(shape)
                        .background(
                            when (kind) {
                                0 -> c.primary
                                1 -> c.surface3
                                else -> c.warning
                            },
                        )
                        .then(if (kind == 1) Modifier.border(1.dp, c.borderStrong, shape) else Modifier),
                )
                Text(label, fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
    }
}

/** A chain of single moves starting with [first] (numbered), then its branches. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeLine(model: RepertoireModel, first: RepNode) {
    val chain = ArrayList<RepNode>()
    chain += first
    var cur = first.id
    var branches: List<RepNode>? = null
    var guard = 0
    while (guard++ < 400) {
        val kids = model.idx.children(cur)
        if (kids.isEmpty()) break
        if (kids.size == 1) {
            chain += kids[0]
            cur = kids[0].id
            continue
        }
        branches = kids
        break
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            chain.forEachIndexed { i, n -> MoveChip(model, n, i == 0) }
        }
        branches?.let { TreeBranches(model, it) }
    }
}

@Composable
private fun TreeBranches(model: RepertoireModel, kids: List<RepNode>) {
    val c = gm
    Column(Modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in kids) {
            val edge = if (k.mine) c.primary.copy(alpha = 0.55f) else c.border
            Box(Modifier.drawBehind { drawRect(edge, Offset.Zero, Size(2.dp.toPx(), size.height)) }.padding(start = 12.dp)) {
                TreeLine(model, k)
            }
        }
    }
}

@Composable
private fun MoveChip(model: RepertoireModel, n: RepNode, withNumber: Boolean) {
    val c = gm
    val fmt = sanFormatter()
    val sel = n.id == model.selected
    val due = n.mine && n.isDue && (n.reps > 0 || n.lapses > 0)
    val bg = when {
        sel && n.mine -> c.primaryFill
        sel -> c.surface3
        n.mine -> c.primarySoft
        else -> Color.Transparent
    }
    val fg = when {
        sel && n.mine -> Color.White
        sel || n.mine -> c.text
        else -> c.textMuted
    }
    val desc = moveLabel(n.ply, n.san, fmt) + if (n.mine) " · " + t("repertoire.tree.yourMove") else ""
    val ring = c.surface
    val warn = c.warning
    val shape = RoundedCornerShape(Radius.sm)
    Row(
        Modifier
            .drawWithContent {
                drawContent()
                if (due) {
                    val r = 4.dp.toPx()
                    val center = Offset(size.width - r + 2.dp.toPx(), r - 2.dp.toPx())
                    drawCircle(ring, r + 2.dp.toPx(), center)
                    drawCircle(warn, r, center)
                }
            }
            .heightIn(min = 28.dp)
            .clip(shape)
            .background(bg)
            .then(if (sel) Modifier.border(1.dp, if (n.mine) c.primary else c.borderStrong, shape) else Modifier)
            .clickable(role = Role.Button) { model.select(n.id) }
            .semantics(mergeDescendants = true) {
                contentDescription = desc
                selected = sel
            }
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (withNumber || n.ply % 2 == 1) {
            Text(moveNo(n.ply), fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = if (sel && n.mine) Color.White.copy(alpha = 0.8f) else c.textSubtle)
        }
        Text(fmt(n.san), fontSize = FontSize.sm, fontWeight = if (n.mine) FontWeight.Bold else FontWeight.SemiBold, color = fg)
        if (n.note.isNotBlank()) Icon(GmIcons.icon("edit"), null, tint = if (sel && n.mine) Color.White else c.textSubtle, modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun Details(model: RepertoireModel) {
    val c = gm
    val fmt = sanFormatter()
    val nav = LocalNavigator.current
    val n = model.idx.byId[model.selected]
    val ply = model.idx.nextPly(model.selected)
    val kids = model.idx.children(model.selected)
    val yourTurn = isMyPly(ply, model.side)
    val prompt = if (yourTurn) {
        if (kids.isNotEmpty()) t("repertoire.details.yourChoice", "move" to moveLabel(kids[0].ply, kids[0].san, fmt)) else t("repertoire.details.playYours")
    } else {
        if (kids.isNotEmpty()) t("repertoire.details.replies", "count" to kids.size) else t("repertoire.details.playTheirs")
    }
    val promptRow: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(GmIcons.icon(if (yourTurn) "knight" else "users"), null, tint = if (yourTurn) c.primaryText else c.accentText, modifier = Modifier.size(16.dp))
            Text(prompt, fontSize = FontSize.sm, color = c.textMuted)
        }
    }
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(Space.s3)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            if (n == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(t("repertoire.details.start"), fontWeight = FontWeight.SemiBold, color = c.text)
                    RepSidePill(model.side)
                }
                promptRow(Modifier)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(moveLabel(n.ply, n.san, fmt), fontWeight = FontWeight.Black, fontSize = FontSize.lg, color = c.text)
                    Text(
                        (if (n.mine) t("repertoire.details.yourMove") else t("repertoire.details.theirMove")).uppercase(),
                        fontSize = FontSize.xs,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = if (n.mine) c.primaryText else c.textSubtle,
                    )
                    Spacer(Modifier.weight(1f))
                    if (n.mine) {
                        val due = dueTextKey(n, model.nowS())
                        if (due != null) Badge(t(due.first, "count" to due.second), if (n.isDue) c.warningSoft else c.primarySoft, if (n.isDue) c.warningText else c.primaryText)
                    } else {
                        Badge(t("repertoire.details.opponentMove"), c.surface3, c.textMuted)
                    }
                }
                NoteField(model, n)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    promptRow(Modifier.weight(1f))
                    GmButton(t("repertoire.details.delete"), { model.deleteNode(n) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"))
                }
                val lineUcis = model.idx.pathTo(n.id).map { it.uci }
                if (lineUcis.size <= MAX_LINE_PLIES) {
                    GmButton(
                        t("practice.cta.practiceLine"),
                        { nav.go(practiceHref(line = lineUcis, color = if (model.side == "black") "b" else "w")) },
                        size = ButtonSize.Small,
                        icon = GmIcons.icon("robot"),
                    )
                }
            }
            model.feedback?.let { MsgFeedback(it) }
        }
    }
}

@Composable
private fun NoteField(model: RepertoireModel, n: RepNode) {
    var text by remember(n.id, n.note) { mutableStateOf(n.note) }
    var focused by remember(n.id) { mutableStateOf(false) }
    GmTextField(
        text,
        { text = it.take(500) },
        label = t("repertoire.details.noteAria"),
        placeholder = t("repertoire.details.notePlaceholder"),
        singleLine = false,
        minLines = 2,
        small = true,
        modifier = Modifier.fillMaxWidth().onFocusChanged { st ->
            if (focused && !st.isFocused) model.saveNote(n, text)
            focused = st.isFocused
        },
    )
}

@Composable
private fun RepSidePill(side: String) {
    val black = side == "black"
    val bg = if (black) BoardColors.evalBlack else BoardColors.evalWhite
    val fg = if (black) Color(0xFFF4F4F2) else Color(0xFF3A3936)
    Text(
        t(sideNameKey(side)),
        fontSize = FontSize.xs,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        modifier = Modifier.clip(CircleShape).background(bg).border(1.dp, gm.borderStrong, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp),
    )
}

// =============================================================================================
// Drill workspace
// =============================================================================================

@Composable
private fun DrillWorkspace(model: RepertoireModel, fx: BoardFx, wide: Boolean, pad: Dp, content: Dp, viewportH: Dp) {
    val d = model.drill ?: return
    val deps = learnDeps()
    val fen = d.fen
    val game = remember(fen) { Game.of(fen, emptyList(), deps.rules) }
    val legal = game?.legal.orEmpty()
    val board: @Composable (Modifier) -> Unit = { m ->
        FxBox(fx, m) {
            ChessBoard(
                fen = fen,
                modifier = Modifier.fillMaxWidth(),
                orientation = d.orientation,
                legalMoves = if (d.waiting) legal else emptyList(),
                onMove = { mv -> model.onDrillMove(mv) },
                lastMove = d.lastMove,
                inCheck = game?.state?.check == true,
                arrows = d.arrows,
            )
        }
    }
    val input: @Composable () -> Unit = {
        val i18n = LocalI18n.current
        MoveInput(legal = legal, onMove = { mv -> model.onDrillMove(mv) }, blocked = { if (!d.waiting) i18n.t("a11y.moveInput.notYourTurn") else null })
    }
    if (wide) {
        val size = wideBoardSize(content, viewportH, 80.dp, 320.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(Space.s6)) {
            Column(Modifier.width(size), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                DrillPrompt(d)
                board(Modifier.size(size))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                DrillPanel(model, d)
                input()
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Box(Modifier.padding(horizontal = pad)) { DrillPrompt(d) }
            board(Modifier.fillMaxWidth())
            Column(Modifier.padding(horizontal = pad), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                DrillPanel(model, d)
                input()
            }
        }
    }
}

@Composable
private fun DrillPrompt(d: DrillState) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    val p = d.prompt
    val kind = p?.first ?: ""
    val dot = when (kind) {
        "mine" -> c.primary
        "theirs" -> c.accent
        "done" -> c.gold
        else -> c.textSubtle
    }
    val border = if (kind == "mine") c.primary.copy(alpha = 0.5f) else c.divider
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(kind) {
        if (kind == "mine") {
            while (true) {
                pulse.animateTo(1.35f, tween(600))
                pulse.animateTo(1f, tween(600))
            }
        } else {
            pulse.snapTo(1f)
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface)
            .border(1.dp, border, RoundedCornerShape(Radius.md)).padding(horizontal = Space.s3, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Box(Modifier.size(10.dp).scale(pulse.value).clip(CircleShape).background(dot))
        Text(p?.second?.let { msgString(i18n, it, fmt) } ?: "", fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrillPanel(model: RepertoireModel, d: DrillState) {
    val c = gm
    val fmt = sanFormatter()
    Panel(
        header = {
            PanelTitle(if (d.practice) t("repertoire.drill.practiceTitle") else t("repertoire.drill.title"), icon = "target")
            Spacer(Modifier.weight(1f))
            GmButton(t("repertoire.drill.exit"), { model.exitDrill() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("close"))
        },
        footer = if (d.finished) {
            null
        } else {
            {
                GmButton(t("repertoire.drill.show"), { model.reveal() }, Modifier.weight(1f), icon = GmIcons.icon("hint"), enabled = d.waiting)
                GmButton(t("repertoire.drill.skip"), { model.skipLine() }, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("chevron-right"))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                for ((label, value, accent) in listOf(
                    Triple(t("repertoire.drill.reviewed"), d.reviewed, false),
                    Triple(t("repertoire.drill.correctCount"), d.correct, true),
                    Triple(t("repertoire.drill.dueLeft"), maxOf(0, d.dueTotal), false),
                )) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = Space.s3, vertical = Space.s2)) {
                        StatLabel(label)
                        StatValue(value.toString(), color = if (accent) c.primaryText else c.text)
                    }
                }
            }
            if (d.finished) {
                val done = d.reviewed > 0
                CompleteCard(
                    icon = if (done) "trophy" else "check-circle",
                    badge = if (done) c.primaryFill else c.surface3,
                    badgeEdge = if (done) c.primaryShadow else null,
                    title = if (done) t("repertoire.drill.sessionDone") else t("repertoire.drill.nothingDue"),
                    text = if (done) t("repertoire.drill.sessionStats", "reviewed" to d.reviewed, "pct" to d.pct) else t("repertoire.drill.nothingDueText"),
                ) {
                    GmButton(t("repertoire.drill.practiceAnyway"), { model.startDrill(true) }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"), block = true)
                    GmButton(t("repertoire.drill.backToTree"), { model.exitDrill() }, block = true)
                }
                return@Column
            }
            d.feedback?.let { MsgFeedback(it) }
            d.note?.let { note ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surfaceSunken).padding(horizontal = Space.s3, vertical = Space.s2),
                    horizontalArrangement = Arrangement.spacedBy(Space.s2),
                ) {
                    Icon(GmIcons.icon("edit"), null, tint = c.textMuted, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                    Text(note, fontSize = FontSize.sm, color = c.textMuted)
                }
            }
            Column {
                StatLabel(t("repertoire.drill.lineSoFar"), Modifier.padding(bottom = Space.s1))
                FlowRow(Modifier.heightIn(min = 28.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    d.line?.nodes?.take(d.at)?.forEachIndexed { i, n ->
                        Row(
                            Modifier.heightIn(min = 28.dp).clip(RoundedCornerShape(Radius.sm)).background(if (n.mine) c.primarySoft else Color.Transparent)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            if (n.ply % 2 == 1 || i == 0) Text(moveNo(n.ply), fontSize = FontSize.sm, color = c.textSubtle, fontWeight = FontWeight.Medium)
                            Text(fmt(n.san), fontSize = FontSize.sm, fontWeight = if (n.mine) FontWeight.Bold else FontWeight.SemiBold, color = if (n.mine) c.text else c.textMuted)
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================================
// Recent games
// =============================================================================================

@Composable
private fun RecentGames(model: RepertoireModel, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val list = model.recent
    if (model.recentFailed) return
    Column(modifier.fillMaxWidth()) {
        Text(t("repertoire.recent.title"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
        Text(t("repertoire.recent.sub"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = Space.s1, bottom = Space.s3))
        if (list == null) {
            repeat(2) {
                Box(Modifier.fillMaxWidth().padding(bottom = Space.s2).height(64.dp).clip(RoundedCornerShape(Radius.lg)).background(c.surface2))
            }
            return@Column
        }
        if (list.isEmpty()) {
            GmCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface2), contentAlignment = Alignment.Center) {
                        Icon(GmIcons.icon("swords"), null, tint = c.textMuted, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t("repertoire.recent.emptyTitle"), fontWeight = FontWeight.SemiBold, color = c.text)
                        Text(t("repertoire.recent.emptyText"), fontSize = FontSize.sm, color = c.textMuted)
                    }
                }
                Spacer(Modifier.height(Space.s3))
                GmButton(t("repertoire.recent.play"), { nav.go("#/play") }, size = ButtonSize.Small)
            }
            return@Column
        }
        GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            list.forEachIndexed { i, d ->
                if (i > 0) HorizontalDivider(color = c.divider)
                DeviationRow(model, d)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviationRow(model: RepertoireModel, d: Deviation) {
    val c = gm
    val nav = LocalNavigator.current
    val fmt = sanFormatter()
    val i18n = LocalI18n.current
    val res = deviationResult(d.result, d.side)
    val resLetter = when (res) {
        "win" -> t("repertoire.recent.w")
        "loss" -> t("repertoire.recent.l")
        else -> t("repertoire.recent.d")
    }
    val resBg = when (res) {
        "win" -> c.primaryFill
        "loss" -> c.dangerFill
        else -> Color(0xFF5F6670)
    }
    val opp = (if (d.side == "white") d.black else d.white).ifEmpty { "?" }
    val expected = d.expected.joinToString(" / ") { moveLabel(d.ply, it.san, fmt) }
    val text = when (d.status) {
        "deviated" -> t("repertoire.recent.deviated", "n" to (d.ply + 1) / 2, "played" to moveLabel(d.ply, d.playedSan, fmt), "expected" to expected)
        "unprepared" -> t("repertoire.recent.unprepared", "move" to moveLabel(d.ply, d.playedSan, fmt))
        "end" -> t("repertoire.recent.end", "count" to (d.bookPlies + 1) / 2)
        else -> t("repertoire.recent.followed")
    }
    val (icon, tint) = when (d.status) {
        "deviated" -> "alert" to c.warningText
        "unprepared" -> "sparkles" to c.accentText
        else -> "check-circle" to c.primaryText
    }
    val sub = listOfNotNull(
        d.openingName?.takeIf { it.isNotBlank() },
        formatRelative(i18n, d.createdAt, model.nowS() * 1000).takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s3), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(resBg).semantics { contentDescription = res }, contentAlignment = Alignment.Center) {
            Text(resLetter, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text(
                    t("repertoire.recent.vs", "name" to opp),
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                RepSidePill(d.side)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(GmIcons.icon(icon), null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                Text(htmlLite(text), fontSize = FontSize.sm, color = c.text)
            }
            if (sub.isNotEmpty()) Text(sub, fontSize = FontSize.sm, color = c.textSubtle)
            FlowRow(Modifier.padding(top = Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                when (d.status) {
                    "deviated" -> GmButton(t("repertoire.recent.show"), { model.showInTree(d) }, size = ButtonSize.Small, icon = GmIcons.icon("eye"))
                    "unprepared" -> GmButton(
                        t("repertoire.recent.add"),
                        { model.addDeviation(d) },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        icon = GmIcons.icon("plus"),
                        enabled = model.deviationBusy != d.gameId,
                    )
                    "end" -> GmButton(t("repertoire.recent.extend"), { model.showInTree(d) }, size = ButtonSize.Small, icon = GmIcons.icon("plus"))
                }
                GmButton(t("repertoire.recent.review"), { nav.go("#/review/${d.gameId}") }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
            }
        }
    }
}

/** Web `formatRelative`: "just now", "5 min ago", …, else a short localized date. */
fun formatRelative(i18n: I18n, iso: String, nowMs: Long): String {
    val ms = parseIsoMs(iso) ?: return ""
    val diff = (nowMs - ms) / 1000.0
    return when {
        diff < 45 -> i18n.t("ui.time.justNow")
        diff < 3600 -> i18n.t("ui.time.minutesAgo", "count" to Math.round(diff / 60).toInt())
        diff < 86400 -> i18n.t("ui.time.hoursAgo", "count" to Math.round(diff / 3600).toInt())
        diff < 172800 -> i18n.t("ui.time.yesterday")
        diff < 604800 -> i18n.t("ui.time.daysAgo", "count" to Math.round(diff / 86400).toInt())
        else -> {
            val zone = java.time.ZoneId.systemDefault()
            val date = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            val sameYear = date.year == Instant.ofEpochMilli(nowMs).atZone(zone).year
            val locale = java.util.Locale.forLanguageTag(i18n.language.locale)
            val style = if (sameYear) "MMM d" else "MMM d, yyyy"
            runCatching {
                java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, if (sameYear) "MMMd" else "yMMMd"), locale).format(date)
            }.getOrElse { java.time.format.DateTimeFormatter.ofPattern(style, locale).format(date) }
        }
    }
}

/** ISO-8601 (or "YYYY-MM-DD HH:MM:SS" UTC) to epoch ms. */
internal fun parseIsoMs(s: String): Long? {
    val v = s.trim()
    if (v.isEmpty()) return null
    return runCatching { Instant.parse(v).toEpochMilli() }.getOrNull()
        ?: runCatching { Instant.parse(v.replace(' ', 'T') + if (v.endsWith("Z")) "" else "Z").toEpochMilli() }.getOrNull()
}
