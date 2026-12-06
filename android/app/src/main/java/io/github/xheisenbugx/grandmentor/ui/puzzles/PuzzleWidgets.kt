package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.GmColors
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlin.math.min

// ----- Colours the foundation theme doesn't name (web --success*, --info*) ----------------------

val GmColors.success: Color get() = primary
val GmColors.successSoft: Color get() = if (isDark) Color(0x2681B64C) else Color(0x2E81B64C)
val GmColors.successText: Color get() = primaryText
val GmColors.info: Color get() = accent
val GmColors.infoSoft: Color get() = Color(0x295C8BB0)
val GmColors.infoText: Color get() = accentText
/** `.badge-info` text. */
val GmColors.infoBadge: Color get() = if (isDark) Color(0xFF8AB6D9) else Color(0xFF3D6D93)
/** `.badge-warning` text. */
val GmColors.warningBadge: Color get() = if (isDark) warningText else Color(0xFF9A7400)

// ----- Small pieces --------------------------------------------------------------------------

/** `.stat-label`: xs, semibold, uppercase, subtle. */
@Composable
fun StatLabel(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(
        text.uppercase(),
        modifier = modifier,
        fontSize = FontSize.xs,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.72.sp,
        color = gm.textSubtle,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** `.dot-sep`. */
@Composable
fun DotSep() {
    Text("·", color = gm.textSubtle, fontSize = FontSize.sm, modifier = Modifier.padding(horizontal = 6.dp))
}

/** A web icon in a tinted square / circle (`.pz-mode-icon`, `.pz-status-icon`). */
@Composable
fun IconTile(name: String, bg: Color, fg: Color, size: Dp = 52.dp, iconSize: Dp = 28.dp, shape: RoundedCornerShape = RoundedCornerShape(Radius.lg)) {
    Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Icon(GmIcons.icon(name), null, tint = fg, modifier = Modifier.size(iconSize))
    }
}

/** `.progress`: a rounded track with a primary bar. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, color: Color = gm.primary) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction.coerceIn(0f, 1f), tween(400)) }
    val track = gm.surface3
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (anim.value > 0f) drawRoundRect(color, size = Size(size.width * anim.value, size.height), cornerRadius = r)
    }
}

/** Spinner + label (web `loadingBlock`). */
@Composable
fun LoadingBlock(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s9).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        CircularProgressIndicator(color = gm.primary, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
        Text(text, color = gm.textMuted, fontSize = FontSize.md)
    }
}

/** Web `emptyState({icon, title, text, action})`. */
@Composable
fun EmptyState(icon: String, title: String, text: String?, modifier: Modifier = Modifier, danger: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s9),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        IconTile(icon, if (danger) c.dangerSoft else c.surface2, if (danger) c.dangerText else c.textSubtle, 72.dp, 36.dp, RoundedCornerShape(Radius.xl))
        Text(title, color = c.text, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!text.isNullOrBlank()) Text(text, color = c.textMuted, fontSize = FontSize.md, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (action != null) Box(Modifier.padding(top = Space.s2)) { action() }
    }
}

