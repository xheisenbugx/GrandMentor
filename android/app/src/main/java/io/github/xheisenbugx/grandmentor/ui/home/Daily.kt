package io.github.xheisenbugx.grandmentor.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.put
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.GmColors
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** What Home already fetched, handed to the daily panel (daily.js `load(ctx)`). */
@Immutable
data class DailyContext(
    val bots: List<Bot>,
    val courses: List<Course>,
    val games: List<GameSummary>,
    val dailyPuzzle: Puzzle?,
    val nextLesson: NextLesson?,
)

/** The accent token of a task (`var(--info)`, `var(--cls-mistake)`, ...). */
fun accentColor(c: GmColors, token: String): Color = when (token) {
    "info" -> c.accent
    "gold" -> c.gold
    "primary" -> c.primary
    else -> c.cls[token.removePrefix("cls-")] ?: c.primary
}

private sealed interface HeatState {
    data object Idle : HeatState
    data object Loading : HeatState
    data object Error : HeatState
    data class Ready(val items: List<ActivityDay>) : HeatState
}

/**
 * Today's plan, goal ring, streak strip and the 12-week heatmap (web/js/components/daily.js).
 * [ctx] is null while Home is still loading (skeletons show).
 */
@Composable
fun DailyPanel(ctx: DailyContext?, modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val api = services.api
    val local = services.local
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()

    var summary by remember { mutableStateOf<DailySummary?>(null) }
    var offline by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf(DailyExtra()) }
    var plan by remember { mutableStateOf<List<PlanTask>>(emptyList()) }
    var heatOpen by remember { mutableStateOf((local[HEATMAP_KEY] as? JsonPrimitive)?.booleanOrNull == true) }
    var heat by remember { mutableStateOf<HeatState>(HeatState.Idle) }
    var picker by remember { mutableStateOf(false) }
    var confettiSeq by remember { mutableIntStateOf(0) }

    suspend fun loadHeat() {
        heat = HeatState.Loading
        val r = api.settle<ActivityLog>("/api/activity?days=${HEATMAP_WEEKS * 7}")
        heat = r.valueOrNull?.let { HeatState.Ready(it.items) } ?: HeatState.Error
    }

    fun celebrateIfMet(s: DailySummary) {
        if (!s.progress.met) return
        if ((local[CELEBRATED_KEY] as? JsonPrimitive)?.contentOrNull == s.date) return
        local.set(CELEBRATED_KEY, JsonPrimitive(s.date))
        toaster.show(i18n.t("daily.goal.celebrate"), ToastKind.Success)
        confettiSeq++
    }

    LaunchedEffect(ctx) {
        if (ctx == null) return@LaunchedEffect
        val (dailyR, mistakesR, repR, estR, egR) = coroutineScope {
            listOf(
                async { api.settle<DailySummary>("/api/daily") },
                async { api.settle<DueCount>("/api/mistakes/summary") },
                async { api.settle<DueCount>("/api/repertoire/summary") },
                async { api.settle<Estimate>("/api/adaptive/estimate") },
                async { api.settle<List<EndgameRef>>("/api/endgames") },
            ).map { it.await() }
        }
        fun due(r: Settled<*>) = ((r.valueOrNull as? DueCount)?.due ?: 0.0).coerceAtLeast(0.0).toInt()
        @Suppress("UNCHECKED_CAST")
        extra = DailyExtra(
            mistakesDue = due(mistakesR),
            repertoireDue = due(repR),
            estimate = (estR.valueOrNull as? Estimate)?.rating?.takeIf { it.isFinite() },
            endgames = (egR.valueOrNull as? List<EndgameRef>).orEmpty(),
        )
        val s = dailyR.valueOrNull as? DailySummary
        if (s == null) {
            offline = true
            return@LaunchedEffect
        }
        val date = s.date.ifEmpty { utcToday() }
        val (tasks, fresh) = resolvePlan(decodePlan(local[PLAN_KEY]), date, extra, ctx.nextLesson, ctx.bots, ctx.games)
        if (fresh) local.set(PLAN_KEY, encodePlan(StoredPlan(date, tasks)))
        plan = tasks
        summary = s
        celebrateIfMet(s)
        if (heatOpen && heat == HeatState.Idle) loadHeat()
    }

    val tr: (String, Map<String, Any?>) -> String = { k, p -> i18n.t(k, p) }
    val items = remember(plan, summary, ctx, extra, i18n) {
        val s = summary ?: return@remember emptyList()
        plan.mapNotNull { task ->
            describeTask(task, tr, ctx?.bots.orEmpty(), ctx?.courses.orEmpty(), ctx?.dailyPuzzle, extra)?.let { it to taskDone(task.id, s.today) }
        }
    }

    DailyPanelView(
        summary = summary,
        offline = offline,
        items = items,
        heatOpen = heatOpen,
        heat = heat,
        confettiSeq = confettiSeq,
        modifier = modifier,
        onGo = { nav.go(it) },
        onEditGoal = { picker = true },
        onToggleHeat = {
            heatOpen = !heatOpen
            local.set(HEATMAP_KEY, boolJson(heatOpen))
            if (heatOpen && summary != null && (heat == HeatState.Idle || heat == HeatState.Error)) scope.launch { loadHeat() }
        },
    )

    val s = summary
    if (picker && s != null) {
        GoalPickerDialog(
            current = s.goal,
            onDismiss = { picker = false },
            onInvalid = { toaster.show(i18n.t("daily.goal.invalid"), ToastKind.Warning) },
            onSave = { goal ->
                scope.launch {
                    try {
                        val next: DailySummary = api.put("/api/daily/goal", goal)
                        summary = next
                        picker = false
                        toaster.show(i18n.t("daily.goal.saved"), ToastKind.Success)
                        celebrateIfMet(next)
                    } catch (e: ApiException) {
                        toaster.show(e.message, ToastKind.Error)
                    }
                }
            },
        )
    }
}

