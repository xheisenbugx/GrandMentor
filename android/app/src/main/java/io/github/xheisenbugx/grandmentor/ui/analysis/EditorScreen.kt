package io.github.xheisenbugx.grandmentor.ui.analysis

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.board.PieceArt
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private const val LONG_PRESS_MS = 500L

/** A piece being dragged: from a board square or (from = null) from the palette. */
@Stable
private class EdDrag(val code: String, val from: String?) {
    var pos by mutableStateOf(Offset.Zero)
}

/** Layout coordinates shared by the board, palettes and the drag ghost (not state: no recomposition). */
private class EdGeo {
    var root: LayoutCoordinates? = null
    var board: LayoutCoordinates? = null
}

/**
 * `#/editor[?fen=<FEN>][&orientation=black]` (web `pages/editor.js` + `components/editor.js`):
 * piece palettes, tap / drag / long-press editing, side to move, castling, en passant, FEN in
 * and out, validation, and the analyse / play / copy / share actions.
 */
@Composable
fun EditorScreen(match: Match) {
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val announcer = LocalAnnouncer.current
    val linkFen = match.params["fen"]?.trim()?.takeIf { it.isNotEmpty() }
    var pos by remember { mutableStateOf(linkFen?.let(::parseEditorFen) ?: parseEditorFen(START_FEN)!!) }
    var orientation by remember { mutableStateOf(if (match.params["orientation"] == "black") Side.Black else Side.White) }
    var tool by remember { mutableStateOf("move") }
    var drag by remember { mutableStateOf<EdDrag?>(null) }
    val geo = remember { EdGeo() }
    LaunchedEffect(Unit) {
        if (linkFen != null && parseEditorFen(linkFen) == null) toaster.show(i18n.t("editor.linkInvalid"), ToastKind.Warning)
    }
    val locale = Locale.forLanguageTag(i18n.language.locale)
    val errors = remember(pos, i18n) { positionErrors(pos, i18n, formatList = { formatList(it, locale) }) }
    val over = remember(pos, errors) { if (errors.isEmpty()) editorGameOver(pos.fen()) else null }
    fun announce(msg: String) { announcer?.announce(msg) }

    val currentPos by rememberUpdatedState(pos)
    val currentTool by rememberUpdatedState(tool)
    val currentI18n by rememberUpdatedState(i18n)
    val currentOrientation by rememberUpdatedState(orientation)
    val ops = remember {
        EditorOps(
            get = { currentPos },
            set = { pos = it },
            tool = { currentTool },
            i18n = { currentI18n },
            announce = { announcer?.announce(it) },
            orientation = { currentOrientation },
        )
    }

    val prefs = LocalBoardPrefs.current
    val c = gm
    FixedPage {
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { geo.root = it }) {
        val wide = maxWidth >= 760.dp
        val pad = if (wide) Space.s6 else Space.s3
        val toolSize: Dp = if (wide) 46.dp else minOf(44.dp, (maxWidth - pad * 2 - 40.dp) / 7)
        val boardSize: Dp = if (wide) {
            minOf(maxHeight - toolSize * 2 - 120.dp, maxWidth - 340.dp - pad * 3).coerceIn(260.dp, 640.dp)
        } else {
            minOf(maxWidth - pad * 2, 560.dp)
        }
        val images = rememberPieceImages(prefs.pieceSet, with(LocalDensity.current) { (boardSize / 8).roundToPx() })
        val shownFen = drag?.let { d -> if (d.from != null) pos.put(d.from, null).displayFen() else null } ?: pos.displayFen()

        val boardColumn: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                val board: @Composable () -> Unit = {
                    EditorBoard(shownFen, orientation, boardSize, geo, ops, onDrag = { drag = it })
                }
                val paletteB: @Composable () -> Unit = { Palette('b', tool, toolSize, boardSize, images, geo, onTool = { tool = it; announce(toolHint(i18n, it)) }, onDrag = { drag = it }, ops = ops) }
                val paletteW: @Composable () -> Unit = { Palette('w', tool, toolSize, boardSize, images, geo, onTool = { tool = it; announce(toolHint(i18n, it)) }, onDrag = { drag = it }, ops = ops) }
                if (wide) {
                    paletteB(); board(); paletteW()
                } else {
                    board(); paletteW(); paletteB()
                }
                Text(
                    toolHint(i18n, tool),
                    fontSize = FontSize.sm, color = c.textSubtle, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = boardSize).heightIn(min = 20.dp),
                )
            }
        }
        val side: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    Text(
                        t("editor.heading"), fontSize = if (wide) FontSize.x2l else FontSize.xl, fontWeight = FontWeight.Black, color = c.text,
                        letterSpacing = (-0.4).sp, modifier = Modifier.semantics { heading() },
                    )
                    Text(t("editor.subtitle"), fontSize = FontSize.sm, color = c.textSubtle)
                }
                Controls(pos, errors, over, onPos = { pos = it }, onFlip = {
                    orientation = orientation.other
                    announce(i18n.t(if (orientation == Side.White) "editor.announce.flippedWhite" else "editor.announce.flippedBlack"))
                }, onAnnounce = ::announce)
                EditorActions(pos, orientation, errors, over)
            }
        }

        if (wide) {
            Row(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = pad, vertical = Space.s4),
                horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
            ) {
                boardColumn()
                side(Modifier.width(340.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = drag == null).padding(horizontal = pad, vertical = Space.s2),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                boardColumn()
                side(Modifier.widthIn(max = boardSize).fillMaxWidth())
            }
        }

        // The dragged piece follows the finger, lifted above it like the web's ghost.
        drag?.let { d ->
            val img = images?.get(d.code)
            if (img != null) {
                val sq = boardSize / 8
                val ghost = sq * 1.5f
                val density = LocalDensity.current
                val halfPx = with(density) { (ghost / 2).toPx() }
                val liftPx = with(density) { (sq * 0.4f).toPx() }
                Image(
                    img, null,
                    Modifier
                        .offset { IntOffset((d.pos.x - halfPx).roundToInt(), (d.pos.y - halfPx - liftPx).roundToInt()) }
                        .size(ghost),
                )
            }
        }
    }
    }
}

