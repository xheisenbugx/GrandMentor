package io.github.xheisenbugx.grandmentor.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.SectionTitle
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Tip of the day ids: `home.tips.<id>.{title,body}` (home.js `TIP_IDS`). */
val TIP_IDS = listOf(
    "center", "develop", "castle", "cct", "queenEarly", "knightRim", "openFiles", "count", "reason", "kingActive",
    "passedPush", "rookBehind", "tradeAhead", "forks", "pins", "backRank", "bishopPair", "worstPiece", "resign", "review",
    "dailyPuzzles", "useTime", "opposition", "matePatterns", "playBoard", "pawnGrab", "doubled", "plan", "pawnDefense", "fun",
)

/** The web's `dayOfYear()` (local date; Jan 1 = 1). */
fun dayOfYear(d: LocalDate = LocalDate.now()): Int = d.dayOfYear

/** The greeting for the hour (each contains `{name}`). */
fun greetingKey(hour: Int): String = when {
    hour < 5 -> "home.greeting.late"
    hour < 12 -> "home.greeting.morning"
    hour < 18 -> "home.greeting.afternoon"
    else -> "home.greeting.evening"
}

/** Everything Home loads (home.js `load()`); failed requests leave empty values. */
@Immutable
data class HomeData(
    val profile: Profile? = null,
    val games: List<GameSummary> = emptyList(),
    val gamesOk: Boolean = true,
    val bots: List<Bot> = emptyList(),
    val progress: List<LessonProgress> = emptyList(),
    val courses: List<Course> = emptyList(),
    val daily: Puzzle? = null,
    val offline: Boolean = false,
) {
    val botsById: Map<String, Bot> by lazy { bots.associateBy { it.id } }
    val nextLesson: NextLesson? by lazy { nextLesson(courses, progress) }
}

suspend fun loadHome(api: Api): HomeData = coroutineScope {
    val profile = async { api.settle<Profile>("/api/profile") }
    val games = async { api.settle<List<GameSummary>>("/api/games?limit=6") }
    val bots = async { api.settle<List<Bot>>("/api/bots") }
    val progress = async { api.settle<List<LessonProgress>>("/api/progress") }
    val courses = async { api.settle<List<Course>>("/api/courses") }
    val daily = async { api.settle<Puzzle>("/api/puzzles/daily") }
    val p = profile.await()
    val g = games.await()
    val b = bots.await()
    HomeData(
        profile = p.valueOrNull,
        games = g.valueOrNull.orEmpty(),
        gamesOk = g.ok,
        bots = b.valueOrNull.orEmpty(),
        progress = progress.await().valueOrNull.orEmpty(),
        courses = courses.await().valueOrNull.orEmpty(),
        daily = daily.await().valueOrNull?.takeIf { it.fen.isNotEmpty() },
        offline = !p.ok && !g.ok && !b.ok,
    )
}

/** Display name of a puzzle theme: `themes.<id>` when translated, else prettified (home.js `prettyTheme`). */
fun prettyTheme(i18n: I18n, theme: String): String {
    if (theme.isNotEmpty() && i18n.has("themes.$theme")) return i18n.t("themes.$theme")
    val s = theme.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace(Regex("[_-]+"), " ").trim()
    return s.replaceFirstChar { it.uppercase() }
}

/** library.js `gameTitle()`: "You vs Martin" or "White – Black". */
fun gameTitle(i18n: I18n, g: GameSummary, botsById: Map<String, Bot>): String {
    val uc = g.userColor
    if (uc == "white" || uc == "black") {
        val opp = if (uc == "white") g.black else g.white
        val bot = g.botId?.let { botsById[it] }
        return i18n.t("library.gameTitle.you", "opponent" to (bot?.name?.ifEmpty { null } ?: opp.ifEmpty { i18n.t("library.gameTitle.opponent") }))
    }
    return i18n.t(
        "library.gameTitle.players",
        "white" to g.white.ifEmpty { i18n.t("library.gameTitle.white") },
        "black" to g.black.ifEmpty { i18n.t("library.gameTitle.black") },
    )
}

