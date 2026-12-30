package io.github.xheisenbugx.grandmentor.ui.play

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmSwitch
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.GmColors
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

// Widgets shared by the Play vs Bots and Play a friend screens (web play.css / local.css).

/** The web's DEFAULT_AVATAR. */
const val DEFAULT_AVATAR = "♟️"

/** An avatar value that is an image URL cannot be drawn here; use the default emoji instead. */
fun avatarText(v: String?): String {
    val s = v?.trim().orEmpty()
    return if (s.isEmpty() || Regex("^(https?:|/|data:image)").containsMatchIn(s)) DEFAULT_AVATAR else s
}

/** `color-mix(in srgb, a p%, b)`. */
fun mix(a: Color, p: Float, b: Color): Color = a.copy(alpha = p).compositeOver(b)

/** Badge colours (web `.badge-*`), as (background, text). */
object Badges {
    @Composable fun neutral() = gm.surface3 to gm.textMuted
    @Composable fun info() = gm.accentSoft to if (gm.isDark) Color(0xFF8AB6D9) else Color(0xFF3D6D93)
    @Composable fun gold() = Color(0x29E8B530) to if (gm.isDark) gm.gold else Color(0xFF7A5A00)
    @Composable fun primary() = gm.primarySoft to if (gm.isDark) gm.primaryText else Color(0xFF4F8A1F)
    @Composable fun warning() = gm.warningSoft to if (gm.isDark) gm.warningText else Color(0xFF9A7400)
    @Composable fun danger() = gm.dangerSoft to if (gm.isDark) Color(0xFFFF7B6B) else Color(0xFFC62D1B)

    /** `.level-<category>` pills. */
    @Composable fun level(category: String): Pair<Color, Color> = when (category) {
        "intermediate" -> gm.accentSoft to if (gm.isDark) Color(0xFF8AB6D9) else Color(0xFF2F6A9A)
        "advanced" -> Color(0x26FFA459) to gm.cls.mistake
        "master" -> gm.dangerSoft to if (gm.isDark) Color(0xFFFF7B6B) else Color(0xFFB3362B)
        else -> gm.primarySoft to gm.primaryText
    }
}

/** `.badge`: a small rounded label. */
@Composable
fun GmBadge(text: String, modifier: Modifier = Modifier, colors: Pair<Color, Color> = Badges.neutral(), icon: ImageVector? = null) {
    Row(
        modifier.heightIn(min = 22.dp).clip(CircleShape).background(colors.first).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = colors.second, modifier = Modifier.size(12.dp))
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = colors.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A wrapping row (CSS `flex-wrap: wrap`). Unlike FlowRow, every child is measured against the full row width, so a
 * badge that does not fit the rest of a line moves to the next line whole instead of being squeezed to "..".
 */
@Composable
fun WrapRow(
    modifier: Modifier = Modifier,
    hGap: Dp = 0.dp,
    vGap: Dp = 0.dp,
    center: Boolean = false,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val child = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(child) }
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val gx = hGap.roundToPx()
        val gy = vGap.roundToPx()
        val lines = mutableListOf<MutableList<Placeable>>()
        val lineW = mutableListOf<Int>()
        for (p in placeables) {
            val last = lines.lastOrNull()
            if (last != null && lineW.last() + gx + p.width <= maxW) {
                last += p
                lineW[lineW.lastIndex] = lineW.last() + gx + p.width
            } else {
                lines += mutableListOf(p)
                lineW += p.width
            }
        }
        val contentW = (lineW.maxOrNull() ?: 0).coerceAtMost(maxW)
        val width = (if (center && constraints.hasBoundedWidth) maxW else contentW).coerceAtLeast(constraints.minWidth)
        val lineH = lines.map { l -> l.maxOf { it.height } }
        val height = (lineH.sum() + gy * (lines.size - 1).coerceAtLeast(0)).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            var y = 0
            lines.forEachIndexed { i, l ->
                var x = if (center) ((width - lineW[i]) / 2).coerceAtLeast(0) else 0
                for (p in l) {
                    p.placeRelative(x, y + (lineH[i] - p.height) / 2)
                    x += p.width + gx
                }
                y += lineH[i] + gy
            }
        }
    }
}