@Composable
private fun DailyPanelView(
    summary: DailySummary?,
    offline: Boolean,
    items: List<Pair<TaskView, Boolean>>,
    heatOpen: Boolean,
    heat: HeatState,
    confettiSeq: Int,
    modifier: Modifier,
    onGo: (String) -> Unit,
    onEditGoal: () -> Unit,
    onToggleHeat: () -> Unit,
) {
    val c = gm
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val w = maxWidth
        val narrow = w < 600.dp
        val wide = w >= 900.dp
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            GmCard(
                Modifier.fillMaxWidth().drawBehind {
                    drawRect(Brush.radialGradient(listOf(c.warningSoft, Color.Transparent), center = Offset(size.width, 0f), radius = size.maxDimension * 0.55f))
                },
                padding = PaddingValues(if (narrow) Space.s4 else Space.s6),
            ) {
                val main: @Composable ColumnScope.() -> Unit = { PlanMain(summary, offline, items, narrow, onGo) }
                if (wide) {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Column(Modifier.weight(1.65f), verticalArrangement = Arrangement.spacedBy(Space.s4), content = main)
                        Spacer(Modifier.width(Space.s6))
                        VerticalDivider(color = c.divider)
                        Spacer(Modifier.width(Space.s6))
                        Column(Modifier.weight(1f).widthIn(min = 260.dp), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                            GoalBlock(summary, offline, false, confettiSeq, onEditGoal)
                            if (summary != null || !offline) {
                                HorizontalDivider(color = c.divider)
                                StreakBlock(summary, offline)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s4), content = main)
                    if (!offline) {
                        Spacer(Modifier.height(Space.s4))
                        HorizontalDivider(color = c.divider)
                        Spacer(Modifier.height(Space.s4))
                        if (narrow) {
                            GoalBlock(summary, offline, true, confettiSeq, onEditGoal)
                            Spacer(Modifier.height(Space.s4))
                            HorizontalDivider(color = c.divider)
                            Spacer(Modifier.height(Space.s4))
                            StreakBlock(summary, offline)
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                                Box(Modifier.weight(1f)) { GoalBlock(summary, offline, false, confettiSeq, onEditGoal) }
                                Box(Modifier.weight(1f)) { StreakBlock(summary, offline) }
                            }
                        }
                    }
                }
            }
            HeatmapCard(summary, heatOpen, heat, narrow, onToggleHeat)
        }
    }
}

