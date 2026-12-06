package io.github.xheisenbugx.grandmentor.ui.learn

import android.provider.Settings as SysSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// Small building blocks shared by the learn screens (the web's .progress, .lrn-ring, .chip,
// .stat, .empty-state, .breadcrumbs, .panel, .lrn-feedback, .callout, confetti).

/** The user's "reduce motion" choice (Settings → motion), else the system animator scale. */
@Composable
fun rememberReducedMotion(): Boolean {
    val motion = LocalServices.current.settings.value.motion
    val context = LocalContext.current
    return remember(motion) {
        when (motion) {
            "reduce" -> true
            "full" -> false
            else -> runCatching { SysSettings.Global.getFloat(context.contentResolver, SysSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
        }
    }
}

/** `.progress` (8dp) / `.progress-sm` (4dp). [fraction] is 0..1. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, color: Color = gm.primary) {
    val c = gm
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(320), label = "progress")
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(c.surface3)
            .drawBehind { if (f > 0f) drawRoundRect(color, size = Size(size.width * f, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) },
    )
}

/** `.lrn-ring`: a progress ring with the percentage (or a check when complete). */
@Composable
fun ProgressRing(pct: Double, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    val c = gm
    val v = pct.coerceIn(0.0, 100.0).let { Math.round(it).toInt() }
    val done = v >= 100
    val desc = t("learn.ringAria", "pct" to v)
    Box(modifier.size(size).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            if (done) {
                drawCircle(c.primary)
            } else {
                val inset = stroke / 2
                val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                drawArc(c.surface3, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                if (v > 0) drawArc(c.primary, -90f, 360f * v / 100f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            }
        }
        if (done) {
            Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(22.dp))
        } else {
            Text("$v%", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted)
        }
    }
}

/** `.badge.level-*`. Unknown levels show capitalised, in the beginner colours. */
@Composable
fun LevelPill(level: String, i18nPrefix: String = "learn.levels") {
    val c = gm
    val l = level.lowercase()
    val known = l in listOf("beginner", "intermediate", "advanced", "master")
    val key = if (known) l else "beginner"
    val (bg, fg) = when (key) {
        "intermediate" -> c.accentSoft to c.accentText
        "advanced" -> Color(0x26FFA459) to c.cls.mistake
        "master" -> c.dangerSoft to c.dangerText
        else -> c.primarySoft to c.primaryText
    }
    Pill(if (known) t("$i18nPrefix.$key") else l.replaceFirstChar { it.uppercase() }, bg = bg, fg = fg)
}

/** `.chip` (filter chip); active = primary tint. */
@Composable
fun FilterChip(label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, iconTint: Color? = null) {
    val c = gm
    val shape = CircleShape
    Row(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(if (active) c.primarySoft else c.surface2)
            .border(1.dp, if (active) c.primary.copy(alpha = 0.5f) else c.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = active }
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = iconTint ?: c.textMuted, modifier = Modifier.size(14.dp))
        Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (active) c.text else c.textMuted, maxLines = 1)
    }
}

/** `.stat`: uppercase label over a big number. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueSize: androidx.compose.ui.unit.TextUnit = FontSize.x2l, extra: @Composable ColumnScope.() -> Unit = {}) {
    val c = gm
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, color = c.textSubtle, maxLines = 2)
        Text(value, fontSize = valueSize, fontWeight = FontWeight.Black, color = c.text, maxLines = 1)
        extra()
    }
}

/** `.empty-state`: icon or emoji tile, title, text and an optional action. */
@Composable
fun EmptyState(
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    icon: String = "info",
    actionLabel: String? = null,
    actionIcon: String? = null,
    actionKind: ButtonKind = ButtonKind.Primary,
    onAction: (() -> Unit)? = null,
) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s9),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(c.surface2), contentAlignment = Alignment.Center) {
            if (emoji != null) Text(emoji, fontSize = 34.sp) else Icon(GmIcons.icon(icon), null, tint = c.textSubtle, modifier = Modifier.size(36.dp))
        }
        Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (!text.isNullOrEmpty()) Text(text, fontSize = FontSize.md, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (actionLabel != null && onAction != null) {
            GmButton(actionLabel, onAction, kind = actionKind, icon = actionIcon?.let { GmIcons.icon(it) }, modifier = Modifier.padding(top = Space.s2))
        }
    }
}

