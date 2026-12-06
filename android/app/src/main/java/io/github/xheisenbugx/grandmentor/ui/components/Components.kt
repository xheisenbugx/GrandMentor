package io.github.xheisenbugx.grandmentor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

enum class ButtonKind { Primary, Secondary, Ghost, Outline, Danger }

enum class ButtonSize(val height: Dp, val padH: Dp, val font: Int, val radius: Dp, val edge: Dp, val icon: Dp) {
    Small(32.dp, 12.dp, 13, Radius.sm, 3.dp, 16.dp),
    Medium(40.dp, 16.dp, 15, Radius.md, 3.dp, 18.dp),
    Large(52.dp, 24.dp, 17, Radius.lg, 4.dp, 22.dp),
    XLarge(64.dp, 32.dp, 20, Radius.lg, 5.dp, 26.dp),
}

/**
 * The web's `.btn`: a solid button with a darker bottom edge that presses down 2dp. Primary is the
 * brand green with white text; ghost/outline have no edge.
 */
@Composable
fun GmButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Secondary,
    size: ButtonSize = ButtonSize.Medium,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    block: Boolean = false,
    contentDescription: String? = null,
) {
    val c = gm
    val (bg, fg, edge) = when (kind) {
        ButtonKind.Primary -> Triple(c.primaryFill, Color.White, c.primaryFillEdge)
        ButtonKind.Secondary -> Triple(c.surface3, c.text, Color(0x47000000))
        ButtonKind.Ghost -> Triple(Color.Transparent, c.textMuted, Color.Transparent)
        ButtonKind.Outline -> Triple(Color.Transparent, c.text, Color.Transparent)
        ButtonKind.Danger -> Triple(c.dangerFill, Color.White, c.dangerShadow)
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hasEdge = edge.alpha > 0f
    val drop by animateDpAsState(if (pressed && hasEdge) 2.dp else 0.dp, label = "press")
    val edgeH = if (hasEdge) (if (pressed) 1.dp else size.edge) else 0.dp
    val bgNow by animateColorAsState(if (pressed && !hasEdge) c.surface3 else bg, label = "bg")
    val shape = RoundedCornerShape(size.radius)
    Box(
        modifier
            .then(if (block) Modifier.fillMaxWidth() else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .padding(bottom = size.edge)
            .offset { androidx.compose.ui.unit.IntOffset(0, drop.roundToPx()) }
            .drawBehind {
                if (hasEdge) {
                    drawRoundRect(edge, topLeft = androidx.compose.ui.geometry.Offset(0f, edgeH.toPx()), cornerRadius = CornerRadius(size.radius.toPx()))
                }
            }
            .clip(shape)
            .background(bgNow)
            .then(if (kind == ButtonKind.Outline) Modifier.border(1.dp, c.borderStrong, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minWidth = if (text == null) size.height else 0.dp, minHeight = size.height)
            .padding(horizontal = if (text == null) 0.dp else size.padH),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            if (icon != null) Icon(icon, contentDescription = if (text == null) contentDescription else null, tint = fg, modifier = Modifier.size(size.icon))
            if (text != null) {
                Text(
                    text,
                    color = fg,
                    fontSize = size.font.sp,
                    fontWeight = if (size == ButtonSize.XLarge) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = if (kind == ButtonKind.Primary) TextStyle(shadow = Shadow(Color(0x40000000), androidx.compose.ui.geometry.Offset(0f, 1f), 1f)) else TextStyle.Default,
                )
            }
        }
    }
}

/** `.card`: surface, hairline border, 14dp corners, soft shadow. */
@Composable
fun GmCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(Space.s5),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(if (c.isDark) 2.dp else 1.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape)
            .background(c.surface)
            .border(BorderStroke(1.dp, c.divider), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** `.card-title` with an optional icon in the primary text colour. */
@Composable
fun CardTitle(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = gm
    Row(modifier.fillMaxWidth().padding(bottom = Space.s4), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = c.primaryText, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Space.s2))
        }
        Text(text, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

/** `.page-header`: icon tile, big title, muted subtitle. */
@Composable
fun PageHeader(title: String, subtitle: String? = null, icon: ImageVector? = null, modifier: Modifier = Modifier, compact: Boolean = true) {
    val c = gm
    Row(modifier.fillMaxWidth().padding(bottom = Space.s6), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.lg)).background(c.primarySoft), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = c.primaryText, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(Space.s4))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = if (compact) FontSize.x2l else FontSize.x3l,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.025).sp * (if (compact) 26 else 34),
                color = c.text,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = FontSize.md, color = c.textMuted, modifier = Modifier.padding(top = Space.s1))
            }
        }
    }
}

/** `.segmented`: a pill group of options; one is selected. */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    block: Boolean = false,
) {
    val c = gm
    Row(
        modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surfaceSunken)
            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier
                    .then(if (block) Modifier.weight(1f) else Modifier)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (on) c.surface3 else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 36.dp)
                    .padding(horizontal = Space.s3, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (on) c.text else c.textMuted, maxLines = 1)
            }
        }
    }
}

/** `.switch`: 42×24 track, white thumb, primary when on. */
@Composable
fun GmSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val c = gm
    val track by animateColorAsState(if (checked) c.primary else c.surface3, label = "track")
    val border by animateColorAsState(if (checked) c.primary else c.borderStrong, label = "border")
    val x by animateDpAsState(if (checked) 18.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 700f), label = "thumb")
    Box(
        modifier
            .size(42.dp, 24.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.dp, border, CircleShape)
            .then(if (onChange != null) Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange) else Modifier),
    ) {
        Box(
            Modifier
                .padding(2.dp)
                .offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }
                .size(18.dp)
                .shadow(1.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/** `.setting-row`: title + description on the left, a control on the right; hairline between rows. */
@Composable
fun SettingRow(
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    divider: Boolean = true,
    control: @Composable () -> Unit = {},
) {
    val c = gm
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = Space.s4), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = Space.s4)) {
                Text(title, fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.text)
                if (description != null) Text(description, fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = 2.dp))
            }
            control()
        }
        if (divider) HorizontalDivider(color = c.divider, thickness = 1.dp)
    }
}

/** A setting row that is all one switch target (bigger touch area, one TalkBack node). */
@Composable
fun SwitchRow(title: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit, divider: Boolean = true) {
    SettingRow(
        title,
        description,
        Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
        divider = divider,
    ) { GmSwitch(checked, null) }
}

/** `.badge`: small rounded label. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, bg: Color = gm.surface3, fg: Color = gm.textMuted, icon: ImageVector? = null) {
    Row(
        modifier.height(22.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

/** Muted section heading (`.section-title`). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = Space.s6, bottom = Space.s3), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = gm.text, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}
