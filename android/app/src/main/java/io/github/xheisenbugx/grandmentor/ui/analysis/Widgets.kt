package io.github.xheisenbugx.grandmentor.ui.analysis

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.ui.board.Classification
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.game.formatScore
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Small building blocks shared by the analysis, review, editor and library screens (web
// app.css / analysis.css classes of the same names).

// ---- Markdown-lite ------------------------------------------------------------------------

private val MD_INLINE = Regex("""\*\*(.+?)\*\*|(?<![*\w])\*(?!\s)(.+?)\*(?!\*)|`([^`]+)`""")

/** The web's `mdLite`: **bold**, *italic*, `code`, line breaks and blank-line paragraphs. */
fun mdLite(text: String, codeBg: Color = Color(0x22888888)): AnnotatedString = buildAnnotatedString {
    val paras = text.trim().split(Regex("\n{2,}"))
    paras.forEachIndexed { pi, para ->
        if (pi > 0) append("\n\n")
        var last = 0
        for (m in MD_INLINE.findAll(para)) {
            append(para.substring(last, m.range.first))
            when {
                m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
                m.groups[2] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[2]) }
                else -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(m.groupValues[3]) }
            }
            last = m.range.last + 1
        }
        append(para.substring(last))
    }
}

@Composable
fun MdText(text: String, modifier: Modifier = Modifier, color: Color = gm.text, fontSize: TextUnit = FontSize.sm) {
    val s = remember(text) { mdLite(text) }
    Text(s, modifier, color = color, fontSize = fontSize, lineHeight = fontSize * 1.5f)
}

// ---- Badges, chips, avatars ---------------------------------------------------------------

/** `.cls-badge`: the classification symbol on its colour. */
@Composable
fun ClsBadge(cls: String?, modifier: Modifier = Modifier, large: Boolean = false) {
    val meta = Classification.of(cls) ?: return
    val c = gm
    val size = if (large) 28.dp else 20.dp
    val label = t("ui.cls.${meta.key}.label")
    Box(
        modifier
            .defaultMinSize(minWidth = size, minHeight = size)
            .height(size)
            .clip(CircleShape)
            .background(meta.color(c.isDark))
            .padding(horizontal = 4.dp)
            .semantics { contentDescription = label; role = Role.Image },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            meta.symbol,
            fontSize = if (large) 14.sp else 11.sp,
            fontWeight = FontWeight.Black,
            color = if (c.isDark) Color(0xFF111417) else Color.White,
            maxLines = 1,
        )
    }
}

/** The coach's round avatar (🎓 on the soft primary). */
@Composable
fun CoachAvatar(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).clip(CircleShape).background(gm.primarySoft), contentAlignment = Alignment.Center) {
        Text("🎓", fontSize = (size.value * 0.55f).sp)
    }
}

/** `.bubble.bubble-mentor`: [accent] draws the 3dp inset bar on the left. */
@Composable
fun Bubble(
    modifier: Modifier = Modifier,
    bg: Color = gm.surface2,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = Radius.lg)
    Column(
        modifier
            .clip(shape)
            .background(bg)
            .drawBehind { if (accent != null) drawRect(accent, Offset.Zero, Size(3.dp.toPx(), size.height)) }
            .padding(horizontal = Space.s4, vertical = Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
        content = content,
    )
}

/** `.chip` (a pill button); [active] is the pressed state. */
@Composable
fun Chip(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val c = gm
    Row(
        modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (active) c.primarySoft else c.surface2)
            .border(1.dp, if (active) c.primary.copy(alpha = .5f) else c.border, CircleShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(if (contentDescription != null) Modifier.semantics(mergeDescendants = true) { this.contentDescription = contentDescription; selected = active } else Modifier)
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** `.badge`: a small rounded label. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier, bg: Color = gm.surface3, fg: Color = gm.textMuted, icon: ImageVector? = null) {
    Row(
        modifier.height(22.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

fun isNegScore(s: Score?): Boolean = if (s?.mate != null) s.mate < 0 else (s?.cp ?: 0) < 0

/** `.engine-score`: the score on the eval bar's white or black. */
@Composable
fun ScoreChip(score: Score?, modifier: Modifier = Modifier, text: String? = null, minWidth: Dp = 52.dp, fontSize: TextUnit = FontSize.sm) {
    val neg = isNegScore(score)
    Box(
        modifier
            .widthIn(min = minWidth)
            .clip(RoundedCornerShape(Radius.xs))
            .background(if (neg) BoardColors.evalBlack else BoardColors.evalWhite)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text ?: formatScore(score),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = if (neg) Color(0xFFF4F4F2) else Color(0xFF3A3936),
            maxLines = 1,
        )
    }
}

/** Indeterminate spinner (`.spinner`). */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 14.dp) {
    CircularProgressIndicator(modifier.size(size), color = gm.primary, strokeWidth = if (size < 20.dp) 2.dp else 3.dp, trackColor = gm.surface3)
}

/** Three bouncing dots (mentor "typing"). */
@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "typing")
    val c = gm.textSubtle
    Row(modifier.padding(horizontal = 4.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 0..2) {
            val a by tr.animateFloat(0.3f, 1f, infiniteRepeatable(tween(600, delayMillis = i * 150), RepeatMode.Reverse), label = "dot$i")
            Box(Modifier.size(7.dp).clip(CircleShape).background(c.copy(alpha = a)))
        }
    }
}