/** Hint under the board for the selected tool (web `setTool`). */
private fun toolHint(i18n: I18n, tool: String): String = when (tool) {
    "move" -> i18n.t("editor.hints.move")
    "erase" -> i18n.t("editor.hints.erase")
    else -> i18n.t("editor.hints.piece", "piece" to coloredPiece(i18n, tool))
}

/** `Intl.ListFormat` (long conjunction) in the UI language. */
private fun formatList(items: List<String>, locale: Locale): String =
    runCatching { android.icu.text.ListFormatter.getInstance(locale).format(items) }.getOrDefault(items.joinToString(", "))

/** Board edits shared by taps, drags and long presses (web `_applyTool`, `_remove`, drop). */
private class EditorOps(
    val get: () -> EditorPos,
    val set: (EditorPos) -> Unit,
    val tool: () -> String,
    val i18n: () -> I18n,
    val announce: (String) -> Unit,
    val orientation: () -> Side,
) {
    fun applyTool(sq: String) {
        val p = get()
        val cur = p.at(sq)
        val t = tool()
        val i = i18n()
        if (t == "erase") {
            if (cur == null) return
            set(p.put(sq, null))
            announce(i.t("editor.announce.removed", "piece" to coloredPiece(i, cur), "square" to sq))
        } else if (t != "move") {
            if (cur == t) {
                set(p.put(sq, null))
                announce(i.t("editor.announce.removed", "piece" to coloredPiece(i, cur), "square" to sq))
            } else {
                set(p.put(sq, t))
                announce(i.t("editor.announce.placed", "piece" to coloredPiece(i, t), "square" to sq))
            }
        } else if (cur == null) {
            announce(i.t("editor.announce.emptyHint", "square" to sq))
        }
    }

    fun remove(sq: String) {
        val p = get()
        val cur = p.at(sq) ?: return
        set(p.put(sq, null))
        val i = i18n()
        announce(i.t("editor.announce.removed", "piece" to coloredPiece(i, cur), "square" to sq))
    }

    /** End of a drag: [to] = square under the finger, null = off the board (removes it). */
    fun drop(d: EdDrag, to: String?) {
        val i = i18n()
        var p = get()
        if (d.from != null) p = p.put(d.from, null)
        if (to != null) {
            set(p.put(to, d.code))
            announce(i.t("editor.announce.placed", "piece" to coloredPiece(i, d.code), "square" to to))
        } else {
            set(p)
            if (d.from != null) announce(i.t("editor.announce.removed", "piece" to coloredPiece(i, d.code), "square" to d.from))
        }
    }
}