/** Empty state whose action navigates to [href]. */
@Composable
fun EmptyStateLink(title: String, text: String?, emoji: String? = null, icon: String = "info", actionLabel: String, href: String, actionIcon: String? = null) {
    val nav = LocalNavigator.current
    EmptyState(title, text, emoji = emoji, icon = icon, actionLabel = actionLabel, actionIcon = actionIcon, onAction = { nav.go(href) })
}

/** `.loading-center`: spinner and a label. */
@Composable
fun LoadingBlock(label: String, modifier: Modifier = Modifier) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s9),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Spinner(32.dp)
        Text(label, color = c.textMuted, fontSize = FontSize.md)
    }
}

@Composable
fun Spinner(size: Dp = 16.dp, color: Color = gm.primary, track: Color = gm.surface3) {
    val reduced = rememberReducedMotion()
    val angle = if (reduced) {
        0f
    } else {
        val tr = rememberInfiniteTransition(label = "spin")
        tr.animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), label = "spin").value
    }
    Canvas(Modifier.size(size)) {
        val s = (size.toPx() / 8f).coerceAtLeast(2f)
        drawCircle(track, radius = this.size.minDimension / 2 - s / 2, style = Stroke(s))
        rotate(angle) { drawArc(color, -90f, 90f, false, Offset(s / 2, s / 2), Size(this.size.width - s, this.size.height - s), style = Stroke(s, cap = StrokeCap.Round)) }
    }
}

/** Learn's page-level error (web `errorBlock`): retry when possible, else back to Learn. */
@Composable
fun LearnErrorBlock(message: String?, retry: (() -> Unit)?) {
    val nav = LocalNavigator.current
    if (retry != null) {
        EmptyState(t("learn.error.title"), message ?: t("learn.error.text"), icon = "alert", actionLabel = t("learn.error.tryAgain"), actionIcon = "refresh", onAction = retry)
    } else {
        EmptyState(t("learn.error.title"), message ?: t("learn.error.text"), icon = "alert", actionLabel = t("learn.error.backToLearn"), onAction = { nav.go("#/learn") })
    }
}

/** A breadcrumb: [href] null = the current page. */
data class Crumb(val label: String, val href: String? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Breadcrumbs(items: List<Crumb>, modifier: Modifier = Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    FlowRow(modifier.semantics { }, horizontalArrangement = Arrangement.spacedBy(Space.s1), verticalArrangement = Arrangement.Center) {
        items.forEachIndexed { i, b ->
            if (i > 0) Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(14.dp).align(Alignment.CenterVertically))
            val href = b.href
            Text(
                b.label,
                fontSize = FontSize.sm,
                color = if (href != null) c.textMuted else c.textSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .then(if (href != null) Modifier.clip(RoundedCornerShape(Radius.xs)).clickable(role = Role.Button) { nav.go(href) }.padding(vertical = 6.dp) else Modifier.padding(vertical = 6.dp)),
            )
        }
    }
}

enum class FbKind { Good, Bad, Info, Warn }

@Composable
private fun fbColors(kind: FbKind): Triple<Color, Color, String> {
    val c = gm
    return when (kind) {
        FbKind.Good -> Triple(c.primarySoft, c.primary, "check-circle")
        FbKind.Bad -> Triple(c.dangerSoft, c.danger, "x-circle")
        FbKind.Info -> Triple(c.accentSoft, c.accent, "info")
        FbKind.Warn -> Triple(c.warningSoft, c.warning, "hint")
    }
}

/** `.lrn-feedback` / `.callout`: tinted box with a 4dp left rule and an icon. */
@Composable
fun FeedbackBox(kind: FbKind, modifier: Modifier = Modifier, showIcon: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val (bg, rule, icon) = fbColors(kind)
    val iconTint = when (kind) {
        FbKind.Good -> c.primaryText
        FbKind.Bad -> c.dangerText
        FbKind.Info -> c.accentText
        FbKind.Warn -> c.warningText
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(bg)
            .drawBehind { drawRect(rule, size = Size(4.dp.toPx(), size.height)) }
            .padding(start = Space.s4 + 4.dp, end = Space.s4, top = Space.s3, bottom = Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        if (showIcon) Icon(GmIcons.icon(icon), null, tint = iconTint, modifier = Modifier.size(20.dp).padding(top = 1.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1), content = content)
    }
}

/** `.callout` with a plain text message. */
@Composable
fun Callout(kind: FbKind, text: String, modifier: Modifier = Modifier) {
    FeedbackBox(kind, modifier) { Text(text, color = gm.text, fontSize = FontSize.md) }
}

/** `.panel`: surface box with hairline border and 14dp corners; children decide header/body/footer. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(if (c.isDark) 2.dp else 1.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape)
            .background(c.surface)
            .border(BorderStroke(1.dp, c.divider), shape),
        content = content,
    )
}

/** `.panel-header`: bold row with a divider under it. */
@Composable
fun PanelHeader(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Space.s4, vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
            content = content,
        )
        HorizontalDivider(color = gm.divider, thickness = 1.dp)
    }
}

