package io.github.xheisenbugx.grandmentor.ui.learn

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.random.Random

// Guided first week: shared pieces used by the #/start page, the Home card and Settings
// (web `components/firstweek.js`). Server: GET /api/first-week,
// POST /api/first-week/{start,restart,dismiss,step}.
//
//   FirstWeekDotPath(state, compact)          the 7-dot progress path        (web dotPath)
//   celebrateFirstWeek(state, …, quietSteps)  toasts + a rain request        (web celebrate)
//   FirstWeekConfettiRain(rain)               full-screen confetti rain       (web rain)
//   FirstWeekCard()                           Home card (hidden unless eligible) (web FirstWeekCard)
//   FirstWeekSection()                        Settings card                   (web createFirstWeekSection)

/** Step title for a step id. */
fun firstWeekStepTitle(i18n: I18n, id: String): String = i18n.t("firstweek.steps.$id.title")

/** "Opens tomorrow" / "Opens Friday, 10 Oct" (web `opensLabel`). */
fun opensLabel(i18n: I18n, state: FirstWeekState, day: FirstWeekDay): String {
    val diff = daysUntilUnlock(state, day) ?: return i18n.t("firstweek.status.locked")
    if (diff == 1L) return i18n.t("firstweek.status.tomorrow")
    val date = runCatching { LocalDate.parse(day.unlockOn) }.getOrNull() ?: return i18n.t("firstweek.status.locked")
    val locale = Locale.forLanguageTag(i18n.language.locale)
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMd")
    val fmt = java.text.SimpleDateFormat(pattern, locale).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    val text = fmt.format(java.util.Date.from(date.atTime(12, 0).toInstant(ZoneOffset.UTC)))
    return i18n.t("firstweek.status.opensOn", "date" to text)
}

@Composable
fun opensLabel(state: FirstWeekState, day: FirstWeekDay): String {
    val i18n = LocalI18n.current
    return remember(i18n, state.today, day.unlockOn, state.started) { opensLabel(i18n, state, day) }
}

// ---------------------------------------------------------------------------------- dot path