/**
 * The resume card shell shared by Play and Play a friend (`.resume-card`, `.lc-resume`). When the card is narrow the
 * buttons move under the text so the title keeps the full width.
 */
@Composable
fun ResumeShell(
    leading: @Composable () -> Unit,
    title: String,
    detail: String,
    resumeLabel: String,
    onResume: () -> Unit,
    discardAria: String,
    onDiscard: () -> Unit,
) {
    val c = gm
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.primarySoft)
            .border(1.dp, mix(c.primary, 0.4f, Color.Transparent), RoundedCornerShape(Radius.md)),
    ) {
        val stacked = maxWidth < 400.dp
        val text: @Composable RowScope.() -> Unit = {
            leading()
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
        val buttons: @Composable RowScope.() -> Unit = {
            GmButton(resumeLabel, onResume, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
            GmButton(null, onDiscard, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"), contentDescription = discardAria)
        }
        if (stacked) {
            Column(Modifier.fillMaxWidth().padding(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3), content = text)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = buttons)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                text()
                buttons()
            }
        }
    }
}

/** The tinted background of a bot avatar by category (web `.bot-avatar.cat-*`). */
fun botAvatarBrush(c: GmColors, category: String): Brush {
    val base = c.surface2
    val top = when (category) {
        "beginner" -> mix(c.primary, 0.35f, base)
        "intermediate" -> mix(c.accent, 0.40f, base)
        "advanced" -> mix(c.cls.mistake, 0.40f, base)
        "master" -> mix(c.danger, 0.40f, base)
        "coach" -> mix(c.gold, 0.40f, base)
        "adaptive" -> mix(c.gold, 0.55f, base)
        else -> c.surface3
    }
    val bottom = if (category == "adaptive") mix(c.primary, 0.30f, base) else if (category in setOf("beginner", "intermediate", "advanced", "master", "coach")) base else c.surface3
    return Brush.linearGradient(listOf(top, bottom))
}

/** A bot's emoji avatar on its category colour. [adaptive] uses the adaptive bot's gold look. */
@Composable
fun BotAvatar(bot: Bot, size: Dp, modifier: Modifier = Modifier, ring: Boolean = false, round: Boolean = true) {
    val c = gm
    val category = if (bot.id == ADAPTIVE_ID) "adaptive" else bot.category.ifBlank { "beginner" }
    val shape = if (round) CircleShape else RoundedCornerShape(if (size >= 96.dp) Radius.xl else if (size >= 64.dp) Radius.lg else Radius.sm)
    Box(
        modifier
            .size(size)
            .then(if (ring) Modifier.border(3.dp, c.primary, shape) else Modifier)
            .clip(shape)
            .background(botAvatarBrush(c, category))
            .semantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(bot.avatar.ifBlank { "🤖" }, fontSize = (size.value * 0.55f).sp, lineHeight = (size.value * 0.62f).sp, maxLines = 1)
    }
}

/** The user's avatar (emoji) in a soft circle. */
@Composable
fun UserAvatar(value: String?, size: Dp, modifier: Modifier = Modifier) {
    val c = gm
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(c.surface3, c.surface2))).border(1.dp, c.divider, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(avatarText(value), fontSize = (size.value * 0.55f).sp, lineHeight = (size.value * 0.62f).sp, maxLines = 1)
    }
}

