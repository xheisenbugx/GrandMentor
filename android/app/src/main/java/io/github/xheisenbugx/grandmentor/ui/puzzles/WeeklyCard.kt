package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

// "Your weekly set" entry points outside the set itself (web components/weekly-card.js):
//   WeeklyHubEntry()     — the Puzzles hub banner (web weeklyHubEntry())
//   WeeklyInsightsCard() — the Insights card: this week + solve rate per theme (web weeklyInsightsCard())
// Both read GET /api/weekly/history (never builds a set); leaving the screen cancels the request.

/** Weeks shown in the Insights card. */
private const val CARD_WEEKS = 4

/** Themes shown in the Insights card (most practiced first). */
private const val CARD_THEMES = 5

/** `themes.<id>` when translated, else the id (web `themeName`). */
private fun themeName(i18n: I18n, id: String): String = if (id.isNotEmpty() && i18n.has("themes.$id")) i18n.t("themes.$id") else id

/** `"2026-W41"` → `"41"`. */
internal fun weekNum(key: String): String = Regex("W(\\d+)$").find(key)?.groupValues?.get(1)?.toIntOrNull()?.toString() ?: ""

/**
 * The Puzzles hub banner linking to `#/puzzles/weekly` with this week's progress (web
 * `weeklyHubEntry()`). Shows "Fresh set ready" until the history arrives; a failed request leaves
 * the banner as it is (it still links to the set).
 */
@Composable
fun WeeklyHubEntry(modifier: Modifier = Modifier) {
    val c = gm
    val env = puzzleEnv()
    val i18n = i18n()
    val nav = LocalNavigator.current
    val progress by produceState<WeeklyProgress?>(null, env) {
        value = runCatching { env.api.get<WeeklyHistory>("/api/weekly/history?weeks=1") }.getOrNull()
            ?.weeks?.lastOrNull()?.progress?.takeIf { it.total > 0 }
    }
    val p = progress
    val finished = p != null && p.done >= p.total
    val (ctaKind, ctaIcon, ctaText) = when {
        p == null || p.done <= 0 -> Triple(ButtonKind.Secondary, "arrow-right", t("weekly.hub.cta"))
        finished -> Triple(ButtonKind.Ghost, "check", t("weekly.hub.ctaDone"))
        else -> Triple(ButtonKind.Primary, "play", t("weekly.hub.ctaContinue"))
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < 600.dp
        PzCard(Modifier.fillMaxWidth(), tint = sideBrush(c.infoSoft), onClick = { nav.go("#/puzzles/weekly") }) {
            @Composable
            fun Main(m: Modifier) {
                Column(m, verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    Text(t("weekly.hub.title"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
                    Text(t("weekly.hub.desc"), fontSize = FontSize.md, color = c.textMuted)
                    WrapRow(gap = 0.dp) {
                        if (p == null) {
                            Text(t("weekly.hub.notStarted"), fontSize = FontSize.sm, color = c.textSubtle)
                        } else {
                            Text(t("weekly.progress", "done" to formatNumber(i18n, p.done), "total" to formatNumber(i18n, p.total)), fontSize = FontSize.sm, color = c.textSubtle)
                            DotSep()
                            Text(t("weekly.solvedCount", "count" to p.solved), fontSize = FontSize.sm, color = c.textSubtle)
                        }
                    }
                }
            }
            val cta = @Composable { m: Modifier ->
                GmButton(ctaText, { nav.go("#/puzzles/weekly") }, m, kind = ctaKind, icon = GmIcons.icon(ctaIcon))
            }
            if (narrow) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    IconTile("calendar", c.infoSoft, c.info)
                    Main(Modifier.weight(1f))
                }
                Spacer(Modifier.height(Space.s4))
                cta(Modifier.fillMaxWidth())
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    IconTile("calendar", c.infoSoft, c.info)
                    Main(Modifier.weight(1f))
                    cta(Modifier)
                }
            }
        }
    }
}

/** One theme row of the Insights table: name, solve rate per week (null = no data), trend. */
@Immutable
internal data class WeeklyThemeRow(val theme: String, val rates: List<Int?>, val counts: List<Pair<Int, Int>?>, val trend: String?)

/** The Insights table model (web `weeklyInsightsCard` data step), pure for tests. */
@Immutable
internal data class WeeklyTable(val current: WeeklyProgress?, val weeks: List<WeeklyWeek>, val rows: List<WeeklyThemeRow>)

internal fun weeklyTable(all: List<WeeklyWeek>): WeeklyTable {
    val current = all.lastOrNull()
    // Weeks without a set are skipped (this week always shows).
    val weeks = all.filter { it.progress != null || it === current }
    val totals = LinkedHashMap<String, Int>()
    for (w in weeks) for (s in w.themes) totals[s.theme] = (totals[s.theme] ?: 0) + s.attempted
    val themes = totals.entries.filter { it.value > 0 }
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(CARD_THEMES).map { it.key }
    fun cell(w: WeeklyWeek, theme: String) = w.themes.firstOrNull { it.theme == theme && it.attempted > 0 }
    val rows = themes.map { theme ->
        val cells = weeks.map { cell(it, theme) }
        val rates = cells.map { c -> c?.let { Math.round(it.solved * 100.0 / it.attempted).toInt() } }
        val seen = rates.filterNotNull()
        val trend = if (seen.size >= 2) {
            val diff = seen[seen.size - 1] - seen[seen.size - 2]
            if (diff > 5) "up" else if (diff < -5) "down" else "same"
        } else {
            null
        }
        WeeklyThemeRow(theme, rates, cells.map { c -> c?.let { it.solved to it.attempted } }, trend)
    }
    return WeeklyTable(current?.progress, weeks, rows)
}

