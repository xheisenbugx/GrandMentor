package io.github.xheisenbugx.grandmentor.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

// Small web widgets (app.css) shared by Home, Insights and Profile.

/** `.skeleton`: a shimmering placeholder block. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, radius: Dp = Radius.sm) {
    val c = gm
    val shimmer = if (c.isDark) Color(0x0FFFFFFF) else Color(0xB3FFFFFF)
    val x by rememberInfiniteTransition(label = "skel").animateFloat(-1f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(c.surface2)
            .drawWithContent {
                val w = size.width
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, shimmer, Color.Transparent), startX = x * w, endX = x * w + w))
            },
    )
}

/** `.hub-eyebrow`: small uppercase label. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = gm.textSubtle) {
    Text(text.uppercase(), modifier = modifier, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.72.sp, color = color, maxLines = 2)
}

/** `.progress`: rounded track with a filled bar ([fraction] 0..1). */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, color: Color = gm.primary, track: Color = gm.surface3, label: String? = null) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(450), label = "progress")
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f)
                if (label != null) contentDescription = label
            },
    ) {
        Box(Modifier.fillMaxWidth(f).height(height).clip(CircleShape).background(color))
    }
}

/** `.badge` variants. */
enum class BadgeKind { Neutral, Primary, Info, Warning, Danger, Gold }

@Composable
fun GmBadge(text: String, modifier: Modifier = Modifier, kind: BadgeKind = BadgeKind.Neutral, iconName: String? = null, large: Boolean = false) {
    val c = gm
    val (bg, fg) = when (kind) {
        BadgeKind.Neutral -> c.surface3 to c.textMuted
        BadgeKind.Primary -> c.primarySoft to c.primaryText
        BadgeKind.Info -> c.accentSoft to c.accentText
        BadgeKind.Warning -> c.warningSoft to c.warningText
        BadgeKind.Danger -> c.dangerSoft to c.dangerText
        BadgeKind.Gold -> Color(0x29E8B530) to (if (c.isDark) c.gold else Color(0xFF7F5A00))
    }
    Row(
        modifier.clip(CircleShape).background(bg).padding(horizontal = if (large) 12.dp else 8.dp, vertical = if (large) 5.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (iconName != null) Icon(GmIcons.icon(iconName), null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, fontSize = if (large) FontSize.sm else FontSize.xs, fontWeight = FontWeight.Bold, color = fg, maxLines = 2)
    }
}

/** `.progress-ring` / `.ins-ring`: a ring filled to [percent] with the value in the middle. */
@Composable
fun ProgressRing(percent: Int, modifier: Modifier = Modifier, size: Dp = 56.dp, thickness: Dp = 6.dp, color: Color = gm.primary) {
    val c = gm
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = thickness.toPx()
            val d = this.size.minDimension - s
            drawArc(c.surface3, 0f, 360f, false, Offset(s / 2, s / 2), Size(d, d), style = Stroke(s))
            drawArc(color, -90f, 360f * percent.coerceIn(0, 100) / 100f, false, Offset(s / 2, s / 2), Size(d, d), style = Stroke(s))
        }
        Text("$percent%", fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text)
    }
}

/** A circular ring for goal progress (`.dp-ring`), [ratio] 0..1, rounded cap. */
@Composable
fun GoalRingCanvas(ratio: Float, color: Color, modifier: Modifier = Modifier, strokeFraction: Float = 0.09f) {
    val c = gm
    val r by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(700), label = "ring")
    Canvas(modifier) {
        val s = size.minDimension * strokeFraction
        val d = size.minDimension - s - size.minDimension * 0.08f * 2
        val o = (size.minDimension - d) / 2
        drawArc(c.surface3, 0f, 360f, false, Offset(o, o), Size(d, d), style = Stroke(s))
        if (r > 0f) drawArc(color, -90f, 360f * r, false, Offset(o, o), Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
    }
}

/** `.empty-state`: icon (or emoji) tile, title, text and an optional action button. */
@Composable
fun EmptyState(
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    icon: String? = null,
    emoji: String? = null,
    actionLabel: String? = null,
    actionIcon: String? = null,
    actionKind: ButtonKind = ButtonKind.Primary,
    compact: Boolean = false,
    onAction: (() -> Unit)? = null,
) {
    val c = gm
    Column(
        modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = if (compact) Space.s6 else Space.s9),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(Radius.xl)).background(c.surface2), contentAlignment = Alignment.Center) {
            if (emoji != null) Text(emoji, fontSize = 34.sp) else if (icon != null) Icon(GmIcons.icon(icon), null, tint = c.textSubtle, modifier = Modifier.size(36.dp))
        }
        Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (text != null) Text(text, fontSize = FontSize.md, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (actionLabel != null && onAction != null) {
            GmButton(actionLabel, onAction, kind = actionKind, icon = actionIcon?.let { GmIcons.icon(it) }, modifier = Modifier.padding(top = Space.s2))
        }
    }
}

/** A colored square marker (`.result`): W / L / ½. */
@Composable
fun ResultMarker(short: String, outcome: String, label: String) {
    val c = gm
    val bg = when (outcome) {
        "win" -> c.primaryFill
        "loss" -> c.dangerFill
        else -> Color(0xFF5F6670)
    }
    Box(
        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(bg).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(short, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp, maxLines = 1) }
}

/** `.hub-acc` accuracy pill (hi ≥ 85, mid ≥ 65, else lo; "—" when not reviewed). */
@Composable
fun AccuracyPill(acc: Double?, label: String) {
    val c = gm
    val (bg, fg) = when {
        acc == null -> c.surface3 to c.textSubtle
        acc >= 85 -> c.primarySoft to c.primaryText
        acc >= 65 -> c.warningSoft to c.warningText
        else -> c.dangerSoft to c.dangerText
    }
    Box(
        Modifier.widthIn(min = 48.dp).clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 2.dp).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(acc?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—", fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = fg)
    }
}

/** A filled circle tile with an icon (stat icons, flames). */
@Composable
fun IconTile(name: String, bg: Color, fg: Color, modifier: Modifier = Modifier, size: Dp = 40.dp, iconSize: Dp = 22.dp, shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    Box(modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Icon(GmIcons.icon(name), null, tint = fg, modifier = Modifier.size(iconSize))
    }
}