/** Square under [rootPos] (root coordinates), or null when off the board. */
private fun squareAt(geo: EdGeo, rootPos: Offset, orientation: Side): String? {
    val b = geo.board ?: return null
    val r = geo.root ?: return null
    if (!b.isAttached || !r.isAttached) return null
    val p = b.localPositionOf(r, rootPos)
    val w = b.size.width.toFloat()
    val h = b.size.height.toFloat()
    if (w <= 0f || p.x < 0 || p.y < 0 || p.x >= w || p.y >= h) return null
    val col = minOf(7, (p.x / w * 8).toInt())
    val row = minOf(7, (p.y / h * 8).toInt())
    return if (orientation == Side.White) "${'a' + col}${8 - row}" else "${'a' + (7 - col)}${row + 1}"
}

private fun toRoot(geo: EdGeo, local: LayoutCoordinates?, p: Offset): Offset {
    val r = geo.root ?: return p
    val l = local ?: return p
    return if (r.isAttached && l.isAttached) r.localPositionOf(l, p) else p
}

/** Follows the pointer until it is released: true = released, false = cancelled. */
private suspend fun AwaitPointerEventScope.trackDrag(id: PointerId, pass: PointerEventPass, onMove: (Offset) -> Unit): Boolean {
    while (true) {
        val ev = awaitPointerEvent(pass)
        val ch = ev.changes.firstOrNull { it.id == id } ?: return false
        ch.consume()
        if (!ch.pressed) return true
        onMove(ch.position)
    }
}

