package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.home.BadgeKind
import io.github.xheisenbugx.grandmentor.ui.home.EmptyState
import io.github.xheisenbugx.grandmentor.ui.home.Fmt
import io.github.xheisenbugx.grandmentor.ui.home.GmBadge
import io.github.xheisenbugx.grandmentor.ui.home.ProgressBar
import io.github.xheisenbugx.grandmentor.ui.home.ProgressRing
import io.github.xheisenbugx.grandmentor.ui.home.Skeleton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import io.github.xheisenbugx.grandmentor.ui.puzzles.WeeklyInsightsCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Load state of `/api/insights`. */
sealed interface InsightsState {
    data object Loading : InsightsState
    data class Failed(val message: String?) : InsightsState
    data class Loaded(val data: Insights) : InsightsState
}

/** A running review batch (one at a time). */
@Stable
class ReviewBatch(val total: Int) {
    var done by mutableIntStateOf(0)
}

/** Label of a puzzle theme id (`themes.<id>`, else the raw id). */
@Composable
fun themeLabel(id: String): String {
    val i18n = LocalI18n.current
    return if (id.isNotEmpty() && i18n.has("themes.$id")) i18n.t("themes.$id") else id
}

/** `#/insights` (web/js/pages/insights.js). */
@Composable
fun InsightsScreen(@Suppress("UNUSED_PARAMETER") match: Match) {
    val api = LocalServices.current.api
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<InsightsState>(InsightsState.Loading) }
    var batch by remember { mutableStateOf<ReviewBatch?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var reloads by remember { mutableIntStateOf(0) }

    suspend fun load(quiet: Boolean) {
        if (!quiet) state = InsightsState.Loading
        state = try {
            InsightsState.Loaded(api.get<Insights>("/api/insights"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            InsightsState.Failed(e.message?.takeIf { it.isNotBlank() })
        }
    }
    LaunchedEffect(reloads) { load(quiet = false) }

    fun runBatch() {
        val d = (state as? InsightsState.Loaded)?.data ?: return
        if (batch != null) return
        val total = minOf(MAX_BATCH, d.reviewable)
        if (total <= 0) return
        val my = ReviewBatch(total)
        batch = my
        job = scope.launch {
            try {
                runReviewBatch(api, my)
                if (my.done > 0) toaster.show(i18n.t("insights.review.finished", "count" to my.done), ToastKind.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.status == 409) {
                    toaster.show(i18n.t("insights.review.busy"), ToastKind.Warning)
                } else {
                    toaster.show(i18n.t("insights.review.failed", "message" to e.message), ToastKind.Error)
                }
            } catch (e: Exception) {
                toaster.show(i18n.t("insights.review.failed", "message" to (e.message ?: "")), ToastKind.Error)
            } finally {
                if (batch === my) batch = null
            }
            load(quiet = true)
        }
    }

    // Stop: the in-flight review finishes in the background (the in-process API call can't be
    // interrupted); the page stops at once and keeps what was already reviewed.
    fun stop() {
        job?.cancel()
        job = null
        batch = null
        toaster.show(i18n.t("insights.review.stopped"), ToastKind.Info)
        scope.launch { load(quiet = true) }
    }

    InsightsContent(state, batch, onRetry = { reloads++ }, onReview = ::runBatch, onStop = ::stop)
}

/** Loops `POST /api/insights/review-next` until [batch] is complete or nothing is left. */
suspend fun runReviewBatch(api: Api, batch: ReviewBatch) {
    while (batch.done < batch.total) {
        val r = api.post<ReviewNextBody, ReviewNextReply>("/api/insights/review-next", ReviewNextBody())
        if (r.gameId == null) break
        batch.done++
    }
}

/** Header, review banner and the page body for [state]. [showWeekly] is off in UI tests (the
 *  weekly card loads its own data through the app services). */
@Composable
fun InsightsContent(
    state: InsightsState,
    batch: ReviewBatch?,
    onRetry: () -> Unit = {},
    onReview: () -> Unit = {},
    onStop: () -> Unit = {},
    showWeekly: Boolean = true,
) {
    ScrollPage {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth
            val weakCols = if (w >= 900.dp) 3 else if (w >= 600.dp) 2 else 1
            val statCols = if (w >= 900.dp) 4 else 2
            val gridCols = if (w >= 600.dp) 2 else 1
            val narrow = w < 560.dp
            Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) {
                PageHeader(t("insights.title"), t("insights.subtitle"), GmIcons.icon("chart"), Modifier.padding(bottom = 0.dp))
                when (state) {
                    InsightsState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(120.dp), Radius.lg) }
                        repeat(6) { Skeleton(Modifier.fillMaxWidth(if (it % 2 == 0) 1f else 0.7f).height(12.dp)) }
                    }
                    is InsightsState.Failed -> GmCard(Modifier.fillMaxWidth()) {
                        EmptyState(
                            t("insights.errors.loadTitle"), state.message ?: t("insights.errors.server"), icon = "wifi-off",
                            actionLabel = t("insights.errors.retry"), actionIcon = "refresh", onAction = onRetry,
                        )
                    }
                    is InsightsState.Loaded -> {
                        val d = state.data
                        Banner(d, batch, narrow, onReview, onStop)
                        if (!d.ready) {
                            EmptyCard(d, batch, onReview)
                            if (showWeekly) WeeklyCardSlot()
                        } else {
                            Summary(d, statCols)
                            Weaknesses(d.weaknesses, weakCols)
                            BreakdownGrid(d, gridCols, showWeekly)
                        }
                    }
                }
            }
        }
    }
}

