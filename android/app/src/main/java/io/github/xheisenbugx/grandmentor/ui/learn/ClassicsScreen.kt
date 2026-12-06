package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmSwitch
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.game.Avatar
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.ListedMove
import io.github.xheisenbugx.grandmentor.ui.game.MoveList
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
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** `#/classics` (library) and `#/classics/:classicId` (narrated player). Web `pages/classics.js`. */
@Composable
fun ClassicsScreen(match: Match) {
    val id = match.params["classicId"]
    if (id == null) ClassicsLibrary(match.params) else ClassicPage(id)
}

@Composable
private fun themeLabel(slug: String) = t("classics.themes.$slug")

@Composable
private fun num(n: Int): String {
    val lang = LocalI18n.current.language
    return remember(n, lang) { NumberFormat.getIntegerInstance(Locale.forLanguageTag(lang.locale)).format(n) }
}

@Composable
private fun ClassicsError(message: String?, retry: (() -> Unit)?) {
    val nav = LocalNavigator.current
    if (retry != null) {
        EmptyState(t("classics.error.title"), message ?: t("classics.error.text"), icon = "alert", actionLabel = t("classics.error.retry"), actionIcon = "refresh", onAction = retry)
    } else {
        EmptyState(t("classics.error.title"), message ?: t("classics.error.text"), icon = "alert", actionLabel = t("classics.error.back"), onAction = { nav.go("#/classics") })
    }
}

// ============================================================================== library

