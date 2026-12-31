package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.Classification
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import java.util.Locale

/** One entry of a move list: SAN and an optional classification (review). */
@Immutable data class ListedMove(val san: String, val classification: String? = null)

private val FIGURINES = mapOf('K' to '♔', 'Q' to '♕', 'R' to '♖', 'B' to '♗', 'N' to '♘')

/** "Nf3" → "♘f3" when [notation] is `figurine` (web `ui.formatSan`). */
fun formatSan(san: String, notation: String): String =
    if (notation != "figurine") san else san.map { FIGURINES[it] ?: it }.joinToString("")

/** Milliseconds → "m:ss" / "h:mm:ss"; under 10 s "0:07.3" with [tenths] (web `ui.formatClock`). */
fun formatClock(ms: Long, tenths: Boolean = true): String {
    val t = maxOf(0L, ms)
    val total = t / 1000
    val hh = total / 3600
    val mm = (total % 3600) / 60
    val ss = total % 60
    return when {
        hh > 0 -> String.format(Locale.ROOT, "%d:%02d:%02d", hh, mm, ss)
        tenths && t < 10_000 -> String.format(Locale.ROOT, "%d:%02d.%d", mm, ss, (t % 1000) / 100)
        else -> String.format(Locale.ROOT, "%d:%02d", mm, ss)
    }
}

/**
 * The move list (web `components/movelist.js`): numbered rows of White/Black moves, the current
 * ply highlighted and kept in view, classification dots. [strip] shows one sideways-scrolling
 * line (phones). [current] is a ply (0 = start); [onSelect] gets the ply of a tapped move.
 */
@Composable
fun MoveList(
    moves: List<ListedMove>,
    current: Int,
    onSelect: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    startColorBlack: Boolean = false,
    startMoveNumber: Int = 1,
    strip: Boolean = false,
    showClassifications: Boolean = true,
    emptyText: String? = null,
) {
    val c = gm
    val notation = LocalBoardPrefs.current.notation
    val shown = if (moves.size > 2000) moves.take(2000) else moves
    // Cells: a leading empty black cell when the game starts with Black to move.
    val offset = if (startColorBlack) 1 else 0
    val rows = (shown.size + offset + 1) / 2
    if (shown.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(Space.s4), contentAlignment = Alignment.Center) {
            Text(emptyText ?: LocalI18n.current.t("ui.movelist.empty"), color = c.textSubtle, fontSize = FontSize.sm)
        }
        return
    }
    if (strip) {
        val state = rememberLazyListState()
        val stripWidth by remember(state) { derivedStateOf { state.layoutInfo.viewportSize.width } }
        LaunchedEffect(current, shown.size, stripWidth) {
            val idx = (current - 1).coerceAtLeast(0)
            if (idx < shown.size) {
                // A phone strip between navigation buttons may fit only one annotated move.
                // Recheck its bounds after rotation, too.
                val layout = state.layoutInfo
                val cell = layout.visibleItemsInfo.firstOrNull { it.index == idx }
                if (cell == null || cell.offset < 0 || cell.offset + cell.size > layout.viewportEndOffset) {
                    state.animateScrollToItem(idx)
                }
            }
        }
        LazyRow(modifier.heightIn(min = 44.dp), state = state, contentPadding = PaddingValues(horizontal = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(shown) { i, m ->
                val absolute = i + offset
                val number = startMoveNumber + absolute / 2
                if (absolute % 2 == 0 || i == 0) {
                    Text(
                        if (absolute % 2 == 0) "$number." else "$number…",
                        color = c.textSubtle,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = FontSize.sm,
                        modifier = Modifier.padding(start = 6.dp, end = 2.dp),
                    )
                }
                MoveCell(m, i + 1, current == i + 1, notation, showClassifications, onSelect)
            }
        }
        return
    }
    val state = rememberLazyListState()
    LaunchedEffect(current, shown.size) {
        val row = ((current - 1 + offset).coerceAtLeast(0)) / 2
        if (row < rows) {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == row } || visible.lastOrNull()?.index == row) state.animateScrollToItem(maxOf(0, row - 3))
        }
    }
    LazyColumn(modifier, state = state) {
        items(rows) { r ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (r % 2 == 1) c.surface2 else Color.Transparent)
                    .heightIn(min = 32.dp)
                    .padding(horizontal = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${startMoveNumber + r}.", color = c.textSubtle, fontWeight = FontWeight.SemiBold, fontSize = FontSize.sm, modifier = Modifier.width(44.dp).padding(start = 4.dp))
                for (col in 0..1) {
                    val i = r * 2 + col - offset
                    Box(Modifier.weight(1f)) {
                        if (i in shown.indices) MoveCell(shown[i], i + 1, current == i + 1, notation, showClassifications, onSelect)
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.items(count: Int, content: @Composable (Int) -> Unit) =
    items(count, key = { it }) { content(it) }

@Composable
private fun MoveCell(m: ListedMove, ply: Int, current: Boolean, notation: String, showCls: Boolean, onSelect: ((Int) -> Unit)?) {
    val c = gm
    val i18n = LocalI18n.current
    val meta = if (showCls) Classification.of(m.classification) else null
    val clsColor = meta?.color(c.isDark)
    val tintSan = meta != null && meta.key !in setOf("best", "excellent", "good", "book", "forced")
    val primary = c.primary
    val label = if (meta != null) "${m.san}, ${i18n.t("ui.cls.${meta.key}.label")}" else m.san
    Row(
        Modifier
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (current) c.surface3 else Color.Transparent)
            .drawBehind { if (current) drawRect(primary, Offset(0f, size.height - 2.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 2.dp.toPx())) }
            .then(if (onSelect != null) Modifier.clickable(role = Role.Button) { onSelect(ply) } else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = current
            }
            .heightIn(min = 26.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (meta != null && clsColor != null) {
            if (meta.emoji) {
                Text(meta.symbol, fontSize = 11.sp)
            } else {
                Box(Modifier.size(16.dp).clip(CircleShape).background(clsColor), contentAlignment = Alignment.Center) {
                    Text(meta.symbol, fontSize = 9.sp, fontWeight = FontWeight.Black, color = if (c.isDark) Color(0xFF111417) else Color.White, letterSpacing = (-0.05).sp * 9)
                }
            }
        }
        Text(
            formatSan(m.san, notation),
            fontSize = FontSize.sm,
            fontWeight = FontWeight.SemiBold,
            color = if (tintSan && clsColor != null) clsColor else c.text,
            maxLines = 1,
            softWrap = false,
        )
    }
}