/** "Your weekly set" (web/js/components/weekly-card.js): under the empty state and as the third
 *  card of the breakdown grid, like insights.js. It loads its own data and hides itself on error. */
@Composable
private fun WeeklyCardSlot(modifier: Modifier = Modifier) = WeeklyInsightsCard(modifier)

@Composable
private fun Banner(d: Insights, batch: ReviewBatch?, narrow: Boolean, onReview: () -> Unit, onStop: () -> Unit) {
    val c = gm
    if (batch == null && (d.reviewable <= 0 || !d.ready)) return
    val body: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
            if (batch != null) {
                CircularProgressIndicator(Modifier.size(24.dp), color = c.accent, trackColor = c.surface3, strokeWidth = 3.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        t("insights.review.progress", "done" to minOf(batch.done + 1, batch.total), "total" to batch.total),
                        fontWeight = FontWeight.SemiBold, color = c.text,
                    )
                    val pct = (batch.done * 100f / maxOf(1, batch.total)).roundToInt()
                    ProgressBar(maxOf(4, pct) / 100f, Modifier.padding(top = Space.s2).widthIn(max = 420.dp), height = 6.dp)
                }
            } else {
                Icon(GmIcons.icon("info"), null, tint = c.accentText, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("insights.review.title", "count" to d.reviewable), fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(t("insights.review.text", "max" to MAX_BATCH), fontSize = FontSize.sm, color = c.textMuted)
                }
            }
        }
    }
    val button: @Composable (Modifier) -> Unit = { m ->
        if (batch != null) {
            GmButton(t("insights.review.cancel"), onStop, m, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("x"))
        } else {
            GmButton(t("insights.review.start"), onReview, m, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("sparkles"))
        }
    }
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(Brush.horizontalGradient(0f to c.accentSoft, 0.7f to Color.Transparent)) }
                .semantics { if (batch != null) liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = Space.s5, vertical = Space.s4),
        ) {
            if (narrow) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    body(Modifier.fillMaxWidth())
                    button(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    body(Modifier.weight(1f))
                    button(Modifier)
                }
            }
        }
    }
}

