package io.github.xheisenbugx.grandmentor.ui.repertoire

import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.decode
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.core.put
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// ---------------------------------------------------------------------------------------------
// API shapes (gm-store repertoire, crates/gm-server/src/routes/repertoire.rs)
// ---------------------------------------------------------------------------------------------

@Serializable
data class RepNode(
    val id: Long = 0,
    @SerialName("parent_id") val parentId: Long = 0,
    val side: String = "white",
    val ply: Int = 0,
    val uci: String = "",
    val san: String = "",
    val fen: String = "",
    val note: String = "",
    val mine: Boolean = false,
    val ease: Double = 0.0,
    @SerialName("interval_days") val intervalDays: Double = 0.0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val due: Long = 0,
    @SerialName("is_due") val isDue: Boolean = false,
    @SerialName("last_review") val lastReview: Long? = null,
)

@Serializable
data class SideStats(
    val nodes: Int = 0,
    val cards: Int = 0,
    val lines: Int = 0,
    val due: Int = 0,
    val new: Int = 0,
    val learned: Int = 0,
    val depth: Int = 0,
)

@Serializable
data class RepTree(
    val side: String = "white",
    val nodes: List<RepNode> = emptyList(),
    val stats: SideStats = SideStats(),
    @SerialName("max_nodes") val maxNodes: Int = 5000,
)

@Serializable
data class RepSummary(
    val due: Int = 0,
    val lines: Int = 0,
    val new: Int = 0,
    val cards: Int = 0,
    val white: SideStats = SideStats(),
    val black: SideStats = SideStats(),
) {
    fun of(side: String): SideStats = if (side == "black") black else white
}

@Serializable
data class Conflict(
    val ply: Int = 0,
    @SerialName("parent_id") val parentId: Long = 0,
    @SerialName("existing_id") val existingId: Long = 0,
    @SerialName("existing_uci") val existingUci: String = "",
    @SerialName("existing_san") val existingSan: String = "",
    @SerialName("new_uci") val newUci: String = "",
    @SerialName("new_san") val newSan: String = "",
)

@Serializable
data class AddOutcome(val added: Int = 0, val removed: Int = 0, val path: List<Long> = emptyList(), val conflict: Conflict? = null)

@Serializable
data class DrillLine(
    val side: String = "white",
    val nodes: List<RepNode> = emptyList(),
    @SerialName("due_in_line") val dueInLine: Int = 0,
    @SerialName("due_total") val dueTotal: Int = 0,
)

@Serializable
data class DrillNext(val line: DrillLine? = null)

@Serializable
data class ReviewOutcome(
    val correct: Boolean = false,
    @SerialName("expected_uci") val expectedUci: String = "",
    @SerialName("expected_san") val expectedSan: String = "",
    val card: RepNode? = null,
)

@Serializable
data class MoveRef(val uci: String = "", val san: String = "")

@Serializable
data class Deviation(
    @SerialName("game_id") val gameId: Long = 0,
    val side: String = "white",
    val white: String = "",
    val black: String = "",
    val result: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("opening_name") val openingName: String? = null,
    val status: String = "",
    val ply: Int = 0,
    @SerialName("played_uci") val playedUci: String = "",
    @SerialName("played_san") val playedSan: String = "",
    val expected: List<MoveRef> = emptyList(),
    @SerialName("parent_id") val parentId: Long = 0,
    @SerialName("fen_before") val fenBefore: String = "",
    @SerialName("moves_before") val movesBefore: List<String> = emptyList(),
    @SerialName("book_plies") val bookPlies: Int = 0,
)

@Serializable
data class StarterOpening(val id: String = "", val name: String = "")

@Serializable
data class Starter(val id: String = "", val side: String = "white", val openings: List<StarterOpening> = emptyList(), val lines: Int = 0)

@Serializable
data class StarterOutcome(val side: String = "", val added: Int = 0, val lines: Int = 0, val skipped: Int = 0)

@Serializable
data class AddNodeBody(val side: String, @SerialName("parent_id") val parentId: Long, val uci: String, val replace: Boolean = false)

@Serializable
data class AddLineBody(val side: String, val moves: List<String>, val replace: Boolean = false)

@Serializable
data class NoteBody(val note: String)

@Serializable
data class AttemptBody(@SerialName("node_id") val nodeId: Long, val uci: String)

/** `api.del(path)`. */
suspend fun Api.delete(path: String): JsonObject = decode<JsonObject>(call("DELETE", path))