/** A `.badge`, with the web's colour variants. */
@Composable
fun Badge(text: String, bg: Color = gm.surface3, fg: Color = gm.textMuted) {
    Box(Modifier.height(22.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

/** A button that opens a web route. */
@Composable
fun LinkButton(text: String, href: String, kind: ButtonKind = ButtonKind.Ghost, size: ButtonSize = ButtonSize.Medium, icon: String? = null, block: Boolean = false) {
    val nav = LocalNavigator.current
    GmButton(text, { nav.go(href) }, kind = kind, size = size, icon = icon?.let { GmIcons.icon(it) }, block = block)
}

/** `.card` (optionally a `.card-link` with an extra background tint drawn over the surface). */
@Composable
fun PzCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(Space.s5),
    tint: Brush? = null,
    border: Color? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(if (c.isDark) 2.dp else 1.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape)
            .background(c.surface)
            .then(if (tint != null) Modifier.background(tint) else Modifier)
            .border(BorderStroke(1.dp, border ?: c.divider), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Breadcrumbs + icon tile + title + subtitle (web `pageHeader` with `breadcrumbs`). */
@Composable
fun PzPageHeader(title: String, subtitle: String?, icon: String, crumbs: List<Pair<String, String?>> = emptyList()) {
    val c = gm
    val nav = LocalNavigator.current
    Column(Modifier.fillMaxWidth().padding(bottom = Space.s6)) {
        if (crumbs.isNotEmpty()) {
            Row(Modifier.padding(bottom = Space.s2).semantics { contentDescription = "" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
                crumbs.forEachIndexed { i, (label, href) ->
                    if (i > 0) Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(14.dp))
                    if (href != null) {
                        Text(label, fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.clip(RoundedCornerShape(Radius.xs)).clickable(role = Role.Button) { nav.go(href) }.padding(vertical = 4.dp))
                    } else {
                        Text(label, fontSize = FontSize.sm, color = c.textSubtle)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, c.primarySoft, c.primaryText, 48.dp, 26.dp)
            Spacer(Modifier.width(Space.s4))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, letterSpacing = (-0.65).sp, color = c.text, modifier = Modifier.semantics { heading() })
                if (subtitle != null) Text(subtitle, fontSize = FontSize.md, color = c.textMuted, modifier = Modifier.padding(top = Space.s1))
            }
        }
    }
}

/** `.section-title` + optional muted paragraph. */
@Composable
fun PzSectionTitle(text: String, top: Dp = Space.s7) {
    Text(
        text,
        fontSize = FontSize.xl,
        fontWeight = FontWeight.Bold,
        color = gm.text,
        modifier = Modifier.padding(top = top, bottom = Space.s4).semantics { heading() },
    )
}

/** Equal-height columns of cards (web `.grid-3` and friends). */
@Composable
fun <T> CardGrid(items: List<T>, columns: Int, gap: Dp = Space.s4, item: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(columns.coerceAtLeast(1))) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (x in row) item(x, Modifier.weight(1f).fillMaxHeight())
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** `.grid-3` columns for a width: 3 on desktop, 2 on mid widths, 1 on phones. */
fun grid3Columns(width: Dp): Int = when {
    width >= 760.dp -> 3
    width >= 520.dp -> 2
    else -> 1
}

/** A flex-wrap row of actions; [grow] items take twice the space (web `.pz-actions`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionRow(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
        content = content,
    )
}

/** A wrapping row of inline items (web `.row-sm` with `flex-wrap`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrapRow(modifier: Modifier = Modifier, gap: Dp = Space.s2, center: Boolean = false, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(modifier, horizontalArrangement = if (center) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically, content = content)
}

// ----- Calendar tile -------------------------------------------------------------------------

/** `.pz-cal`: month band, big day, weekday; a check badge when today's puzzle is done. */
@Composable
fun CalendarTile(millis: Long, done: Boolean) {
    val c = gm
    val i18n = i18n()
    val full = formatFullDate(i18n, millis)
    val day = java.util.Calendar.getInstance().apply { timeInMillis = millis }.get(java.util.Calendar.DAY_OF_MONTH)
    Box(Modifier.width(72.dp).clearAndSetSemantics { contentDescription = full }) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(1.dp, RoundedCornerShape(Radius.md))
                .clip(RoundedCornerShape(Radius.md))
                .background(c.surface2)
                .border(1.dp, c.border, RoundedCornerShape(Radius.md)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                formatDate(i18n, millis, "MMM", stripDot = true).uppercase(),
                modifier = Modifier.fillMaxWidth().background(c.dangerFill).padding(vertical = 3.dp),
                color = Color.White,
                fontSize = FontSize.xs,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.96.sp,
                textAlign = TextAlign.Center,
            )
            Text("$day", color = c.text, fontSize = FontSize.x3l, fontWeight = FontWeight.Black, lineHeight = 38.sp, modifier = Modifier.padding(top = 4.dp))
            Text(
                formatDate(i18n, millis, "EEE", stripDot = true).uppercase(),
                color = c.textSubtle,
                fontSize = FontSize.xs,
                letterSpacing = 0.72.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (done) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(4.dp, 4.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(c.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(c.primaryFill),
                contentAlignment = Alignment.Center,
            ) { Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(15.dp)) }
        }
    }
}

// ----- Solver chrome -------------------------------------------------------------------------

/** Turn-bar / status colours (web `state-*`, `pz-status-*`). */
enum class Tone { Neutral, Good, Bad, Info }

/** `.pz-turnbar`: the banner above the board. */
@Composable
fun TurnBar(tone: Tone, compact: Boolean, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = gm
    val (bg, border, fg) = when (tone) {
        Tone.Good -> Triple(c.successSoft, c.success, c.successText)
        Tone.Bad -> Triple(c.dangerSoft, c.danger, c.dangerText)
        Tone.Info -> Triple(c.infoSoft, c.info, c.infoText)
        Tone.Neutral -> Triple(c.surface, c.divider, c.text)
    }
    val bgA by animateColorAsState(bg, tween(200), label = "tb")
    val brA by animateColorAsState(border, tween(200), label = "tbb")
    val fgA by animateColorAsState(fg, tween(200), label = "tbf")
    Row(
        modifier
            .fillMaxWidth()
            .height(if (compact) 40.dp else 44.dp)
            .clip(RoundedCornerShape(Radius.md))
            .background(bgA)
            .border(1.dp, brA, RoundedCornerShape(Radius.md))
            .padding(horizontal = Space.s4)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides fgA,
            androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) FontSize.md else FontSize.lg,
                color = fgA,
            ),
        ) { content() }
    }
}