/** A rounded tile holding an emoji (`.lrn-hero-emoji`, `.lrn-course-icon`, ...). */
@Composable
fun EmojiTile(emoji: String, size: Dp, fontSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, radius: Dp = Radius.lg, bg: Color = gm.surface2) {
    Box(modifier.size(size).clip(RoundedCornerShape(radius)).background(bg), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = fontSize, lineHeight = fontSize)
    }
}

/** A small white/black square showing whose turn it is (`.lrn-turn`). */
@Composable
fun TurnSquare(white: Boolean, size: Dp = 12.dp, round: Boolean = false) {
    Box(
        Modifier
            .size(size)
            .clip(if (round) CircleShape else RoundedCornerShape(3.dp))
            .background(if (white) BoardColors.evalWhite else BoardColors.evalBlack)
            .border(1.dp, gm.borderStrong, if (round) CircleShape else RoundedCornerShape(3.dp)),
    )
}

/** A grey placeholder block (`.skeleton`). */
@Composable
fun SkeletonBox(modifier: Modifier = Modifier, radius: Dp = Radius.lg) {
    val c = gm
    val reduced = rememberReducedMotion()
    val alpha = if (reduced) {
        0.7f
    } else {
        rememberInfiniteTransition(label = "skel").animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "skel").value
    }
    Box(modifier.clip(RoundedCornerShape(radius)).background(c.surface3.copy(alpha = alpha)))
}

/**
 * A static board thumbnail (the web's `miniBoardSvg`): squares in the user's board theme and the
 * piece set rasterized once at this size, off the main thread.
 */
@Composable
fun MiniBoard(fen: String, modifier: Modifier = Modifier, flipped: Boolean = false, description: String = t("learn.boardAria")) {
    val prefs = LocalBoardPrefs.current
    val art = LocalPieceArt.current
    val placement = remember(fen) { parsePlacement(fen.ifBlank { START_FEN }.let { if (it == "start") START_FEN else it }) }
    BoxWithConstraints(modifier.aspectRatio(1f).clip(RoundedCornerShape(Radius.sm)).semantics { contentDescription = description }) {
        val px = with(LocalDensity.current) { (min(maxWidth.toPx(), maxHeight.toPx()) / 8f).toInt().coerceAtLeast(8) }
        val pieces by produceState<Map<String, ImageBitmap>?>(null, art, prefs.pieceSet, px) {
            value = art?.let { a -> withContext(Dispatchers.Default) { a.load(prefs.pieceSet, px) } }
        }
        Canvas(Modifier.fillMaxSize()) {
            val sq = size.width / 8f
            drawRect(prefs.theme.light)
            for (r in 0 until 8) for (f in 0 until 8) {
                if ((r + f) % 2 == 1) drawRect(prefs.theme.dark, Offset(f * sq, r * sq), Size(sq, sq))
            }
            val p = pieces ?: return@Canvas
            for (i in 0 until 64) {
                val piece = placement[i] ?: continue
                val file = i % 8
                val rankFromTop = 7 - i / 8
                val x = if (flipped) 7 - file else file
                val y = if (flipped) 7 - rankFromTop else rankFromTop
                val bmp = p[piece.code] ?: continue
                drawImage(bmp, dstOffset = androidx.compose.ui.unit.IntOffset((x * sq).toInt(), (y * sq).toInt()), dstSize = IntSize(sq.toInt() + 1, sq.toInt() + 1))
            }
        }
    }
}

/** A piece image from the user's set (material tables, player bars). */
@Composable
fun PieceImage(code: String, size: Dp, modifier: Modifier = Modifier) {
    val prefs = LocalBoardPrefs.current
    val art = LocalPieceArt.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState(art?.cached(prefs.pieceSet, code, px), art, prefs.pieceSet, px, code) {
        if (value == null && art != null) value = withContext(Dispatchers.Default) { art.load(prefs.pieceSet, px)[code] }
    }
    Canvas(modifier.size(size)) { bmp?.let { drawImage(it, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())) } }
}

