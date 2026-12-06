package io.github.xheisenbugx.grandmentor.ui.openings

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** `#/openings` (library) and `#/openings/:id` (detail: Learn / Explore / Train). Web `pages/openings.js`. */
@Composable
fun OpeningsScreen(match: Match) {
    val id = match.params["id"]
    if (id.isNullOrEmpty()) OpeningsLibrary() else OpeningDetailScreen(id, match.params["mode"])
}

private const val PAGE_SIZE = 60

private sealed interface LibState {
    data object Loading : LibState
    data class Ready(val items: List<LibraryItem>, val families: List<String>) : LibState
    data class Failed(val message: String?) : LibState
}

@Composable
private fun OpeningsLibrary() {
    val deps = learnDeps()
    val nav = LocalNavigator.current
    var state by remember { mutableStateOf<LibState>(LibState.Loading) }
    LaunchedEffect(Unit) {
        state = try {
            val raw: List<Opening> = deps.api.get("/api/openings")
            val all = raw.filter { it.id.isNotEmpty() && it.name.isNotEmpty() }
            // Precompute search text + final position once (off the main thread).
            val items = withContext(Dispatchers.Default) {
                all.map { o -> libraryItem(o, o.fen.ifEmpty { openingLine(deps.rules, o).fens.last() }) }
            }
            LibState.Ready(items, all.map { it.family }.filter { it.isNotEmpty() }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER))
        } catch (e: Exception) {
            LibState.Failed(e.message)
        }
    }
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            PageHeader(t("openings.title"), t("openings.subtitle"), GmIcons.icon("openings"), Modifier.padding(bottom = 0.dp))
            Row(Modifier.fillMaxWidth().padding(top = Space.s3), horizontalArrangement = if (isWideWindow()) Arrangement.End else Arrangement.Start) {
                GmButton(t("openings.analysisBoard"), { nav.go("#/analysis") }, icon = GmIcons.icon("analysis"))
            }
        }
    }
    when (val s = state) {
        LibState.Loading -> ScrollPage {
            header()
            Spacer(Modifier.height(Space.s6))
            SkeletonGrid(8, 220.dp, 300.dp)
        }
        is LibState.Failed -> ScrollPage { ErrorBlock(s.message, onBack = { nav.go("#/learn") }) }
        is LibState.Ready -> if (s.items.isEmpty()) {
            ScrollPage {
                header()
                EmptyState(t("openings.noOpenings.title"), t("openings.noOpenings.text"), emoji = "📖")
            }
        } else {
            LibraryGrid(s.items, s.families, header)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryGrid(items: List<LibraryItem>, families: List<String>, header: @Composable () -> Unit) {
    val c = gm
    val deps = learnDeps()
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(LibraryFilter()) }
    var limit by rememberSaveable { mutableIntStateOf(PAGE_SIZE) }
    // Debounced search (150 ms, like the web).
    LaunchedEffect(query) {
        delay(150)
        val q = query.trim().lowercase()
        if (filter.q != q) {
            filter = filter.copy(q = q)
            limit = PAGE_SIZE
        }
    }
    val list = remember(items, filter) { filterOpenings(items, filter) }
    val memory = remember(deps) { TrainMemory(deps.local) }
    val db = remember(items) { memory.all() }
    val now = remember { deps.now() }
    val density = LocalDensity.current
    val images = rememberPieceImages(with(density) { 30.dp.roundToPx() })
    val open = { o: Opening -> nav.go("#/openings/" + android.net.Uri.encode(o.id)) }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val pad = pagePad(maxWidth)
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        val shown = list.take(limit)
        val wide = isWideWindow()
        val gap = if (wide) Space.s4 else Space.s3
        val sel = if (wide) Modifier.widthIn(min = 160.dp, max = 280.dp) else Modifier.widthIn(min = 140.dp)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 220.dp else 150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = pad, end = pad, top = pad, bottom = pad + Space.s6),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            item(key = "header", span = full) { header() }
            item(key = "toolbar", span = full) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    GmTextField(
                        query,
                        { query = it },
                        label = t("openings.searchAria"),
                        placeholder = t("openings.searchPlaceholder"),
                        leadingIcon = GmIcons.icon("search"),
                        modifier = if (wide) Modifier.widthIn(min = 260.dp, max = 420.dp).fillMaxWidth() else Modifier.fillMaxWidth(),
                    )
                    Segmented(
                        listOf("all" to t("openings.all"), "white" to t("openings.white"), "black" to t("openings.black")),
                        filter.side,
                        { filter = filter.copy(side = it); limit = PAGE_SIZE },
                        (if (wide) Modifier else Modifier.fillMaxWidth()).semantics { contentDescription = i18n.t("openings.sideAria") },
                        block = !wide,
                    )
                    SelectBox(
                        listOf("all" to t("openings.allLevels")) + listOf("beginner", "intermediate", "advanced").map { it to t("learn.levels.$it") },
                        filter.level,
                        { filter = filter.copy(level = it); limit = PAGE_SIZE },
                        t("openings.levelAria"),
                        if (wide) sel else sel.weight(1f),
                        fill = true,
                    )
                    SelectBox(
                        listOf("all" to t("openings.allFamilies")) + families.map { it to it },
                        filter.family,
                        { filter = filter.copy(family = it); limit = PAGE_SIZE },
                        t("openings.familyAria"),
                        if (wide) sel else sel.weight(1f),
                        fill = true,
                    )
                    SelectBox(
                        listOf("popular", "family", "name", "eco").map { it to t("openings.sort.$it") },
                        filter.sort,
                        { filter = filter.copy(sort = it) },
                        t("openings.sortAria"),
                        if (wide) sel else sel.weight(1f),
                        fill = true,
                    )
                }
            }
            item(key = "training", span = full) { TrainingStrip(items, db, now) }
            item(key = "count", span = full) {
                Text(t("openings.count", "count" to list.size), color = c.textMuted, fontSize = FontSize.sm)
            }
            if (list.isEmpty()) {
                item(key = "empty", span = full) {
                    EmptyState(t("openings.noMatch.title"), t("openings.noMatch.text"), icon = "search") {
                        GmButton(t("openings.clearFilters"), {
                            query = ""
                            filter = LibraryFilter(sort = filter.sort)
                            limit = PAGE_SIZE
                        })
                    }
                }
            } else if (filter.sort == "family") {
                for ((fam, arr) in groupByFamily(shown, i18n.t("openings.otherFamily"))) {
                    item(key = "fam:$fam", span = full) {
                        SectionHead(fam, Modifier.padding(top = Space.s4), count = "· ${arr.size}")
                    }
                    items(arr, key = { "o:" + it.o.id }) { OpeningCard(it, db[it.o.id], now, images, fmt) { open(it.o) } }
                }
            } else {
                items(shown, key = { "o:" + it.o.id }) { OpeningCard(it, db[it.o.id], now, images, fmt) { open(it.o) } }
            }
            if (list.size > shown.size) {
                item(key = "more", span = full) {
                    Box(Modifier.fillMaxWidth().padding(top = Space.s2), contentAlignment = Alignment.Center) {
                        GmButton(t("openings.showMore", "count" to list.size - shown.size), { limit += PAGE_SIZE })
                    }
                }
            }
        }
    }
}

