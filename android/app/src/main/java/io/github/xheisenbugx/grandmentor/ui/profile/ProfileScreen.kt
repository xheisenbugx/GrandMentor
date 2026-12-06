package io.github.xheisenbugx.grandmentor.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.put
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.home.BadgeKind
import io.github.xheisenbugx.grandmentor.ui.home.Course
import io.github.xheisenbugx.grandmentor.ui.home.EmptyState
import io.github.xheisenbugx.grandmentor.ui.home.Fmt
import io.github.xheisenbugx.grandmentor.ui.home.GameSummary
import io.github.xheisenbugx.grandmentor.ui.home.GmBadge
import io.github.xheisenbugx.grandmentor.ui.home.LessonProgress
import io.github.xheisenbugx.grandmentor.ui.home.Profile
import io.github.xheisenbugx.grandmentor.ui.home.ProgressBar
import io.github.xheisenbugx.grandmentor.ui.home.Skeleton
import io.github.xheisenbugx.grandmentor.ui.home.displayName
import io.github.xheisenbugx.grandmentor.ui.home.enc
import io.github.xheisenbugx.grandmentor.ui.home.settle
import io.github.xheisenbugx.grandmentor.ui.home.userAvatar
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.insights.Grid
import io.github.xheisenbugx.grandmentor.ui.insights.LineChart
import io.github.xheisenbugx.grandmentor.ui.insights.TopWeaknessesCard
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt

/** Load state of the page. */
sealed interface ProfileState {
    data object Loading : ProfileState
    data class Failed(val message: String?) : ProfileState
    data class Loaded(val data: ProfileData) : ProfileState
}

suspend fun loadProfile(api: Api): ProfileState = coroutineScope {
    val p = async { api.settle<Profile>("/api/profile") }
    val s = async { api.settle<Stats>("/api/stats") }
    val b = async { api.settle<List<Bot>>("/api/bots") }
    val pr = async { api.settle<List<LessonProgress>>("/api/progress") }
    val c = async { api.settle<List<Course>>("/api/courses") }
    val g = async { api.settle<List<GameSummary>>("/api/games?limit=200") }
    val pR = p.await()
    val sR = s.await()
    if (!pR.ok && !sR.ok) {
        val err = (pR as? io.github.xheisenbugx.grandmentor.ui.home.Settled.Err)?.error
        return@coroutineScope ProfileState.Failed(err?.message?.takeIf { it.isNotBlank() })
    }
    ProfileState.Loaded(
        ProfileData(
            profile = pR.valueOrNull ?: Profile(avatar = io.github.xheisenbugx.grandmentor.ui.home.DEFAULT_AVATAR),
            stats = sR.valueOrNull ?: Stats(),
            bots = b.await().valueOrNull.orEmpty(),
            progress = pr.await().valueOrNull.orEmpty(),
            courses = c.await().valueOrNull.orEmpty(),
            games = g.await().valueOrNull.orEmpty(),
        ),
    )
}

/** `#/profile` (web/js/pages/profile.js). */
@Composable
fun ProfileScreen(@Suppress("UNUSED_PARAMETER") match: Match) {
    val api = LocalServices.current.api
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<ProfileState>(ProfileState.Loading) }
    var reloads by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloads) {
        state = ProfileState.Loading
        state = loadProfile(api)
    }
    ProfileContent(
        state,
        onRetry = { reloads++ },
        onSave = { name, avatar, done ->
            scope.launch {
                try {
                    val updated = api.put<ProfileUpdate, Profile>("/api/profile", ProfileUpdate(name, avatar))
                    (state as? ProfileState.Loaded)?.let { state = ProfileState.Loaded(it.data.copy(profile = updated)) }
                    done(true)
                    toaster.show(i18n.t("profile.edit.saved"), ToastKind.Success)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    done(false)
                    toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("profile.edit.error"), ToastKind.Error)
                }
            }
        },
    )
}