/**
 * The Insights card (web `weeklyInsightsCard()`): this week's progress and the solve rate per
 * theme over the last 4 weeks, with a trend arrow. Disappears if the history can't be loaded.
 */
@Composable
fun WeeklyInsightsCard(modifier: Modifier = Modifier) {
    val c = gm
    val env = puzzleEnv()
    val i18n = i18n()
    val nav = LocalNavigator.current
    // null = loading; Result.failure = hide the card.
    val data by produceState<Result<WeeklyTable>?>(null, env) {
        value = runCatching { weeklyTable(env.api.get<WeeklyHistory>("/api/weekly/history?weeks=$CARD_WEEKS").weeks) }
    }
    val d = data
    if (d != null && d.isFailure) return
    PzCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Icon(GmIcons.icon("calendar"), null, tint = c.primaryText, modifier = Modifier.size(20.dp))
            Text(t("weekly.card.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
        }
        Text(t("weekly.card.subtitle"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = Space.s1, bottom = Space.s3))
        val table = d?.getOrNull()
        if (table == null) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(Radius.xs)).background(c.surface2))
                Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(RoundedCornerShape(Radius.xs)).background(c.surface2))
            }
            return@PzCard
        }
        val p = table.current
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatLabel(t("weekly.card.thisWeek"), Modifier.weight(1f))
                    Text(
                        if (p != null && p.total > 0) t("weekly.progress", "done" to formatNumber(i18n, p.done), "total" to formatNumber(i18n, p.total)) else t("weekly.card.notStarted"),
                        fontSize = FontSize.sm,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text,
                    )
                }
                ProgressBar(if (p != null && p.total > 0) p.done.toFloat() / p.total else 0f, height = 4.dp)
            }
            if (table.rows.isEmpty()) {
                Text(t("weekly.card.none"), color = c.textMuted, fontSize = FontSize.md, modifier = Modifier.padding(vertical = Space.s4))
            } else {
                WeeklyTableView(table, i18n)
            }
            GmButton(t("weekly.card.open"), { nav.go("#/puzzles/weekly") }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
        }
    }
}

@Composable
private fun WeeklyTableView(table: WeeklyTable, i18n: I18n) {
    val c = gm
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cellW = if (maxWidth < 360.dp) 40.dp else 50.dp
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("weekly.card.theme"), Modifier.weight(1f), fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.SemiBold)
                for (w in table.weeks) {
                    val label = dayMillis(w.weekStart)?.let { formatDate(i18n, it, "MMMd", utc = true) } ?: w.week
                    val weekOf = i18n.t("weekly.weekOf", "date" to label)
                    Text(
                        t("weekly.card.weekShort", "week" to weekNum(w.week)),
                        Modifier.width(cellW).semantics { contentDescription = weekOf },
                        fontSize = FontSize.xs,
                        color = c.textSubtle,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.width(18.dp))
            }
            for (row in table.rows) {
                val name = themeName(i18n, row.theme)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), fontSize = FontSize.sm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    row.rates.forEachIndexed { i, r ->
                        if (r == null) {
                            val none = i18n.t("weekly.card.noData")
                            Text("·", Modifier.width(cellW).semantics { contentDescription = none }, fontSize = FontSize.xs, color = c.textSubtle, textAlign = TextAlign.Center)
                        } else {
                            val (s, a) = row.counts[i] ?: (0 to 0)
                            Text(
                                "$r%",
                                Modifier
                                    .width(cellW)
                                    .clip(RoundedCornerShape(Radius.sm))
                                    .background(lerp(c.surface2, c.cls.best, r / 100f))
                                    .padding(vertical = 4.dp)
                                    .semantics { contentDescription = "$r% ($s/$a)" },
                                fontSize = FontSize.xs,
                                color = c.text,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    val trendLabel = when (row.trend) {
                        "up" -> i18n.t("weekly.card.trendUp")
                        "down" -> i18n.t("weekly.card.trendDown")
                        "same" -> i18n.t("weekly.card.trendSame")
                        else -> ""
                    }
                    Text(
                        when (row.trend) { "up" -> "▲"; "down" -> "▼"; "same" -> "•"; else -> "" },
                        Modifier.width(18.dp).semantics { if (trendLabel.isNotEmpty()) contentDescription = trendLabel },
                        fontSize = FontSize.xs,
                        color = when (row.trend) { "up" -> c.successText; "down" -> c.dangerText; else -> c.textSubtle },
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