/** Contents of a turn bar: a spinner, an icon or the side square, then the text. */
@Composable
fun TurnBarContent(text: String, icon: String? = null, side: Side? = null, spinner: Boolean = false) {
    val c = gm
    when {
        spinner -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.primary)
        side != null -> Box(
            Modifier
                .size(20.dp)
                .shadow(1.dp, RoundedCornerShape(Radius.xs))
                .clip(RoundedCornerShape(Radius.xs))
                .background(if (side == Side.White) BoardColors.evalWhite else BoardColors.evalBlack)
                .border(2.dp, c.borderStrong, RoundedCornerShape(Radius.xs)),
        )
        icon != null -> Icon(GmIcons.icon(icon), null, modifier = Modifier.size(20.dp))
    }
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** `.pz-status`: icon circle + head + sub; announced when it changes (web `aria-live`). */
@Composable
fun StatusCard(tone: Tone, icon: String, head: String, sub: String, gold: Boolean = false) {
    val c = gm
    val (bg, border) = when (tone) {
        Tone.Good -> c.successSoft to c.success
        Tone.Bad -> c.dangerSoft to c.danger
        else -> c.surface2 to c.divider
    }
    val (iconBg, iconFg) = when {
        gold -> c.gold to c.textInverse
        tone == Tone.Good -> c.success to c.textInverse
        tone == Tone.Bad -> c.dangerFill to Color.White
        else -> c.surface3 to c.textMuted
    }
    val bgA by animateColorAsState(bg, tween(200), label = "st")
    val brA by animateColorAsState(border, tween(200), label = "stb")
    AnnounceOnChange("$head. $sub")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(bgA)
            .border(1.dp, brA, RoundedCornerShape(Radius.lg))
            .padding(horizontal = Space.s4, vertical = Space.s3)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        IconTile(icon, iconBg, iconFg, 40.dp, 22.dp, CircleShape)
        Column(Modifier.weight(1f)) {
            Text(head, color = c.text, fontWeight = FontWeight.Bold, fontSize = FontSize.lg, lineHeight = 21.sp)
            Text(sub, color = c.textMuted, fontSize = FontSize.sm, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** `.panel`: header (icon, title, trailing), body, footer. */
@Composable
fun SidePanel(
    icon: String,
    title: String,
    modifier: Modifier = Modifier,
    scrollBody: Boolean,
    trailing: @Composable RowScope.() -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(1.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.divider, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = Space.s4, vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(20.dp))
            Text(title, fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.md, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
            trailing()
        }
        HorizontalDivider(color = c.divider, thickness = 1.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (scrollBody) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = Space.s4, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
            content = body,
        )
        if (footer != null) {
            HorizontalDivider(color = c.divider, thickness = 1.dp)
            Box(Modifier.fillMaxWidth().padding(Space.s3)) { footer() }
        }
    }
}

/** The web's `.game-layout no-eval pz-layout`, plus the stacked phone layout. */
class GameLayoutInfo(val wide: Boolean, val boardSize: Dp, val panelHeight: Dp?)

/**
 * Board column (turn bar, board, toolbar) and side panel. Wide screens put the panel beside the
 * board (board sized to the height); narrow ones stack it under a full-width board and scroll.
 * [onKey] gets hardware-keyboard shortcuts (`f`, `h`, `r`, `n`, `→`).
 */
@Composable
fun PuzzleGameLayout(
    turnBar: @Composable (compact: Boolean) -> Unit,
    board: @Composable (Modifier) -> Unit,
    toolbar: @Composable () -> Unit,
    onKey: ((Char) -> Boolean)? = null,
    panel: @Composable (Modifier, GameLayoutInfo) -> Unit,
) {
    val focus = remember { FocusRequester() }
    FixedPage(
        Modifier
            .then(
                if (onKey != null) {
                    Modifier
                        .focusRequester(focus)
                        .onKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown || e.isCtrlPressed || e.isMetaPressed || e.isAltPressed) return@onKeyEvent false
                            val ch = when (e.key) {
                                Key.F -> 'f'
                                Key.H -> 'h'
                                Key.R -> 'r'
                                Key.N, Key.DirectionRight -> 'n'
                                else -> return@onKeyEvent false
                            }
                            onKey(ch)
                        }
                        .focusable()
                } else {
                    Modifier
                },
            ),
    ) {
        if (onKey != null) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            val wide = w >= 600.dp && w > h * 1.15f
            if (wide) {
                val panelW = if (w >= 1000.dp) 380.dp else 320.dp
                val board = min((h - 124.dp - Space.s4 * 2).value, (w - panelW - Space.s6 - Space.s6 * 2).value).coerceAtLeast(260f).dp
                val panelH = maxOf(board + 44.dp * 2 + Space.s2 * 2, 420.dp)
                val info = GameLayoutInfo(true, board, panelH)
                Row(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s6, vertical = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.width(board), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        turnBar(false)
                        board(Modifier.size(board))
                        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.CenterStart) { toolbar() }
                    }
                    panel(Modifier.width(panelW).height(panelH), info)
                }
            } else {
                val side = w - Space.s3 * 2
                val board = if (h >= w * (4f / 3f)) side else min(side.value, (h - 124.dp).value).coerceAtLeast(260f).dp.coerceAtMost(side)
                val info = GameLayoutInfo(false, board, null)
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s3, vertical = Space.s2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.s2),
                ) {
                    Box(Modifier.width(board)) { turnBar(true) }
                    board(Modifier.size(board))
                    Box(Modifier.width(board).height(44.dp), contentAlignment = Alignment.CenterStart) { toolbar() }
                    panel(Modifier.width(board).padding(top = Space.s1, bottom = Space.s4), info)
                }
            }
        }
    }
}

