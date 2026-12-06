package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Y range of a line chart: fixed bounds, else the data padded by 12% (≥ 10) and rounded to tens. */
fun chartRange(values: List<Double>, yMin: Double?, yMax: Double?): Pair<Double, Double> {
    var lo = yMin ?: (values.minOrNull() ?: 0.0)
    var hi = yMax ?: (values.maxOrNull() ?: 1.0)
    if (yMin == null || yMax == null) {
        val pad = maxOf(10.0, (hi - lo) * 0.12)
        lo = floor((lo - pad) / 10) * 10
        hi = ceil((hi + pad) / 10) * 10
    }
    if (hi <= lo) hi = lo + 1
    return lo to hi
}

/** Index of the point nearest to x [px] on a chart of [n] points between [left] and [right]. */
fun nearestIndex(px: Float, n: Int, left: Float, right: Float): Int {
    if (n <= 1 || right <= left) return 0
    return (((px - left) / (right - left)) * (n - 1)).roundToInt().coerceIn(0, n - 1)
}

/**
 * The web's SVG line charts (insights `renderTrend`, profile `lineChart`): grid lines with axis
 * labels, a filled area, the line, an optional dashed average, optional per-point dots, an end
 * dot and first/last x labels. Dragging shows a crosshair and tooltip ([tooltip]); tapping a
 * point calls [onPoint]. Screen readers get [description] plus one action per point.
 */