/** The page for [state]. [onSave] gets (name, avatar, done(ok)). */
@Composable
fun ProfileContent(
    state: ProfileState,
    onRetry: () -> Unit = {},
    onSave: (String, String, (Boolean) -> Unit) -> Unit = { _, _, done -> done(true) },
    showWeaknesses: Boolean = true,
) {
    val nav = LocalNavigator.current
    ScrollPage {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth
            Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PageHeader(t("profile.title"), t("profile.subtitle"), GmIcons.icon("profile"), Modifier.weight(1f).padding(bottom = 0.dp))
                    GmButton(
                        if (w < 480.dp) null else t("profile.settings"), { nav.go("#/settings") }, kind = ButtonKind.Ghost,
                        icon = GmIcons.icon("settings"), contentDescription = t("profile.settings"),
                    )
                }
                when (state) {
                    ProfileState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                        repeat(4) { Skeleton(Modifier.fillMaxWidth().height(110.dp), Radius.lg) }
                        repeat(6) { Skeleton(Modifier.fillMaxWidth(if (it % 2 == 0) 1f else 0.7f).height(12.dp)) }
                    }
                    is ProfileState.Failed -> GmCard(Modifier.fillMaxWidth()) {
                        EmptyState(
                            t("profile.errors.loadTitle"), state.message ?: t("profile.errors.server"), icon = "wifi-off",
                            actionLabel = t("profile.errors.retry"), actionIcon = "refresh", onAction = onRetry,
                        )
                    }
                    is ProfileState.Loaded -> Loaded(state.data, w, onSave, showWeaknesses)
                }
            }
        }
    }
}

@Composable
private fun Loaded(d: ProfileData, w: Dp, onSave: (String, String, (Boolean) -> Unit) -> Unit, showWeaknesses: Boolean) {
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    val ctx = remember(d) { profileCtx(d) }
    val narrow = w < 560.dp
    Identity(d.profile, ctx, narrow, onSave)
    StatGrid(ctx, fmt, w)
    if (showWeaknesses) TopWeaknessesCard()
    val results: @Composable (Modifier) -> Unit = { m ->
        GmCard(m) {
            CardTitle(t("profile.results.title"), GmIcons.icon("chart"))
            Donut(ctx.won, ctx.drawn, ctx.lost, fmt)
        }
    }
    val rating: @Composable (Modifier) -> Unit = { m -> RatingCard(ctx, fmt, m) }
    if (w >= 760.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
            results(Modifier.weight(1f).widthIn(min = 260.dp))
            rating(Modifier.weight(2f))
        }
    } else {
        results(Modifier.fillMaxWidth())
        rating(Modifier.fillMaxWidth())
    }
    AccuracyCard(ctx, fmt)
    BotTable(d, narrow)
    Achievements(ctx, w)
}

private fun pct(fmt: Fmt, ratio: Double) = fmt.percent(ratio, 0)

private fun pctOf(fmt: Fmt, v: Double, digits: Int) = fmt.percent(v / 100, digits)