/** The puzzle board: the runner's position, marks and moves, with the web's wrong-move shake. */
@Composable
fun RunnerBoard(runner: PuzzleRunner, shake: Int, modifier: Modifier = Modifier) {
    val reduced = reducedMotion()
    val x = remember { Animatable(0f) }
    LaunchedEffect(shake) {
        if (shake == 0 || reduced) return@LaunchedEffect
        x.snapTo(0f)
        x.animateTo(0f, keyframes {
            durationMillis = 360
            -5f at 72
            5f at 144
            -5f at 216
            5f at 288
        })
    }
    val density = LocalDensity.current
    Box(
        modifier
            .graphicsLayer { translationX = x.value * density.density }
            .shadow(6.dp, RoundedCornerShape(Radius.xs))
            .clip(RoundedCornerShape(Radius.xs)),
    ) {
        ChessBoard(
            fen = runner.fen,
            modifier = Modifier.fillMaxSize(),
            orientation = runner.orientation,
            legalMoves = runner.legal,
            onMove = { runner.handleMove(it) },
            lastMove = runner.lastMove,
            inCheck = runner.inCheck,
            arrows = runner.arrows,
            highlights = runner.highlights,
            badges = runner.badges,
            animate = runner.animate,
            sounds = runner.boardSounds,
        )
    }
}