@Composable
private fun EmptyCard(d: Insights, batch: ReviewBatch?, onReview: () -> Unit) {
    val c = gm
    val nav = LocalNavigator.current
    val min = d.minOrDefault
    val have = d.gamesAnalyzed
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(Brush.radialGradient(listOf(c.primarySoft, Color.Transparent), center = Offset(size.width / 2, 0f), radius = maxOf(size.width, size.height) * 0.6f))
                }
                .padding(horizontal = Space.s5, vertical = Space.s8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            Text("🔍", fontSize = 56.sp, lineHeight = 60.sp, modifier = Modifier.clearAndSetSemantics {})
            Text(
                t("insights.empty.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Bold, color = c.text,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
            )
            Text(t("insights.empty.text", "min" to min), color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
            Row(Modifier.padding(top = Space.s2).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                for (i in 0 until min) {
                    val done = i < have
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (done) c.primaryFill else c.surface3)
                            .border(2.dp, if (done) c.primary else c.border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (done) "✓" else "${i + 1}", fontWeight = FontWeight.Bold, color = if (done) Color.White else c.textMuted) }
                }
            }
            Text(t("insights.empty.progress", "count" to minOf(have, min), "min" to min), fontSize = FontSize.sm, color = c.textSubtle)
            if (d.reviewable > 0 && batch == null) Text(t("insights.review.title", "count" to d.reviewable), fontSize = FontSize.sm, color = c.textMuted)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.padding(top = Space.s3),
                horizontalArrangement = Arrangement.spacedBy(Space.s3, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                GmButton(t("insights.empty.play"), { nav.go("#/play") }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"))
                when {
                    batch != null -> Unit
                    d.reviewable > 0 -> GmButton(t("insights.review.start"), onReview, kind = ButtonKind.Secondary, size = ButtonSize.Large, icon = GmIcons.icon("sparkles"))
                    d.totalGames > 0 -> GmButton(t("insights.empty.library"), { nav.go("#/library") }, kind = ButtonKind.Ghost, size = ButtonSize.Large, icon = GmIcons.icon("library"))
                }
            }
        }
    }
}

@Composable
private fun Summary(d: Insights, cols: Int) {
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val epg = errorsPerGame(d)
    val tiles = listOf(
        Triple(t("insights.summary.games"), fmt.number(d.gamesAnalyzed), "board"),
        Triple(t("insights.summary.accuracy"), d.averageAccuracy?.let { fmt.upTo1(it) + "%" } ?: "—", "target"),
        Triple(t("insights.summary.errorsPerGame"), epg?.let { fmt.upTo1(it) } ?: "—", "alert"),
        Triple(
            t("insights.summary.conversion"),
            if (d.conversion.winningGames > 0) "${d.conversion.converted}/${d.conversion.winningGames}" else "—",
            "trophy",
        ),
    )
    Grid(tiles, cols, Space.s3) { (label, value, icon), m -> StatTile(label, value, icon, m) }
}

@Composable
private fun StatTile(label: String, value: String, icon: String, modifier: Modifier) {
    val c = gm
    Row(
        modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(Radius.lg))
            .clearAndSetSemantics { contentDescription = "$label: $value" }
            .padding(Space.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(Radius.md)).background(c.primarySoft), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
        }
    }
}