private val CONFETTI_COLORS = listOf(Color(0xFF81B64C), Color(0xFFE8B530), Color(0xFF5C8BB0), Color(0xFF26C2A3), Color(0xFFFA412D), Color(0xFFFFA459))

/**
 * A confetti burst from the centre (the web's `confetti(host, {count, duration})`), replayed each
 * time [burst] changes to a positive value. Nothing is drawn under reduced motion. Particle data is
 * allocated once per burst; the draw loop only reads it.
 */
@Composable
fun ConfettiBurst(burst: Int, modifier: Modifier = Modifier, count: Int = 36, durationMs: Int = 1300) {
    if (burst <= 0 || rememberReducedMotion()) return
    val progress = remember(burst) { Animatable(0f) }
    val parts = remember(burst, count) {
        val r = Random(burst * 7919L + count)
        FloatArray(count * 6).also { a ->
            for (i in 0 until count) {
                val ang = (-Math.PI / 2 + (r.nextFloat() - 0.5f) * Math.PI * 1.4).toFloat()
                val speed = 0.55f + r.nextFloat() * 0.6f
                a[i * 6] = cos(ang) * speed
                a[i * 6 + 1] = sin(ang) * speed
                a[i * 6 + 2] = r.nextFloat() * 720f - 360f
                a[i * 6 + 3] = r.nextInt(CONFETTI_COLORS.size).toFloat()
                a[i * 6 + 4] = 0.6f + r.nextFloat() * 0.8f
                a[i * 6 + 5] = r.nextFloat() * 0.15f
            }
        }
    }
    LaunchedEffect(burst) { progress.animateTo(1f, tween(durationMs, easing = LinearEasing)) }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        val cx = size.width / 2
        val cy = size.height * 0.45f
        val reach = size.minDimension * 0.75f
        val w = 7.dp.toPx()
        val h = 11.dp.toPx()
        for (i in 0 until count) {
            val delay = parts[i * 6 + 5]
            val t = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
            if (t <= 0f) continue
            val x = cx + parts[i * 6] * reach * t
            val y = cy + parts[i * 6 + 1] * reach * t + reach * 0.9f * t * t
            val alpha = if (t > 0.7f) (1f - t) / 0.3f else 1f
            val s = parts[i * 6 + 4]
            rotate(parts[i * 6 + 2] * t, Offset(x, y)) {
                drawRect(CONFETTI_COLORS[parts[i * 6 + 3].toInt()].copy(alpha = alpha), Offset(x - w * s / 2, y - h * s / 2), Size(w * s, h * s))
            }
        }
    }
}

/**
 * The game-screen frame (web `.game-layout`): on a tablet the board and a side panel sit next to
 * each other, the board as big as the height allows; on a phone the board spans the full width and
 * the panel follows below, all in one scroll.
 *
 * [board] gets the board's side length. [panel] gets a modifier sizing it next to the board (wide)
 * or to the full width (phone) and whether the layout is wide.
 */
@Composable
fun BoardPanelLayout(
    top: @Composable ColumnScope.() -> Unit,
    board: @Composable (Dp) -> Unit,
    panel: @Composable (Modifier, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    above: (@Composable (Dp) -> Unit)? = null,
    below: (@Composable (Dp) -> Unit)? = null,
    chrome: Dp = 0.dp,
    panelWidth: Dp = 380.dp,
    boardMax: Dp = 860.dp,
    leading: Dp = 0.dp,
) {
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        // Side by side from the sidebar width, or on a landscape phone (slimmer panel and gutters).
        val wide = maxWidth >= io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint ||
            io.github.xheisenbugx.grandmentor.ui.analysis.isWideLayout(maxWidth, maxHeight)
        if (wide) {
            val compact = maxWidth < io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
            val gutter = if (compact) Space.s3 else Space.s6
            val panelW = if (compact) minOf(panelWidth, maxWidth * 0.42f) else panelWidth
            Column(Modifier.fillMaxSize().padding(horizontal = gutter, vertical = if (compact) Space.s2 else Space.s4)) {
                top()
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val side = min(
                        (maxHeight - chrome).value,
                        (maxWidth - panelW - gutter - leading).value,
                    ).coerceIn(if (compact) 200f else 240f, boardMax.value).dp
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gutter, Alignment.CenterHorizontally)) {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            above?.invoke(side + leading)
                            board(side)
                            below?.invoke(side + leading)
                        }
                        panel(Modifier.width(panelW).fillMaxHeight(), true)
                    }
                }
            }
        } else {
            val side = maxWidth - leading
            val full = maxWidth
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Space.s8)) {
                Column(Modifier.padding(horizontal = Space.s4).padding(top = Space.s3)) { top() }
                above?.let { Box(Modifier.padding(horizontal = Space.s2, vertical = Space.s2)) { it(full - Space.s4) } }
                board(side)
                below?.let { Box(Modifier.padding(horizontal = Space.s2, vertical = Space.s2)) { it(full - Space.s4) } }
                Spacer(Modifier.height(Space.s3))
                panel(Modifier.fillMaxWidth().padding(horizontal = Space.s4), false)
            }
        }
    }
}