/** The ghost "flip board" icon button of the toolbar. */
@Composable
fun FlipButton(onClick: () -> Unit) {
    GmButton(null, onClick, kind = ButtonKind.Ghost, icon = GmIcons.icon("flip"), contentDescription = t("puzzles.solver.flipBoard"))
}

/** Small "All modes" ghost link in a panel header. */
@Composable
fun AllModesLink() {
    LinkButton(t("puzzles.solver.allModes"), "#/puzzles", ButtonKind.Ghost, ButtonSize.Small, "grid")
}

/** A ticking stopwatch label (`0:00`) with the timer icon. */
@Composable
fun StopwatchText(sw: Stopwatch, withIcon: Boolean = true, fontSize: TextUnit = FontSize.sm, color: Color = gm.textSubtle) {
    @Suppress("UNUSED_VARIABLE") val tick = sw.tick
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (withIcon) Icon(GmIcons.icon("timer"), null, tint = color, modifier = Modifier.size(16.dp))
        Text(io.github.xheisenbugx.grandmentor.ui.game.formatClock(sw.ms, tenths = false), color = color, fontSize = fontSize, fontWeight = FontWeight.SemiBold)
    }
}

// ----- Confetti ------------------------------------------------------------------------------

private val CONFETTI = listOf(0xFF81B64C, 0xFFE8B530, 0xFF5C8BB0, 0xFF5C8BB0, 0xFF26C2A3).map { Color(it) }

/** Confetti falling over a result card (web `confettiRain`); nothing with reduced motion. */
@Composable
fun ConfettiRain(modifier: Modifier = Modifier, count: Int = 36) {
    if (reducedMotion()) return
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(3200, easing = LinearEasing)) }
    val colors = CONFETTI
    Canvas(modifier.fillMaxSize()) {
        val t = progress.value * 3200f
        if (t >= 3200f) return@Canvas
        val fall = 560.dp.toPx()
        val w = 8.dp.toPx()
        val hgt = 14.dp.toPx()
        for (i in 0 until count) {
            val d = (i % 9) * 70f
            val k = ((t - d) / 2600f).coerceIn(0f, 1f)
            if (t < d) continue
            val e = 1f - (1f - k) * (1f - k) * (1f - k)
            val x = size.width * (((i * 37) % 100) / 100f)
            val y = -hgt + fall * e
            val r0 = ((i * 53) % 360).toFloat()
            val rot = r0 + 540f * e
            val alpha = 1f - e
            val col = colors[i % colors.size]
            rotateRect(col.copy(alpha = alpha), Offset(x, y), Size(w, hgt), rot)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.rotateRect(color: Color, topLeft: Offset, size: Size, deg: Float) {
    val center = topLeft + Offset(size.width / 2, size.height / 2)
    rotate(deg, center) {
        drawRoundRect(color, topLeft, size, CornerRadius(2.dp.toPx()))
    }
}

/** A gentle pulse (web `@keyframes pulse`) for the low rush clock. */
@Composable
fun pulseAlpha(on: Boolean): Float {
    if (!on) return 1f
    val tr = rememberInfiniteTransition(label = "pulse")
    val a by tr.animateFloat(1f, 0.5f, infiniteRepeatable(tween(500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pa")
    return a
}

/** Pop-in scale for a freshly shown element (web `.pop-in`). */
@Composable
fun popIn(key: Any?): Float {
    val s = remember(key) { Animatable(0.6f) }
    LaunchedEffect(key) { s.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
    return s.value
}

/** `.card-feature`: a soft green glow from the top-right corner. */
fun featureBrush(): Brush = object : androidx.compose.ui.graphics.ShaderBrush() {
    override fun createShader(size: Size): androidx.compose.ui.graphics.Shader =
        androidx.compose.ui.graphics.RadialGradientShader(
            center = Offset(size.width, 0f),
            radius = maxOf(size.width * 1.2f, size.height * 1.4f, 1f),
            colors = listOf(Color(0x3881B64C), Color.Transparent),
            colorStops = listOf(0f, 0.55f),
        )
}

/** `linear-gradient(100deg, <color>, transparent 55%)` under a banner card. */
fun sideBrush(color: Color): Brush = Brush.horizontalGradient(0f to color, 0.55f to Color.Transparent)