/** `.play-section-title`: small uppercase heading. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        fontSize = FontSize.sm,
        fontWeight = FontWeight.Bold,
        letterSpacing = (0.06 * 13).sp,
        color = gm.textSubtle,
        modifier = modifier.padding(top = Space.s3).semantics { heading() },
    )
}

/** The `.play-option-icon` tile. */
@Composable
fun OptionIcon(icon: String, modifier: Modifier = Modifier) {
    Box(Modifier.then(modifier).size(32.dp).clip(RoundedCornerShape(Radius.sm)).background(gm.surface3), contentAlignment = Alignment.Center) {
        Icon(GmIcons.icon(icon), null, tint = gm.primaryText, modifier = Modifier.size(18.dp))
    }
}

/** `.play-options`: a sunken list of switch rows. */
@Composable
fun OptionList(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(gm.surface2).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** `.play-option`: icon, title + description, switch; the whole row toggles. */
@Composable
fun OptionRow(icon: String, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = gm
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = Space.s3, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        OptionIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = c.text, lineHeight = 19.sp)
            Text(desc, fontSize = FontSize.xs, color = c.textSubtle, lineHeight = 16.sp)
        }
        GmSwitch(checked, null)
    }
}

/** A selectable tile (`.tc-btn`, `.color-btn`): 2dp primary border and soft fill when active. */
@Composable
fun ChoiceTile(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
    minHeight: Dp = 52.dp,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier
            .heightIn(min = minHeight)
            .clip(shape)
            .background(if (selected) c.primarySoft else c.surface2)
            .border(2.dp, if (selected) c.primary else Color.Transparent, shape)
            .clickable(role = role, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                if (description != null) contentDescription = description
            }
            .padding(horizontal = Space.s2, vertical = Space.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        content = content,
    )
}

/** Lays [items] out in a grid of equal cells at least [minCell] wide (CSS `auto-fill, minmax`). */
@Composable
fun <T> AutoGrid(items: List<T>, minCell: Dp, modifier: Modifier = Modifier, gap: Dp = Space.s2, cell: @Composable (T) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cols = maxOf(1, ((maxWidth + gap) / (minCell + gap)).toInt())
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in items.chunked(cols)) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (it in row) Box(Modifier.weight(1f)) { cell(it) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The time-control grid (`.tc-grid`), shared by Play and Play a friend. */
@Composable
fun TimeControlGrid(selected: String, ns: String, onSelect: (String) -> Unit) {
    val i18n = io.github.xheisenbugx.grandmentor.ui.LocalI18n.current
    AutoGrid(TIME_CONTROLS, 88.dp) { tc ->
        val label = tcLabel(i18n, tc, ns)
        val speed = tcSpeed(i18n, tc, ns)
        ChoiceTile(selected == tc.id, { onSelect(tc.id) }, Modifier.fillMaxWidth(), description = "$label, $speed") {
            Text(label, fontWeight = FontWeight.Bold, color = gm.text, fontSize = FontSize.md, maxLines = 1)
            Text(speed, fontSize = FontSize.xs, color = gm.textSubtle, maxLines = 1)
        }
    }
}

/** Three bouncing dots (`.thinking-dots`). */
@Composable
fun ThinkingDots(modifier: Modifier = Modifier, color: Color = gm.textMuted) {
    val reduced = LocalBoardPrefs.current.animationMs == 0
    val tr = rememberInfiniteTransition(label = "dots")
    Row(modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0..2) {
            val phase = if (reduced) 1f else tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, delayMillis = 0), RepeatMode.Restart), label = "d$i").value
            // 0–80–100 % keyframes: up at 40 %, staggered by 150 ms per dot.
            val p = ((phase - i * 0.15f) % 1f + 1f) % 1f
            val up = if (reduced) 0f else if (p < 0.4f) p / 0.4f else if (p < 0.8f) (0.8f - p) / 0.4f else 0f
            Box(
                Modifier
                    .graphicsLayer {
                        translationY = -3.dp.toPx() * up
                        alpha = if (reduced) 0.7f else 0.25f + 0.75f * up
                    }
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** The web's `mdLite`: paragraphs, `**bold**`, `*italic*`, `` `code` ``. */
fun mdLite(text: String, codeBg: Color = Color(0x22888888)): AnnotatedString = buildAnnotatedString {
    val paras = text.split(Regex("\n{2,}"))
    paras.forEachIndexed { pi, para ->
        if (pi > 0) append("\n\n")
        var i = 0
        val s = para
        while (i < s.length) {
            when {
                s.startsWith("**", i) && s.indexOf("**", i + 2) > i + 2 -> {
                    val end = s.indexOf("**", i + 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(i + 2, end)) }
                    i = end + 2
                }
                s[i] == '*' && i + 1 < s.length && !s[i + 1].isWhitespace() && s.indexOf('*', i + 1) > i + 1 -> {
                    val end = s.indexOf('*', i + 1)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.substring(i + 1, end)) }
                    i = end + 1
                }
                s[i] == '`' && s.indexOf('`', i + 1) > i + 1 -> {
                    val end = s.indexOf('`', i + 1)
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(s.substring(i + 1, end)) }
                    i = end + 1
                }
                else -> {
                    append(s[i])
                    i++
                }
            }
        }
    }
}

