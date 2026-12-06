package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

private val PIECE_VALUES = mapOf('p' to 1, 'n' to 3, 'b' to 3, 'r' to 5, 'q' to 9, 'k' to 0)
private val START_COUNTS = linkedMapOf('p' to 8, 'b' to 2, 'n' to 2, 'r' to 2, 'q' to 1)
private val GLYPHS = mapOf(
    Side.White to mapOf('p' to "♙", 'n' to "♘", 'b' to "♗", 'r' to "♖", 'q' to "♕"),
    Side.Black to mapOf('p' to "♟", 'n' to "♞", 'b' to "♝", 'r' to "♜", 'q' to "♛"),
)

/** What [side] has captured (opponent pieces missing from the start, in web order) and its material lead. */
@Immutable data class Captures(val groups: List<Pair<Char, Int>>, val capturedSide: Side, val lead: Int)

/** Captured pieces and material lead for both sides from a FEN (web play.js `renderCaptures`). */
fun captures(fen: String): Map<Side, Captures> {
    val counts = mapOf(Side.White to IntArray(128), Side.Black to IntArray(128))
    for (p in parsePlacement(fen)) if (p != null) counts.getValue(p.side)[p.type.lowercaseChar().code]++
    val mat = Side.entries.associateWith { s -> PIECE_VALUES.entries.sumOf { (t, v) -> v * counts.getValue(s)[t.code] } }
    return Side.entries.associateWith { s ->
        val opp = s.other
        val groups = START_COUNTS.mapNotNull { (t, n) -> (n - counts.getValue(opp)[t.code]).takeIf { it > 0 }?.let { t to it } }
        Captures(groups, opp, maxOf(0, mat.getValue(s) - mat.getValue(opp)))
    }
}

/** The pieces row under a player's name: glyph groups and "+N". */
@Composable
fun CapturesRow(caps: Captures, modifier: Modifier = Modifier) {
    val c = gm
    Row(modifier.heightIn(min = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val white = caps.capturedSide == Side.White
        for ((t, n) in caps.groups) {
            Text(
                GLYPHS.getValue(caps.capturedSide).getValue(t).repeat(n),
                style = TextStyle(
                    fontSize = 16.sp,
                    lineHeight = 16.sp,
                    letterSpacing = (-0.28).em,
                    color = if (white) BoardColors.evalWhite else BoardColors.evalBlack,
                    shadow = Shadow(if (white) Color(0xCC000000) else Color(0x80FFFFFF), Offset.Zero, 2f),
                ),
                maxLines = 1,
            )
        }
        if (caps.lead > 0) Text("+${caps.lead}", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.textMuted)
    }
}

/** A round avatar: emoji / initial on the web's soft gradient. */
@Composable
fun Avatar(text: String, modifier: Modifier = Modifier, size: Int = 36) {
    val c = gm
    Box(
        modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(c.surface3, c.surface2)))
            .border(1.dp, c.divider, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = (size * 0.55f).sp, lineHeight = (size * 0.6f).sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1)
    }
}

/**
 * A player row above / below the board (web `.player-bar`): avatar, name, rating, captures and a
 * trailing slot (clock). [extra] sits after the name (e.g. "thinking" dots).
 */
@Composable
fun PlayerBar(
    name: String,
    avatar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    rating: String? = null,
    caps: Captures? = null,
    compact: Boolean = false,
    extra: @Composable RowScope.() -> Unit = {},
    trailing: @Composable () -> Unit = {},
) {
    val c = gm
    Row(
        modifier.fillMaxWidth().height(if (compact) 40.dp else 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        avatar()
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (rating != null) Text(rating, fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = c.textSubtle, maxLines = 1)
                extra()
            }
            if (caps != null) CapturesRow(caps) else Spacer(Modifier.height(0.dp))
        }
        trailing()
    }
}