@Composable
private fun ClassicsLibrary(query: Map<String, String>) {
    val services = LocalServices.current
    val lang = LocalI18n.current.language
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load<List<Classic>>>(Load.Loading) }
    LaunchedEffect(reload, lang) {
        state = Load.Loading
        state = try {
            Load.Ready(services.api.get<List<Classic>>("/api/classics"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.message)
        }
    }
    var level by rememberSaveable { mutableStateOf(query["level"]?.takeIf { it in CLASSIC_LEVELS } ?: "") }
    var theme by rememberSaveable { mutableStateOf(query["theme"] ?: "") }
    var era by rememberSaveable { mutableStateOf(query["era"]?.takeIf { it in CLASSIC_ERAS } ?: "") }
    var q by rememberSaveable { mutableStateOf("") }
    val filter = ClassicFilter(level, theme, era, q)
    LazyPage { width ->
        pageItem("header") {
            Breadcrumbs(listOf(Crumb(t("classics.learn"), "#/learn"), Crumb(t("classics.title"))))
            PageHeader(t("classics.title"), t("classics.subtitle"), GmIcons.icon("book"), Modifier.padding(bottom = Space.s5))
        }
        when (val s = state) {
            Load.Loading, Load.NotFound -> pageItem("loading") { LoadingBlock(t("classics.loadingList")) }
            is Load.Failed -> pageItem("error") { ClassicsError(s.message) { reload++ } }
            is Load.Ready -> {
                val games = s.value
                if (games.isEmpty()) {
                    pageItem("empty") { EmptyState(t("classics.empty.title"), t("classics.empty.text"), emoji = "📜") }
                } else {
                    pageItem("stats") { LibraryStats(games, width) }
                    pageItem("filters") {
                        LibraryFilters(
                            games, filter, width,
                            setLevel = { level = it }, setEra = { era = it }, setTheme = { theme = it }, setQ = { q = it.take(CLASSIC_MAX_SEARCH) },
                        )
                    }
                    val list = games.filter { classicMatches(it, filter) }
                    if (list.isEmpty()) {
                        pageItem("nomatch") {
                            EmptyState(
                                t("classics.noMatch.title"), t("classics.noMatch.text"), icon = "filter",
                                actionLabel = t("classics.noMatch.clear"), actionKind = ButtonKind.Secondary,
                                onAction = { level = ""; theme = ""; era = ""; q = "" },
                            )
                        }
                    } else {
                        val cols = gridColumns(width, 260.dp)
                        list.chunked(cols).forEachIndexed { i, row ->
                            pageItem("row-$i-$cols-${row.first().id}") {
                                Box(Modifier.padding(bottom = Space.s4)) {
                                    GridRow(row, cols) { ClassicCard(it, compact = cols == 1) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryStats(games: List<Classic>, width: Dp) {
    val read = games.count { it.progress?.completed == true }
    val totalQ = games.sumOf { it.questionCount }
    val answers = games.flatMap { it.progress?.answers.orEmpty() }
    val correct = answers.count { it.correct }
    val pct = if (games.isEmpty()) 0 else (read * 100.0 / games.size).roundToInt()
    val narrow = width < 600.dp
    val size = if (narrow) FontSize.lg else FontSize.x2l
    val label = t("classics.stats.read")
    val items = listOf<@Composable (Modifier) -> Unit>(
        { m ->
            StatTile(label, t("classics.stats.of", "done" to num(read), "total" to num(games.size)), m, valueSize = size) {
                ProgressBar(pct / 100f, Modifier.padding(top = Space.s2).semantics { contentDescription = "$label $pct%" }, height = 6.dp)
            }
        },
        { m -> StatTile(t("classics.stats.answered"), t("classics.stats.of", "done" to num(answers.size), "total" to num(totalQ)), m, valueSize = size) },
        { m -> StatTile(t("classics.stats.correct"), num(correct), m, valueSize = size) },
    )
    if (narrow) {
        // One card with three columns on phones (the web's stat row wraps into a tall stack).
        GmCard(Modifier.fillMaxWidth().padding(bottom = Space.s4), padding = androidx.compose.foundation.layout.PaddingValues(Space.s4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) { items.forEach { it(Modifier.weight(1f)) } }
        }
    } else {
        Box(Modifier.padding(bottom = Space.s4)) {
            GridRow(items, 3, Space.s3) { content -> GmCard(Modifier.fillMaxWidth()) { content(Modifier) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilters(
    games: List<Classic>,
    f: ClassicFilter,
    width: Dp,
    setLevel: (String) -> Unit,
    setEra: (String) -> Unit,
    setTheme: (String) -> Unit,
    setQ: (String) -> Unit,
) {
    val c = gm
    val i18n = LocalI18n.current
    val themes = remember(games, i18n) {
        games.flatMap { it.themes }.distinct().sortedWith(compareBy(java.text.Collator.getInstance(Locale.forLanguageTag(i18n.language.locale))) { i18n.t("classics.themes.$it") })
    }
    GmCard(Modifier.fillMaxWidth().padding(bottom = Space.s5)) {
        val narrow = width < 720.dp
        val levelSeg = @Composable { m: Modifier ->
            val label = t("classics.filters.level")
            val opts = listOf("" to t("classics.filters.all")) + CLASSIC_LEVELS.map { it to t("classics.levels.$it") }
            if (narrow) {
                // Chips wrap instead of truncating the level names on phones.
                FlowRow(m.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    for ((k, v) in opts) FilterChip(v, f.level == k, { setLevel(k) })
                }
            } else {
                Segmented(opts, f.level, setLevel, m.semantics { contentDescription = label })
            }
        }
        val eraPick = @Composable { m: Modifier ->
            var open by remember { mutableStateOf(false) }
            Box(m) {
                GmButton(
                    if (f.era.isEmpty()) t("classics.filters.allEras") else t("classics.eras.${f.era}"),
                    { open = true }, block = true, icon = GmIcons.icon("chevron-down"),
                    contentDescription = t("classics.filters.era"),
                )
                DropdownMenu(open, { open = false }, containerColor = c.surface2) {
                    for (e in listOf("") + CLASSIC_ERAS) {
                        DropdownMenuItem(
                            text = { Text(if (e.isEmpty()) t("classics.filters.allEras") else t("classics.eras.$e"), color = if (e == f.era) c.primaryText else c.text) },
                            onClick = { open = false; setEra(e) },
                        )
                    }
                }
            }
        }
        val search = @Composable { m: Modifier ->
            GmTextField(f.q, setQ, t("classics.filters.searchAria"), m, placeholder = t("classics.filters.search"), leadingIcon = GmIcons.icon("search"))
        }
        if (narrow) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                levelSeg(Modifier.fillMaxWidth())
                eraPick(Modifier.fillMaxWidth())
                search(Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                levelSeg(Modifier)
                eraPick(Modifier.widthIn(min = 200.dp, max = 260.dp))
                search(Modifier.weight(1f))
            }
        }
        FlowRow(
            Modifier.padding(top = Space.s3).semantics { contentDescription = i18n.t("classics.filters.theme") },
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
            verticalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            FilterChip(t("classics.filters.allThemes"), f.theme.isEmpty(), { setTheme("") })
            for (th in themes) FilterChip(themeLabel(th), f.theme == th, { setTheme(if (f.theme == th) "" else th) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassicCard(g: Classic, compact: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val p = g.progress
    val done = p?.completed == true
    val started = !done && p != null && p.maxPly > 0
    val fullMoves = (g.plies + 1) / 2
    val board = @Composable { m: Modifier ->
        Box(m) {
            MiniBoard(g.keyFen, Modifier.fillMaxWidth(), flipped = g.orientation == "black", description = t("classics.card.boardAria", "title" to g.title))
            if (done) {
                Row(
                    Modifier.align(Alignment.TopEnd).padding(Space.s2).clip(CircleShape).background(c.primaryFill).padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Text(t("classics.card.read"), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
    val body = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${g.year} · ${g.event}", fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(g.title, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            val vs = t("classics.vs")
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "${g.white} $vs ${g.black}" }) {
                PlayerLine(g.white, true)
                PlayerLine(g.black, false)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LevelPill(g.level, "classics.levels")
                Pill(g.result.replace("1/2-1/2", "½-½"))
                g.themes.take(2).forEach { Pill(themeLabel(it), bg = c.accentSoft, fg = c.accentText) }
            }
            Text(
                "${t("classics.card.moves", "count" to fullMoves)} · ${t("classics.card.questions", "count" to g.questionCount)}",
                fontSize = FontSize.sm, color = c.textSubtle,
            )
            if (started) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    ProgressBar(minOf(1f, p!!.maxPly.toFloat() / maxOf(1, g.plies)), Modifier.weight(1f), height = 6.dp)
                    Text(t("classics.card.inProgress", "move" to (p.maxPly + 1) / 2, "total" to fullMoves), fontSize = FontSize.xs, color = c.textMuted)
                }
            }
        }
    }
    GmCard(Modifier.fillMaxWidth().then(if (done) Modifier.alpha(0.92f) else Modifier), padding = androidx.compose.foundation.layout.PaddingValues(if (compact) Space.s3 else Space.s4), onClick = { nav.go("#/classics/${encodeSeg(g.id)}") }) {
        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                board(Modifier.width(112.dp))
                body(Modifier.weight(1f))
            }
        } else {
            board(Modifier.fillMaxWidth())
            body(Modifier.padding(top = Space.s3))
        }
    }
}

@Composable
private fun PlayerLine(name: String, white: Boolean) {
    val c = gm
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (white) Color(0xFFF4F4F4) else Color(0xFF1E1E1E)).border(1.dp, c.borderStrong, CircleShape))
        Text(name, fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ============================================================================== player

@Composable
private fun ClassicPage(id: String) {
    val services = LocalServices.current
    val lang = LocalI18n.current.language
    var state by remember { mutableStateOf<Load<Pair<Classic, ClassicLine>>>(Load.Loading) }
    LaunchedEffect(id, lang) {
        state = Load.Loading
        state = try {
            val g = services.api.get<Classic>("/api/classics/${encodeSeg(id)}")
            Load.Ready(g to withContext(Dispatchers.Default) { ClassicLine.of(g.uci) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 404) Load.NotFound else Load.Failed(e.message)
        } catch (e: Exception) {
            Load.Failed(e.message)
        }
    }
    when (val s = state) {
        Load.Loading -> FixedPage { LoadingBlock(t("classics.loading"), Modifier.padding(top = Space.s8)) }
        Load.NotFound -> FixedPage {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                EmptyStateLink(t("classics.notFound.title"), t("classics.notFound.text"), emoji = "🔍", actionLabel = t("classics.error.back"), href = "#/classics")
            }
        }
        is Load.Failed -> FixedPage { Column(Modifier.verticalScroll(rememberScrollState())) { ClassicsError(s.message, null) } }
        is Load.Ready -> ClassicPlayerView(s.value.first, s.value.second)
    }
}

@Composable
private fun ClassicPlayerView(game: Classic, line: ClassicLine) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val i18n by rememberUpdatedState(LocalI18n.current)
    val toaster by rememberUpdatedState(LocalToaster.current)
    val notation by rememberUpdatedState(LocalBoardPrefs.current.notation)
    val p = remember(game, line) { ClassicPlayer(game, line, services, scope, { i18n }, { toaster }, { notation }) }
    DisposableEffect(p) {
        p.start()
        onDispose { p.dispose() }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BoardPanelLayout(
        modifier = Modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && classicKey(p, e.key) }
            .focusable(),
        top = { PlayerHead(p) },
        above = { w -> SideBar(p, if (p.orientation == Side.White) Side.Black else Side.White, w) },
        board = { side -> ClassicBoard(p, side) },
        below = { w -> SideBar(p, p.orientation, w) },
        panel = { mod, wide -> ClassicPanel(p, mod, wide) },
        chrome = 120.dp,
        leading = if (p.evalOn) 28.dp else 0.dp,
    )
}

/** ← → step, Home / End, Space play/pause, F flip (web keydown handler). */
private fun classicKey(p: ClassicPlayer, key: Key): Boolean {
    when (key) {
        Key.DirectionLeft -> if (p.cur > 0) p.userGo(p.cur - 1)
        Key.DirectionRight -> { p.stopPlay(); p.stepForward() }
        Key.MoveHome -> p.userGo(0)
        Key.MoveEnd -> if (!p.blocked) p.userGo(p.n)
        Key.Spacebar -> if (!p.blocked) p.togglePlay()
        Key.F -> p.flip()
        else -> return false
    }
    return true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerHead(p: ClassicPlayer) {
    val c = gm
    val nav = LocalNavigator.current
    val g = p.game
    Column(Modifier.fillMaxWidth().padding(bottom = Space.s3)) {
        Breadcrumbs(listOf(Crumb(t("classics.learn"), "#/learn"), Crumb(t("classics.title"), "#/classics")))
        Text(g.title, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() })
        Text(
            listOf("${g.white} ${t("classics.vs")} ${g.black}", "${g.event}, ${g.year}", g.opening).filter { it.isNotBlank() }.joinToString("  ·  "),
            fontSize = FontSize.sm, color = c.textMuted,
        )
        Text(t("classics.results.${g.result}"), fontSize = FontSize.sm, color = c.text, fontWeight = FontWeight.SemiBold)
        FlowRow(Modifier.padding(top = Space.s2), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("classics.player.playPosition"), { nav.go(p.playHref) }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("robot"))
            GmButton(t("classics.player.openAnalysis"), { nav.go(p.analysisHref) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("analysis"))
        }
    }
}

/** `.cl-player-bar`: king avatar, name, colour and the game result for that side. */
@Composable
private fun SideBar(p: ClassicPlayer, side: Side, width: Dp) {
    val c = gm
    val white = side == Side.White
    Row(
        Modifier.width(width).height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) {
            PieceImage(if (white) "wK" else "bK", 28.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(if (white) p.game.white else p.game.black, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t(if (white) "classics.player.white" else "classics.player.black"), fontSize = FontSize.xs, color = c.textSubtle)
        }
        Text(resultPart(p.game.result, white), fontSize = FontSize.lg, fontWeight = FontWeight.Black, color = c.textMuted)
    }
}

@Composable
private fun ClassicBoard(p: ClassicPlayer, side: Dp) {
    val legal = remember(p.boardFen, p.interactiveSide) {
        val s = p.interactiveSide
        val g = if (s == null) null else chessAt(p.boardFen)
        if (g == null || g.turn != s) emptyList() else g.legal
    }
    val inCheck = remember(p.boardFen) { chessAt(p.boardFen)?.state?.check == true }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.evalOn) {
            EvalBar(
                p.score, Modifier.width(20.dp).height(side), orientation = p.orientation,
                mateWinner = if (p.score?.mate == 0) sideToMove(p.fen).other else null,
            )
        }
        ChessBoard(
            fen = p.boardFen,
            modifier = Modifier.size(side),
            orientation = p.orientation,
            legalMoves = legal,
            onMove = { mv -> p.onUserMove(mv) },
            lastMove = p.boardLast?.let { it.from to it.to },
            inCheck = inCheck,
            arrows = p.arrows,
            highlights = p.highlights,
        )
    }
}

// ------------------------------------------------------------------------------ panel

@Composable
private fun ClassicPanel(p: ClassicPlayer, modifier: Modifier, wide: Boolean) {
    val c = gm
    val moves = p.line.sans.map { ListedMove(it) }
    if (!wide) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Controls(p)
            Narration(p)
            Panel {
                Moments(p)
                if (p.chips.isNotEmpty()) HorizontalDivider(color = c.divider, thickness = 1.dp)
                MoveList(moves, p.cur, { ply -> p.userGo(ply) }, Modifier.fillMaxWidth(), strip = true)
            }
        }
        return
    }
    // Wide: one mentor card whose body (narration, then key moments) scrolls, above a move list that
    // always keeps ~6 rows. The card itself is never clipped; its body fades where there is more.
    val keyboard = hasHardwareKeyboard()
    MinMiddleColumn(
        middleMin = 200.dp,
        gap = Space.s3,
        topMin = 200.dp,
        modifier = modifier,
        top = { Narration(p, wide = true) },
        middle = {
            Panel(Modifier.fillMaxSize()) {
                MoveList(moves, p.cur, { ply -> p.userGo(ply) }, Modifier.weight(1f).fillMaxWidth())
            }
        },
        bottom = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Controls(p)
                if (keyboard) Text(t("classics.player.keysHelp"), fontSize = FontSize.xs, color = c.textSubtle)
            }
        },
    )
}

/** The mentor card. [wide]: its body scrolls and also holds the key moments (narrow shows them with the moves). */
@Composable
private fun Narration(p: ClassicPlayer, wide: Boolean = false) {
    val c = gm
    val a = p.activeQ
    Panel {
        PanelHeader {
            Avatar("🎓", size = 28)
            Column(Modifier.weight(1f)) {
                Text(t("classics.player.mentor"), fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.sm)
                Text(
                    when {
                        a != null -> t("classics.question.title")
                        p.cur == 0 -> t("classics.player.intro")
                        else -> t("classics.player.after", "move" to p.moveLabel(p.cur))
                    },
                    fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(t("classics.player.moveOf", "move" to (p.cur + 1) / 2, "total" to (p.n + 1) / 2), fontSize = FontSize.sm, color = c.textSubtle)
        }
        val label = t("classics.player.progressAria")
        ProgressBar(if (p.n == 0) 0f else p.cur.toFloat() / p.n, Modifier.semantics { contentDescription = label }, height = 3.dp)
        val note: @Composable () -> Unit = {
            Column(
                Modifier
                    .padding(Space.s3)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                if (a != null) QuestionView(p, a) else NoteView(p)
            }
        }
        if (!wide) {
            note()
        } else {
            val scroll = rememberScrollState()
            LaunchedEffect(p.cur, a?.q?.ply) { scroll.scrollTo(0) }
            FadingScrollColumn(scroll, c.surface, Modifier.weight(1f, fill = false)) {
                note()
                if (p.chips.isNotEmpty()) {
                    HorizontalDivider(color = c.divider, thickness = 1.dp)
                    Moments(p)
                }
            }
        }
    }
}

/** `.cl-bubble`: a mentor speech bubble with an optional key-moment label. */
@Composable
private fun MentorBubble(text: String, kind: FbKind = FbKind.Info, label: String? = null, stale: Boolean = false) {
    val c = gm
    val (bg, edge) = when (kind) {
        FbKind.Good -> c.primarySoft to c.primary
        FbKind.Warn -> c.gold.copy(alpha = 0.12f) to c.gold
        else -> c.surface2 to c.accent
    }
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = Radius.lg)
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (stale) 0.6f else 1f)
            .clip(shape)
            .background(bg)
            .border(1.dp, edge.copy(alpha = 0.35f), shape)
            .padding(Space.s3),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!label.isNullOrEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(GmIcons.icon("star"), null, tint = c.gold, modifier = Modifier.size(14.dp))
                Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.gold)
            }
        }
        MdText(text)
    }
}

@Composable
private fun NoteView(p: ClassicPlayer) {
    val c = gm
    val nav = LocalNavigator.current
    val exact = p.exactNote
    val note = p.note
    if (note != null) MentorBubble(note.text, label = note.label, stale = exact == null)
    if (exact == null && p.cur > 0) Text(t("classics.player.keepWatching"), fontSize = FontSize.sm, color = c.textSubtle)
    if (p.cur == 0) {
        val resume = p.resumePly
        if (resume > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text(t("classics.player.welcomeBack", "move" to (resume + 1) / 2), fontSize = FontSize.sm, color = c.textMuted)
                GmButton(t("classics.player.resume", "move" to (resume + 1) / 2), { p.userGo(resume) }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
            }
        } else {
            Text(t("classics.player.start"), fontSize = FontSize.sm, color = c.textSubtle)
        }
    }
    if (p.cur == p.n && p.n > 0) {
        @OptIn(ExperimentalLayoutApi::class)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.gold.copy(alpha = 0.10f)).border(1.dp, c.gold.copy(alpha = 0.4f), RoundedCornerShape(Radius.md)).padding(Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(GmIcons.icon("trophy"), null, tint = c.gold, modifier = Modifier.size(18.dp))
                Text(t("classics.done.title"), fontWeight = FontWeight.Bold, color = c.text)
            }
            Text(t("classics.done.text", "title" to p.game.title), fontSize = FontSize.sm, color = c.text)
            if (p.questions.isNotEmpty()) Text(t("classics.done.score", "correct" to p.firstCorrect, "total" to p.questions.size), fontSize = FontSize.sm, color = c.textMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                p.nextGameId?.let { next ->
                    GmButton(t("classics.done.next"), { nav.go("#/classics/${encodeSeg(next)}") }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"))
                }
                GmButton(t("classics.done.replay"), { p.userGo(0) }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
                GmButton(t("classics.done.library"), { nav.go("#/classics") }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionView(p: ClassicPlayer, a: ClassicQ) {
    val c = gm
    val q = a.q
    val white = sideToMove(p.line.fens[q.ply - 1]) == Side.White
    val aria = t("classics.question.answerAria")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(c.accentSoft.copy(alpha = if (a.done) 0.4f else 1f))
            .border(1.dp, c.accent.copy(alpha = 0.4f), RoundedCornerShape(Radius.md))
            .semantics { contentDescription = aria }
            .padding(Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(GmIcons.icon("help"), null, tint = c.accentText, modifier = Modifier.size(18.dp))
            Text(t("classics.question.title"), fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f))
            TurnSquare(white, round = true)
            Text(t(if (white) "classics.question.whiteToPlay" else "classics.question.blackToPlay"), fontSize = FontSize.sm, color = c.textMuted)
        }
        MdText(q.prompt.ifEmpty { t("classics.question.prompt") })
        if (a.hintShown && !q.hint.isNullOrEmpty() && !a.done) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(GmIcons.icon("hint"), null, tint = c.gold, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                MdText(q.hint, Modifier.weight(1f), fontSize = FontSize.sm)
            }
        }
        a.feedback?.let { (kind, text) -> Callout(kind, text) }
        if (a.done) MentorBubble(q.explanation, kind = if (a.revealed) FbKind.Warn else FbKind.Good)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            if (a.done) {
                GmButton(t("classics.question.continue"), { p.continueAfterQuestion() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"))
            } else {
                if (!q.hint.isNullOrEmpty()) GmButton(t("classics.question.hint"), { p.showHint() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("hint"))
                GmButton(t("classics.question.showMe"), { p.reveal() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("eye"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Moments(p: ClassicPlayer) {
    val c = gm
    val chips = p.chips
    if (chips.isEmpty()) return
    Column(Modifier.padding(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(GmIcons.icon("star"), null, tint = c.textSubtle, modifier = Modifier.size(14.dp))
            Text(t("classics.player.keyMoments").uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = c.textSubtle)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (ch in chips) {
                val q = ch.question
                val active = p.chipActive(ch)
                val answered = q != null && p.isAnswered(q)
                val title = if (q != null) p.moveLabel(q.ply) else if (ch.ply > 0) p.moveLabel(ch.ply) else t("classics.player.intro")
                Row(
                    Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(if (active) c.primarySoft else if (q != null) c.accentSoft else c.surface2)
                        .border(1.dp, if (active) c.primary.copy(alpha = 0.6f) else c.border, CircleShape)
                        .clickable(role = Role.Button) { if (q != null) p.openQuestion(q) else p.userGo(ch.ply) }
                        .semantics { selected = active; contentDescription = "${ch.label}, $title" }
                        .padding(horizontal = Space.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        GmIcons.icon(if (q != null) (if (answered) "check" else "help") else "star"), null,
                        tint = if (q != null) c.accentText else c.gold, modifier = Modifier.size(14.dp),
                    )
                    Text(ch.label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (answered) c.textMuted else c.text, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Controls(p: ClassicPlayer) {
    val c = gm
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)) {
            GmButton(null, { p.userGo(0) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("first"), contentDescription = t("classics.player.first"), enabled = p.cur > 0 || p.activeQ != null)
            GmButton(null, { p.userGo(p.cur - 1) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("chevron-left"), contentDescription = t("classics.player.prev"), enabled = p.cur > 0)
            GmButton(
                if (p.playing) t("classics.player.pause") else t("classics.player.play"), { p.togglePlay() },
                Modifier.weight(1f, fill = false).widthIn(min = 120.dp),
                kind = ButtonKind.Primary, icon = GmIcons.icon(if (p.playing) "pause" else "play"),
                enabled = !p.blocked && (p.cur < p.n || p.playing),
            )
            GmButton(null, { p.next() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("chevron-right"), contentDescription = t("classics.player.next"), enabled = p.cur < p.n && !p.blocked)
            GmButton(null, { p.userGo(p.n) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("last"), contentDescription = t("classics.player.last"), enabled = p.cur < p.n && !p.blocked)
            GmButton(null, { p.flip() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("flip"), contentDescription = t("classics.player.flip"))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            val speedLabel = t("classics.player.speed")
            Segmented(
                CLASSIC_SPEEDS.keys.map { it to t("classics.player.speeds.$it") }, p.speed, { p.changeSpeed(it) },
                Modifier.weight(1f).semantics { contentDescription = speedLabel }, block = true,
            )
            val help = t("classics.player.evalBarHelp")
            Row(
                Modifier.clip(RoundedCornerShape(Radius.sm)).clickable(role = Role.Switch) { p.changeEval(!p.evalOn) }.semantics { contentDescription = help }.padding(4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                GmSwitch(p.evalOn, { p.changeEval(it) })
                Text(t("classics.player.evalBar"), fontSize = FontSize.sm, color = c.textMuted)
            }
        }
    }
}