@Composable
private fun Identity(profile: Profile, ctx: ProfileCtx, narrow: Boolean, onSave: (String, String, (Boolean) -> Unit) -> Unit) {
    val c = gm
    val i18n = LocalI18n.current
    val fmt = remember(i18n) { Fmt(i18n) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftAvatar by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val avatarBox: @Composable (String) -> Unit = { a ->
        Box(
            Modifier.size(80.dp).border(4.dp, c.primarySoft, CircleShape).padding(4.dp).clip(CircleShape).background(c.surface3).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) { Text(a, fontSize = 40.sp) }
    }
    GmCard(Modifier.fillMaxWidth()) {
        if (!editing) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s5),
                verticalArrangement = Arrangement.spacedBy(Space.s4),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                avatarBox(userAvatar(profile))
                Column(Modifier.weight(1f).widthIn(min = 200.dp), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(
                        displayName(profile.name).ifEmpty { t("profile.identity.defaultName") },
                        fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() },
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Space.s2),
                        verticalArrangement = Arrangement.spacedBy(Space.s2),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        GmBadge(t("profile.identity.puzzleRating", "rating" to Math.round(ctx.rating)), kind = BadgeKind.Gold, iconName = "trophy")
                        if (ctx.streak > 0) GmBadge(t("profile.identity.streak", "count" to ctx.streak), kind = BadgeKind.Warning, iconName = "fire")
                        if (profile.lastActive.isNotEmpty()) {
                            Text(t("profile.identity.lastActive", "when" to fmt.activeDay(profile.lastActive)), fontSize = FontSize.sm, color = c.textMuted)
                        }
                    }
                }
                GmButton(t("profile.identity.edit"), {
                    draftName = displayName(profile.name)
                    draftAvatar = userAvatar(profile)
                    editing = true
                }, kind = ButtonKind.Secondary, icon = GmIcons.icon("edit"))
            }
        } else {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            val submit = {
                if (!saving) {
                    saving = true
                    onSave(draftName.trim().take(NAME_MAX), draftAvatar) { ok ->
                        saving = false
                        if (ok) editing = false
                    }
                }
            }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                avatarBox(draftAvatar)
                Column(Modifier.weight(1f).widthIn(min = 240.dp), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                        Text(t("profile.edit.name"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                        GmTextField(
                            draftName, { draftName = it.take(NAME_MAX) }, t("profile.edit.name"),
                            Modifier.fillMaxWidth().focusRequester(focus),
                            placeholder = t("profile.edit.namePlaceholder"),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                        Text(t("profile.edit.avatar"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                        AvatarGrid(draftAvatar) { draftAvatar = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        GmButton(t("profile.edit.save"), { submit() }, kind = ButtonKind.Primary, icon = GmIcons.icon("check"), enabled = !saving)
                        GmButton(t("profile.edit.cancel"), { editing = false }, kind = ButtonKind.Ghost)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AvatarGrid(selected: String, onSelect: (String) -> Unit) {
    val c = gm
    val label = t("profile.edit.chooseAvatar")
    FlowRow(
        Modifier.widthIn(max = 520.dp).selectableGroup().semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        for (a in AVATARS) {
            val on = a == selected
            Box(
                Modifier
                    .size(48.dp, 44.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(if (on) c.primarySoft else c.surface2)
                    .border(2.dp, if (on) c.primary else Color.Transparent, RoundedCornerShape(Radius.md))
                    .selectable(on, role = Role.RadioButton) { onSelect(a) }
                    .semantics { contentDescription = a },
                contentAlignment = Alignment.Center,
            ) { Text(a, fontSize = 22.sp) }
        }
    }
}

@Composable
private fun StatGrid(ctx: ProfileCtx, fmt: Fmt, w: Dp) {
    val tiles = listOf(
        StatTile(t("profile.stats.played"), fmt.number(ctx.played), "board"),
        StatTile(t("profile.stats.winRate"), if (ctx.played > 0) pct(fmt, ctx.won.toDouble() / ctx.played) else "—", "trophy"),
        StatTile(t("profile.stats.avgAccuracy"), ctx.avgAcc?.let { fmt.decimal(it, 1) } ?: "—", "target"),
        StatTile(t("profile.stats.puzzleRating"), fmt.number(Math.round(ctx.rating)), "puzzle"),
        StatTile(
            t("profile.stats.puzzlesSolved"), fmt.number(ctx.solved), "check-circle",
            if (ctx.solved + ctx.failed > 0) t("profile.stats.success", "pct" to pct(fmt, ctx.solved.toDouble() / (ctx.solved + ctx.failed))) else null,
        ),
        StatTile(t("profile.stats.rushBest"), fmt.number(ctx.rush), "bolt"),
        StatTile(t("profile.stats.lessonsDone"), if (ctx.totalLessons > 0) "${ctx.lessonsDone}/${ctx.totalLessons}" else ctx.lessonsDone.toString(), "learn"),
        StatTile(t("profile.stats.streak"), fmt.number(ctx.streak), "fire"),
    )
    // grid-auto (min 132px): as many columns as fit, but rows of equal length look tidier on phones.
    val fit = maxOf(1, ((w + Space.s3) / (132.dp + Space.s3)).toInt())
    val cols = when {
        fit >= 8 -> 8
        fit >= 4 -> 4
        else -> 2
    }
    Grid(tiles, cols, Space.s3) { tile, m -> StatTileView(tile, m) }
}

private data class StatTile(val label: String, val value: String, val icon: String, val delta: String? = null)

@Composable
private fun StatTileView(s: StatTile, modifier: Modifier) {
    val c = gm
    Box(
        modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(Radius.lg))
            .clearAndSetSemantics { contentDescription = listOfNotNull(s.label, s.value, s.delta).joinToString(", ") }
            .padding(Space.s4),
    ) {
        Icon(GmIcons.icon(s.icon), null, tint = c.textSubtle.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.TopEnd).size(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.label, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.textSubtle, modifier = Modifier.padding(end = 24.dp), maxLines = 2)
            Text(s.value, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
            if (s.delta != null) Text(s.delta, fontSize = FontSize.xs, fontWeight = FontWeight.Medium, color = c.textMuted)
        }
    }
}

/** W/D/L donut with a 1.2-unit gap between segments (of r = 42 in a 100 box) and a legend. */
@Composable
private fun Donut(won: Int, drawn: Int, lost: Int, fmt: Fmt) {
    val c = gm
    val nav = LocalNavigator.current
    val total = won + drawn + lost
    if (total == 0) {
        EmptyState(
            t("profile.results.emptyTitle"), t("profile.results.emptyText"), icon = "chart",
            actionLabel = t("profile.results.emptyAction"), actionIcon = "play", compact = true,
        ) { nav.go("#/play") }
        return
    }
    val all = listOf(
        Triple(t("profile.results.won"), won, c.primary),
        Triple(t("profile.results.drawn"), drawn, c.textSubtle),
        Triple(t("profile.results.lost"), lost, c.danger),
    )
    val segs = all.filter { it.second > 0 }
    val summary = t("profile.results.summary", "won" to won, "drawn" to drawn, "lost" to lost)
    val sweep by animateFloatAsState(1f, tween(600), label = "donut")
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = Space.s2),
        horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(160.dp).semantics { contentDescription = summary }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(160.dp)) {
                val unit = size.minDimension / 100f
                val r = 42f * unit
                val sw = 12f * unit
                val tl = Offset(size.width / 2 - r, size.height / 2 - r)
                val box = Size(r * 2, r * 2)
                drawArc(c.surface2, 0f, 360f, false, tl, box, style = Stroke(sw))
                val circ = 2 * PI.toFloat() * r
                val gapDeg = if (segs.size > 1 && total > 1) 1.2f * unit / circ * 360f else 0f
                var start = -90f
                for ((_, v, col) in segs) {
                    val deg = v.toFloat() / total * 360f
                    drawArc(col, start, maxOf(0.5f, deg - gapDeg) * sweep, false, tl, box, style = Stroke(sw))
                    start += deg
                }
            }
            Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(pct(fmt, won.toDouble() / total), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, lineHeight = 26.sp)
                Text(t("profile.results.winRate"), fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
        Column(Modifier.widthIn(min = 150.dp), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            for ((label, v, col) in all) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(col))
                    Text(label, color = c.text, modifier = Modifier.widthIn(min = 70.dp))
                    Spacer(Modifier.weight(1f, fill = false).width(Space.s3))
                    Text(v.toString(), fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(pct(fmt, v.toDouble() / total), fontSize = FontSize.sm, color = c.textSubtle)
                }
            }
        }
    }
}

@Composable
private fun RatingCard(ctx: ProfileCtx, fmt: Fmt, modifier: Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    val pts = ctx.ratingPoints
    GmCard(modifier) {
        CardTitle(t("profile.rating.title"), GmIcons.icon("puzzle")) {
            pts.lastOrNull()?.let { GmBadge(Math.round(it.y).toString(), kind = BadgeKind.Info) }
        }
        if (pts.size >= 2) {
            val name = t("profile.rating.title")
            val labels = remember(pts, fmt) { pts.map { fmt.gameDate(it.at) } }
            val fmtV: (Double) -> String = { Math.round(it).toString() }
            LineChart(
                values = remember(pts) { pts.map { it.y } },
                description = t("profile.chart.aria", "name" to name, "count" to pts.size, "from" to fmtV(pts.first().y), "to" to fmtV(pts.last().y)),
                axisLabel = fmtV,
                endDot = true,
                xLabels = labels.first() to labels.last(),
                tooltip = { i -> fmtV(pts[i].y) to labels[i] },
            )
            var open by rememberSaveable { mutableStateOf(false) }
            Text(
                (if (open) "▾ " else "▸ ") + t("profile.chart.showTable"),
                fontSize = FontSize.sm, color = c.textMuted,
                modifier = Modifier
                    .padding(top = Space.s3)
                    .clip(RoundedCornerShape(Radius.sm))
                    .clickable(role = Role.Button) { open = !open }
                    .semantics {
                        if (open) collapse { open = false; true } else expand { open = true; true }
                    }
                    .padding(vertical = Space.s1),
            )
            if (open) {
                Column {
                    TableHeader(listOf(t("profile.chart.date") to false, name to true))
                    val rows = pts.indices.reversed().take(15)
                    rows.forEachIndexed { k, i ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s2)) {
                            Text(labels[i], fontSize = FontSize.sm, color = c.text, modifier = Modifier.weight(1f))
                            Text(fmtV(pts[i].y), fontSize = FontSize.sm, color = c.text)
                        }
                        if (k < rows.lastIndex) HorizontalDivider(color = c.divider)
                    }
                }
            }
        } else {
            EmptyState(
                t("profile.rating.emptyTitle"), t("profile.rating.emptyText"), icon = "puzzle",
                actionLabel = t("profile.rating.emptyAction"), actionKind = ButtonKind.Secondary, compact = true,
            ) { nav.go("#/puzzles") }
        }
    }
}

@Composable
private fun TableHeader(cols: List<Pair<String, Boolean>>, weights: List<Float>? = null) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s2)) {
        cols.forEachIndexed { i, (label, num) ->
            val w = weights?.getOrNull(i)
            Text(
                label.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = c.textSubtle,
                textAlign = if (num) TextAlign.End else TextAlign.Start, maxLines = 1,
                modifier = if (w != null) Modifier.weight(w) else if (i == 0) Modifier.weight(1f) else Modifier,
            )
        }
    }
    HorizontalDivider(color = c.divider)
}