@Composable
private fun PlanMain(summary: DailySummary?, offline: Boolean, items: List<Pair<TaskView, Boolean>>, narrow: Boolean, onGo: (String) -> Unit) {
    val c = gm
    val doneCount = items.count { it.second }
    val allDone = items.isNotEmpty() && doneCount == items.size
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(Space.s2), itemVerticalAlignment = Alignment.Bottom) {
        Column(Modifier.padding(end = Space.s3)) {
            Eyebrow(t("daily.eyebrow"))
            Text(
                t("daily.title"),
                fontSize = if (narrow) FontSize.xl else FontSize.x2l,
                fontWeight = FontWeight.Black,
                color = c.text,
                modifier = Modifier.padding(top = 2.dp).semantics { heading() },
            )
        }
        if (summary != null) {
            val total = items.sumOf { it.first.minutes }
            GmBadge(
                if (allDone) t("daily.allDone") else t("daily.aboutMinutes", "count" to total),
                kind = if (allDone) BadgeKind.Primary else BadgeKind.Neutral,
                iconName = if (allDone) "check-circle" else "clock",
            )
        }
    }
    when {
        offline -> Text(t("daily.offline"), color = c.textMuted, fontSize = FontSize.md)
        summary == null -> repeat(4) { Skeleton(Modifier.fillMaxWidth().height(58.dp), Radius.md) }
        else -> {
            val label = t("daily.planProgress", "done" to doneCount, "total" to items.size)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                ProgressBar(if (items.isEmpty()) 0f else doneCount.toFloat() / items.size, Modifier.weight(1f), height = 4.dp, label = label)
                Text(label, fontSize = FontSize.xs, color = c.textSubtle, maxLines = 1)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                items.forEachIndexed { i, (v, done) -> TaskRow(i, v, done, narrow) { onGo(v.href) } }
            }
        }
    }
}

