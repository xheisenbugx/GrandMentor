package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.Classification
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlin.math.roundToInt

private val DOT_CLASSES = setOf("brilliant", "great", "miss", "mistake", "blunder")
private const val MAX_POINTS = 1200

/** Ply nearest to [x] in a graph [width] px wide with [count] points (web `_plyAt`). */
internal fun plyAt(x: Float, width: Float, count: Int, padPx: Float): Int {
    if (count <= 0) return -1
    val n = maxOf(1, count - 1)
    val t = (x - padPx) / maxOf(1f, width - 2 * padPx)
    return (t * n).roundToInt().coerceIn(0, count - 1)
}

/** "12. Nf3" / "12… Nf6" / start label for ply [p] (web eval graph tooltip). */
internal fun plyLabel(p: Int, labels: List<String>, start: String): String =
    if (p == 0) start else "${(p + 1) / 2}${if (p % 2 == 1) "." else "…"} ${labels.getOrNull(p - 1).orEmpty()}".trim()

/**
 * The evaluation-over-the-game area chart (web `components/evalgraph.js`). [evals] has one score
 * per position (moves + 1), [classifications] one per move. Tap or drag picks a ply; TalkBack
 * reads it as an adjustable slider.
 */
@Composable
fun EvalGraph(
    evals: List<Score?>,
    current: Int,
    onSelect: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    classifications: List<String?> = emptyList(),
    labels: List<String> = emptyList(),
    compact: Boolean = false,
) {
    val c = gm
    val i18n = LocalI18n.current
    val data = if (evals.size > MAX_POINTS) evals.take(MAX_POINTS) else evals
    val heightDp = if (compact) 72.dp else 120.dp
    val pad = with(LocalDensity.current) { 4.dp.toPx() }
    val padY = with(LocalDensity.current) { 3.dp.toPx() }
    var widthPx by remember { mutableIntStateOf(0) }
    var hover by remember { mutableIntStateOf(-1) }
    val last = data.size - 1
    val select = onSelect
    val valueText = if (current in data.indices) {
        buildList {
            add(plyLabel(current, labels, i18n.t("ui.evalgraph.start")))
            add(formatScore(data[current]))
            Classification.of(classifications.getOrNull(current - 1))?.let { add(i18n.t("ui.cls.${it.key}.label")) }
        }.joinToString(", ")
    } else ""

    Box(
        modifier
            .fillMaxWidth()
            .height(heightDp)
            .clip(RoundedCornerShape(Radius.sm))
            .onSizeChanged { widthPx = it.width }
            .semantics {
                contentDescription = i18n.t("ui.evalgraph.label")
                progressBarRangeInfo = ProgressBarRangeInfo(maxOf(0, current).toFloat(), 0f..maxOf(0, last).toFloat(), maxOf(0, last - 1))
                stateDescription = valueText
                if (select != null && last >= 0) setProgress { v -> select(v.roundToInt().coerceIn(0, last)); true }
            }
            .pointerInput(data.size, select) {
                if (select == null) return@pointerInput
                detectTapGestures { o -> plyAt(o.x, size.width.toFloat(), data.size, pad).takeIf { it >= 0 }?.let(select) }
            }
            .pointerInput(data.size, select) {
                if (select == null) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o -> hover = plyAt(o.x, size.width.toFloat(), data.size, pad) },
                    onDragEnd = { if (hover >= 0) select(hover); hover = -1 },
                    onDragCancel = { hover = -1 },
                ) { change, _ ->
                    val p = plyAt(change.position.x, size.width.toFloat(), data.size, pad)
                    if (p != hover) { hover = p; if (p >= 0) select(p) }
                }
            },
    ) {
        val surface = c.surface
        val primary = c.primary
        val subtle = c.textSubtle
        val muted = c.textMuted
        val dark = c.isDark
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawRect(BoardColors.evalBlack)
            val n = data.size
            fun x(i: Int) = pad + i.toFloat() / maxOf(1, n - 1) * maxOf(1f, w - pad * 2)
            fun y(s: Score?) = padY + (1f - winPercent(s) / 100f) * (h - padY * 2)
            if (n == 0) {
                drawRect(BoardColors.evalWhite, Offset(0f, h / 2), androidx.compose.ui.geometry.Size(w, h / 2))
            } else {
                val path = Path().apply {
                    moveTo(x(0), h)
                    for (i in 0 until n) lineTo(x(i), y(data[i]))
                    lineTo(x(n - 1), h)
                    close()
                }
                drawPath(path, BoardColors.evalWhite)
            }
            drawLine(subtle.copy(alpha = .55f), Offset(0f, h / 2), Offset(w, h / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            for (ply in 1 until n) {
                val key = classifications.getOrNull(ply - 1) ?: continue
                if (key !in DOT_CLASSES) continue
                val col = Classification.of(key)?.color(dark) ?: continue
                val o = Offset(x(ply), y(data[ply]))
                drawCircle(surface, 3.6.dp.toPx() + 0.75.dp.toPx(), o)
                drawCircle(col, 3.6.dp.toPx(), o)
            }
            if (hover in 0 until n) drawLine(muted.copy(alpha = .6f), Offset(x(hover), 0f), Offset(x(hover), h), 1.dp.toPx())
            if (current in 0 until n) {
                val cx = x(current)
                drawLine(primary, Offset(cx, 0f), Offset(cx, h), 2.dp.toPx())
                val col = Classification.of(classifications.getOrNull(current - 1))?.color(dark) ?: primary
                val o = Offset(cx, y(data[current]))
                drawCircle(surface, 4.5.dp.toPx() + 1.dp.toPx(), o)
                drawCircle(col, 4.5.dp.toPx(), o)
            }
        }
        if (hover in data.indices && widthPx > 0) {
            val tipW = with(LocalDensity.current) { 140.dp.toPx() }
            val n = data.size
            val hx = pad + hover.toFloat() / maxOf(1, n - 1) * maxOf(1f, widthPx - pad * 2)
            val left = (hx - tipW / 2).coerceIn(0f, maxOf(0f, widthPx - tipW))
            val cls = Classification.of(classifications.getOrNull(hover - 1))
            Row(
                Modifier
                    .offset { IntOffset(left.roundToInt(), 4.dp.roundToPx()) }
                    .widthIn(max = 140.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(c.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                Text(plyLabel(hover, labels, i18n.t("ui.evalgraph.start")), fontWeight = FontWeight.Bold, fontSize = FontSize.xs, color = c.text, maxLines = 1)
                Text(formatScore(data[hover]), fontSize = FontSize.xs, color = c.textMuted, maxLines = 1)
                if (cls != null) Text(i18n.t("ui.cls.${cls.key}.label"), fontSize = FontSize.xs, color = cls.color(dark), maxLines = 1)
            }
        }
    }
}