@Composable
private fun AccuracyCard(ctx: ProfileCtx, fmt: Fmt) {
    val c = gm
    val nav = LocalNavigator.current
    val pts = ctx.accPoints
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("profile.accuracy.title"), GmIcons.icon("target")) {
            ctx.avgAcc?.let { Text(t("profile.accuracy.average", "value" to pctOf(fmt, it, 1)), fontSize = FontSize.sm, color = c.textMuted) }
        }
        if (pts.size >= 2) {
            val name = t("profile.accuracy.name")
            val labels = remember(pts, fmt) { pts.map { fmt.gameDate(it.at) } }
            val fmtV: (Double) -> String = { pctOf(fmt, it, 1) }
            LineChart(
                values = remember(pts) { pts.map { it.y } },
                description = t("profile.chart.aria", "name" to name, "count" to pts.size, "from" to fmtV(pts.first().y), "to" to fmtV(pts.last().y)),
                yMin = 0.0,
                yMax = 100.0,
                axisLabel = { pctOf(fmt, it, 0) },
                average = ctx.avgAcc,
                endDot = true,
                xLabels = labels.first() to labels.last(),
                tooltip = { i -> fmtV(pts[i].y) to labels[i] },
            )
        } else {
            EmptyState(
                t("profile.accuracy.emptyTitle"), t("profile.accuracy.emptyText"), icon = "sparkles",
                actionLabel = t("profile.accuracy.emptyAction"), actionKind = ButtonKind.Secondary, compact = true,
            ) { nav.go("#/library") }
        }
    }
}

