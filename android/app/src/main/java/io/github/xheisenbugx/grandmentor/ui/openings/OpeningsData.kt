package io.github.xheisenbugx.grandmentor.ui.openings

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.net.URLEncoder

// ---------------------------------------------------------------------------------------------
// API shapes (gm-content Opening / OpeningMatch)
// ---------------------------------------------------------------------------------------------

@Serializable
data class Opening(
    val id: String = "",
    val eco: String = "",
    val name: String = "",
    val family: String = "",
    /** SAN, space separated, no move numbers. */
    val moves: String = "",
    /** `white` | `black`: whose repertoire. */
    val side: String = "white",
    val popularity: Int = 0,
    val level: String = "beginner",
    val description: String = "",
    val ideas: List<String> = emptyList(),
    val traps: List<String> = emptyList(),
    val uci: List<String> = emptyList(),
    /** Final position. */
    val fen: String = "",
) {
    val userSide: Side get() = if (side == "black") Side.Black else Side.White
    val sanList: List<String> get() = moves.split(Regex("\\s+")).filter { it.isNotBlank() }
}

@Serializable
data class OpeningRef(val id: String = "", val eco: String = "", val name: String = "")

@Serializable
data class BookMove(val uci: String = "", val san: String = "", val name: String? = null, val weight: Int = 0)

@Serializable
data class OpeningMatch(val opening: OpeningRef? = null, val continuations: List<BookMove> = emptyList())

// ---------------------------------------------------------------------------------------------
// Lines
// ---------------------------------------------------------------------------------------------

/** A played line: `fens[0..n]`, `sans[0..n-1]`, `ucis[0..n-1]` (web `playLine`). */
data class Line(val fens: List<String>, val sans: List<String>, val ucis: List<String>) {
    val size: Int get() = ucis.size

    /** The line up to [ply] moves. */
    fun take(ply: Int): Line {
        val k = ply.coerceIn(0, size)
        return Line(fens.take(k + 1), sans.take(k), ucis.take(k))
    }

    /** The first [ply] moves of this line plus [san]/[uci] reaching [fen]. */
    fun branch(ply: Int, uci: String, san: String, fen: String): Line {
        val base = take(ply)
        return Line(base.fens + fen, base.sans + san, base.ucis + uci)
    }

    companion object {
        val Start = Line(listOf(START_FEN), emptyList(), emptyList())
    }
}

/** Plays [moves] (UCI or SAN) from [start]; stops at the first illegal move. */
fun playLine(rules: Rules, start: String, moves: List<String>): Line {
    val g = Game.of(start, moves, rules) ?: return Line(listOf(start), emptyList(), emptyList())
    return Line(g.state.fens, g.history.map { it.san }, g.history.map { it.uci })
}

/** An opening's main line: its UCI list, else its SAN moves. */
fun openingLine(rules: Rules, o: Opening): Line = playLine(rules, START_FEN, o.uci.ifEmpty { o.sanList })

/** Does playing [expectedUci] from [fenBefore] lead to [fenAfter]? (web `isSameMove`) */
fun isSameMove(rules: Rules, fenBefore: String, expectedUci: String, fenAfter: String): Boolean {
    val g = Game.of(fenBefore, emptyList(), rules)?.play(expectedUci) ?: return false
    return fenKey(g.fen) == fenKey(fenAfter)
}

/** "1. e4 e5 2. Nf3" (web `numberedLine`); [fmt] formats each SAN. */
fun numberedLine(sans: List<String>, startBlack: Boolean = false, fmt: (String) -> String = { it }): String {
    val out = ArrayList<String>(sans.size * 2)
    var moveNo = 1
    sans.forEachIndexed { i, s ->
        val whiteMove = if (startBlack) i % 2 == 1 else i % 2 == 0
        if (whiteMove) out += "$moveNo." else if (i == 0) out += "$moveNo…"
        out += fmt(s)
        if (!whiteMove) moveNo++
    }
    return out.joinToString(" ")
}

// ---------------------------------------------------------------------------------------------
// Practice links (web components/practice.js)
// ---------------------------------------------------------------------------------------------

const val MAX_LINE_PLIES = 40

private fun formEncode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/**
 * Link to the play page that starts a practice game (`#/play?opening=&line=&color=`), built
 * exactly like the web's `practiceHref` (URLSearchParams order, `%20` for spaces).
 */
fun practiceHref(opening: String = "", line: List<String>? = null, color: String = "", botId: String = ""): String {
    val q = ArrayList<String>(3)
    if (opening.isNotEmpty()) q += "opening=" + formEncode(opening)
    if (!line.isNullOrEmpty()) q += "line=" + formEncode(line.take(MAX_LINE_PLIES).joinToString(" "))
    if (color == "w" || color == "b") q += "color=$color"
    val path = if (botId.isNotEmpty()) "#/play/" + formEncode(botId) else "#/play"
    return if (q.isEmpty()) path else path + "?" + q.joinToString("&")
}