/** `#/` dashboard (web/js/pages/home.js). */
@Composable
fun HomeScreen(@Suppress("UNUSED_PARAMETER") match: Match) {
    val services = LocalServices.current
    val data by produceState<HomeData?>(null) { value = loadHome(services.api) }
    HomeContent(data)
}

/** The dashboard for [data] (null = still loading: skeletons). [showDaily] is off in UI tests: it also
 *  hides the first-week card, which loads its own data through the app services. */
@Composable
fun HomeContent(data: HomeData?, showDaily: Boolean = true) {
    val nav = LocalNavigator.current
    var tipIndex by rememberSaveable { mutableIntStateOf(dayOfYear() % TIP_IDS.size) }
    val ctx = remember(data) { data?.let { DailyContext(it.bots, it.courses, it.games, it.daily, it.nextLesson) } }
    ScrollPage {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth
            val narrow = w < 560.dp
            val wide = w >= 900.dp
            Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                Hero(data, narrow, compact = w < 820.dp)
                if (showDaily) FirstWeekSlot()
                if (showDaily) DailyPanel(ctx)
                CtaGrid(data, cols = if (wide) 4 else if (narrow) 1 else 2, narrow = narrow)
                Column {
                    SectionTitle(t("home.playABot")) { Link(t("common.seeAll")) { nav.go("#/play") } }
                    BotsRow(data)
                }
                val main: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                        Column {
                            SectionTitle(t("home.recentGames")) { Link(t("nav.library")) { nav.go("#/library") } }
                            RecentGames(data, showTime = !narrow)
                        }
                        TipCard(TIP_IDS[tipIndex]) { tipIndex = (tipIndex + 1) % TIP_IDS.size }
                    }
                }
                val puzzle: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        SectionTitle(t("home.dailyPuzzle")) { Link(t("home.morePuzzles")) { nav.go("#/puzzles") } }
                        DailyPuzzleCard(data)
                    }
                }
                when {
                    wide -> Row(horizontalArrangement = Arrangement.spacedBy(Space.s6)) {
                        main(Modifier.weight(1f))
                        Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                            puzzle(Modifier)
                            RatingCard(data)
                        }
                    }
                    narrow -> {
                        main(Modifier)
                        puzzle(Modifier)
                        RatingCard(data)
                    }
                    else -> {
                        main(Modifier)
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                            puzzle(Modifier.weight(1f))
                            Box(Modifier.weight(1f)) { RatingCard(data) }
                        }
                    }
                }
            }
        }
    }
}

/** The guided first week (web/js/components/firstweek.js), right under the hero like home.js.
 *  It loads `/api/first-week` itself and shows nothing unless the player is eligible. */
@Composable
private fun FirstWeekSlot() = io.github.xheisenbugx.grandmentor.ui.learn.FirstWeekCard()

@Composable
private fun Link(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = gm.link,
        fontSize = FontSize.md,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.sm))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