// ---- Panel chrome -------------------------------------------------------------------------

/** `.panel`: surface card with a hairline border and 14dp corners (no padding). */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(modifier.clip(shape).background(c.surface).border(1.dp, c.divider, shape), content = content)
}

/** `.tabs`: icon + label tabs with the primary underline on the selected one. */
@Composable
fun PanelTabs(tabs: List<Triple<String, String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = gm
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(c.border, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(horizontal = Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s1),
    ) {
        for ((key, icon, label) in tabs) {
            val on = key == selected
            val primary = c.primary
            Row(
                Modifier
                    .clickable(role = Role.Tab) { onSelect(key) }
                    .semantics { this.selected = on }
                    .drawBehind { if (on) drawRect(primary, Offset(12.dp.toPx(), size.height - 3.dp.toPx()), Size(size.width - 24.dp.toPx(), 3.dp.toPx())) }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = Space.s4, vertical = Space.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                Icon(GmIcons.icon(icon), null, tint = if (on) c.text else c.textMuted, modifier = Modifier.size(16.dp))
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = if (on) c.text else c.textMuted, maxLines = 1)
            }
        }
    }
}

/** `.toolbar`: a sunken row of equal-width ghost icon buttons. */
@Composable
fun NavToolbar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(gm.surfaceSunken)
            .padding(Space.s1),
        horizontalArrangement = Arrangement.spacedBy(Space.s1),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun RowScope.ToolButton(icon: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    GmButton(null, onClick, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon(icon), enabled = enabled, contentDescription = label)
}

/** `.empty-state`: icon tile (or emoji), title, text and an optional action. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: String? = "info",
    emoji: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val c = gm
    Column(modifier.fillMaxWidth().padding(vertical = Space.s8, horizontal = Space.s4), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(c.surface2), contentAlignment = Alignment.Center) {
            if (emoji != null) Text(emoji, fontSize = 34.sp) else Icon(GmIcons.icon(icon ?: "info"), null, tint = c.textSubtle, modifier = Modifier.size(36.dp))
        }
        Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() }, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (!text.isNullOrBlank()) Text(text, fontSize = FontSize.md, color = c.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (action != null) { Spacer(Modifier.height(Space.s1)); action() }
    }
}

enum class CalloutKind { Info, Success, Warning, Danger }

/** `.callout`: tinted box with a 4dp left border. */
@Composable
fun Callout(kind: CalloutKind, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val (bg, line) = when (kind) {
        CalloutKind.Info -> c.accentSoft to c.accent
        CalloutKind.Success -> c.primarySoft to c.primary
        CalloutKind.Warning -> c.warningSoft to c.warning
        CalloutKind.Danger -> c.dangerSoft to c.danger
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(bg)
            .drawBehind { drawRect(line, Offset.Zero, Size(4.dp.toPx(), size.height)) }
            .padding(start = Space.s4 + 4.dp, end = Space.s4, top = Space.s3, bottom = Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s1),
        content = content,
    )
}