// ---------------------------------------------------------------------------------------------
// Training memory (spaced repetition lite, localStorage `gm.openings.train.v1`)
// ---------------------------------------------------------------------------------------------

const val TRAIN_KEY = "gm.openings.train.v1"
const val DAY_MS = 86_400_000L
val INTERVAL_DAYS = listOf(0, 1, 3, 7, 14, 30)
const val LEARNED_STREAK = 3

@Serializable
data class TrainRecord(val streak: Int = 0, val best: Int = 0, val runs: Int = 0, val last: Long? = null, val due: Long? = null) {
    fun isDue(now: Long): Boolean = due != null && due <= now
    val isLearned: Boolean get() = streak >= LEARNED_STREAK
}

/** The record after a training run (web `saveTrainResult`). */
fun nextTrainRecord(prev: TrainRecord?, perfect: Boolean, scorePct: Int, now: Long): TrainRecord {
    val p = prev ?: TrainRecord()
    val streak = if (perfect) p.streak + 1 else 0
    val days = INTERVAL_DAYS[minOf(streak, INTERVAL_DAYS.size - 1)]
    return TrainRecord(streak, maxOf(p.best, scorePct), p.runs + 1, now, now + days * DAY_MS)
}

/** "Due now" / "Review tomorrow" / "Review in N days" as (key, count). */
fun dueLabelKey(rec: TrainRecord?, now: Long): Pair<String, Int>? {
    val due = rec?.due ?: return null
    val ms = due - now
    if (ms <= 0) return "openings.due.now" to 0
    val d = ((ms + DAY_MS - 1) / DAY_MS).toInt()
    return if (d <= 1) "openings.due.tomorrow" to d else "openings.due.inDays" to d
}

class TrainMemory(private val store: LocalStore?) {
    fun all(): Map<String, TrainRecord> {
        val obj = store.readObject(TRAIN_KEY) ?: return emptyMap()
        return obj.mapNotNull { (k, v) -> runCatching { StoreJson.decodeFromJsonElement<TrainRecord>(v) }.getOrNull()?.let { k to it } }.toMap()
    }

    fun get(id: String): TrainRecord? = all()[id]

    /** Saves a run; drops records of openings that no longer exist when [validIds] is given. */
    fun save(id: String, perfect: Boolean, scorePct: Int, now: Long, validIds: Set<String>? = null): TrainRecord {
        val db = (store.readObject(TRAIN_KEY) ?: JsonObject(emptyMap())).toMutableMap()
        if (validIds != null) db.keys.retainAll(validIds + id)
        val prev = db[id]?.let { runCatching { StoreJson.decodeFromJsonElement<TrainRecord>(it) }.getOrNull() }
        val rec = nextTrainRecord(prev, perfect, scorePct, now)
        db[id] = StoreJson.encodeToJsonElement(rec)
        store.writeElement(TRAIN_KEY, JsonObject(db))
        return rec
    }
}

// ---------------------------------------------------------------------------------------------
// Library filtering
// ---------------------------------------------------------------------------------------------

data class LibraryItem(val o: Opening, val fen: String, val text: String)

data class LibraryFilter(
    val q: String = "",
    val side: String = "all",
    val level: String = "all",
    val family: String = "all",
    val sort: String = "popular",
)

fun libraryItem(o: Opening, fen: String): LibraryItem = LibraryItem(o, fen, "${o.name} ${o.eco} ${o.family} ${o.moves}".lowercase())

fun filterOpenings(items: List<LibraryItem>, f: LibraryFilter): List<LibraryItem> {
    val words = f.q.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val list = items.filter { (o, _, text) ->
        (f.side == "all" || o.side == f.side) &&
            (f.level == "all" || o.level == f.level) &&
            (f.family == "all" || o.family == f.family) &&
            words.all { it in text }
    }
    return when (f.sort) {
        "name" -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.o.name })
        "eco" -> list.sortedWith(compareBy<LibraryItem> { it.o.eco }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.o.name })
        else -> list.sortedWith(compareByDescending<LibraryItem> { it.o.popularity }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.o.name })
    }
}

/** Family groups for "Group by family": most popular group first. */
fun groupByFamily(shown: List<LibraryItem>, other: String): List<Pair<String, List<LibraryItem>>> {
    val groups = LinkedHashMap<String, MutableList<LibraryItem>>()
    for (it in shown) groups.getOrPut(it.o.family.ifEmpty { other }) { mutableListOf() } += it
    return groups.entries
        .sortedWith(compareByDescending<Map.Entry<String, MutableList<LibraryItem>>> { e -> e.value.maxOf { it.o.popularity } }.thenBy { it.key })
        .map { it.key to it.value }
}