/** Rows of [cols] equal cells; with [fill] each row is as tall as its tallest cell, else top-aligned. */
@Composable
fun <T> Grid(items: List<T>, cols: Int, gap: Dp = Space.s4, fill: Boolean = true, cell: @Composable (T, Modifier) -> Unit) {
    val n = maxOf(1, cols)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(n)) {
            Row(
                Modifier.fillMaxWidth().then(if (fill) Modifier.height(IntrinsicSize.Min) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (it in row) cell(it, Modifier.weight(1f).then(if (fill) Modifier.fillMaxHeight() else Modifier))
                repeat(n - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Weaknesses(list: List<Weakness>, cols: Int) {
    val c = gm
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Column {
            Text(t("insights.weak.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
            Text(t("insights.weak.subtitle"), color = c.textMuted, modifier = Modifier.padding(top = Space.s1))
        }
        if (list.isEmpty()) {
            GmCard(Modifier.fillMaxWidth()) { EmptyState(t("insights.weak.noneTitle"), t("insights.weak.noneText"), emoji = "🌟") }
        } else {
            Grid(list.withIndex().toList(), cols) { (i, w), m -> WeaknessCard(w, i, m) }
        }
    }
}

@Composable
private fun WeaknessCard(w: Weakness, index: Int, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val rank = index + 1
    val top = when (rank) {
        1 -> c.cls.blunder
        3 -> c.cls.inaccuracy
        else -> c.cls.mistake
    }
    GmCard(modifier, padding = PaddingValues(0.dp)) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(top))
        Column(Modifier.fillMaxWidth().weight(1f).padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(Space.s2),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.heightIn(min = 28.dp).widthIn(min = 34.dp).clip(CircleShape)
                        .background(if (rank == 1) c.dangerSoft else c.surface3).padding(horizontal = Space.s2),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("insights.weak.rank", "rank" to rank), fontWeight = FontWeight.Black, fontSize = FontSize.sm, color = if (rank == 1) c.dangerText else c.text)
                }
                GmBadge(t("insights.weak.evidence", "count" to w.count, "games" to t("insights.weak.games", "count" to w.games)))
            }
            Text(w.title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, lineHeight = 24.sp, modifier = Modifier.semantics { heading() })
            Text(w.explanation, color = c.textMuted)
            if (w.examples.isNotEmpty()) {
                Text(t("insights.weak.examples").uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.72.sp, color = c.textSubtle)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    for (ex in w.examples.take(3)) ExampleTile(ex, Modifier.weight(1f))
                    repeat(3 - minOf(3, w.examples.size)) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.weight(1f))
            GmButton(
                w.drill?.label?.takeIf { it.isNotBlank() } ?: t("insights.hanging.drill"),
                { nav.go(w.drill?.href?.takeIf { it.isNotBlank() } ?: "#/puzzles") },
                kind = ButtonKind.Primary, icon = GmIcons.icon("target"), block = true,
            )
        }
    }
}

@Composable
private fun ExampleTile(ex: Example, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val dot = c.cls[ex.classification] ?: c.textSubtle
    val mv = "${moveNumber(ex.fen)} ${ex.moveSan}".trim()
    val aria = t("insights.weak.exampleAria", "move" to mv)
    val tint = when (ex.classification) {
        "blunder" -> c.cls.blunder
        "miss" -> c.cls.miss
        else -> c.cls.mistake
    }
    Column(
        modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface2)
            .clickable(role = Role.Button) { nav.go(momentHref(ex.gameId, ex.ply)) }
            .clearAndSetSemantics { contentDescription = aria }
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MiniBoard(ex.fen, Modifier.fillMaxWidth(), orientation = ex.color, played = ex.moveUci, best = ex.bestUci, playedColor = tint)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text(mv, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (ex.bestSan.isNotEmpty() && ex.bestSan != ex.moveSan) {
            Text(t("insights.weak.best", "san" to ex.bestSan), fontSize = 11.sp, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---- breakdown cards --------------------------------------------------------------------------

@Composable
private fun BreakdownGrid(d: Insights, cols: Int, showWeekly: Boolean) {
    val cards = buildList<@Composable (Modifier) -> Unit> {
        add { m -> PhasesCard(d.phases, m) }
        add { m -> TacticsCard(d.tactics, m) }
        if (showWeekly) add { m -> WeeklyCardSlot(m) }
        add { m -> HangingCard(d.hanging, m) }
        add { m -> TrendCard(d.accuracyTrend, m) }
        add { m -> ColorsCard(d.byColor, m) }
        add { m -> OpeningsCard(d.byOpening, m) }
        add { m -> ConversionCard(d.conversion, m) }
        d.timeTrouble?.let { tt -> add { m -> TimeCard(tt, m) } }
    }
    Grid(cards, cols, fill = false) { card, m -> card(m) }
}

@Composable
private fun InsCard(title: String, icon: String, subtitle: String?, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    GmCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(20.dp))
                Text(title, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
            }
            if (subtitle != null) Text(subtitle, fontSize = FontSize.sm, color = c.textMuted)
            content()
        }
    }
}

@Composable
private fun NoneText(text: String) {
    Text(text, color = gm.textMuted, modifier = Modifier.padding(vertical = Space.s4))
}

private val PHASE_KINDS = listOf("inaccuracy", "mistake", "blunder")

private fun PhaseStat.count(kind: String): Int = when (kind) {
    "inaccuracy" -> inaccuracies
    "mistake" -> mistakes
    else -> blunders
}

/** `.ins-track`: a 12dp rounded track. */
@Composable
private fun Track(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(gm.surface2)) { content() }
}

