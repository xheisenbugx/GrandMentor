package io.github.xheisenbugx.grandmentor.ui.analysis

import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmSwitch
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.game.formatSan
import io.github.xheisenbugx.grandmentor.ui.game.formatScore
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * `#/analysis?fen=..|?game=:id|?pgn=..[&ply=n][&orientation=black]` (web `pages/analysis.js`):
 * free board with a variation tree, live multi-PV engine, eval bar, opening banner and book
 * moves, load / set up / copy / save tools and the Mentor tab.
 */
@Composable
fun AnalysisScreen(match: Match) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val announcer = LocalAnnouncer.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val settings by services.settings.flow.collectAsStateWithLifecycle()
    val currentI18n by rememberUpdatedState(i18n)
    val ctl = remember {
        AnalysisController(
            services.api,
            services.local,
            { currentI18n },
            { msg, kind -> toaster.show(msg, kind) },
            { mv, side -> announcer?.announceMove(mv, side) },
        ).also { it.orientation = if (match.params["orientation"] == "black") Side.Black else Side.White }
    }
    val engine = remember { LiveEngine(scope) }
    DisposableEffect(Unit) { onDispose { engine.close() } }
    val mentor = remember { MentorState(i18n.t("analysis.mentor.greeting")) }
    var tab by remember { mutableStateOf("analysis") }
    var dialog by remember { mutableStateOf<String?>(null) }

    // Initial load (game / pgn / fen / restored analysis).
    LaunchedEffect(Unit) {
        val p = match.params
        val plyQ = p["ply"]?.takeIf { it.isNotEmpty() }?.toIntOrNull()
        val game = p["game"]
        val pgn = p["pgn"]
        val fen = p["fen"]
        when {
            !game.isNullOrEmpty() -> ctl.loadGame(game, plyQ)
            !pgn.isNullOrEmpty() -> ctl.loadPgn(pgn)
            !fen.isNullOrEmpty() -> if (!ctl.loadFen(fen)) ctl.setTree(MoveTree())
            else -> ctl.restore()
        }
    }
    // Engine (debounced like the web, 140 ms).
    LaunchedEffect(ctl.cur.fen, ctl.engineOn) {
        delay(140)
        ctl.runEngine(engine)
    }
    LaunchedEffect(ctl.cur, ctl.version) { ctl.updateOpening(ctl.cur) }
    LaunchedEffect(ctl.version) {
        delay(400)
        ctl.persist()
    }

    val game = ctl.game
    val over = remember(game, i18n) { gameOverOf(game, i18n) }
    val bestUci = ctl.lines.firstOrNull()?.moves?.firstOrNull()
    val arrows = remember(ctl.fresh, ctl.showBest, bestUci) {
        if (ctl.fresh && ctl.showBest && bestUci != null) uciSquares(bestUci)?.let { (a, b) -> listOf(Arrow(a, b, BoardColors.arrowGreen)) } ?: emptyList() else emptyList()
    }

    BoardPageLayout(
        showEval = settings.showEvalBar,
        evalBar = { m, horizontal ->
            EvalBar(ctl.barScore, m, orientation = ctl.orientation, mateWinner = if (over?.mated == true) game.turn.other else null, horizontal = horizontal)
        },
        top = { OpeningBar(ctl) },
        board = { m, _ ->
            ChessBoard(
                fen = ctl.cur.fen,
                modifier = m,
                orientation = ctl.orientation,
                legalMoves = game.legal,
                onMove = { mv -> ctl.addMove(mv.uci) },
                lastMove = uciSquares(ctl.cur.uci),
                inCheck = game.state.check,
                arrows = arrows,
                animate = ctl.animate,
            )
        },
        bottom = { StatusBar(ctl, over?.text) },
        panel = { m ->
            // Narrow pages scroll as a whole (see narrowScroll), so nothing in the panel may fill.
            Panel((if (m.wide) Modifier.weight(1f) else Modifier).fillMaxWidth()) {
                ActionsRow(ctl, m.wide, onDialog = { dialog = it })
                PanelTabs(
                    listOf(Triple("analysis", "analysis", t("analysis.tabs.analysis")), Triple("mentor", "mentor", t("analysis.tabs.mentor"))),
                    tab,
                    { tab = it },
                )
                if (tab == "analysis") {
                    AnalysisTab(ctl, if (m.wide) Modifier.weight(1f) else Modifier, fill = m.wide, moveInput = !m.wide, onDelete = { if (ctl.deleteCount() > 1) dialog = "delete" else ctl.deleteCurrent() })
                } else {
                    MentorTab(ctl, mentor, if (m.wide) Modifier.weight(1f) else Modifier.height(480.dp))
                }
            }
        },
        toolbar = { m ->
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                NavToolbar {
                    ToolButton("first", t("analysis.nav.first")) { ctl.first() }
                    ToolButton("chevron-left", t("analysis.nav.prev"), enabled = ctl.cur.parent != null) { ctl.prev() }
                    ToolButton("chevron-right", t("analysis.nav.next"), enabled = ctl.cur.children.isNotEmpty()) { ctl.next() }
                    ToolButton("last", t("analysis.nav.last")) { ctl.last() }
                    ToolButton("flip", t("analysis.nav.flip")) { ctl.orientation = ctl.orientation.other }
                }
                if (m.wide) MoveInput(game.legal, { mv -> ctl.addMove(mv.uci) })
            }
        },
        narrowScroll = true,
    )

    when (dialog) {
        "load" -> LoadDialog(ctl, onDismiss = { dialog = null }, onOpenGame = { id -> dialog = null; nav.go("#/analysis?game=$id") })
        "copy" -> CopyDialog(ctl, onDismiss = { dialog = null })
        "save" -> SaveDialog(ctl, onDismiss = { dialog = null })
        "delete" -> ConfirmDialog(
            title = t("analysis.tree.deleteTitle"),
            message = t("analysis.tree.deleteMessage", "count" to ctl.deleteCount()),
            confirmLabel = t("analysis.tree.deleteConfirm"),
            danger = true,
            onConfirm = { dialog = null; ctl.deleteCurrent() },
            onDismiss = { dialog = null },
        )
    }
}

