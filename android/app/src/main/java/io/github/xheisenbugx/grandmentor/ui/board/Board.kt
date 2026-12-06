package io.github.xheisenbugx.grandmentor.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Piece
import io.github.xheisenbugx.grandmentor.chess.Premove
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.isPromotionSquare
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.chess.premoveTargets
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.BoardTheme
import io.github.xheisenbugx.grandmentor.ui.theme.Inter
import io.github.xheisenbugx.grandmentor.ui.theme.LocalGmColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

enum class HighlightKind { Hint, Good, Bad, Selected, Target }

@Immutable data class Highlight(val square: String, val kind: HighlightKind)

@Immutable data class Arrow(val from: String, val to: String, val color: Color = BoardColors.arrowGreen)

@Immutable data class Circle(val square: String, val color: Color = BoardColors.arrowGreen)

/** A move-classification badge (`"blunder"`, `"best"`, ...) on a square. */
@Immutable data class Badge(val square: String, val classification: String)

/** Board look and feel from the user's settings (provided once near the root). */
@Immutable
data class BoardPrefs(
    val theme: BoardTheme = BoardTheme.Green,
    val pieceSet: String = "cburnett",
    val showCoords: Boolean = true,
    val showLegal: Boolean = true,
    val animationMs: Int = 200,
    val autoQueen: Boolean = false,
    val sounds: Boolean = true,
    /** Move notation: `san` or `figurine` (move lists). */
    val notation: String = "san",
)

val LocalBoardPrefs = staticCompositionLocalOf { BoardPrefs() }

/** Board sound hook: event name (`move`, `capture`, `castle`, `check`, `promote`, `illegal`). */
val LocalBoardSound = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Shared piece rasterizer (set by the app; tests may leave it null: squares only). */
val LocalPieceArt = staticCompositionLocalOf<PieceArt?> { null }

private val Ease = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)
private val PremoveTint = Color(0x8CD64F42)
private val PremoveTintLight = Color(0x99E26856)
private val PremoveDot = Color(0x6BB03428)
private val TargetRing = Color(0xD95C8BB0)

/** A piece sliding (or fading) from the previous position to the current one. */
internal data class Anim(val piece: Piece, val from: Int?, val to: Int?, val fadeOut: Boolean = false)

/**
 * The interactive chess board (the web's `components/board.js`, docs/CONTRACT.md §5).
 *
 * The caller owns the game: it passes the [fen] to show and the [legalMoves] the user may play,
 * and gets [onMove] with the chosen legal move (promotion resolved). With no legal moves or no
 * [onMove] the board is view-only. Position changes animate (moved pieces slide, captures fade)
 * and play the landing sound; drag and tap both work, promotions open a picker (or auto-queen).
 */