private fun Hero(data: HomeData?, narrow: Boolean, compact: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(Brush.radialGradient(listOf(c.primarySoft, Color.Transparent), center = Offset.Zero, radius = size.maxDimension * 0.75f))
                },
        ) {
            // Decoration only: matchParentSize so the big glyph never makes the card taller.
            Box(Modifier.matchParentSize().clipToBounds()) {
                Text(
                    "♞",
                    fontSize = 180.sp,
                    lineHeight = 180.sp,
                    color = c.text.copy(alpha = 0.04f),
                    modifier = Modifier.align(Alignment.BottomEnd).wrapContentSize(unbounded = true).offset(x = 10.dp, y = 48.dp).clearAndSetSemantics {},
                )
            }
            if (data == null) {
                Column(Modifier.padding(if (narrow) Space.s5 else Space.s6)) {
                    Skeleton(Modifier.fillMaxWidth(0.4f).height(22.dp))
                    Spacer(Modifier.height(Space.s3))
                    Skeleton(Modifier.fillMaxWidth(0.6f).height(12.dp))
                }
                return@Box
            }
            val name = displayName(data.profile?.name).ifEmpty { t("home.friend") }
            val streak = data.profile?.streakDays ?: 0
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = if (compact) Space.s5 else Space.s7, vertical = if (compact) Space.s5 else Space.s6),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(Space.s5),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s5),
                    modifier = Modifier.padding(end = Space.s6),
                ) {
                    if (!narrow) {
                        Box(
                            Modifier.size(70.dp).border(3.dp, c.primarySoft, CircleShape).padding(3.dp).clip(CircleShape).background(c.surface3).clearAndSetSemantics {},
                            contentAlignment = Alignment.Center,
                        ) { Text(userAvatar(data.profile), fontSize = 34.sp) }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.widthIn(max = if (narrow) 520.dp else 460.dp)) {
                        Eyebrow(fmt.date(Instant.now(), "EEEEMMMMd"))
                        val mark = "\u0001"
                        val parts = i18n.t(greetingKey(LocalTime.now().hour), "name" to mark).split(mark)
                        Text(
                            buildAnnotatedString {
                                append(parts.getOrElse(0) { "" })
                                withStyle(SpanStyle(color = c.primaryText)) { append(name) }
                                append(parts.drop(1).joinToString(name))
                            },
                            fontSize = if (compact) FontSize.x2l else FontSize.x3l,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                            lineHeight = if (compact) 31.sp else 40.sp,
                            color = c.text,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            when {
                                data.offline -> t("home.hero.offline")
                                data.games.isNotEmpty() -> t("home.hero.returning")
                                else -> t("home.hero.welcome")
                            },
                            fontSize = FontSize.md,
                            color = c.textMuted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s3), modifier = if (narrow) Modifier.fillMaxWidth() else Modifier) {
                    HeroStat(
                        "fire", streak.toString(), t("home.dayStreak", "count" to streak),
                        if (streak > 0) c.warningSoft else c.surface3, if (streak > 0) c.warningText else c.textSubtle,
                        t("home.streakTitle"), if (narrow) Modifier.weight(1f) else Modifier,
                    )
                    data.profile?.let { p ->
                        HeroStat(
                            "puzzle", Math.round(p.puzzleRating).toString(), t("home.puzzleRatingLower"),
                            c.accentSoft, c.accentText, t("home.yourPuzzleRating"), if (narrow) Modifier.weight(1f) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStat(icon: String, value: String, label: String, bg: Color, fg: Color, title: String, modifier: Modifier) {
    val c = gm
    Row(
        modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface2)
            .border(1.dp, c.border, RoundedCornerShape(Radius.lg))
            .clearAndSetSemantics { contentDescription = "$title: $value $label" }
            .padding(horizontal = Space.s4, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        IconTile(icon, bg, fg)
        Column {
            Text(value, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, lineHeight = 26.sp)
            Text(label, fontSize = FontSize.xs, color = c.textSubtle)
        }
    }
}

private data class Cta(
    val href: String,
    val icon: String,
    val accent: Color,
    val eyebrow: String,
    val title: String,
    val text: String?,
    val progress: Pair<Int, Int>? = null,
    val main: Boolean = false,
)

@Composable
private fun CtaGrid(data: HomeData?, cols: Int, narrow: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    val nav = LocalNavigator.current
    if (data == null) {
        GridRows(List(4) { it }, cols) { _, m -> Skeleton(m.height(if (narrow) 96.dp else 160.dp), Radius.lg) }
        return
    }
    val last = data.games.firstOrNull()
    val nl = data.nextLesson
    val daily = data.daily
    val cards = listOf(
        Cta("#/play", "play", c.primary, t("nav.play"), t("home.playABot"), t("home.cta.playText"), main = true),
        Cta(
            "#/puzzles/daily", "calendar", c.accent, t("home.dailyPuzzle"),
            if (daily != null) t("home.cta.puzzleOfTheDay") else t("home.cta.solveAPuzzle"),
            if (daily != null) {
                t("common.rated", "rating" to daily.rating) + (daily.themes.firstOrNull()?.let { " · " + prettyTheme(i18n, it) } ?: "")
            } else {
                t("home.cta.puzzleText")
            },
        ),
        if (nl != null) {
            Cta(
                "#/learn/${enc(nl.course.id)}/${enc(nl.lesson.id)}", "learn", c.gold,
                if (nl.started) t("home.cta.continueLesson") else t("home.cta.startLearning"), nl.lesson.title,
                "${nl.course.icon.ifEmpty { "📘" }} ${nl.course.title}", progress = if (nl.total > 0) nl.completed to nl.total else null,
            )
        } else {
            Cta("#/learn", "learn", c.gold, t("nav.learn"), t("home.cta.lessons"), t("home.cta.lessonsText"))
        },
        if (last != null) {
            Cta(
                "#/review/${last.id}", "sparkles", c.cls.brilliant, t("nav.routes.review"), t("home.cta.reviewLast"),
                "${gameTitle(i18n, last, data.botsById)} · ${i18n.t("library.outcome.${gameOutcome(last)}")}",
            )
        } else {
            Cta("#/analysis", "analysis", c.cls.brilliant, t("nav.analysis"), t("home.cta.analysisBoard"), t("home.cta.analysisText"))
        },
    )
    val label = t("home.quickActions")
    Box(Modifier.semantics { contentDescription = label }) {
        GridRows(cards, cols) { cta, m -> CtaCard(cta, narrow, m) { nav.go(cta.href) } }
    }
}

/** Lays [items] out in rows of [cols] equal-width, equal-height cells. */
@Composable
private fun <T> GridRows(items: List<T>, cols: Int, gap: Dp = Space.s4, cell: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(if (cols == 1) Space.s3 else gap)) {
        for (row in items.chunked(cols)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (it in row) cell(it, Modifier.weight(1f).fillMaxHeight())
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CtaCard(cta: Cta, narrow: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = gm
    GmCard(modifier, padding = PaddingValues(0.dp), onClick = onClick) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(cta.accent))
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .then(
                    if (cta.main) {
                        Modifier.background(Brush.linearGradient(listOf(c.primarySoft, Color.Transparent), start = Offset.Zero, end = Offset(900f, 900f)))
                    } else {
                        Modifier
                    },
                )
                .heightIn(min = if (narrow) 0.dp else 129.dp)
                .padding(Space.s5),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                IconTile(cta.icon, cta.accent.copy(alpha = 0.18f), cta.accent, size = 44.dp, iconSize = 24.dp, shape = RoundedCornerShape(Radius.md))
                Column(Modifier.weight(1f).padding(end = Space.s4), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Eyebrow(cta.eyebrow)
                    Text(cta.title, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, lineHeight = 21.sp)
                    if (cta.text != null) {
                        Text(cta.text, fontSize = FontSize.sm, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    cta.progress?.let { (done, total) -> ProgressBar(done.toFloat() / total, Modifier.padding(top = Space.s2), height = 4.dp) }
                }
            }
            Icon(
                GmIcons.icon("chevron-right"), null, tint = c.textSubtle,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 8.dp).size(20.dp),
            )
        }
    }
}

@Composable
private fun BotsRow(data: HomeData?) {
    val c = gm
    val nav = LocalNavigator.current
    if (data == null) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) { repeat(6) { Skeleton(Modifier.width(104.dp).height(118.dp), Radius.lg) } }
        return
    }
    if (data.bots.isEmpty()) {
        GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(Space.s4), onClick = { nav.go("#/play") }) {
            Text(t("home.chooseOpponent"), color = c.link, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    val sorted = remember(data.bots) { data.bots.sortedBy { it.elo } }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), contentPadding = PaddingValues(bottom = Space.s1)) {
        items(sorted, key = { it.id }) { b -> BotTile(b) { nav.go("#/play/${enc(b.id)}") } }
    }
}

@Composable
private fun BotTile(b: Bot, onClick: () -> Unit) {
    val c = gm
    val ring = when (b.category) {
        "beginner" -> c.primary
        "intermediate" -> c.accent
        "advanced" -> c.warning
        "master" -> c.danger
        "coach" -> c.gold
        else -> Color.Transparent
    }
    val aria = t("home.playBotAria", "name" to b.name, "elo" to b.elo)
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        Modifier
            .width(104.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = aria }
            .padding(horizontal = Space.s2, vertical = Space.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s1),
    ) {
        Box(
            Modifier.size(60.dp).border(2.dp, ring, CircleShape).padding(2.dp).clip(CircleShape).background(c.surface3),
            contentAlignment = Alignment.Center,
        ) { Text(b.avatar.ifEmpty { "🤖" }, fontSize = 30.sp) }
        Text(b.name, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (b.category == "coach") t("home.coach") else b.elo.toString(), fontSize = FontSize.xs, color = c.textSubtle)
    }
}

