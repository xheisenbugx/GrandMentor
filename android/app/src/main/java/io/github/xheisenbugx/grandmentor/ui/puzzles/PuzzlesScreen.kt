package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * The `puzzles` page (web `pages/puzzles.js`): the hub at `#/puzzles`, the rated solver at
 * `#/puzzles?play=1[&theme=fork]`, Puzzle Rush, the daily puzzle, "My mistakes" and the weekly set.
 */
@Composable
fun PuzzlesScreen(match: Match) {
    val p = match.params
    when (p["mode"]) {
        "rush" -> RushScreen()
        "mistakes" -> MistakesScreen()
        "weekly" -> WeeklyScreen()
        "daily" -> SolverScreen(daily = true, initialTheme = "")
        else -> if (!p["play"].isNullOrEmpty() || !p["theme"].isNullOrEmpty()) SolverScreen(daily = false, initialTheme = p["theme"].orEmpty()) else PuzzleHub()
    }
}

/** Everything the hub shows, loaded in parallel; each part may fail on its own. */
internal class HubData(val profile: PuzzleProfile?, val themes: List<ThemeCount>, val mistakes: MistakeSummary?)

@Composable
internal fun PuzzleHub() {
    val env = puzzleEnv()
    val data by produceState<HubData?>(null, env) {
        value = coroutineScope {
            val profile = async { runCatching { env.api.get<PuzzleProfile>("/api/profile") }.getOrNull() }
            val themes = async { runCatching { env.api.get<List<ThemeCount>>("/api/puzzles/themes") }.getOrDefault(emptyList()) }
            val mistakes = async { runCatching { env.api.get<MistakeSummary>("/api/mistakes/summary") }.getOrNull() }
            HubData(profile.await(), themes.await(), mistakes.await())
        }
    }
    ScrollPage {
        PzPageHeader(t("puzzles.title"), t("puzzles.hub.subtitle"), "puzzle")
        val d = data
        if (d == null) LoadingBlock(t("puzzles.hub.loading")) else HubBody(d)
    }
}

@Composable
private fun HubBody(d: HubData) {
    val env = puzzleEnv()
    val now = env.now()
    val dailyDone = env.local?.string(dailyKey(now)) == "1"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) {
            val mistakes = d.mistakes
            // "Learn from your mistakes": first when something is due, otherwise right after the modes.
            if (mistakes != null && mistakes.due > 0) MistakesEntry(mistakes, width)
            CardGrid(listOf(0, 1, 2), grid3Columns(width)) { i, m ->
                when (i) {
                    0 -> RatedCard(d.profile, m)
                    1 -> RushCard(d.profile, m)
                    else -> DailyCard(d.profile, now, dailyDone, m)
                }
            }
            if (mistakes != null && mistakes.due <= 0) MistakesEntry(mistakes, width)
            WeeklyHubEntry()
            val list = filterThemes(d.themes).take(24)
            if (list.isNotEmpty()) ThemeTiles(list, width)
            HowTo(width)
        }
    }
}

@Composable
private fun ModeTitle(text: String) {
    Text(text, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = gm.text, lineHeight = 24.sp, modifier = Modifier.semantics { heading() })
}

@Composable
private fun BigNumber(value: String, label: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.padding(top = Space.s1)) {
        Text(value, fontSize = FontSize.x3l, fontWeight = FontWeight.Black, color = gm.text, letterSpacing = (-0.6).sp, lineHeight = 36.sp)
        Text(label, fontSize = FontSize.md, color = gm.textSubtle, modifier = Modifier.padding(bottom = 4.dp))
    }
}

@Composable
private fun SubtleText(text: String) {
    Text(text, fontSize = FontSize.sm, color = gm.textSubtle)
}