@Composable
private fun EditorBoard(fen: String, orientation: Side, size: Dp, geo: EdGeo, ops: EditorOps, onDrag: (EdDrag?) -> Unit) {
    val i18n = LocalI18n.current
    val currentOrientation by rememberUpdatedState(orientation)
    Box(
        Modifier
            .size(size)
            .shadow(4.dp, RoundedCornerShape(Radius.xs))
            .onGloballyPositioned { geo.board = it }
            .semantics { contentDescription = i18n.t("editor.boardLabel") }
            // Initial pass: the editor owns every touch; the view-only board never sees them.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val local = geo.board
                    val sq = squareAt(geo, toRoot(geo, local, down.position), currentOrientation) ?: return@awaitEachGesture
                    val code = ops.get().at(sq)
                    if (code == null) {
                        // Wait for the release so a slide does not count twice, then apply the tool.
                        trackDrag(down.id, PointerEventPass.Initial) {}
                        ops.applyTool(sq)
                        return@awaitEachGesture
                    }
                    val slop = viewConfiguration.touchSlop
                    var last = down.position
                    val outcome: String? = withTimeoutOrNull(LONG_PRESS_MS) {
                        var r: String? = null
                        while (r == null) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null) {
                                r = "cancel"
                            } else {
                                ch.consume()
                                last = ch.position
                                if (!ch.pressed) r = "tap" else if ((ch.position - down.position).getDistance() > slop) r = "drag"
                            }
                        }
                        r
                    }
                    when (outcome) {
                        null -> {
                            ops.remove(sq)
                            trackDrag(down.id, PointerEventPass.Initial) {}
                        }
                        "tap" -> ops.applyTool(sq)
                        "drag" -> {
                            val d = EdDrag(code, sq)
                            d.pos = toRoot(geo, local, last)
                            onDrag(d)
                            var end = d.pos
                            val released = trackDrag(down.id, PointerEventPass.Initial) { p -> end = toRoot(geo, local, p); d.pos = end }
                            onDrag(null)
                            if (released) ops.drop(d, squareAt(geo, end, currentOrientation)) else Unit
                        }
                        else -> Unit
                    }
                }
            },
    ) {
        ChessBoard(
            fen = fen,
            modifier = Modifier.fillMaxSize(),
            orientation = orientation,
            onSquareClick = { sq -> ops.applyTool(sq) },
            animate = false,
            sounds = false,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Palette(
    color: Char,
    tool: String,
    toolSize: Dp,
    maxWidth: Dp,
    images: Map<String, ImageBitmap>?,
    geo: EdGeo,
    onTool: (String) -> Unit,
    onDrag: (EdDrag?) -> Unit,
    ops: EditorOps,
) {
    val c = gm
    val i18n = LocalI18n.current
    val label = t("editor.palette.$color")
    FlowRow(
        Modifier
            .widthIn(max = maxWidth)
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surfaceSunken)
            .padding(4.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (p in EDITOR_PIECES) {
            val code = "$color$p"
            PieceTool(code, tool == code, toolSize, images?.get(code), coloredPiece(i18n, code).replaceFirstChar { it.titlecase(Locale.forLanguageTag(i18n.language.locale)) }, geo, onTool, onDrag, ops)
        }
        val special = if (color == 'w') "move" else "erase"
        val on = tool == special
        val tlabel = t(if (special == "move") "editor.tools.move" else "editor.tools.erase")
        Box(
            Modifier
                .size(toolSize)
                .clip(RoundedCornerShape(Radius.sm))
                .background(if (on) c.primarySoft else Color.Transparent)
                .border(2.dp, if (on) c.primary else Color.Transparent, RoundedCornerShape(Radius.sm))
                .clickable(role = Role.Button) { onTool(special) }
                .semantics { contentDescription = tlabel; selected = on },
            contentAlignment = Alignment.Center,
        ) {
            Icon(GmIcons.icon(if (special == "move") "grid" else "trash"), null, tint = if (on) c.primaryText else c.textMuted, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun PieceTool(
    code: String,
    on: Boolean,
    size: Dp,
    img: ImageBitmap?,
    label: String,
    geo: EdGeo,
    onTool: (String) -> Unit,
    onDrag: (EdDrag?) -> Unit,
    ops: EditorOps,
) {
    val c = gm
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentOnTool by rememberUpdatedState(onTool)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (on) c.primarySoft else Color.Transparent)
            .border(2.dp, if (on) c.primary else Color.Transparent, RoundedCornerShape(Radius.sm))
            .onGloballyPositioned { coords = it }
            .semantics {
                contentDescription = label
                selected = on
                role = Role.Button
                onClick { currentOnTool(code); true }
            }
            .pointerInput(code) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val slop = viewConfiguration.touchSlop
                    var dragObj: EdDrag? = null
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            ch.consume()
                            val d = dragObj
                            if (d == null) {
                                currentOnTool(code)
                            } else {
                                onDrag(null)
                                ops.drop(d, squareAt(geo, d.pos, ops.orientation()))
                            }
                            return@awaitEachGesture
                        }
                        if (dragObj == null && (ch.position - down.position).getDistance() > slop) {
                            dragObj = EdDrag(code, null).also { onDrag(it) }
                        }
                        if (dragObj != null) {
                            ch.consume()
                            dragObj.pos = toRoot(geo, coords, ch.position)
                        }
                    }
                    if (dragObj != null) onDrag(null)
                }
            }
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) Image(img, null, Modifier.fillMaxSize())
    }
}

