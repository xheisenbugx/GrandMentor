package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

/** Winning chances for White in percent (web `ui.winPercent`, the Lichess curve). */
fun winPercent(score: Score?): Float {
    if (score == null) return 50f
    score.mate?.let { return if (it >= 0) 100f else 0f }
    val cp = (score.cp ?: 0).coerceIn(-1000, 1000)
    return (50 + 50 * (2 / (1 + exp(-0.00368208 * cp)) - 1)).toFloat()
}

/** "+1.2", "-0.4", "M3", "-M2", "#" (web `ui.formatScore`), from [pov]'s side. */
fun formatScore(score: Score?, pov: Side = Side.White, digits: Int = 1): String {
    if (score == null) return "–"
    val flip = if (pov == Side.Black) -1 else 1
    score.mate?.let { m0 ->
        val m = m0 * flip
        return when {
            m == 0 -> "#"
            m > 0 -> "M$m"
            else -> "-M${-m}"
        }
    }
    val pawns = (score.cp ?: 0) * flip / 100.0
    val s = String.format(Locale.ROOT, "%.${digits}f", abs(pawns))
    if (s.toDouble() == 0.0) return String.format(Locale.ROOT, "%.${digits}f", 0.0)
    return (if (pawns > 0) "+" else "-") + s
}

/** The bar's short label: "1.3", "10", "M3", "#" (unsigned; the side shows by placement). */
fun shortLabel(score: Score?): String {
    if (score == null) return ""
    score.mate?.let { return if (it == 0) "#" else "M${abs(it)}" }
    val p = abs(score.cp ?: 0) / 100.0
    return when {
        p >= 100 -> "99+"
        p >= 10 -> String.format(Locale.ROOT, "%.0f", p)
        else -> String.format(Locale.ROOT, "%.1f", p)
    }
}

/** Screen-reader text for a score (web evalbar `describe`). */
fun describeScore(i18n: I18n, score: Score?): String {
    if (score == null) return i18n.t("ui.evalbar.unavailable")
    score.mate?.let { m ->
        if (m == 0) return i18n.t("ui.evalbar.checkmate")
        return i18n.t("ui.evalbar.${if (m > 0) "white" else "black"}.mate", "count" to abs(m))
    }
    val cp = score.cp ?: 0
    val p = abs(cp) / 100.0
    val sign = if (cp >= 0) "+" else "-"
    val ev = sign + String.format(Locale.ROOT, "%.1f", p)
    if (p < 0.3) return i18n.t("ui.evalbar.equal", "eval" to ev)
    val how = if (p < 1) "slightlyBetter" else if (p < 2.5) "better" else "winning"
    return i18n.t("ui.evalbar.${if (cp > 0) "white" else "black"}.$how", "eval" to (if (cp > 0) "+" else "-") + String.format(Locale.ROOT, "%.1f", p))
}

private val BarEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The evaluation bar (web `components/evalbar.js`): White's share fills from White's side of the
 * board. [mateWinner] resolves a finished mate (`{mate: 0}`), which has no sign. [horizontal]
 * lays it out left→right (White on the left when [orientation] is White) for narrow phones.
 */
@Composable
fun EvalBar(
    score: Score?,
    modifier: Modifier = Modifier,
    orientation: Side = Side.White,
    mateWinner: Side? = null,
    horizontal: Boolean = false,
) {
    val i18n = LocalI18n.current
    val whiteAhead = when {
        score == null -> true
        score.mate == 0 -> mateWinner != Side.Black
        score.mate != null -> score.mate > 0
        else -> (score.cp ?: 0) >= 0
    }
    var pct = when {
        score == null -> 50f
        score.mate != null -> if (score.mate > 0) 100f else if (score.mate < 0) 0f else if (whiteAhead) 100f else 0f
        else -> winPercent(score)
    }
    if (score?.mate == null) pct = pct.coerceIn(4f, 96f)
    val anim by animateFloatAsState(pct, tween(600, easing = BarEase), label = "eval")
    val label = remember(score) { shortLabel(score) }
    val whiteFirst = orientation == Side.White
    val labelAtWhiteEnd = whiteAhead
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .semantics {
                contentDescription = i18n.t("ui.evalbar.label")
                stateDescription = describeScore(i18n, score)
                progressBarRangeInfo = ProgressBarRangeInfo(pct, 0f..100f)
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(BoardColors.evalBlack)
            val share = anim / 100f
            if (horizontal) {
                val w = size.width * share
                val x = if (whiteFirst) 0f else size.width - w
                drawRect(BoardColors.evalWhite, Offset(x, 0f), Size(w, size.height))
                drawRect(Color(0x8CD64F00), Offset(size.width / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            } else {
                val h = size.height * share
                val y = if (whiteFirst) size.height - h else 0f
                drawRect(BoardColors.evalWhite, Offset(0f, y), Size(size.width, h))
                drawRect(Color(0x8CD64F00), Offset(0f, size.height / 2 - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
            }
        }
        if (score != null && label.isNotEmpty()) {
            // The label sits at the end of the side that is ahead, on that side's colour.
            val atStart = if (horizontal) labelAtWhiteEnd == whiteFirst else labelAtWhiteEnd != whiteFirst
            val align = when {
                horizontal && atStart -> Alignment.CenterStart
                horizontal -> Alignment.CenterEnd
                atStart -> Alignment.TopCenter
                else -> Alignment.BottomCenter
            }
            Text(
                label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.03).sp * 10.5f,
                color = if (whiteAhead) BoardColors.evalBlack else BoardColors.evalWhite,
                modifier = Modifier.align(align).then(
                    if (horizontal) Modifier.padding(horizontal = 6.dp) else Modifier.padding(vertical = 6.dp),
                ),
                maxLines = 1,
            )
        }
    }
}