@Composable
private fun RatedCard(profile: PuzzleProfile?, modifier: Modifier) {
    val c = gm
    val i18n = i18n()
    val nav = LocalNavigator.current
    val rating = profile?.puzzleRating?.takeIf { it.isFinite() }?.let { Math.round(it) }
    val solved = profile?.puzzlesSolved ?: 0
    val total = solved + (profile?.puzzlesFailed ?: 0)
    val pct = if (total > 0) Math.round(solved * 100.0 / total) else 0
    val go = { nav.go("#/puzzles?play=1") }
    PzCard(modifier, tint = featureBrush(), onClick = go) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            IconTile("target", c.primarySoft, c.primaryText)
            ModeTitle(t("puzzles.hub.rated.title"))
            Text(t("puzzles.hub.rated.desc"), color = c.textMuted, fontSize = FontSize.md)
            BigNumber(rating?.let { formatNumber(i18n, it) } ?: "—", t("puzzles.hub.rated.ratingLabel"))
            WrapRow(gap = 0.dp) {
                SubtleText(t("puzzles.hub.rated.solved", "count" to solved))
                DotSep()
                SubtleText(if (total > 0) t("puzzles.hub.rated.success", "pct" to pct) else t("puzzles.hub.rated.noAttempts"))
            }
            Spacer(Modifier.weight(1f))
        }
        GmButton(t("puzzles.hub.rated.cta"), go, Modifier.padding(top = Space.s3), kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"), block = true)
    }
}

@Composable
private fun RushCard(profile: PuzzleProfile?, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val go = { nav.go("#/puzzles/rush") }
    PzCard(modifier, onClick = go) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            IconTile("bolt", c.warningSoft, c.warningText)
            ModeTitle(t("puzzles.rushTitle"))
            Text(t("puzzles.hub.rush.desc"), color = c.textMuted, fontSize = FontSize.md)
            BigNumber("${profile?.rushBest ?: 0}", t("puzzles.hub.rush.bestLabel"))
            WrapRow(gap = 0.dp) {
                SubtleText(t("puzzles.rush.modes.3.short"))
                DotSep()
                SubtleText(t("puzzles.rush.modes.5.short"))
                DotSep()
                SubtleText(t("puzzles.rush.modes.survival.short"))
            }
            Spacer(Modifier.weight(1f))
        }
        GmButton(t("puzzles.hub.rush.cta"), go, Modifier.padding(top = Space.s3), kind = ButtonKind.Secondary, size = ButtonSize.Large, icon = GmIcons.icon("bolt"), block = true)
    }
}

@Composable
private fun DailyCard(profile: PuzzleProfile?, now: Long, done: Boolean, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val go = { nav.go("#/puzzles/daily") }
    PzCard(modifier, onClick = go) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            CalendarTile(now, done)
            ModeTitle(t("puzzles.dailyTitle"))
            Text(t("puzzles.hub.daily.desc"), color = c.textMuted, fontSize = FontSize.md)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Icon(GmIcons.icon("fire"), null, tint = c.warningText, modifier = Modifier.size(18.dp))
                SubtleText(t("puzzles.dayStreak", "count" to (profile?.streakDays ?: 0)))
            }
            Spacer(Modifier.weight(1f))
        }
        GmButton(
            if (done) t("puzzles.hub.daily.solvedAgain") else t("puzzles.hub.daily.cta"),
            go,
            Modifier.padding(top = Space.s3),
            kind = if (done) ButtonKind.Ghost else ButtonKind.Secondary,
            size = ButtonSize.Large,
            icon = GmIcons.icon(if (done) "check" else "calendar"),
            block = true,
        )
    }
}