@Composable
fun ChessBoard(
    fen: String,
    modifier: Modifier = Modifier,
    orientation: Side = Side.White,
    legalMoves: List<MoveInfo> = emptyList(),
    onMove: ((MoveInfo) -> Unit)? = null,
    lastMove: Pair<String, String>? = null,
    inCheck: Boolean = false,
    arrows: List<Arrow> = emptyList(),
    circles: List<Circle> = emptyList(),
    highlights: List<Highlight> = emptyList(),
    badges: List<Badge> = emptyList(),
    premoveSide: Side? = null,
    premove: Premove? = null,
    onPremove: ((Premove?) -> Unit)? = null,
    blindfold: Boolean = false,
    onSquareClick: ((String) -> Unit)? = null,
    animate: Boolean = true,
    sounds: Boolean = true,
    prefs: BoardPrefs = LocalBoardPrefs.current,
) {
    val placement = remember(fen) { parsePlacement(fen) }
    val turn = remember(fen) { sideToMove(fen) }
    val art = LocalPieceArt.current
    val sound = rememberUpdatedState(LocalBoardSound.current)
    val i18n = LocalI18n.current
    val dark = LocalGmColors.current.isDark
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnPremove by rememberUpdatedState(onPremove)
    val currentOnSquareClick by rememberUpdatedState(onSquareClick)

    var selected by remember { mutableStateOf<Int?>(null) }
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var promo by remember { mutableStateOf<List<MoveInfo>?>(null) }
    var premovePromo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var droppedAt by remember { mutableStateOf<Int?>(null) }

    // --- animation of position changes --------------------------------------------------
    var shown by remember { mutableStateOf(placement) }
    var anims by remember { mutableStateOf<List<Anim>>(emptyList()) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(placement) {
        val prev = shown
        if (prev === placement) return@LaunchedEffect
        val ms = if (animate) prefs.animationMs else 0
        val diff = diffPlacements(prev, placement, lastMove?.let { (f, t) -> Sq.of(f) to Sq.of(t) })
        // A dropped piece is already where it lands: only its companions (castling rook) slide.
        val list = diff.filterNot { it.to != null && it.to == droppedAt && !it.fadeOut }
        val moved = diff.isNotEmpty()
        droppedAt = null
        shown = placement
        // Selection survives only a premove-in-progress (the opponent's move landing).
        if (premoveSide == null || turn == premoveSide) {
            selected = selected?.takeIf { s -> legalMoves.any { it.from == Sq.name(s) } && placement[s] != null }
        }
        promo = null
        if (moved && sounds && prefs.sounds && lastMove != null) {
            val name = soundForTransition(prev, placement, lastMove, inCheck)
            if (ms > 40 && list.isNotEmpty()) {
                launch {
                    kotlinx.coroutines.delay((ms * 0.85).toLong())
                    sound.value(name)
                }
            } else {
                sound.value(name)
            }
        }
        if (ms <= 0 || list.isEmpty()) {
            anims = emptyList()
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        anims = list
        progress.snapTo(0f)
        progress.animateTo(1f, tween(ms, easing = Ease))
        anims = emptyList()
    }

    val interactive = currentOnMove != null && legalMoves.isNotEmpty()
    val premoveActive = premoveSide != null && currentOnPremove != null && turn != premoveSide
    val legalByFrom = remember(legalMoves) { legalMoves.groupBy { Sq.of(it.from) ?: -1 } }

    fun targetsOf(sq: Int): Set<Int> = when {
        premoveActive -> premoveTargets(fen, Sq.name(sq)).mapNotNull(Sq::of).toSet()
        else -> legalByFrom[sq].orEmpty().mapNotNull { Sq.of(it.to) }.toSet()
    }

    fun canPick(sq: Int): Boolean {
        val p = placement[sq] ?: return false
        return when {
            premoveActive -> p.side == premoveSide
            interactive -> legalByFrom.containsKey(sq)
            else -> false
        }
    }

    fun commit(from: Int, to: Int, dragged: Boolean) {
        if (premoveActive) {
            val piece = placement[from]
            if (isPromotionSquare(piece, Sq.name(to)) && !prefs.autoQueen) {
                premovePromo = Sq.name(from) to Sq.name(to)
            } else {
                val promoChar = if (isPromotionSquare(piece, Sq.name(to))) 'q' else null
                currentOnPremove?.invoke(Premove(Sq.name(from), Sq.name(to), promoChar))
            }
            selected = null
            return
        }
        val options = legalByFrom[from].orEmpty().filter { Sq.of(it.to) == to }
        when {
            options.isEmpty() -> {
                if (dragged) sound.value("illegal")
                selected = null
            }
            options.size == 1 || prefs.autoQueen -> {
                val m = options.firstOrNull { it.promotion == 'q' } ?: options.first()
                if (dragged) droppedAt = to
                selected = null
                currentOnMove?.invoke(m)
            }
            else -> {
                promo = options
                if (dragged) droppedAt = to
                selected = null
            }
        }
    }

    fun tap(sq: Int) {
        currentOnSquareClick?.invoke(Sq.name(sq))
        if (premove != null && premoveActive && !canPick(sq)) {
            currentOnPremove?.invoke(null)
            selected = null
            return
        }
        val sel = selected
        if (sel != null && sel != sq && sq in targetsOf(sel)) {
            commit(sel, sq, dragged = false)
            return
        }
        selected = if (sel == sq) null else sq.takeIf { canPick(it) }
    }

    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val density = LocalDensity.current
        val boardPx = with(density) { maxWidth.toPx() }
        val sqPx = boardPx / 8f
        val pxInt = sqPx.roundToInt().coerceAtLeast(8)
        val images by produceState<Map<String, ImageBitmap>>(emptyMap(), art, prefs.pieceSet, pxInt) {
            if (art == null) return@produceState
            value = withContext(Dispatchers.Default) { art.load(prefs.pieceSet, pxInt) }
        }
        val measurer = rememberTextMeasurer(cacheSize = 32)
        val slop = LocalViewConfiguration.current.touchSlop

        fun squareAt(o: Offset): Int? {
            if (o.x < 0 || o.y < 0 || o.x >= boardPx || o.y >= boardPx) return null
            val c = (o.x / sqPx).toInt().coerceIn(0, 7)
            val r = (o.y / sqPx).toInt().coerceIn(0, 7)
            return fromVisual(c, r, orientation)
        }

        val selTargets = selected?.let { targetsOf(it) } ?: emptySet()
        val hoverSq = if (dragFrom != null) squareAt(dragPos) else null

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(interactive, premoveActive, fen, legalMoves, orientation, boardPx) {
                    if (!interactive && !premoveActive && currentOnSquareClick == null) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val start = squareAt(down.position) ?: return@awaitEachGesture
                        val pickable = canPick(start)
                        var dragging = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (dragging) {
                                    val to = squareAt(ch.position)
                                    val from = dragFrom
                                    dragFrom = null
                                    if (from != null && to != null && to != from && to in targetsOf(from)) {
                                        commit(from, to, dragged = true)
                                    } else if (to == from) {
                                        selected = from
                                    } else {
                                        if (to != null && from != null) sound.value("illegal")
                                        selected = null
                                    }
                                } else {
                                    tap(start)
                                }
                                ch.consume()
                                break
                            }
                            if (pickable && !dragging && (ch.position - down.position).getDistance() > slop) {
                                dragging = true
                                dragFrom = start
                                selected = start
                            }
                            if (dragging) {
                                dragPos = ch.position
                                ch.consume()
                            } else if (ch.positionChange() != Offset.Zero && !pickable) {
                                // let parents scroll
                            }
                        }
                        if (dragging && dragFrom != null) dragFrom = null
                    }
                },
        ) {
            // Squares and tints.
            for (sq in 0 until 64) {
                val (c, r) = toVisual(sq, orientation)
                val tl = Offset(c * sqPx, r * sqPx)
                val light = Sq.isLight(sq)
                drawRect(if (light) prefs.theme.light else prefs.theme.dark, tl, Size(sqPx, sqPx))
                val name = Sq.name(sq)
                val isPremoveSq = premove != null && (premove.from == name || premove.to == name)
                val tint: Color? = when {
                    isPremoveSq -> if (light) PremoveTintLight else PremoveTint
                    selected == sq -> BoardColors.selected
                    else -> highlights.lastOrNull { it.square == name && it.kind != HighlightKind.Target }?.let {
                        when (it.kind) {
                            HighlightKind.Hint -> BoardColors.hint
                            HighlightKind.Good -> BoardColors.good
                            HighlightKind.Bad -> BoardColors.bad
                            else -> BoardColors.selected
                        }
                    } ?: if (lastMove != null && (lastMove.first == name || lastMove.second == name)) BoardColors.lastMove else null
                }
                if (tint != null) drawRect(tint, tl, Size(sqPx, sqPx))
                if (highlights.any { it.square == name && it.kind == HighlightKind.Target }) {
                    val w = sqPx * 0.06f
                    drawRect(TargetRing, tl + Offset(w / 2, w / 2), Size(sqPx - w, sqPx - w), style = Stroke(w))
                }
                if (hoverSq == sq && sq in selTargets) {
                    drawCircle(Color(0x33000000), sqPx * 0.75f, tl + Offset(sqPx / 2, sqPx / 2))
                }
            }
            // Check glow under the king.
            if (inCheck) {
                val k = placement.indexOfFirst { it?.type == 'k' && it.side == turn }
                if (k >= 0) {
                    val (c, r) = toVisual(k, orientation)
                    val center = Offset((c + 0.5f) * sqPx, (r + 0.5f) * sqPx)
                    drawRect(
                        Brush.radialGradient(
                            0f to Color(0xF2FF1E1E), 0.4f to Color(0x8CE70000), 0.72f to Color(0x00A90000),
                            center = center, radius = sqPx * 0.707f,
                        ),
                        Offset(c * sqPx, r * sqPx), Size(sqPx, sqPx),
                    )
                }
            }
            // Coordinates (inside the edge squares, like the web).
            if (prefs.showCoords) {
                val fontPx = (sqPx * 0.168f).coerceIn(8f * density.density, 15f * density.density)
                val style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = (fontPx / density.fontScale / density.density).sp)
                for (i in 0 until 8) {
                    val rankSq = fromVisual(0, i, orientation)
                    val rankLabel = "${'1' + Sq.rank(rankSq)}"
                    val rl = measurer.measure(rankLabel, style)
                    drawText(
                        rl,
                        color = if (Sq.isLight(rankSq)) prefs.theme.coordLight else prefs.theme.coordDark,
                        topLeft = Offset(sqPx * 0.04f, i * sqPx + sqPx * 0.036f),
                    )
                    val fileSq = fromVisual(i, 7, orientation)
                    val fileLabel = "${'a' + Sq.file(fileSq)}"
                    val fl = measurer.measure(fileLabel, style)
                    drawText(
                        fl,
                        color = if (Sq.isLight(fileSq)) prefs.theme.coordLight else prefs.theme.coordDark,
                        topLeft = Offset((i + 1) * sqPx - fl.size.width - sqPx * 0.048f, 8 * sqPx - fl.size.height - sqPx * 0.032f),
                    )
                }
            }
            // Legal-move markers.
            if (prefs.showLegal && selected != null) {
                for (t in selTargets) {
                    val (c, r) = toVisual(t, orientation)
                    val center = Offset((c + 0.5f) * sqPx, (r + 0.5f) * sqPx)
                    val col = if (premoveActive) PremoveDot else BoardColors.dot
                    if (placement[t] != null) {
                        val w = sqPx * 0.088f
                        drawCircle(col, sqPx / 2 - w / 2, center, style = Stroke(w))
                    } else {
                        drawCircle(col, sqPx * 0.165f, center)
                    }
                }
            }
            // Pieces.
            if (!blindfold) {
                val t = progress.value
                val animTargets = anims.mapNotNull { it.to }.toSet()
                for (sq in 0 until 64) {
                    val p = shown[sq] ?: continue
                    if (sq == dragFrom || sq in animTargets) continue
                    if (promo != null && Sq.of(promo!!.first().from) == sq) continue
                    val img = images[p.code] ?: continue
                    val (c, r) = toVisual(sq, orientation)
                    drawPiece(img, Offset(c * sqPx, r * sqPx), sqPx)
                }
                for (a in anims) {
                    val img = images[a.piece.code] ?: continue
                    val from = a.from?.let { toVisual(it, orientation) }
                    val to = a.to?.let { toVisual(it, orientation) }
                    when {
                        a.fadeOut && from != null -> drawPiece(img, Offset(from.first * sqPx, from.second * sqPx), sqPx, alpha = 1f - t)
                        from == null && to != null -> drawPiece(img, Offset(to.first * sqPx, to.second * sqPx), sqPx, alpha = t)
                        from != null && to != null -> {
                            val x = from.first + (to.first - from.first) * t
                            val y = from.second + (to.second - from.second) * t
                            drawPiece(img, Offset(x * sqPx, y * sqPx), sqPx)
                        }
                    }
                }
            }
            // Arrows and circles.
            for (cir in circles) {
                val s = Sq.of(cir.square) ?: continue
                val (c, r) = toVisual(s, orientation)
                drawCircle(cir.color.copy(alpha = cir.color.alpha * 0.9f), sqPx * 0.455f, Offset((c + 0.5f) * sqPx, (r + 0.5f) * sqPx), style = Stroke(sqPx * 0.075f))
            }
            for (a in arrows) drawArrow(a, orientation, sqPx)
            // Badges.
            for (b in badges) drawBadge(b, orientation, sqPx, measurer, dark)
            // The dragged piece floats above the finger (bigger, like the web's touch drag).
            val df = dragFrom
            if (df != null && !blindfold) {
                val p = placement[df]
                val img = p?.let { images[it.code] }
                if (img != null) {
                    val s = sqPx * 1.6f
                    drawPiece(img, Offset(dragPos.x - s / 2, dragPos.y - s * 0.85f), s)
                }
            }
        }

        // Promotion picker: the four pieces in a column from the promotion square.
        val promoOptions = promo
        val pp = premovePromo
        if ((promoOptions != null || pp != null) && art != null) {
            val toName = promoOptions?.first()?.to ?: pp!!.second
            val fromName = promoOptions?.first()?.from ?: pp!!.first
            val side = placement[Sq.of(fromName) ?: 0]?.side ?: turn
            PromotionPicker(
                to = toName,
                side = side,
                orientation = orientation,
                sqPx = sqPx,
                images = images,
                onPick = { role ->
                    if (promoOptions != null) {
                        promo = null
                        promoOptions.firstOrNull { it.promotion == role }?.let { currentOnMove?.invoke(it) }
                    } else {
                        premovePromo = null
                        currentOnPremove?.invoke(Premove(fromName, toName, role))
                    }
                },
                onCancel = {
                    promo = null
                    premovePromo = null
                    droppedAt = null
                },
            )
        }

        // Accessibility: one node per square, in visual order, with the web's labels.
        Box(Modifier.fillMaxSize()) {
            for (r in 0 until 8) for (c in 0 until 8) {
                val sq = fromVisual(c, r, orientation)
                val name = Sq.name(sq)
                val p = placement[sq]
                val label = if (p != null && !blindfold) {
                    i18n.t("a11y.square.piece", "square" to name, "piece" to i18n.t("a11y.coloredPieces.${p.code}"))
                } else {
                    i18n.t("a11y.square.empty", "square" to name)
                }
                val states = buildList {
                    if (selected == sq) add(i18n.t("a11y.square.selected"))
                    if (sq in selTargets) add(i18n.t(if (p != null) "a11y.square.canCapture" else "a11y.square.canMove"))
                    if (inCheck && p?.type == 'k' && p.side == turn) add(i18n.t("a11y.square.inCheck"))
                    if (lastMove != null && (lastMove.first == name || lastMove.second == name)) add(i18n.t("a11y.square.lastMove"))
                    if (premove != null && (premove.from == name || premove.to == name)) add(i18n.t("a11y.square.premove"))
                }.joinToString(", ")
                val sizeDp = with(density) { sqPx.toDp() }
                Box(
                    Modifier
                        .offset { IntOffset((c * sqPx).roundToInt(), (r * sqPx).roundToInt()) }
                        .size(sizeDp)
                        // Semantics only (no pointer handling): touches go to the board canvas below,
                        // TalkBack gets a node per square with a click action.
                        .semantics {
                            contentDescription = label
                            if (states.isNotEmpty()) stateDescription = states
                            this.selected = selected == sq
                            if (interactive || premoveActive || onSquareClick != null) {
                                role = Role.Button
                                onClick {
                                    tap(sq)
                                    true
                                }
                            }
                        },
                )
            }
        }
    }
}