// ---- Board chrome ------------------------------------------------------------------------

@Composable
private fun OpeningBar(ctl: AnalysisController) {
    val c = gm
    val known = ctl.openingName != null
    val book = c.cls.book
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(Radius.md))
            .background(if (known) lerpColor(c.surface, book, 0.10f) else c.surface)
            .border(1.dp, if (known) book.copy(alpha = .55f) else c.divider, RoundedCornerShape(Radius.md))
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface2), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon("book"), null, tint = book, modifier = Modifier.size(16.dp))
        }
        if (known && ctl.openingEco.isNotEmpty()) {
            Text(ctl.openingEco, fontFamily = FontFamily.Monospace, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = book)
        }
        Text(
            ctl.openingName ?: t(ctl.openingFallbackKey()),
            fontWeight = FontWeight.SemiBold,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusBar(ctl: AnalysisController, overText: String?) {
    val c = gm
    val fen = ctl.cur.fen
    val white = fen.split(' ').getOrNull(1) != "b"
    var text by remember(fen) { mutableStateOf(fen) }
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Box(
                Modifier.size(14.dp).clip(CircleShape)
                    .background(if (white) BoardColors.evalWhite else BoardColors.evalBlack)
                    .border(1.dp, c.borderStrong, CircleShape),
            )
            Text(
                overText ?: t(if (white) "analysis.status.whiteToMove" else "analysis.status.blackToMove"),
                fontWeight = FontWeight.SemiBold,
                fontSize = FontSize.sm,
                color = c.text,
                maxLines = 1,
            )
        }
        GmTextField(
            value = text,
            onValueChange = { text = it },
            label = t("analysis.status.fenLabel"),
            modifier = Modifier.weight(1f).onFocusChanged { if (!it.isFocused) text = ctl.cur.fen },
            mono = true,
            small = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                ctl.loadFen(text)
                focus.clearFocus()
            }),
        )
    }
}

// ---- Panel ---------------------------------------------------------------------------------

