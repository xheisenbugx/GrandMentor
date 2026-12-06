package io.github.xheisenbugx.grandmentor.ui.openings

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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.game.formatSan
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Shared pieces of the Openings, Repertoire and Endgames screens: the web's learn.js helpers and
 * the learn.css / app.css widgets they use (mini boards, level / side pills, feedback lines,
 * callouts, panels, the board + side-panel game layout, confetti).
 */

// ---------------------------------------------------------------------------------------------
// Dependencies (swappable in tests)
// ---------------------------------------------------------------------------------------------

/** What these screens need from the app: the API, the move rules, localStorage and UI sounds. */
class LearnDeps(
    val api: Api,
    val rules: Rules = NativeRules,
    val local: LocalStore? = null,
    val sound: (String) -> Unit = {},
    val now: () -> Long = System::currentTimeMillis,
    /** `Math.random` for variant picks (fixed in tests). */
    val random: Random = Random.Default,
)

/** Tests provide fakes here; the app falls back to [LocalServices]. */
val LocalLearnDeps = staticCompositionLocalOf<LearnDeps?> { null }

@Composable
fun learnDeps(): LearnDeps {
    LocalLearnDeps.current?.let { return it }
    val s = LocalServices.current
    return remember(s) { LearnDeps(s.api, NativeRules, s.local, { e -> s.playSound(e) }) }
}

/** The web's `readStore(key, {})`: a JSON object or null. */
fun LocalStore?.readObject(key: String): JsonObject? = (this?.get(key) as? JsonObject)

fun LocalStore?.writeElement(key: String, value: JsonElement) {
    this?.set(key, value)
}

/** First four FEN fields (position identity, ignoring move counters). */
fun fenKey(fen: String): String = fen.trim().split(Regex("\\s+")).take(4).joinToString(" ")

/** The user's move notation (`san` / `figurine`). */
@Composable
fun sanFormatter(): (String) -> String {
    val notation = LocalBoardPrefs.current.notation
    return remember(notation) { { s: String -> formatSan(s, notation) } }
}

/** The web's 860px breakpoint: sidebar + side-by-side board and panel. */
@Composable
fun isWideWindow(): Boolean = windowWidth() >= SidebarBreakpoint

/** Current window width (the app shell switches layouts on the same number). */
@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

// ---------------------------------------------------------------------------------------------
// Rich text: the web's tHtml (<strong>, <em>, <br>) and mdLite (**bold**, *italic*, paragraphs)
// ---------------------------------------------------------------------------------------------

private val TAG = Regex("<(/?)(strong|b|em|i|br|code)\\s*/?>", RegexOption.IGNORE_CASE)
private val ANY_TAG = Regex("<[^>]+>")

/** A translated string with the web's inline markup as styles (unknown tags are dropped). */
fun htmlLite(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    var bold = 0
    var italic = 0
    fun emit(text: String) {
        if (text.isEmpty()) return
        val clean = ANY_TAG.replace(text, "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        if (bold > 0 || italic > 0) {
            withStyle(SpanStyle(fontWeight = if (bold > 0) FontWeight.Bold else null, fontStyle = if (italic > 0) FontStyle.Italic else null)) { append(clean) }
        } else {
            append(clean)
        }
    }
    for (m in TAG.findAll(s)) {
        emit(s.substring(i, m.range.first))
        val close = m.groupValues[1] == "/"
        when (m.groupValues[2].lowercase()) {
            "strong", "b" -> bold = (bold + if (close) -1 else 1).coerceAtLeast(0)
            "em", "i" -> italic = (italic + if (close) -1 else 1).coerceAtLeast(0)
            "br" -> append('\n')
        }
        i = m.range.last + 1
    }
    emit(s.substring(i))
}