private fun DrawScope.drawPiece(img: ImageBitmap, topLeft: Offset, size: Float, alpha: Float = 1f) {
    drawImage(
        img,
        srcOffset = IntOffset.Zero,
        srcSize = androidx.compose.ui.unit.IntSize(img.width, img.height),
        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
        dstSize = androidx.compose.ui.unit.IntSize(size.roundToInt(), size.roundToInt()),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

/** Visual column/row (0,0 = top-left) of a square for an orientation. */
internal fun toVisual(sq: Int, o: Side): Pair<Int, Int> =
    if (o == Side.White) Sq.file(sq) to 7 - Sq.rank(sq) else 7 - Sq.file(sq) to Sq.rank(sq)

internal fun fromVisual(c: Int, r: Int, o: Side): Int =
    if (o == Side.White) (7 - r) * 8 + c else r * 8 + (7 - c)

/**
 * Old → new placement as animations: the last move's piece slides from→to (promotions too), other
 * moved pieces (castling rook) slide from the nearest vacated square, leftovers fade out / in.
 */
internal fun diffPlacements(old: Array<Piece?>, new: Array<Piece?>, hint: Pair<Int?, Int?>?): List<Anim> {
    val vacated = (0 until 64).filter { old[it] != null && old[it] != new[it] }.toMutableList()
    val arrived = (0 until 64).filter { new[it] != null && old[it] != new[it] }.toMutableList()
    if (vacated.size + arrived.size > 12) return emptyList() // an unrelated position: just show it
    val out = mutableListOf<Anim>()
    val (hf, ht) = hint ?: (null to null)
    if (hf != null && ht != null && hf in vacated && ht in arrived && old[hf]?.side == new[ht]?.side) {
        out += Anim(new[ht]!!, hf, ht)
        vacated -= hf
        arrived -= ht
    }
    for (a in arrived.toList()) {
        val p = new[a]!!
        val v = vacated.filter { old[it] == p }.minByOrNull { max(abs(Sq.file(it) - Sq.file(a)), abs(Sq.rank(it) - Sq.rank(a))) } ?: continue
        out += Anim(p, v, a)
        vacated -= v
        arrived -= a
    }
    for (v in vacated) out += Anim(old[v]!!, v, null, fadeOut = true)
    for (a in arrived) out += Anim(new[a]!!, null, a)
    return out
}

/** The landing sound for a position change (web `_soundForTransition`). */
internal fun soundForTransition(prev: Array<Piece?>, now: Array<Piece?>, lastMove: Pair<String, String>, inCheck: Boolean): String {
    if (inCheck) return "check"
    val from = Sq.of(lastMove.first) ?: return "move"
    val to = Sq.of(lastMove.second) ?: return "move"
    val moved = prev[from]
    val landed = now[to]
    if (moved?.type == 'p' && landed != null && landed.type != 'p') return "promote"
    if (moved?.type == 'k' && abs(Sq.file(from) - Sq.file(to)) >= 2) return "castle"
    val victim = prev[to]
    if (victim != null && moved != null && victim.side != moved.side) return "capture"
    if (moved?.type == 'p' && Sq.file(from) != Sq.file(to) && victim == null) return "capture"
    return "move"
}

private fun DrawScope.drawArrow(a: Arrow, o: Side, sq: Float) {
    val f = Sq.of(a.from) ?: return
    val t = Sq.of(a.to) ?: return
    if (f == t) return
    val (fc, fr) = toVisual(f, o)
    val (tc, tr) = toVisual(t, o)
    val x1 = fc + 0.5f
    val y1 = fr + 0.5f
    val x2 = tc + 0.5f
    val y2 = tr + 0.5f
    val dx = tc - fc
    val dy = tr - fr
    val shaft = 0.2f
    val headW = 0.5f
    val headL = 0.42f
    val knight = (abs(dx) == 1 && abs(dy) == 2) || (abs(dx) == 2 && abs(dy) == 1)
    val pts: List<Offset>
    val ux: Float
    val uy: Float
    if (knight) {
        val cx = if (abs(dx) == 2) x2 else x1
        val cy = if (abs(dx) == 2) y1 else y2
        val lx = x2 - cx
        val ly = y2 - cy
        val len = hypot(lx, ly)
        ux = lx / len
        uy = ly / len
        val sx = x1 + Math.signum(cx - x1) * 0.25f
        val sy = y1 + Math.signum(cy - y1) * 0.25f
        pts = listOf(Offset(sx, sy), Offset(cx, cy), Offset(x2 - ux * headL, y2 - uy * headL))
    } else {
        val len = hypot(x2 - x1, y2 - y1)
        ux = (x2 - x1) / len
        uy = (y2 - y1) / len
        pts = listOf(Offset(x1 + ux * 0.25f, y1 + uy * 0.25f), Offset(x2 - ux * headL, y2 - uy * headL))
    }
    val color = a.color.copy(alpha = a.color.alpha * 0.85f)
    val line = Path().apply {
        moveTo(pts[0].x * sq, pts[0].y * sq)
        for (p in pts.drop(1)) lineTo(p.x * sq, p.y * sq)
    }
    drawPath(line, color, style = Stroke(shaft * sq, cap = StrokeCap.Butt, join = StrokeJoin.Round))
    val b = pts.last()
    val px = -uy
    val py = ux
    val head = Path().apply {
        moveTo(x2 * sq, y2 * sq)
        lineTo((b.x + px * headW / 2) * sq, (b.y + py * headW / 2) * sq)
        lineTo((b.x - px * headW / 2) * sq, (b.y - py * headW / 2) * sq)
        close()
    }
    drawPath(head, color)
}

private fun DrawScope.drawBadge(b: Badge, o: Side, sq: Float, measurer: androidx.compose.ui.text.TextMeasurer, dark: Boolean) {
    val s = Sq.of(b.square) ?: return
    val meta = Classification.of(b.classification) ?: return
    val (c, r) = toVisual(s, o)
    val size = (sq * 0.384f).coerceIn(16f * density, 34f * density)
    var cx = (c + 1) * sq - size * 0.62f + size / 2
    var cy = r * sq - size * 0.38f + size / 2
    if (c == 7) cx = (c + 1) * sq - size * 0.92f + size / 2
    if (r == 0) cy = r * sq - size * 0.06f + size / 2
    val center = Offset(cx, cy)
    drawCircle(Color(0x73000000), size / 2, center + Offset(0f, density))
    drawCircle(meta.color(dark), size / 2, center)
    drawCircle(Color(0xEBFFFFFF), size / 2 - density, center, style = Stroke(2 * density))
    val fs = size * (if (meta.symbol.length > 1 && !meta.emoji) 0.42f else 0.5f)
    val layout = measurer.measure(
        meta.symbol,
        TextStyle(fontFamily = Inter, fontWeight = FontWeight.Black, fontSize = (fs / density / fontScale).sp, color = if (dark) Color(0xFF111417) else Color.White),
    )
    withTransform({ translate(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f) }) {
        drawText(layout)
    }
}

/** Move classifications (web `ui.js` CLS): symbol and colour. */
enum class Classification(val key: String, val symbol: String, private val darkColor: Color, private val lightColor: Color, val emoji: Boolean = false) {
    Brilliant("brilliant", "!!", Color(0xFF26C2A3), Color(0xFF0C7462)),
    Great("great", "!", Color(0xFF5C8BB0), Color(0xFF2F6A9A)),
    Best("best", "★", Color(0xFF81B64C), Color(0xFF3F7A1F)),
    Excellent("excellent", "👍", Color(0xFF96BC4B), Color(0xFF4A7518), emoji = true),
    Good("good", "✓", Color(0xFF96AF8B), Color(0xFF55705A)),
    Book("book", "📖", Color(0xFFA88865), Color(0xFF7A5A3A), emoji = true),
    Inaccuracy("inaccuracy", "?!", Color(0xFFF7C631), Color(0xFF7F6200)),
    Mistake("mistake", "?", Color(0xFFFFA459), Color(0xFFA34F00)),
    Miss("miss", "✗", Color(0xFFFF7769), Color(0xFFB3362B)),
    Blunder("blunder", "??", Color(0xFFFA412D), Color(0xFFC42B1C)),
    Forced("forced", "→", Color(0xFF96AF8B), Color(0xFF55705A)),
    ;

    fun color(dark: Boolean): Color = if (dark) darkColor else lightColor

    companion object {
        fun of(key: String?): Classification? = entries.firstOrNull { it.key == key?.lowercase() }
    }
}

@Composable
private fun PromotionPicker(
    to: String,
    side: Side,
    orientation: Side,
    sqPx: Float,
    images: Map<String, ImageBitmap>,
    onPick: (Char) -> Unit,
    onCancel: () -> Unit,
) {
    val density = LocalDensity.current
    val i18n = LocalI18n.current
    val toSq = Sq.of(to) ?: return
    val (c, r) = toVisual(toSq, orientation)
    val downward = r == 0
    val sizeDp = with(density) { sqPx.toDp() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x73000000), RoundedCornerShape(4.dp))
            .clickable(interactionSource = null, indication = null, onClick = onCancel),
    ) {
        val top = if (downward) 0f else (r - 3) * sqPx
        Column(
            Modifier
                .offset { IntOffset((c * sqPx).roundToInt(), top.roundToInt()) }
                .clip(RoundedCornerShape(sizeDp / 2))
                .background(Color(0xFFF4F4F2)),
        ) {
            val roles = if (downward) listOf('q', 'n', 'r', 'b') else listOf('b', 'r', 'n', 'q')
            for (role in roles) {
                val code = "${side.code}${role.uppercaseChar()}"
                val name = i18n.t("a11y.coloredPieces.$code")
                Box(
                    Modifier
                        .size(sizeDp)
                        .semantics { contentDescription = name }
                        .clickable(role = Role.Button) { onPick(role) },
                    contentAlignment = Alignment.Center,
                ) {
                    images[code]?.let { img ->
                        Canvas(Modifier.size(sizeDp)) { drawPiece(img, Offset.Zero, size.width) }
                    }
                }
            }
        }
    }
}
