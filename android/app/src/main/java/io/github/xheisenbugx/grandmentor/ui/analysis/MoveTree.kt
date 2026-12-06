package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One position of the analysis tree; [uci]/[san] are the move that led here (null at the root). */
class TreeNode internal constructor(
    val id: Int,
    var parent: TreeNode?,
    val fen: String,
    val san: String?,
    val uci: String?,
    val ply: Int,
) {
    val children: MutableList<TreeNode> = ArrayList(1)
}

/**
 * The analysis board's move tree (web analysis.js `MoveTree`): the first child is the main line,
 * the others are variations. Bounded to [MAX_NODES]. Not thread-safe; the screen mutates it on
 * the main thread and bumps a version counter.
 */
class MoveTree(rootFen: String = START_FEN) {
    private var next = 1
    var root: TreeNode = TreeNode(0, null, rootFen, null, null, fenPly(rootFen))
        private set
    private val nodes = HashMap<Int, TreeNode>().apply { put(0, root) }

    val size: Int get() = nodes.size

    fun node(id: Int): TreeNode? = nodes[id]

    /** Adds (or reuses) a child of [parent]; null when the tree is full. */
    fun add(parent: TreeNode, san: String, uci: String, fen: String): Pair<TreeNode, Boolean>? {
        parent.children.firstOrNull { it.uci == uci }?.let { return it to false }
        if (nodes.size >= MAX_NODES) return null
        val n = TreeNode(next++, parent, fen, san, uci, parent.ply + 1)
        parent.children += n
        nodes[n.id] = n
        return n to true
    }

    /** Moves from the root to [node] (root excluded). */
    fun path(node: TreeNode): List<TreeNode> {
        val out = ArrayList<TreeNode>()
        var n: TreeNode? = node
        while (n?.parent != null) { out += n; n = n.parent }
        out.reverse()
        return out
    }

    fun mainline(): List<TreeNode> {
        val out = ArrayList<TreeNode>()
        var n = root.children.firstOrNull()
        while (n != null) { out += n; n = n.children.firstOrNull() }
        return out
    }

    fun isMainline(node: TreeNode): Boolean {
        var n: TreeNode? = node
        while (n?.parent != null) {
            if (n.parent!!.children.first() !== n) return false
            n = n.parent
        }
        return true
    }

    /** The end of the line that continues from [node] along first children. */
    fun lineEnd(node: TreeNode): TreeNode {
        var n = node
        while (n.children.isNotEmpty()) n = n.children[0]
        return n
    }

    /** Moves the variation containing [node] one level up (towards the main line). */
    fun promote(node: TreeNode): Boolean {
        var n: TreeNode? = node
        while (n?.parent != null) {
            val sibs = n.parent!!.children
            val i = sibs.indexOf(n)
            if (i > 0) {
                sibs.removeAt(i)
                sibs.add(0, n)
                return true
            }
            n = n.parent
        }
        return false
    }

    /** Number of moves in [node]'s subtree, itself included. */
    fun subtreeSize(node: TreeNode): Int {
        var count = 0
        val stack = ArrayDeque<TreeNode>().apply { add(node) }
        while (stack.isNotEmpty()) { val n = stack.removeLast(); count++; stack.addAll(n.children) }
        return count
    }

    /** Deletes [node] and its subtree; returns the parent (the root stays). */
    fun remove(node: TreeNode): TreeNode {
        val parent = node.parent ?: return node
        parent.children.remove(node)
        val stack = ArrayDeque<TreeNode>().apply { add(node) }
        while (stack.isNotEmpty()) {
            val n = stack.removeLast()
            nodes.remove(n.id)
            stack.addAll(n.children)
            n.children.clear()
            n.parent = null
        }
        return parent
    }

    /** Compact form `{fen, tree: [[uci, [children...]], ...]}` (same JSON as the web's localStorage). */
    fun serialize(): JsonObject {
        fun enc(n: TreeNode): JsonElement = JsonArray(listOf(JsonPrimitive(n.uci), JsonArray(n.children.map(::enc))))
        return JsonObject(mapOf("fen" to JsonPrimitive(root.fen), "tree" to JsonArray(root.children.map(::enc))))
    }

    companion object {
        const val MAX_NODES = 4000

        /** Rebuilds a serialized tree, replaying every move (illegal ones and their subtrees are skipped). */
        fun deserialize(data: JsonObject, rules: Rules = NativeRules): MoveTree? {
            val fen = (data["fen"] as? JsonPrimitive)?.contentOrNull ?: return null
            val tree = MoveTree(fen)
            fun walk(parent: TreeNode, list: JsonElement?): Boolean {
                val arr = list as? JsonArray ?: return true
                for (item in arr) {
                    val pair = item as? JsonArray ?: continue
                    val uci = (pair.getOrNull(0) as? JsonPrimitive)?.contentOrNull ?: continue
                    val r = rules.replay(parent.fen, listOf(uci))
                    val mv = r.played.firstOrNull() ?: continue
                    val (node, _) = tree.add(parent, mv.san, mv.uci, r.fen) ?: return false
                    if (!walk(node, pair.getOrNull(1))) return false
                }
                return true
            }
            walk(tree.root, data["tree"])
            return tree
        }

        /** A single-line tree of [ucis] from [startFen] (stops at the first illegal move). */
        fun fromMoves(startFen: String, ucis: List<String>, rules: Rules = NativeRules): MoveTree {
            val r = rules.replay(startFen, ucis.take(MAX_NODES - 1))
            val tree = MoveTree(r.startFen)
            var node = tree.root
            for ((i, mv) in r.played.withIndex()) {
                node = tree.add(node, mv.san, mv.uci, r.fens.getOrElse(i + 1) { r.fen })?.first ?: break
            }
            return tree
        }
    }
}

/** PGN export with variations (web analysis.js `toPgn`). [date] is "YYYY.MM.DD". */
fun MoveTree.toPgn(headers: Map<String, String>, date: String): String {
    val tags = mutableListOf(
        "Event" to (headers["Event"] ?: "Analysis"),
        "Site" to "GrandMentor",
        "Date" to (headers["Date"] ?: date),
        "White" to (headers["White"] ?: "?"),
        "Black" to (headers["Black"] ?: "?"),
        "Result" to (headers["Result"] ?: "*"),
    )
    if (root.fen != START_FEN) { tags += "SetUp" to "1"; tags += "FEN" to root.fen }
    fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    fun line(start: TreeNode): List<String> {
        val toks = ArrayList<String>()
        var need = true
        var n: TreeNode? = start
        while (n != null) {
            val before = n.ply - 1
            val no = before / 2 + 1
            if (before % 2 == 0) toks += "$no." else if (need) toks += "$no..."
            toks += n.san.orEmpty()
            need = false
            val p = n.parent!!
            if (p.children[0] === n && p.children.size > 1) {
                for (i in 1 until p.children.size) toks += "(" + line(p.children[i]).joinToString(" ") + ")"
                need = true
            }
            n = n.children.firstOrNull()
        }
        return toks
    }
    val toks = root.children.firstOrNull()?.let(::line)?.toMutableList() ?: mutableListOf()
    toks += headers["Result"] ?: "*"
    val out = StringBuilder()
    var cur = ""
    for (tok in toks.joinToString(" ").split(' ')) {
        if (cur.length + tok.length + 1 > 80) { out.append(cur).append('\n'); cur = tok } else cur = if (cur.isEmpty()) tok else "$cur $tok"
    }
    out.append(cur)
    return tags.joinToString("\n") { (k, v) -> "[$k \"${esc(v)}\"]" } + "\n\n" + out + "\n"
}