/** Hub banner for "Learn from your mistakes" with the due-count badge (web `mistakesEntry`). */
@Composable
private fun MistakesEntry(sum: MistakeSummary, width: Dp) {
    val c = gm
    val nav = LocalNavigator.current
    val due = sum.due
    val total = sum.total
    val go = { nav.go("#/puzzles/mistakes") }
    val narrow = width < 720.dp
    val cta = when {
        due > 0 -> t("puzzles.hub.mistakes.ctaDue", "count" to due)
        total > 0 -> t("puzzles.hub.mistakes.ctaPractice")
        else -> t("puzzles.hub.mistakes.ctaEmpty")
    }
    val dueText = t("puzzles.mistakes.dueToday", "count" to due)
    val icon = @Composable {
        Box {
            IconTile("target", c.dangerSoft, c.cls.miss)
            if (due > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(8.dp, (-6).dp)
                        .clip(CircleShape)
                        .background(c.surface)
                        .padding(2.dp)
                        .heightIn(min = 22.dp)
                        .widthIn(min = 22.dp)
                        .clip(CircleShape)
                        .background(c.dangerFill)
                        .padding(horizontal = 5.dp)
                        .clearAndSetSemantics { contentDescription = dueText },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (due > 99) "99+" else "$due", color = Color.White, fontSize = FontSize.xs, fontWeight = FontWeight.Black)
                }
            }
        }
    }
    val main = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            WrapRow {
                ModeTitle(t("puzzles.hub.mistakes.title"))
                if (due > 0) Badge(dueText, c.dangerSoft, c.cls.miss)
            }
            Text(if (total > 0) t("puzzles.hub.mistakes.desc") else t("puzzles.hub.mistakes.descEmpty"), color = c.textMuted, fontSize = FontSize.md)
            if (total > 0) {
                WrapRow(gap = 0.dp) {
                    SubtleText(t("puzzles.mistakes.inDeck", "count" to total))
                    DotSep()
                    SubtleText(t("puzzles.mistakes.mastered", "count" to sum.graduated))
                }
            }
        }
    }
    val button = @Composable { m: Modifier ->
        GmButton(cta, go, m, kind = if (due > 0) ButtonKind.Primary else ButtonKind.Secondary, icon = GmIcons.icon(if (due > 0) "play" else "arrow-right"))
    }
    PzCard(Modifier.fillMaxWidth(), tint = sideBrush(c.dangerSoft), onClick = go) {
        if (narrow) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                icon()
                main(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Space.s4))
            button(Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                icon()
                main(Modifier.weight(1f))
                button(Modifier)
            }
        }
    }
}

@Composable
private fun ThemeTiles(list: List<ThemeCount>, width: Dp) {
    val c = gm
    val i18n = i18n()
    val nav = LocalNavigator.current
    Column {
        PzSectionTitle(t("puzzles.hub.themesTitle"), top = 0.dp)
        Text(t("puzzles.hub.themesDesc"), color = c.textMuted, fontSize = FontSize.md, modifier = Modifier.padding(top = 0.dp, bottom = Space.s3).offset(y = (-8).dp))
        val cols = maxOf(1, ((width.value + 8) / (180 + 8)).toInt())
        CardGrid(list, cols, gap = Space.s2) { x, m ->
            Row(
                m
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(c.surface)
                    .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
                    .clickable(role = Role.Button) { nav.go("#/puzzles?play=1&theme=${java.net.URLEncoder.encode(x.theme, "UTF-8")}") }
                    .padding(horizontal = Space.s3, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface2).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                    Text(themeEmoji(x.theme), fontSize = 17.sp)
                }
                Text(themeLabel(i18n, x.theme), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis)
                x.count?.let { Text(formatNumber(i18n, it), fontSize = FontSize.xs, color = c.textSubtle) }
            }
        }
    }
}

@Composable
private fun HowTo(width: Dp) {
    val c = gm
    Column {
        PzSectionTitle(t("puzzles.hub.howTitle"), top = 0.dp)
        val steps = listOf(
            Triple("1", t("puzzles.hub.how1Title"), t("puzzles.hub.how1Text")),
            Triple("2", t("puzzles.hub.how2Title"), t("puzzles.hub.how2Text")),
            Triple("3", t("puzzles.hub.how3Title"), t("puzzles.hub.how3Text")),
        )
        CardGrid(steps, grid3Columns(width)) { (n, head, text), m ->
            PzCard(m, padding = PaddingValues(horizontal = Space.s4, vertical = Space.s3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(c.primarySoft), contentAlignment = Alignment.Center) {
                        Text(n, color = c.primaryText, fontWeight = FontWeight.Black, fontSize = FontSize.md, textAlign = TextAlign.Center)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(head, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
                        Text(text, color = c.textMuted, fontSize = FontSize.sm, modifier = Modifier.padding(top = Space.s1))
                    }
                }
            }
        }
    }
}