/** `.panel`: the card that holds the game panel's header, status and move list. */
@Composable
fun GamePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(1.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.divider, shape),
        content = content,
    )
}

/** `.panel-header` row. */
@Composable
fun PanelHeader(icon: String, compact: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val c = gm
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 34.dp else 48.dp)
            .padding(horizontal = if (compact) Space.s3 else Space.s4, vertical = if (compact) Space.s1 else Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(20.dp))
        content()
    }
    HorizontalDivider(color = c.divider, thickness = 1.dp)
}

/** First / previous / [middle] / next / last (`.toolbar.play-nav`). */
@Composable
fun NavToolbar(
    current: Int,
    plies: Int,
    onGoto: (Int) -> Unit,
    labels: List<String>,
    modifier: Modifier = Modifier,
    middle: @Composable RowScope.() -> Unit = { Spacer(Modifier.weight(0.01f)) },
) {
    val c = gm
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surfaceSunken).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NavBtn("first", labels[0], current > 0, Modifier.weight(1f)) { onGoto(0) }
        NavBtn("chevron-left", labels[1], current > 0, Modifier.weight(1f)) { onGoto(current - 1) }
        middle()
        NavBtn("chevron-right", labels[2], current < plies, Modifier.weight(1f)) { onGoto(current + 1) }
        NavBtn("last", labels[3], current < plies, Modifier.weight(1f)) { onGoto(plies) }
    }
}

@Composable
private fun NavBtn(icon: String, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    GmButton(null, onClick, modifier.heightIn(min = 40.dp), kind = ButtonKind.Ghost, size = ButtonSize.Medium, icon = GmIcons.icon(icon), enabled = enabled, contentDescription = label)
}

/** `.play-action`: icon over a small label, secondary button. */
@Composable
fun ActionButton(
    icon: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconTint: Color? = null,
    outline: Color? = null,
    loading: Boolean = false,
    description: String? = null,
    compact: Boolean = false,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .padding(bottom = 3.dp)
            .shadow(0.dp, shape)
            .background(Color(0x47000000), shape)
            .padding(bottom = 3.dp)
            .clip(shape)
            .background(c.surface3)
            .then(if (outline != null) Modifier.border(2.dp, outline, shape) else Modifier)
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description ?: label }
            .heightIn(min = if (compact) 44.dp else 52.dp)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (loading) {
                ThinkingDots(color = c.textMuted)
            } else {
                Icon(GmIcons.icon(icon), null, tint = iconTint ?: c.text, modifier = Modifier.size(20.dp))
            }
            if (!compact) Text(label, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** The web `modal()` used for the game-over and ask dialogs: title, body, action buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GmModal(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable FlowRowScope.() -> Unit,
    decoration: (@Composable BoxScope.() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .padding(Space.s4)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(Radius.xl))
                .clip(RoundedCornerShape(Radius.xl))
                .background(c.surface)
                .border(1.dp, c.border, RoundedCornerShape(Radius.xl)),
        ) {
            // Drawn first, so the dialog's text and controls always sit on top of it.
            decoration?.invoke(this)
            Column(Modifier.fillMaxWidth()) { ModalContent(title, onDismiss, actions, body) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ModalContent(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable FlowRowScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s2, top = Space.s3, bottom = Space.s2), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = FontSize.xl, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
        GmButton(null, onDismiss, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("x"), contentDescription = t("common.close"))
    }
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Space.s5, vertical = Space.s2),
        content = body,
    )
    FlowRow(
        Modifier.fillMaxWidth().padding(Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
        itemVerticalAlignment = Alignment.CenterVertically,
        content = actions,
    )
}