/** The web's `modal({title, body, actions})`: a card dialog with a scrolling body. */
@Composable
fun GmDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    wide: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(
            Modifier
                .systemBarsPadding()
                .imePadding()
                .padding(Space.s4)
                .widthIn(max = if (wide) 680.dp else 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.xl))
                .background(c.surface)
                .border(1.dp, c.divider, RoundedCornerShape(Radius.xl)),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s2, top = Space.s3, bottom = Space.s1), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
                GmButton(null, onDismiss, kind = ButtonKind.Ghost, icon = GmIcons.icon("close"), contentDescription = t("common.close"))
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Space.s5, vertical = Space.s2),
                verticalArrangement = Arrangement.spacedBy(Space.s4),
                content = content,
            )
            Row(
                Modifier.fillMaxWidth().padding(Space.s4),
                horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** `.label` above a form field. */
@Composable
fun FieldLabel(text: String) {
    Text(text, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = gm.textMuted, modifier = Modifier.padding(bottom = 6.dp))
}

/** A monospace well (`.fen`, `pre`). */
@Composable
fun MonoBox(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = FontSize.sm) {
    Text(
        text,
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(gm.surfaceSunken).padding(horizontal = Space.s3, vertical = Space.s2),
        fontFamily = FontFamily.Monospace,
        fontSize = fontSize,
        color = gm.text,
    )
}

/** A selectable list row (`.list-row.clickable`). */
@Composable
fun ListRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.s4, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
        content = content,
    )
}

/** `.result`: W / L / ½ marker. */
@Composable
fun ResultMark(text: String, kind: Int, modifier: Modifier = Modifier, label: String? = null) {
    val c = gm
    val bg = when (kind) { 1 -> c.primaryFill; -1 -> c.dangerFill; else -> Color(0xFF5F6670) }
    Box(
        modifier
            .defaultMinSize(minWidth = 22.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 3.dp)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

// ---- Static mini board (library thumbnails) -----------------------------------------------

/**
 * A light static board (web `fenBoardSvg`): squares, the last move and the pieces, drawn on one
 * canvas. Piece bitmaps are rendered off the main thread and shared through [LocalPieceArt].
 */
@Composable
fun MiniBoard(fen: String, orientation: Side, lastMove: String?, modifier: Modifier = Modifier, label: String? = null) {
    val prefs = LocalBoardPrefs.current
    val art = LocalPieceArt.current
    val density = LocalDensity.current
    val board = remember(fen) { parsePlacement(fen) }
    val last = remember(lastMove) { uciSquares(lastMove)?.let { (a, b) -> listOfNotNull(Sq.of(a), Sq.of(b)) } ?: emptyList() }
    Box(modifier.clip(RoundedCornerShape(Radius.sm)).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.matchParentSize()) {
            val px = with(density) { (maxWidth / 8).roundToPx() }.coerceAtLeast(8)
            val bitmaps by produceState<Map<String, ImageBitmap>?>(art?.let { a -> pieceCache(a, prefs.pieceSet, px) }, prefs.pieceSet, px) {
                val a = art ?: return@produceState
                if (value == null) value = withContext(Dispatchers.Default) { a.load(prefs.pieceSet, px) }
            }
            Canvas(Modifier.matchParentSize()) {
                val sq = size.width / 8f
                for (r in 0..7) for (f in 0..7) {
                    val s = r * 8 + f
                    val (vc, vr) = if (orientation == Side.White) f to 7 - r else 7 - f to r
                    drawRect(if (Sq.isLight(s)) prefs.theme.light else prefs.theme.dark, Offset(vc * sq, vr * sq), Size(sq, sq))
                    if (s in last) drawRect(BoardColors.lastMove, Offset(vc * sq, vr * sq), Size(sq, sq))
                    val p = board[s] ?: continue
                    val img = bitmaps?.get(p.code) ?: continue
                    drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset((vc * sq).toInt(), (vr * sq).toInt()), dstSize = IntSize(sq.toInt(), sq.toInt()))
                }
            }
        }
    }
}

private fun pieceCache(art: io.github.xheisenbugx.grandmentor.ui.board.PieceArt, set: String, px: Int): Map<String, ImageBitmap>? {
    val out = HashMap<String, ImageBitmap>(12)
    for (code in io.github.xheisenbugx.grandmentor.ui.board.PieceArt.CODES) out[code] = art.cached(set, code, px) ?: return null
    return out
}

// ---- Clipboard & share --------------------------------------------------------------------

/** Copies [text] to the clipboard (web `copyText`). */
fun copyToClipboard(context: Context, text: String, label: String = "GrandMentor") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** Opens the system share sheet with [text]. */
fun shareText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_TITLE, title)
    }
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Thin hairline (`border-bottom: 1px solid var(--divider)`). */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(gm.divider))
}

/** A spacer of [w] width (for Row layouts). */
@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))