@Composable
private fun PhasesCard(phases: List<PhaseStat>, modifier: Modifier) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val maxRate = maxOf(1.0, phases.maxOfOrNull { it.rate } ?: 0.0)
    InsCard(t("insights.phase.title"), "chart", t("insights.phase.subtitle"), modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            for (p in phases) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(i18n.t("insights.phase.${p.phase}"), fontWeight = FontWeight.SemiBold, color = c.text)
                        Text(
                            if (p.moves > 0) {
                                t("insights.phase.moves", "count" to p.moves) + " · " + t("insights.phase.rate", "rate" to fmt.upTo1(p.rate))
                            } else {
                                t("insights.phase.none")
                            },
                            fontSize = FontSize.xs, color = c.textSubtle,
                        )
                    }
                    val f = maxOf(if (p.total > 0) 0.03f else 0f, (p.rate / maxRate).toFloat())
                    Track {
                        if (f > 0f) {
                            Row(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape)) {
                                for (k in PHASE_KINDS) {
                                    val n = p.count(k)
                                    if (n > 0) Box(Modifier.weight(n.toFloat()).widthIn(min = 3.dp).fillMaxHeight().background(c.cls[k] ?: c.textSubtle))
                                }
                            }
                        }
                    }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        for (k in PHASE_KINDS) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(c.cls[k] ?: c.textSubtle))
                                Text("${p.count(k)} ${t("insights.phase.$k")}", fontSize = FontSize.xs, color = c.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PIECE_CODES = mapOf("pawn" to "wP", "knight" to "wN", "bishop" to "wB", "rook" to "wR", "queen" to "wQ")

@Composable
private fun HangingCard(list: List<HangingStat>, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val total = list.sumOf { it.count }
    InsCard(t("insights.hanging.title"), "shield", t("insights.hanging.subtitle"), modifier) {
        if (total == 0) {
            NoneText(t("insights.hanging.none"))
            return@InsCard
        }
        val max = maxOf(1, list.maxOf { it.count })
        val px = with(LocalDensity.current) { 32.dp.roundToPx() }
        val images = rememberPieceImages(px)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalAlignment = Alignment.Bottom) {
            for (p in list) {
                val name = i18n.t("insights.hanging.pieces.${p.piece}")
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$name: ${p.count}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(fmt.number(p.count), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text)
                    Box(
                        Modifier.widthIn(max = 44.dp).fillMaxWidth().height(110.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface2),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        val h = if (p.count > 0) maxOf(0.06f, p.count.toFloat() / max) else 0f
                        if (h > 0f) {
                            Box(
                                Modifier.fillMaxWidth().fillMaxHeight(h)
                                    .clip(RoundedCornerShape(topStart = Radius.sm, topEnd = Radius.sm))
                                    .background(if (p.count == max) c.cls.blunder else c.cls.mistake),
                            )
                        }
                    }
                    val img = images?.get(PIECE_CODES[p.piece] ?: "wP")
                    if (img != null) Image(img, null, Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                    Text(name, fontSize = FontSize.xs, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
        GmButton(t("insights.hanging.drill"), { nav.go("#/drills/hanging") }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("target"))
    }
}

@Composable
private fun TacticsCard(all: List<TacticStat>, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val list = all.take(7)
    InsCard(t("insights.tactics.title"), "bolt", t("insights.tactics.subtitle"), modifier) {
        if (list.isEmpty()) {
            NoneText(t("insights.tactics.none"))
            return@InsCard
        }
        val max = maxOf(1, list.maxOf { it.count })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val small = maxWidth < 400.dp
            val labelW = maxOf(if (small) 80.dp else 90.dp, maxWidth * (if (small) 0.40f else 0.34f))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (x in list) {
                    val label = themeLabel(x.theme)
                    val aria = t("insights.tactics.practiceAria", "theme" to label)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radius.md))
                            .clickable(role = Role.Button) { nav.go("#/puzzles?theme=" + java.net.URLEncoder.encode(x.theme, "UTF-8").replace("+", "%20")) }
                            .clearAndSetSemantics { contentDescription = "$aria (${x.count})" }
                            .padding(horizontal = Space.s2, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (small) Space.s2 else Space.s3),
                    ) {
                        Text(label, Modifier.width(labelW), fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Track(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth(maxOf(0.04f, x.count.toFloat() / max)).fillMaxHeight().clip(CircleShape).background(c.cls.great))
                        }
                        Text(fmt.number(x.count), fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 16.dp))
                        Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendCard(pts: List<TrendPoint>, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    if (pts.size < 2) {
        InsCard(t("insights.trend.title"), "target", null, modifier) { NoneText(t("insights.trend.none")) }
        return
    }
    val avg = pts.sumOf { it.accuracy } / pts.size
    InsCard(t("insights.trend.title"), "target", t("insights.trend.subtitle", "count" to pts.size), modifier) {
        val win = c.primary
        val loss = c.danger
        val other = c.textMuted
        AccuracyChart(
            values = remember(pts) { pts.map { it.accuracy } },
            colors = remember(pts, win, loss, other) {
                pts.map {
                    when (it.outcome) {
                        "win" -> win
                        "loss" -> loss
                        else -> other
                    }
                }
            },
            average = avg,
            label = t("insights.trend.title"),
            modifier = Modifier.fillMaxWidth(),
            pointLabel = { i ->
                val p = pts[i]
                val date = Fmt.parseInstant(p.date)?.let { fmt.date(it, "MMMd") } ?: p.date
                i18n.t("insights.trend.point", "date" to date, "value" to fmt.upTo1(p.accuracy) + "%")
            },
            onPoint = { i -> nav.go("#/review/${pts[i].gameId}") },
        )
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3), itemVerticalAlignment = Alignment.CenterVertically) {
            for ((o, col) in listOf("Win" to win, "Draw" to other, "Loss" to loss)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(col))
                    Text(t("insights.trend.legend$o"), fontSize = FontSize.xs, color = c.textMuted)
                }
            }
            Spacer(Modifier.weight(1f))
            Text(t("insights.trend.average", "value" to fmt.upTo1(avg) + "%"), fontSize = FontSize.xs, color = c.textSubtle)
        }
    }
}