@Composable
private fun TaskRow(index: Int, v: TaskView, done: Boolean, narrow: Boolean, onClick: () -> Unit) {
    val c = gm
    val accent = accentColor(c, v.accent)
    val doneSr = t("daily.doneSr")
    val minutes = t("daily.minutesShort", "count" to v.minutes)
    val shape = RoundedCornerShape(Radius.md)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface2)
            .border(1.dp, c.divider, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (done) stateDescription = doneSr }
            .padding(horizontal = Space.s3, vertical = if (narrow) Space.s2 else Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (narrow) Space.s2 else Space.s3),
    ) {
        val check = if (narrow) 24.dp else 28.dp
        Box(
            Modifier
                .size(check)
                .clip(CircleShape)
                .background(if (done) c.primaryFill else Color.Transparent)
                .border(2.dp, if (done) c.primary else c.borderStrong, CircleShape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(16.dp))
            else Text("${index + 1}", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textSubtle)
        }
        val tile = if (narrow) 34.dp else 38.dp
        Box(Modifier.size(tile).clip(RoundedCornerShape(Radius.md)).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            if (v.avatar != null) Text(v.avatar, fontSize = 20.sp) else Icon(GmIcons.icon(v.icon), null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                v.title,
                fontWeight = FontWeight.SemiBold,
                fontSize = FontSize.md,
                color = if (done) c.textMuted else c.text,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = if (narrow) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(v.sub, fontSize = FontSize.sm, color = c.textMuted, maxLines = if (narrow) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            if (done) t("daily.done") else minutes,
            fontSize = FontSize.xs,
            fontWeight = FontWeight.SemiBold,
            color = if (done) c.primaryText else c.textMuted,
            maxLines = 1,
            modifier = Modifier.clip(CircleShape).background(if (done) c.primarySoft else c.surface3).padding(horizontal = 8.dp, vertical = 3.dp),
        )
        if (!narrow) Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GoalBlock(summary: DailySummary?, offline: Boolean, narrow: Boolean, confettiSeq: Int, onEdit: () -> Unit) {
    val c = gm
    if (offline) return
    val ring = if (narrow) 88.dp else 104.dp
    if (summary == null) {
        Skeleton(Modifier.size(ring), radius = ring / 2)
        return
    }
    val g = summary.goal
    val p = summary.progress
    val unit = if (g.kind == "activities") t("daily.goal.activitiesUnit", "count" to p.target) else t("daily.goal.minutesUnit", "count" to p.target)
    val preset = GOAL_PRESETS.firstOrNull { it.kind == g.kind && it.target == g.target }?.id
    val name = if (preset != null) t("daily.goal.presets.$preset.name") else t("daily.goal.custom")
    val left = (p.target - p.value).coerceAtLeast(0)
    val msg = when {
        p.met -> t("daily.goal.metText")
        p.value > 0 -> t(
            "daily.goal.progressText",
            "count" to left,
            "unit" to if (g.kind == "activities") t("daily.goal.activitiesWord", "count" to left) else t("daily.goal.minutesWord", "count" to left),
        )
        else -> t("daily.goal.startText")
    }
    val aria = t("daily.goal.aria", "value" to p.value, "target" to p.target, "unit" to unit)
    val fmt = Fmt(LocalI18n.current)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
        Box(Modifier.size(ring).semantics { contentDescription = aria }, contentAlignment = Alignment.Center) {
            GoalRingCanvas(p.ratio.toFloat(), if (p.met) c.gold else c.primary, Modifier.size(ring))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics {}) {
                if (p.met) Icon(GmIcons.icon("check"), null, tint = c.gold, modifier = Modifier.size(26.dp))
                else Text(fmt.number(p.value), fontSize = if (narrow) FontSize.xl else FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
                Text(
                    if (p.met) t("daily.goal.metShort") else t("daily.goal.of", "target" to p.target),
                    fontSize = FontSize.xs,
                    color = c.textMuted,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    modifier = Modifier.widthIn(max = 80.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            Confetti(confettiSeq, Modifier.size(ring))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Eyebrow(t("daily.goal.title"))
            Text("$name · $unit", fontWeight = FontWeight.Bold, fontSize = FontSize.lg, color = c.text)
            Text(msg, fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = 2.dp, bottom = Space.s1))
            GmButton(t("daily.goal.change"), onEdit, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("edit"), modifier = Modifier.padding(start = 0.dp))
        }
    }
}

@Composable
private fun StreakBlock(summary: DailySummary?, offline: Boolean) {
    val c = gm
    if (offline) return
    if (summary == null) {
        Skeleton(Modifier.fillMaxWidth().height(12.dp))
        return
    }
    val fmt = Fmt(LocalI18n.current)
    val st = summary.streak
    val msg = when {
        st.current == 0 -> t("daily.streak.start")
        st.todayActive -> t("daily.streak.today")
        else -> t("daily.streak.keep", "count" to st.current)
    }
    val practised = t("daily.streak.practised")
    val rest = t("daily.streak.rest")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            IconTile("fire", if (st.current > 0) c.warningSoft else c.surface3, if (st.current > 0) c.warningText else c.textSubtle)
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(fmt.number(st.current), fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text)
                    Text(" " + t("daily.streak.days", "count" to st.current), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.textMuted, modifier = Modifier.padding(bottom = 2.dp))
                }
                Text(t("daily.streak.best", "count" to st.best), fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
        val weekAria = t("daily.streak.weekAria")
        Row(Modifier.fillMaxWidth().semantics { contentDescription = weekAria }, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
            for (d in summary.last7) {
                val inst = Fmt.utcNoon(d.day)
                val isToday = d.day == summary.date
                val long = inst?.let { fmt.date(it, "EEEE", utc = true) }.orEmpty()
                val narrowName = inst?.let { fmt.date(it, "EEEEE", utc = true) }.orEmpty()
                Column(
                    Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "$long: ${if (d.active) practised else rest}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val ring = when {
                        isToday && d.active -> c.warning
                        isToday -> c.borderStrong
                        else -> Color.Transparent
                    }
                    Box(
                        Modifier.size(34.dp).border(2.dp, ring, CircleShape).padding(4.dp).clip(CircleShape).background(if (d.active) c.warning else c.surface3),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (d.active) Icon(GmIcons.icon("check"), null, tint = c.textInverse, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        narrowName.uppercase(fmt.locale),
                        fontSize = FontSize.xs,
                        color = if (isToday) c.text else c.textSubtle,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
        Text(msg, fontSize = FontSize.sm, color = c.textMuted)
    }
}

@Composable
private fun HeatmapCard(summary: DailySummary?, open: Boolean, heat: HeatState, narrow: Boolean, onToggle: () -> Unit) {
    val c = gm
    val fmt = Fmt(LocalI18n.current)
    val ready = heat as? HeatState.Ready
    val grid = remember(ready, summary?.date) { ready?.let { heatmapGrid(it.items, summary?.date?.ifEmpty { null } ?: utcToday()) } }
    val activeDays = grid?.sumOf { col -> col.count { !it.future && it.total > 0 } } ?: 0
    val total = grid?.sumOf { col -> col.sumOf { if (it.future) 0 else it.total } } ?: 0
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        val rot by animateFloatAsState(if (open) 180f else 0f, label = "chev")
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (open) "expanded" else "collapsed" }
                .padding(horizontal = if (narrow) Space.s4 else Space.s5, vertical = Space.s3)
                .heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            Icon(GmIcons.icon("calendar"), null, tint = c.primaryText, modifier = Modifier.size(18.dp))
            Text(t("daily.heatmap.title"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, modifier = Modifier.weight(1f))
            if (!narrow && grid != null) Text(t("daily.heatmap.summary", "count" to activeDays), fontSize = FontSize.sm, color = c.textSubtle)
            Icon(GmIcons.icon("chevron-down"), null, tint = c.textSubtle, modifier = Modifier.size(18.dp).rotate(rot))
        }
        if (open) {
            Column(Modifier.padding(start = if (narrow) Space.s4 else Space.s5, end = if (narrow) Space.s4 else Space.s5, bottom = if (narrow) Space.s4 else Space.s5)) {
                when {
                    heat is HeatState.Error -> Text(t("daily.heatmap.error"), color = c.textMuted, fontSize = FontSize.md)
                    grid == null -> Skeleton(Modifier.fillMaxWidth().height(120.dp))
                    else -> {
                        val cell = if (narrow) 17.dp else 18.dp
                        val stats: @Composable (Modifier) -> Unit = { m ->
                            Row(m, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                                HeatStat(t("daily.heatmap.activeDays"), fmt.number(activeDays), narrow, Modifier.weight(1f))
                                HeatStat(t("daily.heatmap.activities"), fmt.number(total), narrow, Modifier.weight(1f))
                                HeatStat(t("daily.heatmap.bestStreak"), fmt.number(summary?.streak?.best ?: 0), narrow, Modifier.weight(1f))
                            }
                        }
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s7), verticalArrangement = Arrangement.spacedBy(Space.s4), itemVerticalAlignment = Alignment.CenterVertically) {
                            HeatGrid(grid, cell, fmt)
                            stats(if (narrow) Modifier.fillMaxWidth() else Modifier.widthIn(min = 260.dp).weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatStat(label: String, value: String, narrow: Boolean, modifier: Modifier) {
    val c = gm
    Column(modifier.clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = if (narrow) Space.s3 else Space.s4, vertical = if (narrow) Space.s2 else Space.s3)) {
        Eyebrow(label)
        Text(value, fontSize = if (narrow) FontSize.lg else FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
    }
}

/** The 12×7 activity grid with Mon/Wed/Fri labels and the less→more legend. */
@Composable
private fun HeatGrid(grid: List<List<HeatCell>>, cell: androidx.compose.ui.unit.Dp, fmt: Fmt) {
    val c = gm
    val i18n = LocalI18n.current
    val levels = listOf(c.surface3, lerpColor(c.surface3, c.primary, 0.30f), lerpColor(c.surface3, c.primary, 0.55f), lerpColor(c.surface3, c.primary, 0.78f), c.primary)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.clearAndSetSemantics {}) {
                for (d in 0 until 7) {
                    Box(Modifier.height(cell), contentAlignment = Alignment.CenterStart) {
                        if (d % 2 == 0 && d <= 4) {
                            val day = grid.firstOrNull()?.getOrNull(d)?.day
                            val name = day?.let { Fmt.utcNoon(dayStr(it)) }?.let { fmt.date(it, "EEE", utc = true) }.orEmpty()
                            Text(name, fontSize = 10.sp, color = c.textSubtle, maxLines = 1)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in grid) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (h in col) {
                            val label = if (h.future) null else {
                                val inst = Fmt.utcNoon(dayStr(h.day))
                                "${inst?.let { fmt.date(it, "MMMd", utc = true) }.orEmpty()}: ${i18n.t("daily.heatmap.count", "count" to h.total)}"
                            }
                            Box(
                                Modifier
                                    .size(cell)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (h.future) Color.Transparent else levels[heatLevel(h.total)])
                                    .then(if (h.today) Modifier.border(BorderStroke(1.5.dp, c.textMuted), RoundedCornerShape(4.dp)) else Modifier)
                                    .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier.clearAndSetSemantics {}),
                            )
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t("daily.heatmap.less"), fontSize = FontSize.xs, color = c.textSubtle)
            for (l in levels) Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(l))
            Text(t("daily.heatmap.more"), fontSize = FontSize.xs, color = c.textSubtle)
        }
    }
}

/** `color-mix(in srgb, b p%, a)`. */
fun lerpColor(a: Color, b: Color, p: Float): Color = androidx.compose.ui.graphics.lerp(a, b, p)

/** The goal picker modal: three minute presets and an activities count (1..100). */
@Composable
private fun GoalPickerDialog(current: DailyGoal, onDismiss: () -> Unit, onInvalid: () -> Unit, onSave: (DailyGoal) -> Unit) {
    val c = gm
    var choice by remember {
        mutableStateOf(GOAL_PRESETS.firstOrNull { it.kind == current.kind && it.target == current.target }?.id ?: if (current.kind == "activities") "activities" else "regular")
    }
    var acts by remember { mutableStateOf((if (current.kind == "activities") current.target else 3).toString()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        titleContentColor = c.text,
        textContentColor = c.textMuted,
        shape = RoundedCornerShape(Radius.xl),
        title = { Text(t("daily.goal.pickerTitle"), fontWeight = FontWeight.Bold, fontSize = FontSize.xl) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.selectableGroup()) {
                Text(t("daily.goal.pickerText"), color = c.textMuted, fontSize = FontSize.md, modifier = Modifier.padding(bottom = Space.s2))
                for (p in GOAL_PRESETS) {
                    GoalOption(choice == p.id, t("daily.goal.presets.${p.id}.name"), t("daily.goal.presets.${p.id}.desc"), { choice = p.id }) {
                        Text(t("daily.goal.minutesUnit", "count" to p.target), fontWeight = FontWeight.SemiBold, color = c.textMuted, fontSize = FontSize.md)
                    }
                }
                GoalOption(choice == "activities", t("daily.goal.presets.activities.name"), t("daily.goal.presets.activities.desc"), { choice = "activities" }) {
                    io.github.xheisenbugx.grandmentor.ui.components.GmTextField(
                        acts,
                        { v -> acts = v.filter(Char::isDigit).take(3); choice = "activities" },
                        t("daily.goal.activitiesInput"),
                        modifier = Modifier.width(76.dp),
                        small = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    )
                }
            }
        },
        confirmButton = {
            GmButton(t("daily.goal.save"), {
                if (choice == "activities") {
                    val n = acts.toIntOrNull()
                    if (n == null || n < 1 || n > 100) onInvalid() else onSave(DailyGoal("activities", n))
                } else {
                    val p = GOAL_PRESETS.firstOrNull { it.id == choice } ?: GOAL_PRESETS[1]
                    onSave(DailyGoal(p.kind, p.target))
                }
            }, kind = ButtonKind.Primary)
        },
        dismissButton = { GmButton(t("common.cancel"), onDismiss, kind = ButtonKind.Ghost) },
    )
}

@Composable
private fun GoalOption(selected: Boolean, name: String, desc: String, onSelect: () -> Unit, meta: @Composable () -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.primarySoft else c.surface2)
            .border(2.dp, if (selected) c.primary else c.border, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = Space.s4, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.md)
            Text(desc, color = c.textMuted, fontSize = FontSize.sm)
        }
        meta()
    }
}

/** A short confetti burst from the centre of the goal ring (ui.js `confetti()`); skipped with reduced motion. */
@Composable
private fun Confetti(seq: Int, modifier: Modifier) {
    if (seq == 0) return
    val c = gm
    val motion = LocalServices.current.settings.value.motion
    if (motion == "reduce") return
    val colors = listOf(c.primary, c.gold, c.accent, c.cls.brilliant, c.cls.mistake)
    val pieces = remember(seq) {
        val r = seededRandom("confetti:$seq")
        List(36) { i -> floatArrayOf(((r() - 0.5) * 320).toFloat(), (-60 - r() * 160).toFloat(), (r() * 720 - 360).toFloat(), (r() * 250).toFloat(), i.toFloat()) }
    }
    val progress = remember(seq) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(seq) { progress.animateTo(1f, androidx.compose.animation.core.tween(1750, easing = androidx.compose.animation.core.LinearEasing)) }
    androidx.compose.foundation.Canvas(modifier) {
        val elapsed = progress.value * 1750f
        if (progress.value >= 1f) return@Canvas
        val cx = size.width / 2
        val cy = size.height / 2
        for (p in pieces) {
            val t = ((elapsed - p[3]) / 1500f).coerceIn(0f, 1f)
            if (t <= 0f) continue
            val x = cx + p[0].dp.toPx() * t
            val y = cy + p[1].dp.toPx() * t + 140.dp.toPx() * t * t
            val alpha = (1f - t).coerceIn(0f, 1f)
            val col = colors[p[4].toInt() % colors.size].copy(alpha = alpha)
            rotate(p[2] * t, Offset(x, y)) {
                if (p[4].toInt() % 3 == 0) drawCircle(col, 3.dp.toPx(), Offset(x, y))
                else drawRect(col, Offset(x - 4.dp.toPx(), y - 2.dp.toPx()), androidx.compose.ui.geometry.Size(8.dp.toPx(), 4.dp.toPx()))
            }
        }
    }
}