/** Piece bitmaps of [set] at [px], rendered off the main thread and shared with the board cache. */
@Composable
private fun rememberPieceImages(set: String, px: Int): Map<String, ImageBitmap>? {
    val art = LocalPieceArt.current
    val size = px.coerceAtLeast(16)
    val state by produceState(cachedImages(art, set, size), set, size) {
        val a = art ?: return@produceState
        if (value == null) value = withContext(Dispatchers.Default) { a.load(set, size) }
    }
    return state
}

private fun cachedImages(art: PieceArt?, set: String, px: Int): Map<String, ImageBitmap>? {
    art ?: return null
    val out = HashMap<String, ImageBitmap>(12)
    for (code in PieceArt.CODES) out[code] = art.cached(set, code, px) ?: return null
    return out
}

// ---- Side column ----------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Controls(pos: EditorPos, errors: List<String>, over: String?, onPos: (EditorPos) -> Unit, onFlip: () -> Unit, onAnnounce: (String) -> Unit) {
    val c = gm
    val i18n = LocalI18n.current
    val focus = LocalFocusManager.current
    val fen = pos.fen()
    var text by remember { mutableStateOf(fen) }
    var focused by remember { mutableStateOf(false) }
    var fenMsg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(fen) {
        if (!focused) {
            text = fen
            fenMsg = null
        }
    }
    GmCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s1), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                GmButton(t("editor.startPos"), {
                    parseEditorFen(START_FEN)?.let(onPos)
                    onAnnounce(i18n.t("editor.announce.start"))
                }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
                GmButton(t("editor.clear"), {
                    onPos(EditorPos.empty(pos.turn))
                    onAnnounce(i18n.t("editor.announce.cleared"))
                }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"))
                GmButton(t("editor.flip"), onFlip, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("flip"))
            }
            Column {
                FieldLabel(t("editor.sideToMove"))
                Segmented(listOf('w' to t("editor.whiteToMove"), 'b' to t("editor.blackToMove")), pos.turn, { onPos(pos.withTurn(it)) }, block = true, modifier = Modifier.fillMaxWidth())
            }
            Column {
                FieldLabel(t("editor.castlingRights"))
                val ok = edPossibleCastling(pos.arr.toTypedArray())
                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    for (row in listOf(listOf('K', 'Q'), listOf('k', 'q'))) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                            for (ch in row) {
                                val enabled = ok[ch] == true
                                CastleToggle(
                                    t("editor.castle.${if (ch.isUpperCase()) "w" else "b"}${ch.uppercaseChar()}"),
                                    pressed = enabled && ch in pos.castling,
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) { onPos(pos.toggleCastle(ch)) }
                            }
                        }
                    }
                }
                Text(t("editor.castleNote"), fontSize = FontSize.xs, color = c.textSubtle, modifier = Modifier.padding(top = Space.s2))
            }
            Column {
                FieldLabel(t("editor.enPassant"))
                val cands = epCandidates(pos.arr.toTypedArray(), pos.turn)
                val cur = pos.epStr()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(Modifier.alpha(if (cands.isEmpty()) .6f else 1f), active = cur == "-", onClick = { onPos(pos.copy(ep = "-")) }, contentDescription = t("editor.noEnPassant")) {
                        Text(t("editor.noEnPassant"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                    }
                    for (sq in cands) {
                        Chip(active = cur == sq, onClick = { onPos(pos.copy(ep = sq)) }, contentDescription = sq) {
                            Text(sq, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
                        }
                    }
                }
            }
            Column {
                FieldLabel(t("editor.fen"))
                GmTextField(
                    value = text,
                    onValueChange = { v ->
                        text = v.take(120)
                        val p = parseEditorFen(text)
                        if (p == null) {
                            fenMsg = i18n.t(if (text.isNotBlank()) "editor.fenUnreadable" else "editor.fenEmpty")
                        } else {
                            fenMsg = null
                            onPos(p)
                        }
                    },
                    label = t("editor.fen"),
                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                        focused = it.isFocused
                        if (!it.isFocused) {
                            text = pos.fen()
                            fenMsg = null
                        }
                    },
                    mono = true,
                    small = true,
                    isError = fenMsg != null,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
                fenMsg?.let {
                    Text(it, fontSize = FontSize.sm, color = c.dangerText, modifier = Modifier.padding(top = Space.s1).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                when {
                    errors.isNotEmpty() -> Callout(CalloutKind.Danger) {
                        Text(t("editor.invalidTitle"), fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, color = c.text)
                        for (e in errors) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("•", fontSize = FontSize.sm, color = c.text)
                                Text(e, fontSize = FontSize.sm, color = c.text)
                            }
                        }
                    }
                    over != null -> Callout(CalloutKind.Warning) { Text(t("editor.over.$over"), fontSize = FontSize.sm, color = c.text) }
                    else -> Callout(CalloutKind.Success) {
                        Text(t(if (pos.turn == 'w') "editor.validWhite" else "editor.validBlack"), fontSize = FontSize.sm, color = c.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun CastleToggle(label: String, pressed: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier
            .heightIn(min = 40.dp)
            .alpha(if (enabled) 1f else .5f)
            .clip(shape)
            .background(if (pressed) c.primarySoft else c.surfaceSunken)
            .border(1.dp, if (pressed) c.primary else c.divider, shape)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .semantics {
                stateDescription = if (pressed) "✓" else ""
                selected = pressed
                if (!enabled) disabled()
            }
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(GmIcons.icon("check"), null, tint = if (pressed) c.primaryText else Color.Transparent, modifier = Modifier.size(16.dp))
        Text(label, fontSize = FontSize.sm, color = if (pressed) c.text else c.textMuted)
    }
}

@Composable
private fun EditorActions(pos: EditorPos, orientation: Side, errors: List<String>, over: String?) {
    val c = gm
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    var botColor by remember { mutableStateOf<Char?>(null) }
    val fen = pos.fen()
    val valid = errors.isEmpty()
    val blocked = if (!valid) t("editor.actions.fixFirst") else if (over != null) t("editor.actions.overNoPlay") else ""
    val color = botColor ?: pos.turn
    val enc = Uri.encode(fen)
    fun guard(disabled: Boolean, run: () -> Unit) {
        if (disabled) toaster.show(blocked.ifEmpty { i18n.t("editor.actions.fixFirst") }, ToastKind.Warning) else run()
    }
    GmCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            FieldLabel(t("editor.actions.title"))
            ActionButton(t("editor.actions.analyze"), "analysis", ButtonKind.Primary, disabled = !valid) {
                guard(!valid) {
                    val orient = if (orientation == Side.Black) "&orientation=black" else ""
                    nav.go("#/analysis?fen=$enc$orient")
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Segmented(listOf('w' to t("editor.actions.asWhite"), 'b' to t("editor.actions.asBlack")), color, { botColor = it }, block = true, modifier = Modifier.fillMaxWidth())
                ActionButton(t("editor.actions.playBot"), "robot", ButtonKind.Secondary, disabled = !valid || over != null) {
                    guard(!valid || over != null) { nav.go("#/play?fen=$enc&color=$color") }
                }
            }
            ActionButton(t("editor.actions.playFriend"), "users", ButtonKind.Secondary, disabled = !valid || over != null) {
                guard(!valid || over != null) { nav.go("#/local?fen=$enc") }
            }
            if (blocked.isNotEmpty()) {
                Text(blocked, fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                GmButton(t("editor.actions.copyFen"), {
                    copyToClipboard(context, fen)
                    toaster.show(i18n.t("editor.actions.fenCopied"), ToastKind.Success)
                }, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("copy"))
                GmButton(t("android.analysis.editor.share"), {
                    shareText(context, fen, i18n.t("editor.title"))
                }, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("share"))
            }
        }
    }
}

/** Full-width action that still answers taps while "disabled" (web `aria-disabled` + toast). */
@Composable
private fun ActionButton(text: String, icon: String, kind: ButtonKind, disabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().alpha(if (disabled) .55f else 1f)) {
        GmButton(text, onClick, Modifier.fillMaxWidth(), kind = kind, icon = GmIcons.icon(icon), block = true)
    }
}