@Composable
fun LineChart(
    values: List<Double>,
    description: String,
    modifier: Modifier = Modifier,
    yMin: Double? = null,
    yMax: Double? = null,
    ticks: List<Double>? = null,
    axisLabel: (Double) -> String = { it.roundToInt().toString() },
    average: Double? = null,
    averageStyle: Pair<Dp, Float> = 1.5.dp to 5f,
    areaAlpha: Float = 0.6f,
    dotColors: List<Color>? = null,
    endDot: Boolean = false,
    xLabels: Pair<String, String>? = null,
    padLeft: Dp = 44.dp,
    aspect: Float = 640f / 220f,
    tooltip: ((Int) -> Pair<String, String>)? = null,
    pointLabel: ((Int) -> String)? = null,
    onPoint: ((Int) -> Unit)? = null,
) {
    val c = gm
    val n = values.size
    if (n == 0) return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val (lo, hi) = remember(values, yMin, yMax) { chartRange(values, yMin, yMax) }
    val gridValues = remember(ticks, lo, hi) { ticks ?: List(5) { lo + (hi - lo) * it / 4 } }
    var hover by remember { mutableIntStateOf(-1) }
    val currentOnPoint by rememberUpdatedState(onPoint)
    val axisStyle = TextStyle(color = c.textSubtle, fontSize = 11.sp)
    val padL = with(density) { padLeft.toPx() }
    val padR = with(density) { 12.dp.toPx() }
    val padT = with(density) { 14.dp.toPx() }
    val padB = with(density) { (if (xLabels != null) 26.dp else 22.dp).toPx() }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val h = maxOf(150.dp, maxWidth / aspect)
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { h.toPx() }
        fun x(i: Int) = padL + (if (n == 1) 0f else i.toFloat() / (n - 1) * (wPx - padL - padR))
        fun y(v: Double) = padT + ((1 - (v - lo) / (hi - lo)) * (hPx - padT - padB)).toFloat()
        val actions = remember(values, pointLabel, onPoint) {
            if (pointLabel == null || onPoint == null) emptyList() else List(n) { i -> CustomAccessibilityAction(pointLabel(i)) { onPoint(i); true } }
        }
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(h)
                .semantics {
                    contentDescription = description
                    if (actions.isNotEmpty()) customActions = actions
                }
                .then(
                    if (tooltip != null) {
                        Modifier
                            .pointerInput(n, wPx) {
                                detectHorizontalDragGestures(
                                    onDragStart = { hover = nearestIndex(it.x, n, padL, wPx - padR) },
                                    onDragEnd = { hover = -1 },
                                    onDragCancel = { hover = -1 },
                                ) { change, _ -> hover = nearestIndex(change.position.x, n, padL, wPx - padR) }
                            }
                            .pointerInput(n, wPx) {
                                detectTapGestures(onPress = {
                                    hover = nearestIndex(it.x, n, padL, wPx - padR)
                                    tryAwaitRelease()
                                    hover = -1
                                })
                            }
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (onPoint != null) {
                        Modifier.pointerInput(n, wPx, hPx) {
                            val slop = 28.dp.toPx()
                            detectTapGestures { pos ->
                                val i = nearestIndex(pos.x, n, padL, wPx - padR)
                                if (hypot(pos.x - x(i), pos.y - y(values[i])) <= slop || abs(pos.x - x(i)) <= slop / 2) currentOnPoint?.invoke(i)
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .drawWithCache {
                    val line = Path()
                    values.forEachIndexed { i, v -> if (i == 0) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v)) }
                    val bottom = size.height - padB
                    val area = Path().apply {
                        addPath(line)
                        lineTo(x(n - 1), if (ticks != null) y(lo) else bottom)
                        lineTo(x(0), if (ticks != null) y(lo) else bottom)
                        close()
                    }
                    val labels = gridValues.map { v -> v to measurer.measure(axisLabel(v), axisStyle) }
                    val xl = xLabels?.let { (a, b) -> measurer.measure(a, axisStyle) to measurer.measure(b, axisStyle) }
                    val dash = PathEffect.dashPathEffect(floatArrayOf(averageStyle.second.dp.toPx(), averageStyle.second.dp.toPx()))
                    val lineStroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val dotR = 4.5.dp.toPx()
                    val dotRing = 2.dp.toPx()
                    val gap = 6.dp.toPx()
                    onDrawBehind {
                        for ((v, l) in labels) {
                            val yy = y(v)
                            drawLine(c.divider, Offset(padL, yy), Offset(size.width - padR, yy), 1.dp.toPx())
                            drawText(l, topLeft = Offset(padL - gap - l.size.width, yy - l.size.height / 2f))
                        }
                        drawPath(area, c.primarySoft.copy(alpha = c.primarySoft.alpha * areaAlpha))
                        average?.let {
                            val ay = y(it)
                            drawLine(c.textSubtle, Offset(padL, ay), Offset(size.width - padR, ay), averageStyle.first.toPx(), pathEffect = dash)
                        }
                        drawPath(line, c.primary, style = lineStroke)
                        dotColors?.let { cols ->
                            values.forEachIndexed { i, v ->
                                val r = if (i == hover) dotR * 1.55f else dotR
                                drawCircle(c.surface, r + dotRing, Offset(x(i), y(v)))
                                drawCircle(cols.getOrElse(i) { c.textMuted }, r, Offset(x(i), y(v)))
                            }
                        }
                        if (endDot) {
                            val p = Offset(x(n - 1), y(values[n - 1]))
                            drawCircle(c.surface, dotR + dotRing, p)
                            drawCircle(c.primary, dotR, p)
                        }
                        xl?.let { (a, b) ->
                            drawText(a, topLeft = Offset(padL, size.height - a.size.height))
                            drawText(b, topLeft = Offset(size.width - padR - b.size.width, size.height - b.size.height))
                        }
                        if (tooltip != null && hover in 0 until n) {
                            val px = x(hover)
                            val py = y(values[hover])
                            drawLine(c.borderStrong, Offset(px, padT), Offset(px, size.height - padB), 1.dp.toPx())
                            drawCircle(c.surface, 5.dp.toPx() + dotRing, Offset(px, py))
                            drawCircle(c.primary, 5.dp.toPx(), Offset(px, py))
                        }
                    }
                },
        )
        if (tooltip != null && hover in 0 until n) {
            val (top, sub) = tooltip(hover)
            val px = x(hover)
            val py = y(values[hover])
            val margin = with(density) { 40.dp.toPx() }
            val lift = with(density) { 12.dp.toPx() }
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .layout { m, cons ->
                        val p = m.measure(cons.copy(minWidth = 0, minHeight = 0))
                        layout(0, 0) {
                            val cx = px.coerceIn(margin, wPx - margin)
                            p.place((cx - p.width / 2f).roundToInt(), (py - p.height - lift).roundToInt())
                        }
                    }
                    .clip(RoundedCornerShape(Radius.md))
                    .background(c.surface)
                    .border(1.dp, c.border, RoundedCornerShape(Radius.md))
                    .padding(horizontal = Space.s3, vertical = Space.s1),
            ) {
                Text(top, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.sm)
                if (sub.isNotEmpty()) Text(sub, fontSize = FontSize.xs, color = c.textSubtle)
            }
        }
    }
}

/** Insights accuracy trend: 0..100 grid, outcome-coloured dots that open the game. */
@Composable
fun AccuracyChart(
    values: List<Double>,
    colors: List<Color>,
    average: Double,
    label: String,
    modifier: Modifier = Modifier,
    pointLabel: (Int) -> String,
    onPoint: (Int) -> Unit,
) {
    LineChart(
        values = values,
        description = label,
        modifier = modifier,
        yMin = 0.0,
        yMax = 100.0,
        ticks = listOf(0.0, 25.0, 50.0, 75.0, 100.0),
        average = average,
        averageStyle = 1.dp to 4f,
        areaAlpha = 1f,
        dotColors = colors,
        padLeft = 34.dp,
        aspect = 560f / 200f,
        pointLabel = pointLabel,
        onPoint = onPoint,
    )
}