private val FilterSaver = listSaver<LibraryFilter, String>(
    save = { listOf(it.q, it.side, it.level, it.family, it.sort) },
    restore = { LibraryFilter(it[0], it[1], it[2], it[3], it[4]) },
)

/** "Your repertoire training": due openings, or the tip when nothing was trained yet. */
@Composable
private fun TrainingStrip(items: List<LibraryItem>, db: Map<String, TrainRecord>, now: Long) {
    val c = gm
    val nav = LocalNavigator.current
    val trained = items.filter { db.containsKey(it.o.id) }
    if (trained.isEmpty()) {
        Callout(htmlLite(t("openings.tip")), icon = "info", modifier = Modifier.padding(top = Space.s2))
        return
    }
    val due = trained.filter { db.getValue(it.o.id).isDue(now) }
    val learned = trained.count { db.getValue(it.o.id).isLearned }
    Column(Modifier.fillMaxWidth().padding(top = Space.s4)) {
        SectionHead(
            t("openings.training.title"),
            emoji = "🧠",
            count = t("openings.training.counts", "learned" to learned, "due" to due.size),
            sub = t("openings.training.sub"),
        )
        if (due.isEmpty()) {
            Callout(htmlLite(t("openings.training.caughtUp")), icon = "check-circle", kind = CalloutKind.Success)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                items(due.take(20), key = { it.o.id }) { item ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(Radius.md))
                            .background(c.surface)
                            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
                            .clickable(role = Role.Button) { nav.go("#/openings/" + android.net.Uri.encode(item.o.id) + "?mode=train") }
                            .padding(horizontal = Space.s4, vertical = Space.s3),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s3),
                    ) {
                        Icon(GmIcons.icon("clock"), null, tint = c.warningText, modifier = Modifier.size(18.dp))
                        Column {
                            Text(item.o.name, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, maxLines = 1)
                            Text(t("openings.training.dueItem", "streak" to db.getValue(item.o.id).streak), fontSize = FontSize.xs, color = c.textSubtle)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpeningCard(item: LibraryItem, rec: TrainRecord?, now: Long, images: Map<String, ImageBitmap>, fmt: (String) -> String, onClick: () -> Unit) {
    val c = gm
    val o = item.o
    GmCard(Modifier.fillMaxWidth().semantics(mergeDescendants = false) {}, padding = PaddingValues(Space.s3), onClick = onClick) {
        Box {
            MiniBoard(item.fen, o.userSide, images)
            if (rec?.isLearned == true) {
                Badge(t("openings.learned"), c.gold.copy(alpha = 0.16f).over(c.surface), if (c.isDark) c.gold else Color(0xFF7A5A00), Modifier.align(Alignment.TopEnd).padding(6.dp), GmIcons.icon("star-filled"))
            } else if (rec?.isDue(now) == true) {
                Badge(t("openings.review"), c.warningSoft.over(c.surface), c.warningText, Modifier.align(Alignment.TopEnd).padding(6.dp), GmIcons.icon("clock"))
            }
        }
        Spacer(Modifier.height(Space.s3))
        Text(o.name, fontWeight = FontWeight.Bold, fontSize = FontSize.md, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(Space.s2))
        Text(numberedLine(o.sanList, fmt = fmt), fontFamily = FontFamily.Monospace, fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(Space.s3))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2), itemVerticalAlignment = Alignment.CenterVertically) {
            if (o.eco.isNotEmpty()) EcoTag(o.eco)
            SidePill(o.userSide, if (o.side == "black") t("openings.black") else t("openings.white"))
            LevelPill(o.level)
            val n = popularityDots(o.popularity)
            Dots(n, 5, c.gold, description = t("openings.popularityAria", "n" to n), modifier = Modifier.padding(start = 2.dp, top = 7.dp))
        }
    }
}

/** A translucent tint flattened onto [surface] (badges over the mini board stay readable). */
internal fun Color.over(surface: Color): Color {
    val a = alpha
    return Color(red * a + surface.red * (1 - a), green * a + surface.green * (1 - a), blue * a + surface.blue * (1 - a), 1f)
}

/** An API 404 means "not found". */
internal fun Throwable.isNotFound(): Boolean = this is ApiException && status == 404