/** 1–5 popularity dots from a 1–10 score. */
fun popularityDots(p: Int): Int = (Math.round(p / 2.0).toInt()).coerceIn(1, 5)

// ---------------------------------------------------------------------------------------------
// Book lookup: server first, client-side book from /api/openings as fallback
// ---------------------------------------------------------------------------------------------

/** A node of the client-side book: the named opening ending here and the next moves. */
class BookNode(var named: Triple<OpeningRef, Int, Unit>? = null, val next: LinkedHashMap<String, BookMove> = LinkedHashMap())

/** Builds the client-side book (web `localBook`) from opening lines. */
fun buildLocalBook(entries: List<Pair<Opening, Line>>): Map<String, BookNode> {
    val byFen = HashMap<String, BookNode>()
    for ((o, line) in entries) {
        if (o.id.isEmpty()) continue
        for (i in line.fens.indices) {
            val k = fenKey(line.fens[i])
            val node = byFen.getOrPut(k) { BookNode() }
            if (i == line.fens.size - 1 && (node.named == null || o.popularity > node.named!!.second)) {
                node.named = Triple(OpeningRef(o.id, o.eco, o.name), o.popularity, Unit)
            }
            if (i < line.ucis.size) {
                val u = line.ucis[i]
                val w = maxOf(1, o.popularity)
                val prev = node.next[u]
                node.next[u] = prev?.copy(weight = prev.weight + w)
                    ?: BookMove(u, line.sans[i], if (i == line.ucis.size - 1) o.name else null, w)
            }
        }
    }
    return byFen
}

/** Merges a server match (may be null) with the local book (web `lookupWithFallback`). */
fun mergeLookup(fen: String, server: OpeningMatch?, book: Map<String, BookNode>): OpeningMatch? {
    if (server != null && server.continuations.isNotEmpty()) return server
    val node = book[fenKey(fen)]
    if (node == null && server == null) return null
    val conts = node?.next?.values?.toList() ?: emptyList()
    val opening = server?.opening ?: node?.named?.first
    if (opening == null && conts.isEmpty()) return null
    return OpeningMatch(opening, conts)
}

/** Explorer rows: share of the weight in percent, sorted by weight (web `renderExplorerList`). */
fun explorerRows(conts: List<BookMove>): List<Pair<BookMove, Double>> {
    val valid = conts.filter { it.uci.isNotEmpty() }
    if (valid.isEmpty()) return emptyList()
    val sum = valid.sumOf { maxOf(0, it.weight) }
    val total = if (sum > 0) sum.toDouble() else valid.size.toDouble()
    return valid.sortedByDescending { it.weight }.map { c ->
        val w = maxOf(0, c.weight).toDouble()
        val pct = ((if (w > 0) w else if (total == valid.size.toDouble()) 1.0 else 0.0) / total) * 100.0
        c to pct
    }
}

/**
 * Process-wide caches for the opening explorer: the lookup LRU (300 positions, per language)
 * and the client-side book (built once, off the main thread).
 */
object OpeningBook {
    private const val CACHE_MAX = 300
    private val cache = object : LinkedHashMap<String, OpeningMatch?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OpeningMatch?>?) = size > CACHE_MAX
    }
    private val mutex = Mutex()
    @Volatile private var book: Map<String, BookNode>? = null

    @Synchronized fun cached(key: String): Result<OpeningMatch?>? = if (cache.containsKey(key)) Result.success(cache[key]) else null

    @Synchronized private fun put(key: String, v: OpeningMatch?) { cache[key] = v }

    suspend fun localBook(api: Api, rules: Rules): Map<String, BookNode> {
        book?.let { return it }
        return mutex.withLock {
            book ?: runCatching {
                val list: List<Opening> = api.get("/api/openings")
                withContext(Dispatchers.Default) { buildLocalBook(list.map { it to openingLine(rules, it) }) }
            }.getOrNull()?.also { book = it } ?: emptyMap()
        }
    }

    /** Book data for [fen]: cached, else the server's lookup merged with the local book. */
    suspend fun lookup(api: Api, rules: Rules, fen: String, lang: String): OpeningMatch? {
        val key = "$lang|${fenKey(fen)}"
        cached(key)?.let { return it.getOrNull() }
        val server = runCatching { api.get<OpeningMatch?>("/api/openings/lookup?fen=" + formEncode(fen)) }.getOrNull()
            ?.takeIf { it.opening != null && it.opening.name.isNotEmpty() }
        val v = mergeLookup(fen, server, localBook(api, rules))
        put(key, v)
        return v
    }

    /** Test hook. */
    @Synchronized fun reset() { cache.clear(); book = null }
}

/** Plies of [line] where [side] is to move (the user's moves in Train mode). */
fun userPlies(line: Line, side: Side): List<Int> = line.ucis.indices.filter { sideToMove(line.fens[it]) == side }