/** A round icon badge (`.go-icon`). */
@Composable
fun ResultIcon(icon: String, bg: Color, fg: Color) {
    Box(Modifier.size(56.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(GmIcons.icon(icon), null, tint = fg, modifier = Modifier.size(30.dp))
    }
}

/** The colour swatch of the colour chooser (`.color-swatch`). */
@Composable
fun ColorSwatch(kind: String) {
    val shape = RoundedCornerShape(Radius.sm)
    val bg: Brush = when (kind) {
        "white" -> Brush.linearGradient(listOf(BoardColors.evalWhite, BoardColors.evalWhite))
        "black" -> Brush.linearGradient(listOf(BoardColors.evalBlack, BoardColors.evalBlack))
        else -> Brush.linearGradient(0f to BoardColors.evalWhite, 0.5f to BoardColors.evalWhite, 0.5f to BoardColors.evalBlack, 1f to BoardColors.evalBlack)
    }
    Box(Modifier.size(44.dp).shadow(1.dp, shape).clip(shape).background(bg).border(1.dp, gm.divider, shape), contentAlignment = Alignment.Center) {
        when (kind) {
            "white" -> Text("♚", fontSize = 28.sp, color = BoardColors.evalBlack, lineHeight = 30.sp)
            "black" -> Text("♚", fontSize = 28.sp, color = BoardColors.evalWhite, lineHeight = 30.sp)
            else -> Text("?", fontSize = 22.sp, fontWeight = FontWeight.Black, color = gm.primaryText, lineHeight = 24.sp)
        }
    }
}

/** A dot for whose turn it is (`.turn-dot`). */
@Composable
fun TurnDot(side: Side) {
    Box(
        Modifier.size(12.dp).clip(CircleShape)
            .background(if (side == Side.White) BoardColors.evalWhite else BoardColors.evalBlack)
            .border(1.dp, gm.borderStrong, CircleShape),
    )
}

/** Spacer helper. */
@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

/** Board size on a wide screen (web `.game-layout` `--board-size`). */
fun wideBoardSize(width: Dp, height: Dp, panelW: Dp, evalW: Dp): Dp {
    val byH = height - 132.dp
    val byW = width - panelW - evalW - 8.dp - 72.dp
    return minOf(byH, byW).coerceIn(260.dp, 900.dp)
}

/**
 * Board and panel side by side: from the sidebar width, or on a landscape phone, where the
 * stacked layout would put a full-width board far below the fold.
 */
fun useWideGame(width: Dp, height: Dp): Boolean =
    width >= io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint ||
        io.github.xheisenbugx.grandmentor.ui.analysis.isWideLayout(width, height)

/** Geometry of the side-by-side game layout. */
data class WideGameMetrics(val board: Dp, val panelW: Dp, val panelH: Dp, val pad: Dp, val gap: Dp)

/** Web-sized gutters and panel from 760dp; a slimmer panel and gutters on a landscape phone. */
fun wideGameMetrics(width: Dp, height: Dp, evalW: Dp): WideGameMetrics {
    if (width >= 760.dp) {
        val panelW = if (width < 1100.dp) 320.dp else 380.dp
        val board = wideBoardSize(width, height, panelW, evalW)
        return WideGameMetrics(board, panelW, maxOf(420.dp, board + 104.dp), 24.dp, 24.dp)
    }
    val panelW = 240.dp
    val pad = 12.dp
    val gap = 12.dp
    val board = minOf(height - 120.dp, width - panelW - evalW - 8.dp - pad * 2 - gap).coerceIn(200.dp, 900.dp)
    return WideGameMetrics(board, panelW, maxOf(300.dp, board + 104.dp), pad, gap)
}

@Composable
internal fun rememberMd(text: String): AnnotatedString {
    val codeBg = gm.surface3
    return remember(text, codeBg) { mdLite(text, codeBg) }
}

/**
 * A short burst of falling confetti (web `confetti({kind: 'fall'})`); skipped with reduced motion. Use it as a
 * [GmModal] decoration: it fills the dialog and falls behind the dialog's content, never over its text.
 */
@Composable
fun BoxScope.Confetti() {
    if (LocalBoardPrefs.current.animationMs == 0) return
    val c = gm
    val colors = listOf(c.primary, c.gold, c.accent, c.accentText, c.cls.brilliant, c.cls.mistake)
    val pieces = remember { List(48) { i -> ConfettiPiece(kotlin.random.Random(i * 7919 + 13)) } }
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { progress.animateTo(1f, tween(2200, easing = androidx.compose.animation.core.LinearEasing)) }
    if (progress.value >= 1f) return
    androidx.compose.foundation.Canvas(Modifier.matchParentSize().testTag(CONFETTI_TAG)) {
        val p = progress.value
        for ((i, pc) in pieces.withIndex()) {
            val t0 = pc.delay
            val local = ((p - t0) / (1f - t0)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) continue
            val x = size.width * pc.x + kotlin.math.sin((local * 6 + pc.phase).toDouble()).toFloat() * 14.dp.toPx()
            val y = -20.dp.toPx() + local * (size.height + 40.dp.toPx())
            val col = colors[i % colors.size].copy(alpha = 1f - local * 0.6f)
            rotate(pc.spin * local * 720f, androidx.compose.ui.geometry.Offset(x, y)) {
                drawRect(col, androidx.compose.ui.geometry.Offset(x - 4.dp.toPx(), y - 2.dp.toPx()), androidx.compose.ui.geometry.Size(8.dp.toPx(), 4.dp.toPx()))
            }
        }
    }
}

internal const val CONFETTI_TAG = "play.confetti"

private class ConfettiPiece(r: kotlin.random.Random) {
    val x = r.nextFloat()
    val delay = r.nextFloat() * 0.35f
    val phase = r.nextFloat() * 6f
    val spin = if (r.nextBoolean()) 1f else -1f
}

/** `loadingBlock(label)`: a spinner and a line of text, centred. */
@Composable
fun LoadingBlock(label: String, modifier: Modifier = Modifier) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(vertical = Space.s9, horizontal = Space.s4).semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(40.dp), color = c.primary, trackColor = c.surface3, strokeWidth = 4.dp)
        Text(label, color = c.textMuted, fontSize = FontSize.md)
    }
}

/** `emptyState({icon, title, text, action})`. */
@Composable
fun EmptyState(icon: String, title: String, text: String?, actionLabel: String? = null, actionIcon: String? = null, onAction: (() -> Unit)? = null) {
    val c = gm
    Column(
        Modifier.fillMaxWidth().padding(vertical = Space.s9, horizontal = Space.s5),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(c.surface2), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon(icon), null, tint = c.textSubtle, modifier = Modifier.size(36.dp))
        }
        Text(title, color = c.text, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!text.isNullOrBlank()) Text(text, color = c.textMuted, fontSize = FontSize.md, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (actionLabel != null && onAction != null) {
            GmButton(actionLabel, onAction, Modifier.padding(top = Space.s2), kind = ButtonKind.Primary, icon = actionIcon?.let { GmIcons.icon(it) })
        }
    }
}
