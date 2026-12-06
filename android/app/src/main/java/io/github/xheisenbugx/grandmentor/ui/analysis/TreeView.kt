package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.ui.game.formatSan
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/** A rendered piece of the move tree: a run of moves, or a nested variation. */
sealed interface TreeBlock {
    @Immutable data class Flow(val depth: Int, val tokens: List<TreeToken>) : TreeBlock
    @Immutable data class Variation(val depth: Int, val blocks: List<TreeBlock>) : TreeBlock
}

sealed interface TreeToken {
    @Immutable data class Num(val text: String) : TreeToken
    @Immutable data class Move(val id: Int, val san: String) : TreeToken
}

/**
 * Lays the tree out like the web (`renderLine`): the main line flows with move numbers; after a
 * move that has siblings, each sibling line becomes an indented variation and the main line
 * resumes with a fresh "N…" number.
 */
fun treeBlocks(tree: MoveTree): List<TreeBlock> {
    val first = tree.root.children.firstOrNull() ?: return emptyList()
    val out = ArrayList<TreeBlock>()
    renderLine(out, first, 0)
    return out
}

private fun renderLine(container: MutableList<TreeBlock>, start: TreeNode, depth: Int) {
    var flow = ArrayList<TreeToken>()
    var needNum = true
    var node: TreeNode? = start
    while (node != null) {
        val before = node.ply - 1
        if (before % 2 == 0) flow += TreeToken.Num("${before / 2 + 1}.") else if (needNum) flow += TreeToken.Num("${before / 2 + 1}…")
        flow += TreeToken.Move(node.id, node.san.orEmpty())
        needNum = false
        val p = node.parent!!
        if (p.children[0] === node && p.children.size > 1) {
            container += TreeBlock.Flow(depth, flow)
            for (i in 1 until p.children.size) {
                val sub = ArrayList<TreeBlock>()
                renderLine(sub, p.children[i], depth + 1)
                container += TreeBlock.Variation(minOf(depth + 1, 6), sub)
            }
            flow = ArrayList()
            needNum = true
        }
        node = node.children.firstOrNull()
    }
    if (flow.isNotEmpty()) container += TreeBlock.Flow(depth, flow)
}

/**
 * The move tree (web `.move-tree`); the current move is highlighted and, with [followCurrent],
 * brought into view. Turn that off when the tree is not in its own scroll box (the narrow page
 * scrolls as a whole): bringing it into view would scroll the board off screen on every move,
 * while the web only scrolls the tree's box.
 */
@Composable
fun MoveTreeView(blocks: List<TreeBlock>, currentId: Int, notation: String, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, followCurrent: Boolean = true) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(currentId, blocks, followCurrent) { if (followCurrent) runCatching { requester.bringIntoView() } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (b in blocks) Block(b, currentId, notation, onSelect, requester)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Block(b: TreeBlock, currentId: Int, notation: String, onSelect: (Int) -> Unit, requester: BringIntoViewRequester) {
    val c = gm
    when (b) {
        is TreeBlock.Flow -> FlowRow(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            val main = b.depth == 0
            for (tok in b.tokens) when (tok) {
                is TreeToken.Num -> Text(tok.text, fontSize = FontSize.sm, color = c.textSubtle, modifier = Modifier.padding(start = 4.dp, end = 1.dp))
                is TreeToken.Move -> {
                    val cur = tok.id == currentId
                    Box(
                        Modifier
                            .then(if (cur) Modifier.bringIntoViewRequester(requester) else Modifier)
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(if (cur) c.primaryFill else Color.Transparent)
                            .clickable(role = Role.Button) { onSelect(tok.id) }
                            .semantics { selected = cur; contentDescription = tok.san }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            formatSan(tok.san, notation),
                            fontSize = if (main) FontSize.md else FontSize.sm,
                            fontWeight = if (main) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (cur) Color.White else if (main) c.text else c.textMuted,
                        )
                    }
                }
            }
        }
        is TreeBlock.Variation -> {
            val line = c.borderStrong
            Column(
                Modifier
                    .padding(start = (minOf(b.depth, 4) * 10).dp, top = 4.dp, bottom = 6.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topEnd = Radius.sm, bottomEnd = Radius.sm))
                    .background(if (b.depth <= 1) c.surface2.copy(alpha = .6f) else Color.Transparent)
                    .drawBehind { drawRect(line, Offset.Zero, Size(2.dp.toPx(), size.height)) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                for (sub in b.blocks) Block(sub, currentId, notation, onSelect, requester)
            }
        }
    }
}

/** Empty tree: knight tile and the two hint lines. */
@Composable
fun MoveTreeEmpty(title: String, hint: String) {
    val c = gm
    Column(Modifier.fillMaxWidth().padding(vertical = Space.s6, horizontal = Space.s3), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.lg)).background(c.primarySoft), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon("knight"), null, tint = c.primaryText, modifier = Modifier.size(26.dp))
        }
        Text(title, fontSize = FontSize.sm, color = c.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(hint, fontSize = FontSize.xs, color = c.textSubtle, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