@Composable
private fun RecentGames(data: HomeData?, showTime: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    when {
        data == null -> Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) { repeat(4) { Skeleton(Modifier.fillMaxWidth().height(14.dp)) } }
        !data.gamesOk -> GmCard(Modifier.fillMaxWidth()) {
            EmptyState(t("home.recent.unavailableTitle"), t("home.recent.unavailableText"), icon = "wifi-off", compact = true)
        }
        data.games.isEmpty() -> GmCard(Modifier.fillMaxWidth()) {
            EmptyState(
                t("home.recent.emptyTitle"), t("home.recent.emptyText"), emoji = "♞",
                actionLabel = t("home.recent.emptyAction"), actionIcon = "play", compact = true,
            ) { nav.go("#/play") }
        }
        else -> GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            val list = data.games.take(5)
            list.forEachIndexed { i, g ->
                val bot = g.botId?.let { data.botsById[it] }
                val outcome = gameOutcome(g)
                val meta = listOfNotNull(g.openingName?.takeIf { it.isNotBlank() }, t("common.moves", "count" to fullMoves(g))).joinToString(" · ")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { nav.go("#/review/${g.id}") }
                        .padding(horizontal = Space.s4, vertical = Space.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s3),
                ) {
                    ResultMarker(i18n.t("library.outcomeShort.$outcome"), outcome, i18n.t("library.outcome.$outcome"))
                    if (bot != null) {
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface3).clearAndSetSemantics {},
                            contentAlignment = Alignment.Center,
                        ) { Text(bot.avatar.ifEmpty { "🤖" }, fontSize = 17.sp) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(gameTitle(i18n, g, data.botsById), fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = FontSize.md)
                        Text(meta, fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val acc = userAccuracy(g)
                    AccuracyPill(acc, if (acc == null) t("library.accuracy.notReviewed") else t("library.accuracy.yours"))
                    if (showTime) Text(fmt.relative(g.createdAt), fontSize = FontSize.sm, color = c.textSubtle, maxLines = 1)
                    Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(20.dp))
                }
                if (i < list.lastIndex) HorizontalDivider(color = c.divider)
            }
        }
    }
}

