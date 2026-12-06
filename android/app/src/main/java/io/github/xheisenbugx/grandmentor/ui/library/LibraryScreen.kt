package io.github.xheisenbugx.grandmentor.ui.library

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.errorText
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.core.put
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.analysis.Chip
import io.github.xheisenbugx.grandmentor.ui.analysis.EmptyState
import io.github.xheisenbugx.grandmentor.ui.analysis.FieldLabel
import io.github.xheisenbugx.grandmentor.ui.analysis.GamePatch
import io.github.xheisenbugx.grandmentor.ui.analysis.GameRecord
import io.github.xheisenbugx.grandmentor.ui.analysis.GameSummary
import io.github.xheisenbugx.grandmentor.ui.analysis.GmDialog
import io.github.xheisenbugx.grandmentor.ui.analysis.MiniBoard
import io.github.xheisenbugx.grandmentor.ui.analysis.PgnBody
import io.github.xheisenbugx.grandmentor.ui.analysis.ResultMark
import io.github.xheisenbugx.grandmentor.ui.analysis.Spinner
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import java.util.Locale

/** The page's data (web `state`), loaded page by page; one list request at a time. */
@Stable
private class LibraryState(private val api: Api, private val scope: CoroutineScope, private val i18n: () -> I18n) {
    var search by mutableStateOf(LibraryFilters.search)
    var outcome by mutableStateOf(LibraryFilters.outcome)
    var botId by mutableStateOf(LibraryFilters.botId)
    var favorite by mutableStateOf(LibraryFilters.favorite)
    var sort by mutableStateOf(LibraryFilters.sort)
    var games by mutableStateOf<List<GameSummary>>(emptyList())
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var bots by mutableStateOf<List<Bot>>(emptyList())
    var botsById by mutableStateOf<Map<String, Bot>>(emptyMap())
    private var offset = 0
    private var job: Job? = null

    val filtered: Boolean get() = search.isNotEmpty() || botId.isNotEmpty() || favorite || outcome != "all"

    fun reload() = loadPage(true)

    fun loadPage(reset: Boolean) {
        job?.cancel()
        if (reset) {
            offset = 0
            games = emptyList()
        }
        loading = true
        job = scope.launch {
            try {
                val rows: List<GameSummary> = api.get(gamesQuery(search, botId, favorite, offset))
                val seen = games.mapTo(HashSet()) { it.id }
                val add = rows.filter { seen.add(it.id) }.map { g -> g.copy(tags = g.tags.filter { it.isNotEmpty() }) }
                games = games + add
                offset += rows.size
                hasMore = rows.size == PAGE_SIZE && games.size < MAX_LOADED
                error = null
                loading = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: i18n().t("library.errors.load")
                loading = false
            }
        }
    }

    fun clearFilters() {
        LibraryFilters.clear()
        search = ""
        outcome = "all"
        botId = ""
        favorite = false
        reload()
    }

    fun replace(g: GameSummary) {
        games = games.map { if (it.id == g.id) g else it }
    }

    fun remove(id: Long) {
        games = games.filter { it.id != id }
        offset = maxOf(0, offset - 1)
    }
}

/**
 * `#/library` (web `pages/library.js`): saved games with search, result / opponent / favourite
 * filters, sort, board thumbnails, favourite star, notes & tags, PGN download / import and delete.
 */