/** The 7-dot path (web `dotPath(state, { compact })`). */
@Composable
fun FirstWeekDotPath(state: FirstWeekState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = gm
    val days = state.days
    val done = days.count { it.done }
    val label = t("firstweek.dotsLabel", "done" to done)
    BoxWithConstraints(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        val small = maxWidth < 420.dp
        val mark = if (compact) 28.dp else if (small) 32.dp else 40.dp
        val n = maxOf(1, days.size)
        Box(Modifier.fillMaxWidth()) {
            // The track behind the dots, from the first centre to the last.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = mark / 2 - 1.5.dp)
                    .height(3.dp)
                    .drawBehind {
                        val cell = size.width / n
                        drawRoundRect(c.surface3, Offset(cell / 2, 0f), Size(size.width - cell, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                    },
            )
            Row(Modifier.fillMaxWidth()) {
                for (d in days) {
                    val st = if (state.started) dayStatus(state, d) else if (d.day == 1) DayStatus.Today else DayStatus.Locked
                    val dotLabel = t("firstweek.dot.${st.key}", "day" to d.day)
                    Column(
                        Modifier.weight(1f).clearAndSetSemantics { contentDescription = dotLabel },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val (bg, edge, fg) = when (st) {
                            DayStatus.Done -> Triple(c.primaryFill, c.primary, Color.White)
                            DayStatus.Today -> Triple(c.surface2, c.gold, c.text)
                            DayStatus.Open -> Triple(c.surface2, c.primary, c.text)
                            DayStatus.Locked -> Triple(c.surface2, c.borderStrong, c.textSubtle)
                        }
                        Box(
                            Modifier
                                .size(mark)
                                .then(if (st == DayStatus.Today) Modifier.drawBehind { drawCircle(c.gold.copy(alpha = 0.22f), radius = size.minDimension / 2 + 4.dp.toPx()) } else Modifier)
                                .alpha(if (st == DayStatus.Locked) 0.7f else 1f)
                                .clip(CircleShape)
                                .background(bg)
                                .border(2.dp, edge, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (st == DayStatus.Done) {
                                Icon(GmIcons.icon("check"), null, tint = fg, modifier = Modifier.size(if (compact) 14.dp else 18.dp))
                            } else {
                                Text("${d.day}", fontSize = if (compact) FontSize.xs else FontSize.sm, fontWeight = FontWeight.Bold, color = fg)
                            }
                        }
                        if (!compact) {
                            Text(
                                t("firstweek.dayShort", "day" to d.day),
                                fontSize = if (small) 10.sp else FontSize.xs,
                                color = if (st == DayStatus.Today) c.text else c.textMuted,
                                fontWeight = if (st == DayStatus.Today) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- celebration

/** A confetti rain request: [pieces] falling pieces; [seq] makes every request distinct. */
@Immutable
data class FirstWeekRain(val pieces: Int, val seq: Long = System.nanoTime())

/**
 * Toasts for what this response newly finished (web `celebrate(state, { bag, quietSteps })`).
 * Returns the confetti rain to show (week: 120 pieces, day: 70), or null. Show it with
 * [FirstWeekConfettiRain]; it is skipped under reduced motion.
 */
fun celebrateFirstWeek(state: FirstWeekState?, toaster: Toaster, i18n: I18n, quietSteps: Boolean = false): FirstWeekRain? {
    if (state == null || !state.started) return null
    val days = state.newlyCompletedDays
    return when {
        state.weekJustCompleted -> {
            toaster.show(i18n.t("firstweek.celebrate.week"), ToastKind.Success)
            FirstWeekRain(120)
        }
        days.isNotEmpty() -> {
            toaster.show(i18n.t("firstweek.celebrate.day", "day" to days.last()), ToastKind.Success)
            FirstWeekRain(70)
        }
        !quietSteps && state.newlyDone.isNotEmpty() -> {
            toaster.show(i18n.t("firstweek.celebrate.step", "step" to firstWeekStepTitle(i18n, state.newlyDone.last())), ToastKind.Success)
            null
        }
        else -> null
    }
}

private object TopLeftProvider : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset.Zero
}

private val RAIN_COLORS = listOf(Color(0xFF81B64C), Color(0xFFE8B530), Color(0xFF5C8BB0), Color(0xFF26C2A3), Color(0xFFFFA459))
private const val RAIN_MS = 3200

/**
 * Full-screen confetti rain over the whole window (web `rain()`); it does not take touches.
 * Nothing under reduced motion.
 */
@Composable
fun FirstWeekConfettiRain(rain: FirstWeekRain?) {
    if (rain == null || rememberReducedMotion()) return
    val progress = remember(rain) { Animatable(0f) }
    var running by remember(rain) { mutableStateOf(true) }
    LaunchedEffect(rain) {
        progress.animateTo(1f, tween(RAIN_MS, easing = LinearEasing))
        running = false
    }
    if (!running) return
    val parts = remember(rain) {
        val r = Random(rain.seq)
        // x, dx, delay ms, duration ms, rotation, colour, size
        Array(rain.pieces) { floatArrayOf(r.nextFloat(), (r.nextFloat() - 0.5f) * 0.4f, r.nextFloat() * 400f, 1400f + r.nextFloat() * 1200f, r.nextFloat() * 720f - 360f, r.nextInt(RAIN_COLORS.size).toFloat(), 0.7f + r.nextFloat() * 0.6f) }
    }
    Popup(
        popupPositionProvider = TopLeftProvider,
        properties = PopupProperties(
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ms = progress.value * RAIN_MS
            val w = 8.dp.toPx()
            val h = 12.dp.toPx()
            for (p in parts) {
                val t = ((ms - p[2]) / p[3]).coerceIn(0f, 1f)
                if (t <= 0f || t >= 1f) continue
                val x = (p[0] + p[1] * t) * size.width
                val y = -h + t * size.height * 1.05f
                val s = p[6]
                rotate(p[4] * t, Offset(x, y)) {
                    drawRect(RAIN_COLORS[p[5].toInt()].copy(alpha = if (t > 0.85f) (1f - t) / 0.15f else 1f), Offset(x - w * s / 2, y - h * s / 2), Size(w * s, h * s))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- data

internal suspend fun fetchFirstWeek(api: Api): FirstWeekState = api.get("/api/first-week")
internal suspend fun postFirstWeek(api: Api, path: String, body: Any): FirstWeekState = when (body) {
    is FirstWeekStepBody -> api.post<FirstWeekStepBody, FirstWeekState>(path, body)
    is FirstWeekDismissBody -> api.post<FirstWeekDismissBody, FirstWeekState>(path, body)
    else -> api.post<EmptyBody, FirstWeekState>(path, EmptyBody())
}

// ---------------------------------------------------------------------------------- Home card

/**
 * The Home card (web `new FirstWeekCard(container).load()`): loads `/api/first-week` itself,
 * is hidden unless the player is eligible, celebrates quietly (no per-step toasts) and offers
 * "I already know how to play". [onVisible] reports whether the card is showing, so the host
 * can drop its own spacing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstWeekCard(modifier: Modifier = Modifier, onVisible: (Boolean) -> Unit = {}) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<FirstWeekState?>(null) }
    var rain by remember { mutableStateOf<FirstWeekRain?>(null) }
    LaunchedEffect(Unit) {
        val st = try {
            fetchFirstWeek(services.api)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("GrandMentor", "[first-week] ${e.message}")
            return@LaunchedEffect
        }
        state = st
        rain = celebrateFirstWeek(st, toaster, i18n, quietSteps = true)
    }
    val st = state
    val visible = st != null && st.eligible
    LaunchedEffect(visible) { onVisible(visible) }
    FirstWeekConfettiRain(rain)
    if (!visible) return
    st!!
    val c = gm
    val next = if (st.started) nextFirstWeekStep(st) else null
    val text = when {
        !st.started -> t("firstweek.card.startText")
        next != null -> t("firstweek.card.nextUp", "step" to firstWeekStepTitle(i18n, next.second.id))
        else -> t("firstweek.card.allDoneToday")
    }
    // Nothing open right now: show the day that opens next.
    val day = next?.first ?: if (st.started) st.days.firstOrNull { !it.unlocked } else null
    val dismiss = {
        scope.launch {
            try {
                state = postFirstWeek(services.api, "/api/first-week/dismiss", FirstWeekDismissBody(true))
                toaster.show(i18n.t("firstweek.dismissed"), ToastKind.Info)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toaster.show(i18n.t("firstweek.error"), ToastKind.Error)
            }
        }
        Unit
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < 560.dp
        DecoratedCard(
            Modifier.fillMaxWidth(),
            decor = {
                drawRect(Brush.radialGradient(listOf(c.gold.copy(alpha = 0.14f), Color.Transparent), center = Offset.Zero, radius = size.maxDimension * 0.7f))
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                if (!narrow) EmojiTile(day?.emoji ?: "🌱", 64.dp, 40.sp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(
                        (if (st.started && day != null) t("firstweek.dayOf", "day" to day.day) else t("firstweek.eyebrow")).uppercase(),
                        fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = c.textSubtle,
                    )
                    Text(
                        if (day != null) t("firstweek.days.${day.id}.title") else t("firstweek.title"),
                        fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text,
                        modifier = Modifier.semantics { heading() }.clickable(role = Role.Button) { nav.go("#/start") },
                    )
                    Text(text, color = c.textMuted, fontSize = FontSize.md)
                    FirstWeekDotPath(st, Modifier.widthIn(max = 420.dp).padding(vertical = Space.s1), compact = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        if (!st.started) {
                            GmButton(t("firstweek.card.startBtn"), { nav.go("#/start") }, kind = ButtonKind.Primary, icon = GmIcons.icon("play"))
                        } else {
                            GmButton(
                                if (next != null) t("firstweek.card.continueBtn") else t("firstweek.card.open"),
                                { nav.go(next?.second?.href ?: "#/start") },
                                kind = ButtonKind.Primary, icon = GmIcons.icon(if (next != null) "play" else "calendar"),
                            )
                            if (next != null) GmButton(t("firstweek.card.seePath", "done" to st.completedDays), { nav.go("#/start") }, kind = ButtonKind.Secondary)
                        }
                        GmButton(t("firstweek.dismiss"), dismiss, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- Settings

/**
 * The Settings card (web `createFirstWeekSection()`): status line, "Show on Home" when
 * dismissed, and "Start over" behind a confirmation.
 */
@Composable
fun FirstWeekSection(modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val c = gm
    var state by remember { mutableStateOf<FirstWeekState?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        state = try {
            fetchFirstWeek(services.api)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    fun act(path: String, body: Any, okKey: String) {
        scope.launch {
            try {
                state = postFirstWeek(services.api, path, body)
                toaster.show(i18n.t(okKey), ToastKind.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toaster.show(i18n.t("firstweek.error"), ToastKind.Error)
            }
        }
    }
    GmCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.padding(bottom = Space.s3)) {
            Icon(GmIcons.icon("flag"), null, tint = c.textMuted, modifier = Modifier.size(18.dp))
            Text(t("firstweek.settings.section"), fontWeight = FontWeight.Bold, fontSize = FontSize.lg, color = c.text, modifier = Modifier.semantics { heading() })
        }
        Text(
            t("firstweek.title"), fontWeight = FontWeight.SemiBold, color = c.link,
            modifier = Modifier.clip(RoundedCornerShape(Radius.xs)).clickable(role = Role.Button) { nav.go("#/start") },
        )
        Text(t("firstweek.settings.desc"), fontSize = FontSize.sm, color = c.textMuted)
        val st = state
        if (st != null) {
            Text(
                when {
                    !st.started -> t("firstweek.settings.notStarted")
                    st.weekComplete -> t("firstweek.settings.finished")
                    else -> t("firstweek.progress", "done" to st.completedDays)
                },
                fontSize = FontSize.xs, color = c.textSubtle,
            )
        }
        Spacer(Modifier.height(Space.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            if (st?.dismissed == true) {
                GmButton(t("firstweek.settings.show"), { act("/api/first-week/dismiss", FirstWeekDismissBody(false), "firstweek.settings.shown") }, kind = ButtonKind.Secondary)
            }
            GmButton(t("firstweek.restart"), { confirm = true }, kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"))
        }
    }
    if (confirm) {
        ConfirmDialog(
            t("firstweek.restartConfirm.title"), t("firstweek.restartConfirm.message"), t("firstweek.restartConfirm.button"),
            onConfirm = { confirm = false; act("/api/first-week/restart", EmptyBody(), "firstweek.restarted") },
            onDismiss = { confirm = false },
        )
    }
}