@Composable
private fun TipCard(id: String, onNext: () -> Unit) {
    val c = gm
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(c.gold))
            Column(Modifier.weight(1f).padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    IconTile("hint", c.gold.copy(alpha = 0.18f), c.gold)
                    Column(Modifier.weight(1f)) {
                        Eyebrow(t("home.tipOfTheDay"))
                        Text(t("home.tips.$id.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.padding(top = 2.dp))
                        Text(t("home.tips.$id.body"), fontSize = FontSize.md, color = c.textMuted, modifier = Modifier.padding(top = Space.s1))
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    GmButton(
                        t("home.anotherTip"), onNext, kind = ButtonKind.Ghost, size = ButtonSize.Small,
                        icon = GmIcons.icon("refresh"), contentDescription = t("home.nextTip"),
                    )
                }
            }
        }
    }
}

private data class PuzzlePos(val fen: String, val lastMove: Pair<String, String>?, val turn: Side)

@Composable
private fun DailyPuzzleCard(data: HomeData?) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val daily = data?.daily
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(Space.s4)) {
        when {
            data == null -> Skeleton(Modifier.fillMaxWidth().aspectRatio(1f))
            daily == null -> EmptyState(
                t("home.dailyPuzzle"), t("home.daily.unavailable"), icon = "puzzle",
                actionLabel = t("home.daily.tryPuzzles"), actionKind = ButtonKind.Secondary, compact = true,
            ) { nav.go("#/puzzles") }
            else -> {
                val pos by produceState<PuzzlePos?>(null, daily) {
                    value = withContext(Dispatchers.Default) {
                        val fallback = PuzzlePos(daily.fen, null, Side.of(daily.fen.split(' ').getOrNull(1)))
                        runCatching {
                            val g = Game.of(daily.fen, daily.moves.take(1)) ?: return@runCatching fallback
                            PuzzlePos(g.fen, g.lastMove?.let { it.from to it.to }, g.turn)
                        }.getOrDefault(fallback)
                    }
                }
                val open = t("home.daily.open")
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radius.md))) {
                    val p = pos
                    if (p == null) {
                        Skeleton(Modifier.matchParentSize())
                    } else {
                        ChessBoard(
                            p.fen,
                            Modifier.matchParentSize(),
                            orientation = p.turn,
                            lastMove = p.lastMove,
                            animate = false,
                            sounds = false,
                            prefs = LocalBoardPrefs.current.copy(sounds = false),
                        )
                    }
                    Box(
                        Modifier
                            .matchParentSize()
                            .clickable(role = Role.Button) { nav.go("#/puzzles/daily") }
                            .clearAndSetSemantics { contentDescription = open },
                    )
                }
                Spacer(Modifier.height(Space.s4))
                val black = pos?.turn == Side.Black
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Box(
                        Modifier.size(14.dp).clip(CircleShape)
                            .background(if (black) BoardColors.evalBlack else BoardColors.evalWhite)
                            .border(1.dp, c.borderStrong, CircleShape),
                    )
                    Text(if (black) t("common.blackToMove") else t("common.whiteToMove"), fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.weight(1f))
                    GmBadge(t("common.rated", "rating" to (daily.rating.takeIf { it > 0 } ?: "?")), kind = BadgeKind.Info)
                }
                if (daily.themes.isNotEmpty()) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.padding(top = Space.s3),
                        horizontalArrangement = Arrangement.spacedBy(Space.s1),
                        verticalArrangement = Arrangement.spacedBy(Space.s1),
                    ) { for (th in daily.themes.take(3)) GmBadge(prettyTheme(i18n, th)) }
                }
                Spacer(Modifier.height(Space.s3))
                GmButton(t("home.daily.solve"), { nav.go("#/puzzles/daily") }, kind = ButtonKind.Primary, icon = GmIcons.icon("play"), block = true)
            }
        }
    }
}