@Composable
fun LibraryScreen(@Suppress("UNUSED_PARAMETER") match: Match) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { LibraryState(services.api, scope, { i18n }) }
    var editing by remember { mutableStateOf<GameSummary?>(null) }
    var deleting by remember { mutableStateOf<GameSummary?>(null) }
    var importing by remember { mutableStateOf(false) }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    val locale = Locale.forLanguageTag(i18n.language.locale)

    LaunchedEffect(Unit) {
        st.reload()
        runCatching { services.api.get<List<Bot>>("/api/bots") }.getOrNull()?.let { bots ->
            st.bots = bots
            st.botsById = bots.associateBy { it.id }
        }
    }
    // Search: debounced like the web (280 ms).
    var searchText by remember { mutableStateOf(st.search) }
    LaunchedEffect(searchText) {
        if (searchText.trim() == st.search) return@LaunchedEffect
        delay(280)
        st.search = searchText.trim()
        LibraryFilters.search = st.search
        st.reload()
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-chess-pgn")) { uri ->
        val id = downloadId
        downloadId = null
        if (uri == null || id == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val r = services.api.call("GET", "/api/games/$id/pgn")
                if (!r.ok) throw ApiException(r.status, errorText(r))
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(r.body.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException()
                }
                toaster.show(i18n.t("android.analysis.library.downloaded"), ToastKind.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toaster.show(i18n.t("android.analysis.library.downloadError"), ToastKind.Error)
            }
        }
    }

    fun toggleFav(g: GameSummary) {
        val next = !g.favorite
        st.replace(g.copy(favorite = next))
        scope.launch {
            try {
                val rec: GameRecord = services.api.put("/api/games/${g.id}", GamePatch(favorite = next))
                st.replace(st.games.firstOrNull { it.id == g.id }?.copy(favorite = next, updatedAt = rec.updatedAt.ifEmpty { g.updatedAt }) ?: return@launch)
                if (st.favorite && !next) st.remove(g.id)
                toaster.show(i18n.t(if (next) "library.toast.favAdded" else "library.toast.favRemoved"), ToastKind.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                st.replace(g.copy(favorite = !next))
                toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("library.toast.favError"), ToastKind.Error)
            }
        }
    }

    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pad = pagePad(maxWidth)
            val narrow = maxWidth < 560.dp
            val medium = maxWidth < 860.dp
            val visible = remember(st.games, st.outcome, st.sort) { visibleGames(st.games, st.outcome, st.sort) }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = pad, vertical = Space.s6),
                verticalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                item(key = "header") {
                    LibraryHeader(narrow) { importing = true }
                }
                item(key = "filters") {
                    Filters(st, searchText, { searchText = it.take(100) }, narrow)
                }
                when {
                    st.loading && st.games.isEmpty() -> items(5, key = { "sk$it" }) { SkeletonRow() }
                    st.error != null && st.games.isEmpty() -> item(key = "error") {
                        EmptyState(t("library.errors.loadTitle"), text = st.error, icon = "wifi-off") {
                            GmButton(t("library.errors.retry"), { st.reload() }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                        }
                    }
                    else -> {
                        item(key = "summary") { Summary(st, visible.size) }
                        if (visible.isEmpty()) {
                            item(key = "empty") {
                                if (st.filtered) {
                                    EmptyState(t("library.empty.filteredTitle"), text = t("library.empty.filteredText"), icon = "filter") {
                                        GmButton(t("library.empty.clearFilters"), {
                                            searchText = ""
                                            st.clearFilters()
                                        }, kind = ButtonKind.Secondary)
                                    }
                                } else {
                                    EmptyState(t("library.empty.title"), text = t("library.empty.text"), emoji = "♟️") {
                                        GmButton(t("library.empty.playBot"), { nav.go("#/play") }, kind = ButtonKind.Primary, icon = GmIcons.icon("play"))
                                    }
                                }
                            }
                        }
                        items(visible, key = { it.id }) { g ->
                            GameRow(
                                g, st.botsById, narrow, medium, locale,
                                onOpen = { nav.go("#/review/${g.id}") },
                                onAnalyze = { nav.go("#/analysis?game=${g.id}") },
                                onFav = { toggleFav(g) },
                                onDownload = {
                                    downloadId = g.id
                                    saveLauncher.launch("grandmentor-game-${g.id}.pgn")
                                },
                                onEdit = { editing = g },
                                onDelete = { deleting = g },
                            )
                        }
                        if (st.hasMore) {
                            item(key = "more") {
                                Box(Modifier.fillMaxWidth().padding(top = Space.s5), contentAlignment = Alignment.Center) {
                                    GmButton(t("library.loadMore"), { if (!st.loading) st.loadPage(false) }, kind = ButtonKind.Secondary, enabled = !st.loading)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { g ->
        EditDialog(g, st.botsById, onDismiss = { editing = null }) { patch, rec ->
            st.replace(g.copy(notes = patch.notes.orEmpty(), tags = patch.tags.orEmpty(), updatedAt = rec?.updatedAt?.ifEmpty { null } ?: g.updatedAt))
            editing = null
            toaster.show(i18n.t("library.edit.saved"), ToastKind.Success)
        }
    }
    deleting?.let { g ->
        ConfirmDialog(
            title = t("library.delete.title"),
            message = t("library.delete.message", "title" to gameTitle(g, st.botsById, i18n)),
            confirmLabel = t("library.delete.confirm"),
            danger = true,
            onConfirm = {
                deleting = null
                scope.launch {
                    try {
                        val r = services.api.call("DELETE", "/api/games/${g.id}")
                        if (!r.ok) throw ApiException(r.status, errorText(r))
                        st.remove(g.id)
                        toaster.show(i18n.t("library.delete.done"), ToastKind.Success)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("library.delete.error"), ToastKind.Error)
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }
    if (importing) {
        ImportDialog(onDismiss = { importing = false }, onImported = { importing = false; st.reload() })
    }
}

@Composable
private fun LibraryHeader(narrow: Boolean, onImport: () -> Unit) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(bottom = Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.lg)).background(c.primarySoft), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon("library"), null, tint = c.primaryText, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(t("library.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() })
            Text(t("library.subtitle"), fontSize = FontSize.sm, color = c.textMuted)
        }
        if (!narrow) GmButton(t("library.importPgn"), onImport, kind = ButtonKind.Primary, icon = GmIcons.icon("upload"))
    }
    if (narrow) {
        GmButton(t("library.importPgn"), onImport, Modifier.fillMaxWidth(), kind = ButtonKind.Primary, icon = GmIcons.icon("upload"), block = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(st: LibraryState, searchText: String, onSearch: (String) -> Unit, narrow: Boolean) {
    val c = gm
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(Space.s4)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            GmTextField(
                value = searchText,
                onValueChange = onSearch,
                label = t("library.search.label"),
                placeholder = t("library.search.placeholder"),
                leadingIcon = GmIcons.icon("search"),
                modifier = Modifier.fillMaxWidth(),
            )
            Segmented(
                listOf("all" to t("library.filter.all"), "win" to t("library.filter.won"), "loss" to t("library.filter.lost"), "draw" to t("library.filter.drawn")),
                st.outcome,
                { st.outcome = it; LibraryFilters.outcome = it },
                block = true,
                modifier = Modifier.fillMaxWidth().semanticsLabel(t("library.filter.label")),
            )
            val botOptions = listOf("" to t("library.filter.allOpponents")) +
                st.bots.sortedBy { it.elo }.map { it.id to "${it.avatar} ${it.name} (${it.elo})".trim() }
            val sortOptions = SORT_KEYS.map { it to t("library.sort.$it") }
            val fav: @Composable (Modifier) -> Unit = { m ->
                Chip(m, active = st.favorite, onClick = {
                    st.favorite = !st.favorite
                    LibraryFilters.favorite = st.favorite
                    st.reload()
                }, contentDescription = t("library.filter.favorites")) {
                    Icon(GmIcons.icon(if (st.favorite) "star-filled" else "star"), null, tint = if (st.favorite) c.gold else c.textMuted, modifier = Modifier.size(16.dp))
                    Text(t("library.filter.favorites"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                }
            }
            if (narrow) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    SelectBox(t("library.filter.opponentLabel"), botOptions, st.botId, { st.botId = it; LibraryFilters.botId = it; st.reload() }, Modifier.weight(1f))
                    SelectBox(t("library.sort.label"), sortOptions, st.sort, { st.sort = it; LibraryFilters.sort = it }, Modifier.weight(1f))
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { fav(Modifier) }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2), itemVerticalAlignment = Alignment.CenterVertically) {
                    SelectBox(t("library.filter.opponentLabel"), botOptions, st.botId, { st.botId = it; LibraryFilters.botId = it; st.reload() }, Modifier.width(240.dp))
                    SelectBox(t("library.sort.label"), sortOptions, st.sort, { st.sort = it; LibraryFilters.sort = it }, Modifier.width(240.dp))
                    fav(Modifier)
                }
            }
        }
    }
}

private fun Modifier.semanticsLabel(label: String): Modifier = this.semantics { contentDescription = label }

/** `<select>`: a field showing the chosen option that opens a menu. */
@Composable
private fun SelectBox(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = gm
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: options.firstOrNull()?.second.orEmpty()
    val shape = RoundedCornerShape(Radius.md)
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(c.surface2)
                .border(1.dp, c.border, shape)
                .clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = label; stateDescription = current }
                .padding(start = Space.s3, end = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(current, Modifier.weight(1f), fontSize = FontSize.sm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(GmIcons.icon("chevron-down"), null, tint = c.textSubtle, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(open, { open = false }, containerColor = c.surface) {
            for ((value, text) in options) {
                DropdownMenuItem(
                    text = { Text(text, color = if (value == selected) c.primaryText else c.text, fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { open = false; if (value != selected) onSelect(value) },
                )
            }
        }
    }
}

@Composable
private fun Summary(st: LibraryState, shown: Int) {
    val c = gm
    val counts = remember(st.games) {
        val m = mutableMapOf("win" to 0, "loss" to 0, "draw" to 0)
        for (g in st.games) gameOutcome(g).let { o -> if (o in m) m[o] = m.getValue(o) + 1 }
        m
    }
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s2, bottom = Space.s1).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(t("library.summary.games", "count" to shown), fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.textMuted)
        if (st.games.isNotEmpty()) {
            Dot(c.primary)
            Text(t("library.summary.won", "count" to counts.getValue("win")), fontSize = FontSize.sm, color = c.textMuted)
            Dot(c.textSubtle)
            Text(t("library.summary.drawn", "count" to counts.getValue("draw")), fontSize = FontSize.sm, color = c.textMuted)
            Dot(c.danger)
            Text(t("library.summary.lost", "count" to counts.getValue("loss")), fontSize = FontSize.sm, color = c.textMuted)
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.padding(start = Space.s3, end = 4.dp).size(8.dp).clip(CircleShape).background(color))
}

@Composable
private fun SkeletonRow() {
    val c = gm
    val tr = rememberInfiniteTransition(label = "sk")
    val a by tr.animateFloat(.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.divider, shape).padding(Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface3.copy(alpha = a)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Box(Modifier.fillMaxWidth(.6f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(c.surface3.copy(alpha = a)))
            Box(Modifier.fillMaxWidth(.4f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.surface3.copy(alpha = a)))
        }
    }
}

private val OUTCOME_KIND = mapOf("win" to 1, "loss" to -1)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameRow(
    g: GameSummary,
    bots: Map<String, Bot>,
    narrow: Boolean,
    medium: Boolean,
    locale: Locale,
    onOpen: () -> Unit,
    onAnalyze: () -> Unit,
    onFav: () -> Unit,
    onDownload: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = gm
    val i18n = LocalI18n.current
    val bot = g.botId?.let { bots[it] }
    val title = gameTitle(g, bots, i18n)
    val outcome = gameOutcome(g)
    val acc = userAccuracy(g)
    val thumbSize: Dp = if (narrow) 64.dp else if (medium) 72.dp else 84.dp
    val shape = RoundedCornerShape(Radius.lg)
    val gold = c.gold
    val meta = listOfNotNull(
        g.openingName?.takeIf { it.isNotEmpty() },
        i18n.t("library.row.moves", "count" to fullMoves(g)),
        g.timeControl?.takeIf { it.isNotEmpty() && it != "-" },
        formatRelative(g.createdAt, i18n, locale).takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    val fen = g.finalFen.ifEmpty { g.startFen.ifEmpty { START_FEN } }
    val orientation = if (g.userColor == "black") Side.Black else Side.White

    val thumb: @Composable () -> Unit = {
        MiniBoard(
            fen, orientation, g.lastMove.takeIf { it.length >= 4 },
            Modifier.size(thumbSize).clickable(role = Role.Button, onClickLabel = i18n.t("library.row.reviewAria", "title" to title), onClick = onOpen),
            label = i18n.t("library.board.finalPosition", "title" to title),
        )
    }
    val main: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                ResultMark(i18n.t("library.outcomeShort.$outcome"), OUTCOME_KIND[outcome] ?: 0, label = i18n.t("library.outcome.$outcome"))
                if (bot != null) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(c.surface3), contentAlignment = Alignment.Center) {
                        Text(bot.avatar.ifEmpty { "🤖" }, fontSize = 13.sp)
                    }
                }
                Text(
                    title, Modifier.weight(1f, fill = false).clickable(role = Role.Button, onClick = onOpen),
                    fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (bot != null) Text("(${bot.elo})", fontSize = FontSize.sm, color = c.textMuted, maxLines = 1)
            }
            Text(meta, fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (g.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s1), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    for (tag in g.tags) TagBadge(tag)
                }
            }
            if (g.notes.isNotEmpty()) {
                Text(g.notes, fontSize = FontSize.sm, color = c.textMuted, fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val accView: @Composable () -> Unit = {
        val content: @Composable () -> Unit = {
            Text(t("library.row.accuracy"), fontSize = FontSize.xs, color = c.textSubtle)
            AccuracyPill(acc)
        }
        if (narrow) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) { content() }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
            val favLabel = t(if (g.favorite) "library.row.unfavorite" else "library.row.favorite")
            Box(Modifier.semantics { stateDescription = if (g.favorite) "★" else "☆" }) {
                IconAction(if (g.favorite) "star-filled" else "star", favLabel, if (g.favorite) gold else null, onFav)
            }
            GmButton(t("library.row.review"), onOpen, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("sparkles"))
            IconAction("analysis", t("library.row.analyze"), null, onAnalyze)
            IconAction("download", t("library.row.download"), null, onDownload)
            IconAction("edit", t("library.row.notes"), null, onEdit)
            IconAction("trash", t("library.row.delete"), null, onDelete)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.divider, shape)
            .drawBehind { if (g.favorite) drawRect(gold, Offset.Zero, Size(3.dp.toPx(), size.height)) }
            .padding(Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        if (medium) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4), verticalAlignment = Alignment.CenterVertically) {
                thumb()
                if (narrow) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                        main(Modifier.fillMaxWidth())
                        accView()
                    }
                } else {
                    main(Modifier.weight(1f))
                    accView()
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { actions() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4), verticalAlignment = Alignment.CenterVertically) {
                thumb()
                main(Modifier.weight(1f))
                accView()
                actions()
            }
        }
    }
}

@Composable
private fun IconAction(icon: String, label: String, tint: Color?, onClick: () -> Unit) {
    val c = gm
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(GmIcons.icon(icon), null, tint = tint ?: c.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TagBadge(tag: String) {
    val c = gm
    Box(Modifier.clip(CircleShape).background(c.accentSoft).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text("#$tag", fontSize = FontSize.xs, fontWeight = FontWeight.Medium, color = c.accentText)
    }
}

@Composable
private fun AccuracyPill(acc: Float?) {
    val c = gm
    val i18n = LocalI18n.current
    if (acc == null) {
        Text("—", fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.textSubtle, modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = i18n.t("library.accuracy.notReviewed") })
        return
    }
    val (bg, fg) = when {
        acc >= 85 -> c.primarySoft to c.primaryText
        acc >= 65 -> c.warningSoft to c.warningText
        else -> c.dangerSoft to c.dangerText
    }
    val text = String.format(Locale.ROOT, "%.1f", acc)
    Box(
        Modifier.widthIn(min = 48.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "${i18n.t("library.accuracy.yours")}: $text" },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = fg)
    }
}

// ---- Dialogs --------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDialog(g: GameSummary, bots: Map<String, Bot>, onDismiss: () -> Unit, onSaved: (GamePatch, GameRecord?) -> Unit) {
    val c = gm
    val api = LocalServices.current.api
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf(g.notes) }
    var tags by remember { mutableStateOf(g.tags.joinToString(", ")) }
    var busy by remember { mutableStateOf(false) }
    val preview = remember(tags) { parseTags(tags) }
    GmDialog(
        t("library.edit.title", "title" to gameTitle(g, bots, i18n)),
        onDismiss,
        actions = {
            GmButton(t("library.actions.cancel"), onDismiss, kind = ButtonKind.Ghost)
            GmButton(t("library.actions.save"), {
                if (!busy) {
                    busy = true
                    val patch = GamePatch(notes = notes.take(5000), tags = parseTags(tags))
                    scope.launch {
                        try {
                            val rec: GameRecord = api.put("/api/games/${g.id}", patch)
                            onSaved(patch, rec)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("review.error.generic"), ToastKind.Error)
                        } finally {
                            busy = false
                        }
                    }
                }
            }, kind = ButtonKind.Primary, icon = GmIcons.icon("save"), enabled = !busy)
        },
    ) {
        Column {
            FieldLabel(t("library.edit.notes"))
            GmTextField(notes, { notes = it.take(5000) }, t("library.edit.notes"), Modifier.fillMaxWidth(), placeholder = t("library.edit.notesPlaceholder"), singleLine = false, minLines = 5)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            FieldLabel(t("library.edit.tags"))
            GmTextField(tags, { tags = it.take(300) }, t("library.edit.tags"), Modifier.fillMaxWidth(), placeholder = t("library.edit.tagsPlaceholder"))
            Text(t("library.edit.tagsHelp"), fontSize = FontSize.sm, color = c.textMuted)
            if (preview.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s1), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    for (tag in preview) TagBadge(tag)
                }
            }
        }
    }
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onImported: () -> Unit) {
    val c = gm
    val api = LocalServices.current.api
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val (name, size) = withContext(Dispatchers.IO) {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) {
                            val n = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { cur.getString(it) }
                            val s = cur.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !cur.isNull(it) }?.let { cur.getLong(it) }
                            n to s
                        } else null to null
                    } ?: (null to null)
                }
                if (size != null && size > MAX_PGN_BYTES) {
                    toaster.show(i18n.t("library.import.fileTooLarge"), ToastKind.Warning)
                    return@launch
                }
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        // Reads at most MAX_PGN_BYTES + 1 bytes (readNBytes needs API 33).
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        while (out.size() <= MAX_PGN_BYTES) {
                            val n = input.read(buf, 0, minOf(buf.size, MAX_PGN_BYTES + 1 - out.size()))
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        if (out.size() > MAX_PGN_BYTES) null else out.toString(Charsets.UTF_8.name())
                    } ?: throw IllegalStateException()
                }
                if (content == null) {
                    toaster.show(i18n.t("library.import.fileTooLarge"), ToastKind.Warning)
                    return@launch
                }
                text = content
                fileName = name ?: uri.lastPathSegment
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toaster.show(i18n.t("library.import.readError"), ToastKind.Error)
            }
        }
    }
    GmDialog(
        t("library.import.title"),
        onDismiss,
        wide = true,
        actions = {
            GmButton(t("library.actions.cancel"), onDismiss, kind = ButtonKind.Ghost)
            GmButton(t("library.import.submit"), {
                val pgn = text.trim()
                when {
                    busy -> Unit
                    pgn.isEmpty() -> toaster.show(i18n.t("library.import.empty"), ToastKind.Warning)
                    pgn.length > MAX_PGN_BYTES -> toaster.show(i18n.t("library.import.pgnTooLarge"), ToastKind.Warning)
                    else -> {
                        busy = true
                        scope.launch {
                            try {
                                val res: JsonArray = api.post("/api/games/import", PgnBody(pgn))
                                if (res.isEmpty()) {
                                    toaster.show(i18n.t("library.import.noneFound"), ToastKind.Warning)
                                } else {
                                    toaster.show(i18n.t("library.import.imported", "count" to res.size), ToastKind.Success)
                                    onImported()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("review.error.generic"), ToastKind.Error)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }, kind = ButtonKind.Primary, icon = GmIcons.icon("upload"), enabled = !busy)
        },
    ) {
        Text(t("library.import.intro"), color = c.textMuted, fontSize = FontSize.sm)
        GmTextField(
            text, { text = it }, t("library.import.title"),
            Modifier.fillMaxWidth().heightIn(min = 200.dp),
            placeholder = t("library.import.placeholder"),
            singleLine = false, minLines = 10, mono = true,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("library.import.chooseFile"), { picker.launch(arrayOf("application/x-chess-pgn", "application/vnd.chess-pgn", "text/plain", "application/octet-stream", "*/*")) }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("folder"))
            Text(fileName ?: t("library.import.noFile"), fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (busy) Spinner(size = 18.dp)
        }
    }
}