/** `.ins-wdl`: win / draw / loss proportions. */
@Composable
fun WdlBar(wins: Int, draws: Int, losses: Int, label: String, modifier: Modifier = Modifier) {
    val c = gm
    val total = maxOf(1, wins + draws + losses)
    Row(modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(c.surface2).clearAndSetSemantics { contentDescription = label }) {
        if (wins > 0) Box(Modifier.weight(wins.toFloat() / total).fillMaxHeight().background(c.primary))
        if (draws > 0) Box(Modifier.weight(draws.toFloat() / total).fillMaxHeight().background(c.textSubtle))
        if (losses > 0) Box(Modifier.weight(losses.toFloat() / total).fillMaxHeight().background(c.danger))
        if (wins + draws + losses == 0) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ColorsCard(byColor: Map<String, Record>, modifier: Modifier) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    InsCard(t("insights.color.title"), "flag", null, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            for (side in listOf("white", "black")) {
                val r = byColor[side]
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Text(if (side == "white") "♔" else "♚", fontSize = 22.sp, lineHeight = 24.sp, color = c.text, modifier = Modifier.clearAndSetSemantics {})
                        Text(i18n.t("insights.color.$side"), fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.weight(1f))
                        if (r != null) Text(t("insights.weak.games", "count" to r.games), fontSize = FontSize.xs, color = c.textSubtle)
                    }
                    if (r == null) {
                        Text(t("insights.color.none"), fontSize = FontSize.sm, color = c.textSubtle)
                    } else {
                        val rec = t("insights.color.record", "wins" to r.wins, "draws" to r.draws, "losses" to r.losses)
                        WdlBar(r.wins, r.draws, r.losses, rec)
                        Row {
                            Text(rec, fontSize = FontSize.xs, color = c.text, modifier = Modifier.weight(1f))
                            r.accuracy?.let { Text(t("insights.color.accuracy", "value" to fmt.upTo1(it) + "%"), fontSize = FontSize.xs, color = c.textSubtle) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpeningsCard(list: List<OpeningRecord>, modifier: Modifier) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    InsCard(t("insights.openings.title"), "openings", null, modifier) {
        if (list.isEmpty()) {
            NoneText(t("insights.openings.none"))
            return@InsCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            for (o in list) {
                val rec = t("insights.color.record", "wins" to o.wins, "draws" to o.draws, "losses" to o.losses)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Text(o.name, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            t("insights.openings.games", "count" to o.games) + (o.accuracy?.let { " · " + fmt.upTo1(it) + "%" } ?: ""),
                            fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1,
                        )
                    }
                    WdlBar(o.wins, o.draws, o.losses, rec)
                    Text(rec, fontSize = FontSize.xs, color = c.textSubtle)
                }
            }
        }
    }
}

@Composable
private fun ConversionCard(conv: Conversion, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    InsCard(t("insights.conversion.title"), "trophy", t("insights.conversion.subtitle"), modifier) {
        val total = conv.winningGames
        if (total <= 0) {
            NoneText(t("insights.conversion.none"))
            return@InsCard
        }
        val pct = (conv.converted * 100.0 / total).roundToInt()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
            ProgressRing(pct, Modifier.clearAndSetSemantics {}, size = 64.dp, thickness = 7.dp)
            Text(t("insights.conversion.rate", "converted" to conv.converted, "total" to total), fontSize = FontSize.lg, fontWeight = FontWeight.SemiBold, color = c.text)
        }
        if (conv.failed.isNotEmpty()) {
            Text(t("insights.conversion.failed"), fontSize = FontSize.xs, color = c.textSubtle, modifier = Modifier.padding(top = Space.s1))
            val open = t("insights.conversion.open")
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                for (f in conv.failed) {
                    val loss = f.outcome == "loss"
                    val outcome = i18n.t("insights.conversion.outcome.${if (loss) "loss" else "draw"}")
                    val best = t("insights.conversion.best", "value" to advantageLabel(f.bestCp) { fmt.upTo1(it) })
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radius.md))
                            .background(c.surface2)
                            .clickable(role = Role.Button) { nav.go(momentHref(f.gameId, f.ply)) }
                            .clearAndSetSemantics { contentDescription = "$open: $outcome, $best" }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s3),
                    ) {
                        MiniBoard(f.fen, Modifier.width(56.dp), orientation = f.color)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                            GmBadge(outcome, kind = if (loss) BadgeKind.Danger else BadgeKind.Warning)
                            Text(best, fontSize = FontSize.xs, color = c.textSubtle)
                        }
                        Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeCard(tt: TimeTrouble, modifier: Modifier) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val low = if (tt.lowTimeMoves > 0) tt.lowTimeErrors * 100.0 / tt.lowTimeMoves else 0.0
    val norm = if (tt.normalMoves > 0) tt.normalErrors * 100.0 / tt.normalMoves else 0.0
    val max = maxOf(1.0, low, norm)
    InsCard(t("insights.time.title"), "clock", t("insights.time.subtitle", "secs" to tt.lowTimeSecs), modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            for ((key, rate, color) in listOf(Triple("insights.time.low", low, c.cls.blunder), Triple("insights.time.normal", norm, c.cls.best))) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(i18n.t(key), fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.weight(1f))
                        Text(t("insights.time.rate", "rate" to fmt.number(Math.round(rate))), fontSize = FontSize.xs, color = c.textSubtle)
                    }
                    Track { Box(Modifier.fillMaxWidth(maxOf(0.03f, (rate / max).toFloat())).fillMaxHeight().clip(CircleShape).background(color)) }
                }
            }
        }
        Text(t("insights.time.games", "count" to tt.gamesWithClock), fontSize = FontSize.xs, color = c.textSubtle)
    }
}