/**
 * A [GmCard] with a decoration (glow, tone bar) painted over its surface but under its content,
 * clipped to the card (the web's `::before` / background gradients).
 */
@Composable
fun DecoratedCard(
    modifier: Modifier = Modifier,
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(Space.s5),
    onClick: (() -> Unit)? = null,
    decor: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    io.github.xheisenbugx.grandmentor.ui.components.GmCard(modifier, androidx.compose.foundation.layout.PaddingValues(0.dp), onClick) {
        Column(Modifier.fillMaxWidth().drawBehind(decor).padding(padding), content = content)
    }
}

/**
 * True when a hardware keyboard is attached and open. Keyboard hints (web "Keys: …" lines) are shown
 * only then, because on a touch-only device the shortcuts can't be used.
 */
@Composable
fun hasHardwareKeyboard(): Boolean {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    return cfg.keyboard == android.content.res.Configuration.KEYBOARD_QWERTY &&
        cfg.hardKeyboardHidden != android.content.res.Configuration.HARDKEYBOARDHIDDEN_YES
}

/**
 * A column of three parts in a bounded height: [bottom] keeps its natural height, [middle] always
 * gets at least [middleMin], and [top] gets what is left (up to its natural height; it should scroll
 * when it has more), but never less than [topMin] while its content is taller than that. Whatever
 * space [top] does not use goes to [middle].
 */
@Composable
fun MinMiddleColumn(
    middleMin: Dp,
    gap: Dp,
    top: @Composable () -> Unit,
    middle: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    topMin: Dp = 0.dp,
) {
    androidx.compose.ui.layout.Layout(contents = listOf(top, middle, bottom), modifier = modifier) { (tm, mm, bm), c ->
        val w = c.maxWidth
        val g = gap.roundToPx()
        val minMid = middleMin.roundToPx()
        val loose = androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w)
        val bp = bm.map { it.measure(loose) }
        val bh = bp.maxOfOrNull { it.height } ?: 0
        val bounded = c.hasBoundedHeight
        val topMax = if (bounded) {
            (c.maxHeight - bh - minMid - 2 * g).coerceAtLeast(topMin.roundToPx()).coerceAtMost((c.maxHeight - bh - 2 * g).coerceAtLeast(0))
        } else {
            androidx.compose.ui.unit.Constraints.Infinity
        }
        val tp = tm.map { it.measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, maxHeight = topMax)) }
        val th = tp.maxOfOrNull { it.height } ?: 0
        val mh = if (bounded) (c.maxHeight - th - bh - 2 * g).coerceAtLeast(0) else minMid
        val mp = mm.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(w, mh)) }
        val h = if (bounded) c.maxHeight else th + mh + bh + 2 * g
        layout(w, h) {
            tp.forEach { it.place(0, 0) }
            mp.forEach { it.place(0, th + g) }
            bp.forEach { it.place(0, th + g + mh + g) }
        }
    }
}

/**
 * A vertically scrolling column that fades its top / bottom edge into [fadeColor] while there is
 * more content that way, so a clipped area reads as scrollable.
 */
@Composable
fun FadingScrollColumn(
    state: androidx.compose.foundation.ScrollState,
    fadeColor: Color,
    modifier: Modifier = Modifier,
    fade: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        Column(Modifier.fillMaxWidth().verticalScroll(state), content = content)
        if (state.canScrollBackward) {
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(fade)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(fadeColor, fadeColor.copy(alpha = 0f)))),
            )
        }
        if (state.canScrollForward) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(fade)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(fadeColor.copy(alpha = 0f), fadeColor))),
            )
        }
    }
}