@Composable
private fun BotTable(d: ProfileData, narrow: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val rows = remember(d) { botRows(d.stats, d.botsById) }
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        CardTitle(t("profile.bots.title"), GmIcons.icon("robot"), Modifier.padding(Space.s4))
        if (rows.isEmpty()) {
            EmptyState(
                t("profile.bots.emptyTitle"), t("profile.bots.emptyText"), icon = "robot",
                actionLabel = t("profile.bots.emptyAction"), actionIcon = "play", compact = true,
            ) { nav.go("#/play") }
            return@GmCard
        }
        val numW = 36.dp
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            HeadCell(t("profile.bots.opponent"), Modifier.weight(1f), false)
            HeadCell(t("profile.bots.games"), Modifier.widthIn(min = 52.dp), true)
            HeadCell(t("profile.bots.w"), Modifier.width(numW), true, t("profile.results.won"))
            HeadCell(t("profile.bots.d"), Modifier.width(numW), true, t("profile.results.drawn"))
            HeadCell(t("profile.bots.l"), Modifier.width(numW), true, t("profile.results.lost"))
            if (!narrow) HeadCell(t("profile.bots.score"), Modifier.width(140.dp).padding(start = Space.s4), false)
            Spacer(Modifier.width(if (narrow) 84.dp else 96.dp))
        }
        HorizontalDivider(color = c.divider)
        rows.forEachIndexed { i, r ->
            val b = d.botsById[r.botId]
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s2), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface3).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                        Text(b?.avatar?.ifEmpty { null } ?: "🤖", fontSize = 17.sp)
                    }
                    Column {
                        Text(b?.name ?: r.botId, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = FontSize.sm)
                        if (b != null) Text(t("profile.bots.rated", "elo" to b.elo), fontSize = FontSize.xs, color = c.textSubtle)
                    }
                }
                NumCell(r.played.toString(), Modifier.widthIn(min = 52.dp), c.text)
                NumCell(r.won.toString(), Modifier.width(numW), c.primaryText)
                NumCell(r.drawn.toString(), Modifier.width(numW), c.textMuted)
                NumCell(r.lost.toString(), Modifier.width(numW), c.dangerText)
                if (!narrow) {
                    val played = maxOf(1, r.played)
                    val tip = t("profile.results.summary", "won" to r.won, "drawn" to r.drawn, "lost" to r.lost)
                    Row(
                        Modifier.width(140.dp).padding(start = Space.s4).height(8.dp).clip(CircleShape).background(c.surface2).semantics { contentDescription = tip },
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (r.won > 0) Box(Modifier.weight(r.won.toFloat() / played).height(8.dp).background(c.primary))
                        if (r.drawn > 0) Box(Modifier.weight(r.drawn.toFloat() / played).height(8.dp).background(c.textSubtle))
                        if (r.lost > 0) Box(Modifier.weight(r.lost.toFloat() / played).height(8.dp).background(c.danger))
                        val rest = 1f - (r.won + r.drawn + r.lost).toFloat() / played
                        if (rest > 0.001f) Spacer(Modifier.weight(rest))
                    }
                }
                Box(Modifier.width(if (narrow) 84.dp else 96.dp), contentAlignment = Alignment.CenterEnd) {
                    GmButton(t("profile.bots.rematch"), { nav.go("#/play/${enc(r.botId)}") }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                }
            }
            if (i < rows.lastIndex) HorizontalDivider(color = c.divider)
        }
    }
}