private data class Act(val icon: String, val label: String, val tip: String, val run: () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsRow(ctl: AnalysisController, wide: Boolean, onDialog: (String) -> Unit) {
    val nav = LocalNavigator.current
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val acts = buildList {
        add(Act("refresh", t("analysis.actions.new"), t("analysis.actions.newTip")) { ctl.newAnalysis() })
        add(Act("upload", t("analysis.actions.load"), t("analysis.actions.loadTip")) { onDialog("load") })
        add(Act("edit", t("analysis.actions.setup"), t("analysis.actions.setupTip")) {
            val orient = if (ctl.orientation == Side.Black) "&orientation=black" else ""
            nav.go("#/editor?fen=${Uri.encode(ctl.cur.fen)}$orient")
        })
        add(Act("copy", t("analysis.actions.copy"), t("analysis.actions.copyTip")) { onDialog("copy") })
        add(Act("save", t("analysis.actions.save"), t("analysis.actions.saveTip")) {
            if (ctl.tree.root.children.isEmpty()) toaster.show(i18n.t("analysis.save.makeMovesFirst"), ToastKind.Info) else onDialog("save")
        })
        add(Act("robot", t("analysis.actions.playBot"), t("analysis.actions.playBotTip")) { nav.go("#/play?fen=${Uri.encode(ctl.cur.fen)}") })
        ctl.gameId?.let { id -> add(Act("chart", t("analysis.actions.review"), t("analysis.actions.review")) { nav.go("#/review/$id") }) }
    }
    FlowRow(
        Modifier.fillMaxWidth().background(gm.surfaceSunken).padding(Space.s2),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (a in acts) {
            GmButton(
                if (wide) a.label else null,
                a.run,
                Modifier.weight(1f).widthIn(min = if (wide) 96.dp else 40.dp),
                kind = ButtonKind.Ghost,
                size = ButtonSize.Small,
                icon = GmIcons.icon(a.icon),
                contentDescription = a.tip,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnalysisTab(ctl: AnalysisController, modifier: Modifier, fill: Boolean, moveInput: Boolean, onDelete: () -> Unit) {
    val c = gm
    val notation = LocalBoardPrefs.current.notation
    val blocks = remember(ctl.version, ctl.tree) { treeBlocks(ctl.tree) }
    Column(modifier.fillMaxWidth()) {
        Column(if (fill) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier) {
            EngineCard(ctl, notation)
            if (ctl.book.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.s3, vertical = Space.s2)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        Icon(GmIcons.icon("book"), null, tint = c.cls.book, modifier = Modifier.size(14.dp))
                        Text(t("analysis.opening.bookMoves").uppercase(Locale.forLanguageTag(LocalI18n.current.language.locale)), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.textSubtle, letterSpacing = 0.5.sp)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (b in ctl.book) {
                            Chip(onClick = { ctl.addMove(b.uci) }, contentDescription = listOfNotNull(b.san, b.name).joinToString(", ")) {
                                Text(formatSan(b.san, notation), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text)
                                b.name?.let { n ->
                                    Text(n.replace(Regex("^.*?:\\s*"), ""), fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                                }
                            }
                        }
                    }
                }
                Hairline()
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(horizontal = Space.s3, vertical = Space.s2)) {
                if (blocks.isEmpty()) {
                    MoveTreeEmpty(t("analysis.tree.empty"), t("analysis.tree.emptyHint"))
                } else {
                    MoveTreeView(blocks, ctl.cur.id, notation, onSelect = { ctl.select(it) }, followCurrent = fill)
                }
            }
            if (moveInput) {
                MoveInput(ctl.game.legal, { mv -> ctl.addMove(mv.uci) }, Modifier.padding(horizontal = Space.s3, vertical = Space.s2))
            }
        }
        if (ctl.cur.parent != null) {
            Hairline()
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
                if (ctl.inVariation) GmButton(t("analysis.tree.promote"), { ctl.promoteCurrent() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-up"))
                GmButton(t("analysis.tree.deleteFromHere"), onDelete, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"))
            }
        }
    }
}

@Composable
private fun EngineCard(ctl: AnalysisController, notation: String) {
    val c = gm
    val i18n = LocalI18n.current
    val fresh = ctl.fresh && ctl.lines.isNotEmpty()
    val top = ctl.lines.firstOrNull()
    val overHere = ctl.engineMessage != null && ctl.linesFen == ctl.cur.fen && ctl.barScore != null
    val scoreText = when {
        !ctl.engineOn -> "–"
        overHere -> if (ctl.barScore?.mate == 0) "#" else "½"
        fresh && top != null -> formatScore(top.score)
        else -> "0.0"
    }
    val scoreNeg = fresh && top != null && isNegScore(top.score)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.s3, vertical = Space.s2)) {
        Row(Modifier.fillMaxWidth().padding(bottom = Space.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmSwitch(ctl.engineOn, { ctl.setEngine(it) }, Modifier.semantics { contentDescription = i18n.t("analysis.engine.toggle") })
            Box(Modifier.graphicsLayer { alpha = if (ctl.engineOn) 1f else .45f }) {
                ScoreChip(if (scoreNeg) Score(cp = -1) else Score(cp = 1), text = scoreText, minWidth = 58.dp, fontSize = FontSize.md)
            }
            Column(Modifier.weight(1f)) {
                Text(t("analysis.engine.name"), fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.text)
                val npsText = when {
                    !ctl.engineOn || ctl.engineMessage != null -> ""
                    !fresh -> t("analysis.engine.thinking")
                    ctl.nps > 0 -> t("analysis.engine.nps", "nps" to compactNumber(ctl.nps, i18n.language.locale))
                    else -> ""
                }
                if (npsText.isNotEmpty()) Text(npsText, fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1)
            }
            val depthText = when {
                !ctl.engineOn -> t("analysis.engine.off")
                ctl.engineMessage != null -> "–"
                !fresh -> "…"
                else -> t("analysis.engine.depth", "depth" to ctl.depth)
            }
            DepthBadge(depthText, ctl.thinking && ctl.engineOn)
            GmButton(
                null,
                { ctl.showBest = !ctl.showBest },
                kind = ButtonKind.Ghost,
                size = ButtonSize.Small,
                icon = GmIcons.icon(if (ctl.showBest) "eye" else "eye-off"),
                contentDescription = t("analysis.engine.bestArrowToggle"),
            )
        }
        Column(Modifier.fillMaxWidth().heightIn(min = 96.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val msg = ctl.engineMessage
            when {
                !ctl.engineOn -> LinesMessage(t("analysis.engine.offMessage"))
                msg != null -> LinesMessage(msg)
                !fresh -> repeat(3) { SkeletonLine() }
                else -> for (l in ctl.lines) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 30.dp)
                            .clip(RoundedCornerShape(Radius.sm))
                            .clickable(role = Role.Button) { l.moves.firstOrNull()?.let { if (ctl.linesFen == ctl.cur.fen) ctl.addMove(it) } }
                            .semantics(mergeDescendants = true) { stateDescription = i18n.t("analysis.engine.playLine") }
                            .padding(horizontal = Space.s2, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s2),
                    ) {
                        ScoreChip(l.score)
                        Text(
                            numberedLine(l.san, ctl.cur.ply, notation, 14),
                            fontSize = FontSize.sm,
                            color = c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    Hairline()
}

@Composable
private fun DepthBadge(text: String, thinking: Boolean) {
    val c = gm
    Row(
        Modifier.height(22.dp).clip(CircleShape).background(c.surface3).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (thinking) {
            val tr = rememberInfiniteTransition(label = "pulse")
            val a by tr.animateFloat(.35f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "a")
            Box(Modifier.size(7.dp).clip(CircleShape).background(c.primary.copy(alpha = a)))
        }
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted, maxLines = 1)
    }
}

@Composable
private fun LinesMessage(text: String) {
    Text(text, fontSize = FontSize.sm, color = gm.textMuted, modifier = Modifier.padding(horizontal = Space.s2, vertical = Space.s3))
}

@Composable
private fun SkeletonLine() {
    val c = gm
    val tr = rememberInfiniteTransition(label = "skeleton")
    val a by tr.animateFloat(.5f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(horizontal = Space.s2, vertical = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)).background(c.surface3.copy(alpha = a)))
    }
}

/** `formatNumber(n, {notation: 'compact'})`: "1.2M". */
fun compactNumber(n: Long, localeTag: String): String = runCatching {
    val f = android.icu.text.CompactDecimalFormat.getInstance(Locale.forLanguageTag(localeTag), android.icu.text.CompactDecimalFormat.CompactStyle.SHORT)
    f.maximumFractionDigits = 1
    f.format(n)
}.getOrDefault(n.toString())

@Composable
private fun MentorTab(ctl: AnalysisController, mentor: MentorState, modifier: Modifier) {
    val api = LocalServices.current.api
    val i18n = LocalI18n.current
    val notation = LocalBoardPrefs.current.notation
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    MentorPanel(
        mentor,
        context = { ctl.mentorContext() },
        modifier = modifier.fillMaxWidth().padding(start = Space.s3, end = Space.s3, top = Space.s2, bottom = Space.s3),
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                GmButton(
                    t("analysis.mentor.ideasButton"),
                    {
                        if (!loading) {
                            loading = true
                            val fen = ctl.cur.fen
                            scope.launch {
                                try {
                                    val res: PositionIdeas = api.get("/api/mentor/position?fen=${Uri.encode(fen)}")
                                    val ideas = res.ideas.ifEmpty { listOf(i18n.t("analysis.mentor.ideasFallback")) }
                                    mentor.sayList(ideas, MentorKind.Idea, i18n.t("analysis.mentor.ideasTitle", "eval" to formatScore(res.eval)))
                                    if (res.bestLineSan.isNotEmpty()) {
                                        mentor.say(i18n.t("analysis.mentor.bestLine", "line" to numberedLine(res.bestLineSan, fenPly(fen), notation, 10)))
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    mentor.say(i18n.t("analysis.mentor.ideasError", "error" to (e.message ?: "")), MentorKind.Error)
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    },
                    size = ButtonSize.Small,
                    icon = GmIcons.icon("hint"),
                    enabled = !loading,
                )
                if (loading) Spinner(size = 18.dp)
            }
        },
    )
}

// ---- Dialogs ------------------------------------------------------------------------------

@Composable
private fun LoadDialog(ctl: AnalysisController, onDismiss: () -> Unit, onOpenGame: (Long) -> Unit) {
    val c = gm
    val api = LocalServices.current.api
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    var games by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var list by remember { mutableStateOf<List<GameSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(games) {
        if (games && list == null && error == null) {
            try {
                list = api.get<List<GameSummary>>("/api/games?limit=30")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: ""
            }
        }
    }
    GmDialog(
        t("analysis.load.title"),
        onDismiss,
        actions = {
            GmButton(t("analysis.load.cancel"), onDismiss, kind = ButtonKind.Ghost)
            GmButton(t("analysis.load.load"), {
                val v = text.trim()
                if (v.isEmpty()) {
                    toaster.show(i18n.t("analysis.load.pasteFirst"), ToastKind.Warning)
                } else if (if (looksLikeFen(v)) ctl.loadFen(v) else ctl.loadPgn(v)) {
                    onDismiss()
                }
            }, kind = ButtonKind.Primary)
        },
    ) {
        Segmented(listOf(false to t("analysis.load.tabPaste"), true to t("analysis.load.tabGames")), games, { games = it }, block = true, modifier = Modifier.fillMaxWidth())
        if (!games) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                GmTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = t("analysis.load.placeholder"),
                    singleLine = false,
                    minLines = 6,
                    mono = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
                Text(t("analysis.load.help"), fontSize = FontSize.sm, color = c.textMuted)
            }
        } else {
            val l = list
            val err = error
            when {
                err != null -> Callout(CalloutKind.Danger) { Text(err, color = c.text, fontSize = FontSize.sm) }
                l == null -> Text(t("analysis.load.loadingGames"), fontSize = FontSize.sm, color = c.textSubtle)
                l.isEmpty() -> Text(t("analysis.load.noGames"), fontSize = FontSize.sm, color = c.textSubtle)
                else -> Panel(Modifier.fillMaxWidth()) {
                    l.forEachIndexed { i, g ->
                        if (i > 0) Hairline()
                        ListRow(onClick = { onOpenGame(g.id) }) {
                            val (letter, kind) = loadResult(g, i18n)
                            ResultMark(letter, kind)
                            Column(Modifier.weight(1f)) {
                                Text(t("analysis.load.vs", "white" to g.white, "black" to g.black), fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(g.openingName, t("analysis.load.moves", "count" to (g.moveCount + 1) / 2), g.result).filter { it.isNotEmpty() }.joinToString(" · "),
                                    fontSize = FontSize.sm,
                                    color = c.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

/** W / L / ½ / – of a saved game for the load list (web `resultClass` / `resultLetter`). */
fun loadResult(g: GameSummary, i18n: I18n): Pair<String, Int> {
    val uc = g.userColor
    val kind = when {
        uc.isNullOrEmpty() || g.result == "*" || g.result == "1/2-1/2" -> 0
        (g.result == "1-0") == (uc == "white") -> 1
        else -> -1
    }
    val letter = when (kind) {
        1 -> i18n.t("analysis.load.resultWin")
        -1 -> i18n.t("analysis.load.resultLoss")
        else -> if (g.result == "*") "–" else "½"
    }
    return letter to kind
}

@Composable
private fun CopyDialog(ctl: AnalysisController, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val pgn = remember(ctl.version, ctl.headers) { ctl.pgn() }
    val fen = ctl.cur.fen
    GmDialog(
        t("analysis.copy.title"),
        onDismiss,
        actions = {
            GmButton(null, { shareText(context, pgn, i18n.t("analysis.copy.pgnLabel")) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("share"), contentDescription = t("common.share"))
            GmButton(t("analysis.copy.copyFen"), { copyToClipboard(context, fen); toaster.show(i18n.t("analysis.copy.fenCopied"), ToastKind.Success) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("copy"))
            GmButton(t("analysis.copy.copyPgn"), { copyToClipboard(context, pgn); toaster.show(i18n.t("analysis.copy.pgnCopied"), ToastKind.Success) }, kind = ButtonKind.Primary, icon = GmIcons.icon("copy"))
        },
    ) {
        Column {
            FieldLabel(t("analysis.copy.fenLabel"))
            MonoBox(fen)
        }
        Column {
            FieldLabel(t("analysis.copy.pgnLabel"))
            Box(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { MonoBox(pgn, fontSize = FontSize.xs) }
        }
    }
}

@Composable
private fun SaveDialog(ctl: AnalysisController, onDismiss: () -> Unit) {
    val c = gm
    val api = LocalServices.current.api
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    val hd = ctl.headers
    var white by remember { mutableStateOf(hd["White"]?.takeIf { it.isNotEmpty() && it != "?" } ?: i18n.t("analysis.save.white")) }
    var black by remember { mutableStateOf(hd["Black"]?.takeIf { it.isNotEmpty() && it != "?" } ?: i18n.t("analysis.save.black")) }
    var result by remember { mutableStateOf(hd["Result"]?.takeIf { it in listOf("*", "1-0", "0-1", "1/2-1/2") } ?: "*") }
    var notes by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val count = remember(ctl.version) { ctl.tree.mainline().size }
    GmDialog(
        t("analysis.save.title"),
        onDismiss,
        actions = {
            GmButton(t("analysis.save.cancel"), onDismiss, kind = ButtonKind.Ghost)
            GmButton(t("analysis.save.submit"), {
                if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            val g: GameRecord = api.post("/api/games", ctl.newGameBody(white, black, result, notes))
                            ctl.markSaved(g.id)
                            toaster.show(i18n.t("analysis.save.saved"), ToastKind.Success)
                            onDismiss()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toaster.show(i18n.t("analysis.save.error", "error" to (e.message ?: "")), ToastKind.Error)
                        } finally {
                            busy = false
                        }
                    }
                }
            }, kind = ButtonKind.Primary, icon = GmIcons.icon("save"), enabled = !busy)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Column(Modifier.weight(1f)) {
                FieldLabel(t("analysis.save.white"))
                GmTextField(white, { white = it.take(60) }, t("analysis.save.white"))
            }
            Column(Modifier.weight(1f)) {
                FieldLabel(t("analysis.save.black"))
                GmTextField(black, { black = it.take(60) }, t("analysis.save.black"))
            }
        }
        Column {
            FieldLabel(t("analysis.save.result"))
            Segmented(
                listOf("*" to t("analysis.save.unfinished"), "1-0" to "1-0", "0-1" to "0-1", "1/2-1/2" to "½-½"),
                result,
                { result = it },
                block = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Column {
            FieldLabel(t("analysis.save.notes"))
            GmTextField(notes, { notes = it.take(2000) }, t("analysis.save.notes"), placeholder = t("analysis.save.notesPlaceholder"), singleLine = false, minLines = 3, modifier = Modifier.fillMaxWidth())
        }
        Text(t("analysis.save.help", "count" to count), fontSize = FontSize.sm, color = c.textMuted)
    }
}