private val MD_TOKEN = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__|\\*(?!\\s)(.+?)\\*|`([^`]+)`")

/** Content markdown-lite (web ui.js `mdLite`): **bold**, *italic*, `code`, line breaks, paragraphs. */
fun mdLite(s: String): AnnotatedString = buildAnnotatedString {
    val paragraphs = s.trim().split(Regex("\\n\\s*\\n"))
    paragraphs.forEachIndexed { pi, para ->
        if (pi > 0) append("\n\n")
        var i = 0
        for (m in MD_TOKEN.findAll(para)) {
            append(para.substring(i, m.range.first))
            val (b1, b2, it, code) = m.destructured
            when {
                b1.isNotEmpty() || b2.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(b1.ifEmpty { b2 }) }
                it.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(it) }
                else -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            }
            i = m.range.last + 1
        }
        append(para.substring(i))
    }
}

// ---------------------------------------------------------------------------------------------
// Pills, dots, badges
// ---------------------------------------------------------------------------------------------

/** `levelPill(level)`: coloured badge per level. */
@Composable
fun LevelPill(level: String?) {
    val c = gm
    val l = (level ?: "beginner").lowercase()
    val known = l in listOf("beginner", "intermediate", "advanced", "master")
    val (bg, fg) = when (if (known) l else "beginner") {
        "intermediate" -> c.accentSoft to (if (c.isDark) Color(0xFF8AB6D9) else Color(0xFF2F6A9A))
        "advanced" -> Color(0x26FFA459) to c.cls.mistake
        "master" -> c.dangerSoft to (if (c.isDark) Color(0xFFFF7B6B) else Color(0xFFB3362B))
        else -> c.primarySoft to c.primaryText
    }
    val label = if (known) t("learn.levels.$l") else l.replaceFirstChar { it.uppercase() }
    Badge(label, bg, fg)
}

/** `.badge`: small rounded label. */
@Composable
fun Badge(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.height(22.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

/** `.lrn-side-pill`: White / Black with a colour square. */
@Composable
fun SidePill(side: Side, label: String) {
    val c = gm
    Row(
        Modifier.height(22.dp).clip(CircleShape).background(c.surface3).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SideSquare(side, 10.dp, Radius.xs - 1.dp)
        Text(label, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.textMuted, maxLines = 1)
    }
}

/** A small square / dot in the side's colour (`.lrn-turn`, `.rep-dot`). */
@Composable
fun SideSquare(side: Side, size: Dp, radius: Dp) {
    val c = gm
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(if (side == Side.White) BoardColors.evalWhite else BoardColors.evalBlack)
            .border(1.dp, c.borderStrong, RoundedCornerShape(radius)),
    )
}

/** `.op-eco`: monospace ECO code tag. */
@Composable
fun EcoTag(eco: String) {
    val c = gm
    Text(
        eco,
        fontFamily = FontFamily.Monospace,
        fontSize = FontSize.xs,
        fontWeight = FontWeight.Bold,
        color = c.textMuted,
        modifier = Modifier.clip(RoundedCornerShape(Radius.xs)).background(c.surface3).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Row of [n] dots out of [total] (`.lrn-dots`). */
@Composable
fun Dots(filled: Int, total: Int, on: Color, modifier: Modifier = Modifier, size: Dp = 7.dp, gap: Dp = 3.dp, description: String? = null) {
    val c = gm
    Row(
        modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { i -> Box(Modifier.size(size).clip(CircleShape).background(if (i < filled) on else c.surface3)) }
    }
}

/** `.progress` bar. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 4.dp, color: Color = gm.primary) {
    val c = gm
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(c.surface3)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}

/** `.stat-label`: small uppercase label. */
@Composable
fun StatLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, color = gm.textSubtle, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun StatValue(text: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.TextUnit = FontSize.xl, color: Color = gm.text) {
    Text(text, fontSize = size, fontWeight = FontWeight.Black, color = color, modifier = modifier, maxLines = 1)
}

// ---------------------------------------------------------------------------------------------
// Feedback, callouts, empty states
// ---------------------------------------------------------------------------------------------

enum class FeedbackKind { Good, Bad, Info, Warn }

/** One feedback line (`setFeedback(el, kind, html)`). */
data class Feedback(val kind: FeedbackKind, val text: AnnotatedString, val seq: Long = nextFeedbackSeq()) {
    companion object {
        private var counter = 0L
        private fun nextFeedbackSeq(): Long = synchronized(this) { ++counter }
        fun of(kind: FeedbackKind, html: String) = Feedback(kind, htmlLite(html))
    }
}

/** `.lrn-feedback`: tinted box with a coloured left edge and an icon. */
@Composable
fun FeedbackBox(fb: Feedback?, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    if (fb == null) return
    val c = gm
    val (bg, edge, iconName, tint) = when (fb.kind) {
        FeedbackKind.Good -> Quad(c.primarySoft, c.primary, "check-circle", c.primaryText)
        FeedbackKind.Bad -> Quad(c.dangerSoft, c.danger, "x-circle", c.dangerText)
        FeedbackKind.Info -> Quad(c.accentSoft, c.accent, "info", c.accentText)
        FeedbackKind.Warn -> Quad(c.warningSoft, c.warning, "hint", c.warningText)
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(bg)
            .drawBehind { drawRect(edge, Offset.Zero, Size(4.dp.toPx(), size.height)) }
            .padding(start = Space.s4 + 4.dp, end = Space.s4, top = Space.s3, bottom = Space.s3)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(GmIcons.icon(iconName), null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Text(fb.text, color = c.text, fontWeight = FontWeight.Medium, fontSize = FontSize.md, modifier = Modifier.weight(1f))
        trailing()
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

enum class CalloutKind { Info, Success, Warning }

/** `.callout`: info / success / warning box with an icon. */
@Composable
fun Callout(text: AnnotatedString, modifier: Modifier = Modifier, icon: String = "info", kind: CalloutKind = CalloutKind.Info) {
    val c = gm
    val (bg, edge, tint) = when (kind) {
        CalloutKind.Info -> Triple(c.accentSoft, c.accent, c.accentText)
        CalloutKind.Success -> Triple(c.primarySoft, c.primary, c.primaryText)
        CalloutKind.Warning -> Triple(c.warningSoft, c.warning, c.warningText)
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(bg)
            .drawBehind { drawRect(edge, Offset.Zero, Size(4.dp.toPx(), size.height)) }
            .padding(start = Space.s4 + 4.dp, end = Space.s4, top = Space.s3, bottom = Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Icon(GmIcons.icon(icon), null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Text(text, color = c.text, fontSize = FontSize.md, modifier = Modifier.weight(1f))
    }
}

/** `emptyState({icon|emoji, title, text, action})`. */
@Composable
fun EmptyState(
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    icon: String? = null,
    emoji: String? = null,
    danger: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s9, horizontal = Space.s5),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(if (danger) c.dangerSoft else c.surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (emoji != null) {
                Text(emoji, fontSize = 34.sp)
            } else {
                Icon(GmIcons.icon(icon ?: "info"), null, tint = if (danger) c.dangerText else c.textSubtle, modifier = Modifier.size(36.dp))
            }
        }
        Text(title, color = c.text, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (!text.isNullOrBlank()) Text(text, color = c.textMuted, fontSize = FontSize.md, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (action != null) Box(Modifier.padding(top = Space.s2)) { action() }
    }
}

/** `errorBlock(message)`: learn's page-level error with a way back. */
@Composable
fun ErrorBlock(message: String?, onRetry: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    EmptyState(
        title = t("learn.error.title"),
        text = message?.takeIf { it.isNotBlank() } ?: t("learn.error.text"),
        icon = "alert",
        danger = true,
        action = when {
            onRetry != null -> ({ GmButton(t("learn.error.tryAgain"), onRetry, icon = GmIcons.icon("refresh")) })
            onBack != null -> ({ GmButton(t("learn.error.backToLearn"), onBack) })
            else -> null
        },
    )
}

/** `loadingBlock(text)`: centred spinner with a caption. */
@Composable
fun LoadingBlock(text: String, modifier: Modifier = Modifier) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s10),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        CircularProgressIndicator(color = c.primary, trackColor = c.surface3, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
        Text(text, color = c.textMuted, fontSize = FontSize.md)
    }
}

/** Pulsing placeholder cards (`skeleton('card', n)`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SkeletonGrid(count: Int, minWidth: Dp, height: Dp, modifier: Modifier = Modifier) {
    val c = gm
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cols = gridColumns(maxWidth, minWidth, Space.s4)
        val w = (maxWidth - Space.s4 * (cols - 1)) / cols
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            repeat(count) { Box(Modifier.width(w).height(height).clip(RoundedCornerShape(Radius.lg)).background(c.surface2)) }
        }
    }
}

/** Columns of a CSS `repeat(auto-fill, minmax(min, 1fr))` grid. */
fun gridColumns(width: Dp, min: Dp, gap: Dp): Int = maxOf(1, ((width + gap) / (min + gap)).toInt())

/** `.breadcrumbs`: links separated by chevrons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Breadcrumbs(items: List<Pair<String, (() -> Unit)?>>, modifier: Modifier = Modifier) {
    val c = gm
    FlowRow(modifier.padding(bottom = Space.s2), verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
        items.forEachIndexed { i, (label, onClick) ->
            if (i > 0) Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(14.dp).align(Alignment.CenterVertically))
            Text(
                label,
                fontSize = FontSize.sm,
                color = if (onClick != null) c.textMuted else c.textSubtle,
                fontWeight = if (onClick != null) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .then(if (onClick != null) Modifier.clip(RoundedCornerShape(Radius.xs)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp) else Modifier),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Panel, tabs, selects, icon buttons
// ---------------------------------------------------------------------------------------------

/** `.panel` with an optional `.panel-header` / `.panel-footer`. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    header: (@Composable RowScope.() -> Unit)? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    bodyPadding: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.divider, shape)) {
        if (header != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Space.s4, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
                content = header,
            )
            HorizontalDivider(color = c.divider)
        }
        Column(if (bodyPadding) Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s3) else Modifier.fillMaxWidth(), content = body)
        if (footer != null) {
            HorizontalDivider(color = c.divider)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth().padding(Space.s3),
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
                verticalArrangement = Arrangement.spacedBy(Space.s2),
            ) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2), content = footer) }
        }
    }
}

/** `.panel-header` title: icon in the primary text colour + bold label. */
@Composable
fun RowScope.PanelTitle(text: String, icon: String? = null, emoji: String? = null) {
    val c = gm
    if (icon != null) Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(20.dp))
    if (emoji != null) Text(emoji, fontSize = FontSize.lg)
    Text(text, fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
}

/** `.tabs` / `.tab`: underlined tabs with icons. */
@Composable
fun <T> Tabs(options: List<Triple<T, String, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = gm
    Row(modifier.fillMaxWidth().padding(horizontal = Space.s3)) {
        for ((value, icon, label) in options) {
            val on = value == selected
            Column(
                Modifier
                    .weight(1f)
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = on },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.heightIn(min = 46.dp).padding(horizontal = Space.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(GmIcons.icon(icon), null, tint = if (on) c.text else c.textMuted, modifier = Modifier.size(18.dp))
                    Text(label, fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = if (on) c.text else c.textMuted, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = Space.s3).height(3.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(if (on) c.primary else Color.Transparent))
            }
        }
    }
}

/** `<select class="select">`: a field-looking button with a dropdown of options. */
@Composable
fun <T> SelectBox(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, label: String, modifier: Modifier = Modifier, fill: Boolean = false) {
    val c = gm
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: ""
    Box(modifier) {
        Row(
            Modifier
                .then(if (fill) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(Radius.md))
                .background(c.surface2)
                .border(1.dp, c.border, RoundedCornerShape(Radius.md))
                .clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = "$label: $current" }
                .padding(horizontal = Space.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            Text(current, color = c.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = fill))
            Icon(GmIcons.icon("chevron-down"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(open, { open = false }, containerColor = c.surface2) {
            for ((value, text) in options) {
                DropdownMenuItem(
                    text = { Text(text, color = if (value == selected) c.primaryText else c.text, fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { open = false; onSelect(value) },
                )
            }
        }
    }
}

/** `.toolbar` of icon buttons on a sunken strip. */
@Composable
fun Toolbar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(gm.surfaceSunken).padding(Space.s1),
        horizontalArrangement = Arrangement.spacedBy(Space.s1),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A toolbar icon button (`btn btn-ghost btn-icon`), flexible width. */
@Composable
fun RowScope.ToolButton(icon: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = gm
    Box(
        Modifier
            .weight(1f)
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        contentAlignment = Alignment.Center,
    ) {
        Icon(GmIcons.icon(icon), null, tint = c.textMuted, modifier = Modifier.size(20.dp))
    }
}

/** Small square ghost icon button. */
@Composable
fun IconAction(icon: String, label: String, enabled: Boolean = true, size: ButtonSize = ButtonSize.Small, onClick: () -> Unit) {
    GmButton(null, onClick, kind = ButtonKind.Ghost, size = size, icon = GmIcons.icon(icon), enabled = enabled, contentDescription = label)
}

/** `.chip` filter button. */
@Composable
fun Chip(text: String, active: Boolean, onClick: () -> Unit) {
    val c = gm
    val shape = CircleShape
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(if (active) c.primarySoft else c.surface)
            .border(1.dp, if (active) c.primary.copy(alpha = 0.5f) else c.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (active) c.text else c.textMuted, maxLines = 1)
    }
}

/** Section heading with an emoji and a muted count (`.lrn-section-head`). */
@Composable
fun SectionHead(title: String, modifier: Modifier = Modifier, emoji: String? = null, count: String? = null, sub: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = gm
    Row(modifier.fillMaxWidth().padding(bottom = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        if (emoji != null) Text(emoji, fontSize = 22.sp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
                if (count != null) Text(" $count", fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = c.textSubtle)
            }
            if (sub != null) Text(sub, fontSize = FontSize.sm, color = c.textMuted)
        }
        trailing()
    }
}

/** `.lrn-complete`: round badge, big title, text, actions. */
@Composable
fun CompleteCard(
    icon: String,
    badge: Color,
    badgeEdge: Color?,
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    extra: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(320)) }
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s5, horizontal = Space.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(
            Modifier
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .size(84.dp)
                .drawBehind { if (badgeEdge != null) drawCircle(badgeEdge, size.minDimension / 2, center + Offset(0f, 6.dp.toPx())) }
                .clip(CircleShape)
                .background(badge),
            contentAlignment = Alignment.Center,
        ) { Icon(GmIcons.icon(icon), null, tint = Color.White, modifier = Modifier.size(44.dp)) }
        Text(title, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = Space.s2).semantics { heading(); liveRegion = LiveRegionMode.Polite })
        if (!text.isNullOrBlank()) Text(text, color = c.textMuted, textAlign = TextAlign.Center, fontSize = FontSize.md, modifier = Modifier.widthIn(max = 360.dp))
        extra()
        Column(Modifier.fillMaxWidth().padding(top = Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2), content = actions)
    }
}

// ---------------------------------------------------------------------------------------------
// Mini board
// ---------------------------------------------------------------------------------------------

/** Piece bitmaps at [px] for static thumbnails (loaded off the main thread, cached by PieceArt). */
@Composable
fun rememberPieceImages(px: Int): Map<String, ImageBitmap> {
    val art = LocalPieceArt.current
    val set = LocalBoardPrefs.current.pieceSet
    val images by produceState<Map<String, ImageBitmap>>(emptyMap(), art, set, px) {
        if (art == null) return@produceState
        value = withContext(Dispatchers.Default) { runCatching { art.load(set, px) }.getOrDefault(emptyMap()) }
    }
    return images
}

/** `miniBoardSvg(fen, orientation)`: a static thumbnail of a position. */
@Composable
fun MiniBoard(fen: String, orientation: Side, images: Map<String, ImageBitmap>, modifier: Modifier = Modifier) {
    val theme = LocalBoardPrefs.current.theme
    val placement = remember(fen) { parsePlacement(fen) }
    val desc = t("learn.boardAria")
    Canvas(modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radius.sm)).semantics { contentDescription = desc }) {
        val sq = size.width / 8f
        drawRect(theme.light)
        for (s in 0 until 64) {
            val f = Sq.file(s)
            val r = Sq.rank(s)
            val x = if (orientation == Side.White) f else 7 - f
            val y = if (orientation == Side.White) 7 - r else r
            if (!Sq.isLight(s)) drawRect(theme.dark, Offset(x * sq, y * sq), Size(sq, sq))
            val p = placement[s] ?: continue
            val img = images[p.code] ?: continue
            drawImage(img, dstOffset = IntOffset((x * sq).roundToInt(), (y * sq).roundToInt()), dstSize = androidx.compose.ui.unit.IntSize(sq.roundToInt(), sq.roundToInt()))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Board effects: shake, flash, confetti
// ---------------------------------------------------------------------------------------------

/** The web's `flashClass(el, 'shake' | 'flash-good' | 'flash-bad')` and `confetti(...)`. */
@Stable
class BoardFx {
    var shakeSeq by mutableIntStateOf(0)
        private set
    var flash by mutableStateOf<Pair<Color, Int>?>(null)
        private set
    var confettiSeq by mutableIntStateOf(0)
        private set
    var confettiCount by mutableIntStateOf(36)
        private set
    private var flashSeq = 0

    fun shake() { shakeSeq++ }
    fun flash(color: Color) { flash = color to ++flashSeq }
    fun confetti(count: Int = 36) { confettiCount = count; confettiSeq++ }
}

/** Wraps the board: shakes, flashes and throws confetti when [fx] says so. */
@Composable
fun FxBox(fx: BoardFx, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduced = LocalBoardPrefs.current.animationMs == 0
    val shake = remember { Animatable(0f) }
    LaunchedEffect(fx.shakeSeq) {
        if (fx.shakeSeq == 0 || reduced) return@LaunchedEffect
        for (x in listOf(-6f, 6f, -4f, 4f, -2f, 0f)) shake.animateTo(x, tween(60))
    }
    val flashAlpha = remember { Animatable(0f) }
    val flash = fx.flash
    LaunchedEffect(flash?.second) {
        if (flash == null) return@LaunchedEffect
        flashAlpha.snapTo(0.55f)
        flashAlpha.animateTo(0f, tween(650))
    }
    val density = LocalDensity.current
    Box(modifier.graphicsLayer { translationX = with(density) { shake.value.dp.toPx() } }) {
        content()
        if (flash != null && flashAlpha.value > 0f) {
            Box(Modifier.matchParentSize().drawBehind { drawRect(flash.first.copy(alpha = flashAlpha.value * flash.first.alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx())) })
        }
        if (!reduced) Confetti(fx.confettiSeq, fx.confettiCount, Modifier.matchParentSize())
    }
}

private class Particle(val dx: Float, val dy: Float, val rot: Float, val delay: Float, val w: Float, val color: Color)

/** A radial burst of confetti that falls away (web `.gm-confetti-burst`, 1.3 s). */
@Composable
fun Confetti(seq: Int, count: Int, modifier: Modifier = Modifier) {
    if (seq == 0) return
    val c = gm
    val colors = remember(c) { listOf(c.primary, c.gold, c.accent, c.cls.brilliant, c.cls.mistake, c.primaryText) }
    val particles = remember(seq, count) {
        val r = Random(seq * 7919L)
        List(count) { i ->
            val angle = r.nextFloat() * 2f * PI.toFloat()
            val dist = 90f + r.nextFloat() * 180f
            Particle(cos(angle) * dist, sin(angle) * dist - 60f, r.nextFloat() * 720f - 360f, r.nextFloat() * 0.08f, 6f + r.nextFloat() * 5f, colors[i % colors.size])
        }
    }
    val progress = remember(seq) { Animatable(0f) }
    LaunchedEffect(seq) { progress.animateTo(1f, tween(1300, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    Canvas(modifier) {
        val p = progress.value
        val origin = Offset(size.width / 2f, size.height * 0.45f)
        val dp = density
        for (pt in particles) {
            val t = ((p - pt.delay) / (1f - pt.delay)).coerceIn(0f, 1f)
            if (t <= 0f) continue
            val ease = 1f - (1f - t) * (1f - t)
            val x = origin.x + pt.dx * dp * ease
            val y = origin.y + pt.dy * dp * ease + 140f * dp * t * t
            val alpha = if (t > 0.7f) (1f - t) / 0.3f else 1f
            rotate(pt.rot * t, Offset(x, y)) {
                drawRoundRect(pt.color.copy(alpha = alpha), Offset(x - pt.w * dp / 2, y - pt.w * dp * 0.3f), Size(pt.w * dp, pt.w * dp * 0.6f), CornerRadius(1.5f * dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Game layout: board + side panel (tablet) or board over panel (phone)
// ---------------------------------------------------------------------------------------------

/**
 * The web's `.game-layout no-eval`: on wide windows the board column (with [above] / [below]
 * rows) sits next to a scrolling [panel] of [panelWidth]; on phones the board is full width and
 * the panel follows below, the whole page scrolling. [chrome] is the height of the rows around
 * the board on wide windows.
 */
@Composable
fun BoardLayout(
    modifier: Modifier = Modifier,
    chrome: Dp = 100.dp,
    panelWidth: Dp = 400.dp,
    top: (@Composable ColumnScope.() -> Unit)? = null,
    above: @Composable ColumnScope.() -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
    board: @Composable (Modifier) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
) {
    val wide = isWideWindow()
    BoxWithConstraints(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        if (wide) {
            val pad = pagePad(maxWidth)
            val gap = Space.s6
            val pw = panelWidth.coerceAtMost(maxWidth * 0.45f).coerceAtLeast(300.dp)
            val boardSize = minOf(maxWidth - pad * 2 - gap - pw, maxHeight - pad * 2 - chrome).coerceAtLeast(240.dp)
            val panelW = (maxWidth - pad * 2 - gap - boardSize).coerceAtMost(560.dp)
            Row(Modifier.fillMaxSize().padding(pad), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                Column(Modifier.width(boardSize), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    above()
                    board(Modifier.size(boardSize))
                    below()
                }
                Column(
                    Modifier.width(panelW).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Space.s3),
                ) {
                    top?.invoke(this)
                    panel()
                }
            }
        } else {
            val pad = Space.s3
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Space.s6)) {
                if (top != null) Column(Modifier.fillMaxWidth().padding(start = Space.s4, end = Space.s4, top = Space.s3)) { top() }
                Column(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) { above() }
                board(Modifier.fillMaxWidth())
                Column(Modifier.fillMaxWidth().padding(horizontal = pad), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Spacer(Modifier.height(0.dp))
                    below()
                    panel()
                }
            }
        }
    }
}

/** Launch a fire-and-forget sound + coroutine helper. */
internal fun kotlinx.coroutines.CoroutineScope.later(ms: Long, block: suspend () -> Unit) = launch {
    kotlinx.coroutines.delay(ms)
    block()
}

/** Shared JSON for local-store records. */
internal val StoreJson = GmJson