@Composable
private fun RatingCard(data: HomeData?) {
    val c = gm
    val nav = LocalNavigator.current
    val p = data?.profile
    GmCard(Modifier.fillMaxWidth()) {
        when {
            data == null -> Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) { repeat(3) { Skeleton(Modifier.fillMaxWidth().height(12.dp)) } }
            p == null -> {
                CardTitle(t("home.puzzleRating"))
                Text(t("home.rating.noRating"), color = c.textMuted)
            }
            else -> {
                val rating = Math.round(p.puzzleRating)
                val solved = p.puzzlesSolved
                val failed = p.puzzlesFailed
                val rate = if (solved + failed > 0) Math.round(solved * 100.0 / (solved + failed)).toInt() else 0
                CardTitle(t("nav.puzzles"), GmIcons.icon("puzzle")) {
                    GmButton(t("home.rating.rush"), { nav.go("#/puzzles/rush") }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("bolt"))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rating.toString(), fontSize = FontSize.x4l, fontWeight = FontWeight.Black, letterSpacing = (-1.3).sp, lineHeight = 44.sp, color = c.text)
                        Text(
                            if (p.puzzleRd > 0) t("home.rating.confidence", "rd" to Math.round(p.puzzleRd)) else t("home.puzzleRating"),
                            fontSize = FontSize.xs, color = c.textSubtle,
                        )
                    }
                    val sr = t("home.rating.successRate")
                    ProgressRing(rate, Modifier.clearAndSetSemantics { contentDescription = "$sr: $rate%" })
                }
                Spacer(Modifier.height(Space.s4))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    MiniStat(t("home.rating.solved"), solved, Modifier.weight(1f))
                    MiniStat(t("home.rating.missed"), failed, Modifier.weight(1f))
                    MiniStat(t("home.rating.rushBest"), p.rushBest, Modifier.weight(1f))
                }
                Spacer(Modifier.height(Space.s4))
                GmButton(t("home.rating.train"), { nav.go("#/puzzles") }, kind = ButtonKind.Secondary, icon = GmIcons.icon("target"), block = true)
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Int, modifier: Modifier) {
    val c = gm
    Column(
        modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface2)
            .semantics(mergeDescendants = true) {}
            .padding(Space.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value.toString(), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text)
        Text(label, fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