@Composable
private fun HeadCell(text: String, modifier: Modifier, num: Boolean, description: String? = null) {
    Text(
        text.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = gm.textSubtle,
        textAlign = if (num) TextAlign.End else TextAlign.Start, maxLines = 1,
        modifier = modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
    )
}

@Composable
private fun NumCell(text: String, modifier: Modifier, color: Color) {
    Text(text, fontSize = FontSize.sm, color = color, textAlign = TextAlign.End, modifier = modifier)
}

private val Grayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
private fun Achievements(ctx: ProfileCtx, w: Dp) {
    val c = gm
    val i18n = LocalI18n.current
    val items = remember(ctx) { achievements(ctx) }
    val earned = items.count { it.earned }
    // Inner width of the card (minus padding); columns of at least 150dp.
    val cols = maxOf(1, ((w - Space.s5 * 2 + Space.s3) / (150.dp + Space.s3)).toInt())
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("profile.achievements.title"), GmIcons.icon("medal")) {
            GmBadge(t("profile.achievements.unlockedCount", "earned" to earned, "total" to items.size), kind = BadgeKind.Gold)
        }
        Grid(items, cols, Space.s3) { a, m ->
            val title = i18n.t("profile.achievements.items.${a.id}.title")
            val desc = i18n.t("profile.achievements.items.${a.id}.desc")
            val gold = c.gold
            val tip = if (a.earned) t("profile.achievements.unlockedTip", "title" to title) else t("profile.achievements.lockedTip", "title" to title, "desc" to desc)
            Column(
                m
                    .clip(RoundedCornerShape(Radius.lg))
                    .background(c.surface2)
                    .then(
                        if (a.earned) {
                            Modifier
                                .drawBehind { drawRect(Brush.verticalGradient(0f to gold.copy(alpha = 0.12f), 0.7f to Color.Transparent)) }
                                .border(1.dp, gold.copy(alpha = 0.5f), RoundedCornerShape(Radius.lg))
                        } else {
                            Modifier.border(1.dp, c.border, RoundedCornerShape(Radius.lg))
                        },
                    )
                    .semantics(mergeDescendants = true) { contentDescription = tip }
                    .padding(horizontal = Space.s3, vertical = Space.s4),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.s1),
            ) {
                Box(
                    Modifier
                        .padding(bottom = Space.s1)
                        .size(52.dp)
                        .then(if (a.earned) Modifier.border(2.dp, gold, CircleShape) else Modifier)
                        .clip(CircleShape)
                        .background(if (a.earned) gold.copy(alpha = 0.22f) else c.surface3)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        a.emoji, fontSize = 28.sp,
                        modifier = if (a.earned) Modifier else Modifier.alpha(0.45f).grayscale(),
                    )
                }
                Text(title, fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics {})
                Text(
                    desc, fontSize = FontSize.xs, color = c.textMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.heightIn(min = 32.dp).clearAndSetSemantics {},
                )
                Spacer(Modifier.weight(1f))
                if (a.earned) {
                    Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(GmIcons.icon("check"), null, tint = gold, modifier = Modifier.size(14.dp))
                        Text(t("profile.achievements.unlocked"), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = gold)
                    }
                } else {
                    val label = t("profile.achievements.progress", "title" to title)
                    ProgressBar(
                        minOf(1.0, a.ratio).toFloat(), Modifier.semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(a.value.roundToInt().toFloat(), 0f..a.target.toFloat())
                        },
                        height = 6.dp, label = label,
                    )
                }
            }
        }
    }
}

/** Desaturates the content (CSS `filter: grayscale(1)`) through a colour-filtered layer. */
private fun Modifier.grayscale(): Modifier = drawWithCache {
    val paint = Paint().apply { colorFilter = Grayscale }
    onDrawWithContent {
        drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), paint) }
        drawContent()
        drawIntoCanvas { it.restore() }
    }
}