/** Repertoire endpoints used by the page and the Openings "Add to my repertoire" dialog. */
object RepertoireApi {
    suspend fun tree(api: Api, side: String): RepTree = api.get("/api/repertoire?side=$side")
    suspend fun summary(api: Api): RepSummary = api.get("/api/repertoire/summary")
    suspend fun starters(api: Api): List<Starter> = api.get("/api/repertoire/starters")
    suspend fun applyStarter(api: Api, id: String): StarterOutcome =
        api.post("/api/repertoire/starters/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20"), JsonObject(emptyMap()))
    suspend fun addNode(api: Api, side: String, parentId: Long, uci: String, replace: Boolean): AddOutcome =
        api.post("/api/repertoire/nodes", AddNodeBody(side, parentId, uci, replace))
    suspend fun addLine(api: Api, side: String, moves: List<String>, replace: Boolean): AddOutcome =
        api.post("/api/repertoire/lines", AddLineBody(side, moves, replace))
    suspend fun setNote(api: Api, id: Long, note: String): RepNode = api.put("/api/repertoire/nodes/$id", NoteBody(note))
    suspend fun deleteNode(api: Api, id: Long) = api.delete("/api/repertoire/nodes/$id")
    suspend fun clear(api: Api, side: String) = api.delete("/api/repertoire?side=$side")
    suspend fun drillNext(api: Api, side: String, any: Boolean): DrillNext =
        api.get("/api/repertoire/drill/next?side=$side" + if (any) "&any=1" else "")
    suspend fun attempt(api: Api, nodeId: Long, uci: String): ReviewOutcome = api.post("/api/repertoire/drill/attempt", AttemptBody(nodeId, uci))
    suspend fun deviations(api: Api, limit: Int = 8): List<Deviation> = api.get("/api/repertoire/deviations?limit=$limit")
}

// ---------------------------------------------------------------------------------------------
// Tree helpers
// ---------------------------------------------------------------------------------------------

/** Lookup maps for a flat node list (web `indexTree`). */
class TreeIndex(nodes: List<RepNode>) {
    val byId: Map<Long, RepNode> = nodes.associateBy { it.id }
    val kids: Map<Long, List<RepNode>> = nodes.groupBy { it.parentId }

    fun children(id: Long): List<RepNode> = kids[id].orEmpty()

    /** Nodes from the first move to [id]. */
    fun pathTo(id: Long): List<RepNode> {
        val out = ArrayList<RepNode>()
        var cur = byId[id]
        var guard = 0
        while (cur != null && guard++ < 200) {
            out += cur
            cur = byId[cur.parentId]
        }
        return out.asReversed()
    }

    /** Ply of the move to be played next at [id] (1 at the start). */
    fun nextPly(id: Long): Int = byId[id]?.let { it.ply + 1 } ?: 1

    /** [id] and everything below it. */
    fun countSubtree(id: Long): Int {
        var c = 0
        val stack = ArrayDeque<Long>().apply { add(id) }
        while (stack.isNotEmpty() && c < 100_000) {
            val cur = stack.removeLast()
            c++
            for (k in children(cur)) stack.add(k.id)
        }
        return c
    }
}

/** "7." for White's 7th move, "7…" for Black's. */
fun moveNo(ply: Int): String {
    val n = (ply + 1) / 2
    return if (ply % 2 == 1) "$n." else "$n…"
}

fun moveLabel(ply: Int, san: String, fmt: (String) -> String = { it }): String = "${moveNo(ply)} ${fmt(san)}"

/** "1. e4 e5 2. Nf3" from (ply, san) pairs. */
fun numbered(nodes: List<Pair<Int, String>>, fmt: (String) -> String = { it }): String {
    val out = ArrayList<String>()
    nodes.forEachIndexed { i, (ply, san) ->
        if (ply % 2 == 1) out += "${(ply + 1) / 2}." else if (i == 0) out += "${(ply + 1) / 2}…"
        out += fmt(san)
    }
    return out.joinToString(" ")
}

/** Is [ply] a move of the repertoire's [side]? */
fun isMyPly(ply: Int, side: String): Boolean = (ply % 2 == 1) == (side == "white")

/** The due label of a card as (key, count) (web `dueText`). */
fun dueTextKey(n: RepNode, nowS: Long): Pair<String, Int>? {
    if (!n.mine) return null
    if (n.reps == 0 && n.lapses == 0) return "repertoire.card.new" to 0
    val left = n.due - nowS
    if (left <= 0) return "repertoire.card.dueNow" to 0
    if (left < 86_400) return "repertoire.card.dueToday" to 0
    return "repertoire.card.dueIn" to Math.round(left / 86_400.0).toInt()
}

fun sameUci(a: String?, b: String?): Boolean = (a ?: "").lowercase() == (b ?: "").lowercase()

/** Game result from the repertoire side's point of view: win / loss / draw (web `deviationRow`). */
fun deviationResult(result: String, side: String): String {
    val youWhite = side == "white"
    return when {
        result == "1/2-1/2" -> "draw"
        (result == "1-0") == youWhite && (result == "1-0" || result == "0-1") -> "win"
        result == "0-1" || result == "1-0" -> "loss"
        else -> "draw"
    }
}
