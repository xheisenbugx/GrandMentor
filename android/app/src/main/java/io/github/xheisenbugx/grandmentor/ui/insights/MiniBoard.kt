package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Piece images of the user's set at [px] per square (null while loading or without art). */
@Composable
fun rememberPieceImages(px: Int): Map<String, ImageBitmap>? {
    val art = LocalPieceArt.current
    val set = LocalBoardPrefs.current.pieceSet
    val images by produceState<Map<String, ImageBitmap>?>(null, art, set, px) {
        value = if (art == null || px <= 0) null else withContext(Dispatchers.Default) { runCatching { art.load(set, px) }.getOrNull() }
    }
    return images
}

/**
 * insights.js `miniBoard()`: a static board (no coordinates) with the [played] move's squares
 * tinted in [playedColor] and the [best] move as a green arrow. Decorative (hidden from a11y).
 */
@Composable
fun MiniBoard(
    fen: String,
    modifier: Modifier = Modifier,
    orientation: String = "white",
    played: String = "",
    best: String = "",
    playedColor: Color = Color.Unspecified,
) {
    val theme = LocalBoardPrefs.current.theme
    var cellPx by remember { mutableIntStateOf(0) }
    val images = rememberPieceImages(cellPx)
    val flip = orientation == "black"
    val placed = remember(fen, flip) { fenPieces(fen, flip) }
    val marks = remember(played, flip) {
        if (UCI_RE.containsMatchIn(played)) listOfNotNull(squareXY(played.substring(0, 2), flip), squareXY(played.substring(2, 4), flip)) else emptyList()
    }
    val arrow = remember(best, played, flip) {
        if (UCI_RE.containsMatchIn(best) && best != played) {
            val a = squareXY(best.substring(0, 2), flip)
            val b = squareXY(best.substring(2, 4), flip)
            if (a != null && b != null) a to b else null
        } else {
            null
        }
    }
    Spacer(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(Radius.sm))
            .onSizeChanged { cellPx = ceil(it.width / 8f).toInt() }
            .clearAndSetSemantics {}
            .drawWithCache {
                val cell = size.width / 8f
                val tint = (if (playedColor == Color.Unspecified) Color(0xFFE6912C) else playedColor).copy(alpha = 0.55f)
                // Arrow geometry (web units: shaft 0.2, head back 0.32, half-width 0.24).
                var line: Pair<Offset, Offset>? = null
                var head: Path? = null
                arrow?.let { (a, b) ->
                    val ax = a.first + 0.5f
                    val ay = a.second + 0.5f
                    val bx = b.first + 0.5f
                    val by = b.second + 0.5f
                    val len = hypot(bx - ax, by - ay).takeIf { it > 0f } ?: 1f
                    val ux = (bx - ax) / len
                    val uy = (by - ay) / len
                    val ex = bx - ux * 0.32f
                    val ey = by - uy * 0.32f
                    val hx = bx - ux * 0.05f
                    val hy = by - uy * 0.05f
                    val px = -uy * 0.24f
                    val py = ux * 0.24f
                    line = Offset(ax * cell, ay * cell) to Offset(ex * cell, ey * cell)
                    head = Path().apply {
                        moveTo(hx * cell, hy * cell)
                        lineTo((ex + px) * cell, (ey + py) * cell)
                        lineTo((ex - px) * cell, (ey - py) * cell)
                        close()
                    }
                }
                val sq = Size(cell, cell)
                val side = ceil(cell).toInt()
                onDrawBehind {
                    drawRect(theme.light)
                    for (r in 0 until 8) for (f in 0 until 8) {
                        if ((r + f) % 2 == 1) drawRect(theme.dark, Offset(f * cell, r * cell), sq)
                    }
                    for ((x, y) in marks) drawRect(tint, Offset(x * cell, y * cell), sq)
                    images?.let { img ->
                        for ((code, x, y) in placed) {
                            val bmp = img[code] ?: continue
                            drawImage(bmp, dstOffset = IntOffset((x * cell).roundToInt(), (y * cell).roundToInt()), dstSize = IntSize(side, side))
                        }
                    }
                    line?.let { (s, e) -> drawLine(BoardColors.arrowGreen, s, e, strokeWidth = cell * 0.2f, cap = StrokeCap.Round) }
                    head?.let { drawPath(it, BoardColors.arrowGreen) }
                }
            },
    )
}
