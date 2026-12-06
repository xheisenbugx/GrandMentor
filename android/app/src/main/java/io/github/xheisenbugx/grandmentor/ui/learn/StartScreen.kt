package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Step kind → icon (web `KIND_ICON`). */
val FIRST_WEEK_KIND_ICON = mapOf(
    "lesson" to "learn", "drill" to "bolt", "endgame" to "endgames", "game" to "play",
    "review" to "sparkles", "puzzles" to "puzzle", "goal" to "target",
)

/**
 * `#/start` (web `pages/start.js`): the guided first week. Opening the page starts the path if
 * it has not started yet; steps link into the app and can be ticked off by hand.
 */
@Composable
fun StartScreen(@Suppress("UNUSED_PARAMETER") match: Match) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<FirstWeekState?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var rain by remember { mutableStateOf<FirstWeekRain?>(null) }
    var confirm by remember { mutableStateOf(false) }

    fun apply(st: FirstWeekState) {
        state = st
        celebrateFirstWeek(st, toaster, i18n)?.let { rain = it }
    }

    LaunchedEffect(Unit) {
        try {
            var st = fetchFirstWeek(services.api)
            if (!st.started) st = services.api.post<EmptyBody, FirstWeekState>("/api/first-week/start", EmptyBody())
            apply(st)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    /** POSTs one action (ignored while another is running); true when it went through. */
    suspend fun post(path: String, body: Any): Boolean {
        if (busy) return false
        busy = true
        return try {
            apply(postFirstWeek(services.api, path, body))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            toaster.show(i18n.t("firstweek.error"), ToastKind.Error)
            false
        } finally {
            busy = false
        }
    }

    FirstWeekConfettiRain(rain)
    LazyPage(Modifier) { width ->
        pageItem("header") {
            Box(Modifier.widthIn(max = 920.dp)) {
                PageHeader(t("firstweek.title"), t("firstweek.subtitle"), GmIcons.icon("flag"), Modifier.padding(bottom = Space.s4))
            }
        }
        val st = state
        when {
            failed -> pageItem("offline") {
                GmCard(Modifier.widthIn(max = 920.dp).fillMaxWidth()) {
                    EmptyState(t("firstweek.offlineTitle"), t("firstweek.offline"), icon = "wifi-off")
                }
            }
            st == null -> pageItem("skeleton") {
                GmCard(Modifier.widthIn(max = 920.dp).fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        SkeletonBox(Modifier.fillMaxWidth(0.4f).height(14.dp))
                        SkeletonBox(Modifier.fillMaxWidth(0.8f).height(22.dp))
                        SkeletonBox(Modifier.fillMaxWidth().height(14.dp))
                    }
                }
            }
            else -> {
                pageItem("hero") { Hero(st) }
                for (day in st.days) {
                    pageItem("day-${day.day}") {
                        DayCard(st, day, width < 640.dp, busy) { path, body -> scope.launch { post(path, body) } }
                    }
                }
                pageItem("foot") {
                    Column(Modifier.widthIn(max = 920.dp).fillMaxWidth().padding(top = Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Text(if (st.dismissed) t("firstweek.hiddenNotice") else t("firstweek.catchUp"), fontSize = FontSize.sm, color = gm.textSubtle)
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            if (st.dismissed) {
                                GmButton(t("firstweek.settings.show"), { scope.launch { post("/api/first-week/dismiss", FirstWeekDismissBody(false)) } }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                            } else {
                                GmButton(t("firstweek.dismiss"), {
                                    scope.launch {
                                        post("/api/first-week/dismiss", FirstWeekDismissBody(true))
                                        if (state?.dismissed != true) return@launch
                                        toaster.show(i18n.t("firstweek.dismissed"), ToastKind.Info)
                                        nav.go("#/")
                                    }
                                }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                            }
                            GmButton(t("firstweek.restart"), { confirm = true }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            t("firstweek.restartConfirm.title"), t("firstweek.restartConfirm.message"), t("firstweek.restartConfirm.button"),
            onConfirm = {
                confirm = false
                scope.launch { if (post("/api/first-week/restart", EmptyBody())) toaster.show(i18n.t("firstweek.restarted"), ToastKind.Success) }
            },
            onDismiss = { confirm = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(st: FirstWeekState) {
    val c = gm
    val nav = LocalNavigator.current
    val complete = st.weekComplete
    DecoratedCard(
        Modifier
            .widthIn(max = 920.dp)
            .fillMaxWidth()
            .padding(bottom = Space.s4),
        decor = {
                val tint = if (complete) c.gold.copy(alpha = 0.22f) else c.primarySoft
                drawRect(Brush.radialGradient(listOf(tint, Color.Transparent), center = Offset(size.width, 0f), radius = size.maxDimension * 0.7f))
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
            BoxWithConstraints {
                val small = maxWidth < 640.dp
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Text(if (complete) "🏆" else "🌱", fontSize = if (small) 36.sp else 48.sp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("firstweek.progress", "done" to st.completedDays).uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = c.textSubtle)
                        Text(
                            if (complete) t("firstweek.complete.title") else t("firstweek.heroTitle"),
                            fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() },
                        )
                        Text(if (complete) t("firstweek.complete.text") else t("firstweek.heroText"), color = c.textMuted, fontSize = FontSize.md)
                    }
                }
            }
            FirstWeekDotPath(st)
            if (complete) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    GmButton(t("firstweek.complete.play"), { nav.go("#/play") }, kind = ButtonKind.Primary, icon = GmIcons.icon("play"))
                    GmButton(t("firstweek.complete.puzzles"), { nav.go("#/puzzles") }, kind = ButtonKind.Secondary, icon = GmIcons.icon("puzzle"))
                    GmButton(t("firstweek.complete.learn"), { nav.go("#/learn") }, kind = ButtonKind.Secondary, icon = GmIcons.icon("learn"))
                }
            }
        }
    }
}

@Composable
private fun DayCard(st: FirstWeekState, day: FirstWeekDay, narrow: Boolean, busy: Boolean, post: (String, Any) -> Unit) {
    val c = gm
    val status = dayStatus(st, day)
    val doneSteps = day.steps.count { it.done }
    val badge = @Composable {
        when (status) {
            DayStatus.Done -> Pill(t("firstweek.status.done"), bg = c.primarySoft, fg = c.primaryText, icon = GmIcons.icon("check"))
            DayStatus.Today -> Pill(t("firstweek.status.today"), bg = c.accentSoft, fg = c.accentText)
            DayStatus.Open -> Pill(t("firstweek.status.open"))
            DayStatus.Locked -> Pill(opensLabel(st, day), icon = GmIcons.icon("lock"))
        }
    }
    val progress = @Composable {
        if (day.unlocked) Text(t("firstweek.stepsProgress", "done" to doneSteps, "total" to day.steps.size), fontSize = FontSize.xs, color = c.textSubtle)
    }
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        Modifier
            .widthIn(max = 920.dp)
            .fillMaxWidth()
            .padding(bottom = Space.s3)
            .alpha(if (status == DayStatus.Locked) 0.78f else 1f)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, if (status == DayStatus.Today) androidx.compose.ui.graphics.lerp(c.border, c.gold, 0.55f) else c.border, shape)
            .padding(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            EmojiTile(day.emoji, 48.dp, 28.sp, radius = Radius.md)
            Column(Modifier.weight(1f)) {
                Text(t("firstweek.dayOf", "day" to day.day).uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = c.textSubtle)
                Text(t("firstweek.days.${day.id}.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.padding(top = 2.dp).semantics { heading() })
                Text(t("firstweek.days.${day.id}.desc"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = 2.dp))
            }
            if (!narrow) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    badge()
                    progress()
                }
            }
        }
        if (narrow) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                badge()
                progress()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            for (s in day.steps) StepRow(day, s, narrow, busy, post)
        }
        if (!day.unlocked && day.day == st.unlockedDays + 1) {
            Text(t("firstweek.lockedHint"), fontSize = FontSize.sm, color = c.textSubtle)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepRow(day: FirstWeekDay, s: FirstWeekStep, narrow: Boolean, busy: Boolean, post: (String, Any) -> Unit) {
    val c = gm
    val nav = LocalNavigator.current
    val title = t("firstweek.steps.${s.id}.title")
    val sub = if (s.progress != null && !s.done && day.unlocked) {
        t("firstweek.puzzleProgress", "have" to s.progress.have, "need" to s.progress.need)
    } else {
        t("firstweek.steps.${s.id}.desc")
    }
    val doneSr = t("firstweek.doneSr")
    val shape = RoundedCornerShape(Radius.md)
    val actions = @Composable {
        if (day.unlocked) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s1), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                when {
                    !s.done -> {
                        GmButton(t("firstweek.go"), { nav.go(s.href) }, kind = ButtonKind.Primary, size = ButtonSize.Small, contentDescription = "${t("firstweek.go")}: $title")
                        GmButton(
                            t("firstweek.markDone"), { post("/api/first-week/step", FirstWeekStepBody(s.id, true)) },
                            kind = ButtonKind.Ghost, size = ButtonSize.Small, enabled = !busy,
                            contentDescription = "${t("firstweek.markDone")}: $title. ${t("firstweek.markDoneHint")}",
                        )
                    }
                    s.manual -> GmButton(
                        t("firstweek.undo"), { post("/api/first-week/step", FirstWeekStepBody(s.id, false)) },
                        kind = ButtonKind.Ghost, size = ButtonSize.Small, enabled = !busy, contentDescription = "${t("firstweek.undo")}: $title",
                    )
                    else -> GmButton(t("firstweek.again"), { nav.go(s.href) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, contentDescription = "${t("firstweek.again")}: $title")
                }
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface2)
            .border(1.dp, c.divider, shape)
            .padding(horizontal = Space.s3, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (s.done) c.primaryFill else Color.Transparent)
                .border(2.dp, if (s.done) c.primary else c.borderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (s.done) Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        if (!narrow) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(Radius.md)).background(if (day.unlocked) c.primarySoft else c.surface3),
                contentAlignment = Alignment.Center,
            ) {
                Icon(GmIcons.icon(FIRST_WEEK_KIND_ICON[s.kind] ?: "star"), null, tint = if (day.unlocked) c.primaryText else c.textSubtle, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title, fontWeight = FontWeight.SemiBold, color = if (s.done) c.textMuted else c.text,
                modifier = if (s.done) Modifier.semantics { contentDescription = "$title $doneSr" } else Modifier,
            )
            Text(sub, fontSize = FontSize.sm, color = c.textMuted)
            if (narrow) actions()
        }
        if (!narrow) actions()
    }
}
