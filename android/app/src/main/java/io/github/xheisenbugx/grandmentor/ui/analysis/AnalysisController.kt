package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.PvLine
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.formatScore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate

/** Game-over text of a position (web analysis.js `gameOver`). */
data class Over(val text: String, val mated: Boolean)

fun gameOverOf(game: Game, i18n: I18n): Over? {
    val s = game.state
    return when {
        s.checkmate -> Over(i18n.t(if (game.turn == Side.White) "analysis.status.checkmateBlackWins" else "analysis.status.checkmateWhiteWins"), true)
        s.stalemate -> Over(i18n.t("analysis.status.stalemate"), false)
        s.insufficient -> Over(i18n.t("analysis.status.insufficient"), false)
        s.fifty -> Over(i18n.t("analysis.status.fiftyMoves"), false)
        else -> null
    }
}

/**
 * State and actions of the analysis board (web `pages/analysis.js` `mount`): the move tree and
 * current node, engine lines, opening banner and book moves, loading, saving and persistence.
 * Mutated on the main thread only; Compose observes the snapshot fields.
 */
@Stable
class AnalysisController(
    private val api: Api,
    private val local: LocalStore,
    private val i18n: () -> I18n,
    private val toast: (String, ToastKind) -> Unit,
    private val onMoveAdded: (MoveInfo, Side) -> Unit = { _, _ -> },
    val rules: Rules = NativeRules,
) {
    var tree by mutableStateOf(MoveTree(START_FEN))
        private set
    var cur by mutableStateOf(tree.root)
        private set

    /** Bumped on every tree mutation (re-render the tree, persist). */
    var version by mutableIntStateOf(0)
        private set

    /** Whether the next board change animates (jumps do not). */
    var animate by mutableStateOf(true)
        private set
    var orientation by mutableStateOf(Side.White)

    val game: Game by derivedStateOf { Game.of(cur.fen, rules = rules) ?: Game.of(START_FEN, rules = rules)!! }

    // Engine
    var engineOn by mutableStateOf((local[ENGINE_KEY] as? JsonPrimitive)?.contentOrNull != "off")
        private set
    var showBest by mutableStateOf(true)
    var lines by mutableStateOf<List<PvLine>>(emptyList())
        private set
    var linesFen by mutableStateOf<String?>(null)
        private set
    var depth by mutableIntStateOf(0)
        private set
    var nps by mutableLongStateOf(0L)
        private set
    var thinking by mutableStateOf(false)
        private set

    /** A message shown instead of the lines (game over, engine error). */
    var engineMessage by mutableStateOf<String?>(null)
        private set
    var barScore by mutableStateOf<Score?>(null)
        private set

    // Game info
    var headers by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var gameId by mutableStateOf<Long?>(null)
        private set

    // Opening banner
    var openingName by mutableStateOf<String?>(null)
        private set
    var openingEco by mutableStateOf("")
        private set
    var book by mutableStateOf<List<BookMove>>(emptyList())
        private set
    private val openingCache = object : LinkedHashMap<String, OpeningMatch?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OpeningMatch?>?) = size > OPENING_CACHE_MAX
    }

    val fresh: Boolean get() = engineOn && linesFen == cur.fen

    // ---- Navigation --------------------------------------------------------------------------

    fun goTo(node: TreeNode, animate: Boolean = true) {
        this.animate = animate
        if (cur.fen != node.fen) engineMessage = null
        cur = node
    }

    fun first() = goTo(tree.root)
    fun prev() { cur.parent?.let { goTo(it) } }
    fun next() { cur.children.firstOrNull()?.let { goTo(it) } }
    fun last() = goTo(tree.lineEnd(cur))

    /** Cycles between sibling variations at the current move (web ↑/↓). */
    fun sibling(delta: Int) {
        val p = cur.parent ?: return
        if (p.children.size < 2) return
        val i = p.children.indexOf(cur)
        val n = p.children.size
        goTo(p.children[((i + delta) % n + n) % n])
    }

    fun select(id: Int) { tree.node(id)?.let { goTo(it) } }

    /** Plays [uci] from the current node (reusing an existing child); false if illegal or full. */
    fun addMove(uci: String): Boolean {
        val r = rules.replay(cur.fen, listOf(uci))
        val mv = r.played.firstOrNull() ?: return false
        val added = tree.add(cur, mv.san, mv.uci, r.fen)
        if (added == null) {
            toast(i18n().t("analysis.tree.full"), ToastKind.Warning)
            return false
        }
        onMoveAdded(mv, sideToMove(cur.fen))
        goTo(added.first, animate = true)
        if (added.second) version++
        return true
    }

    fun promoteCurrent() {
        if (tree.promote(cur)) version++
    }

    /** Moves deleted by "Delete from here" (asks first when more than one). */
    fun deleteCount(): Int = if (cur.parent == null) 0 else tree.subtreeSize(cur)

    fun deleteCurrent() {
        if (cur.parent == null) return
        val parent = tree.remove(cur)
        goTo(parent, animate = false)
        version++
    }

    val inVariation: Boolean get() = cur.parent != null && !tree.isMainline(cur)

    // ---- Loading -----------------------------------------------------------------------------

    /** Replaces the tree; [ply] = -1 goes to the end of the main line. */
    fun setTree(t: MoveTree, headers: Map<String, String> = emptyMap(), gameId: Long? = null, ply: Int? = null) {
        tree = t
        this.headers = headers
        this.gameId = gameId
        var target = t.root
        if (ply == -1) target = t.lineEnd(t.root)
        else if (ply != null && ply > 0) {
            var i = 0
            while (i < ply && target.children.isNotEmpty()) { target = target.children[0]; i++ }
        }
        lines = emptyList()
        linesFen = null
        goTo(target, animate = false)
        version++
    }

    fun newAnalysis() {
        setTree(MoveTree(START_FEN))
        orientation = Side.White
    }

    fun loadFen(raw: String): Boolean {
        val fen = normalizeFen(raw)
        val err = fenError(fen, i18n(), rules)
        if (err != null) {
            toast(i18n().t("analysis.fen.invalid", "error" to err), ToastKind.Error)
            return false
        }
        setTree(MoveTree(playableFen(fen, rules) ?: fen))
        return true
    }

    fun loadPgn(text: String): Boolean {
        val raw = text.take(MAX_PGN_CHARS).trim()
        if (raw.isEmpty()) {
            toast(i18n().t("analysis.load.pastePgnFirst"), ToastKind.Warning)
            return false
        }
        val pgn = parsePgn(raw)
        val start = pgn.headers["FEN"]?.let { f -> playableFen(f, rules) } ?: START_FEN
        val r = rules.replay(start, pgn.sans)
        if (r.error != null) {
            toast(i18n().t("analysis.load.pgnError", "error" to r.error.take(160)), ToastKind.Error)
            return false
        }
        setTree(MoveTree.fromMoves(start, r.played.map { it.uci }, rules), headers = pgn.headers, ply = -1)
        return true
    }

    /** `GET /api/games/:id` into the tree (web `loadGame`). */
    suspend fun loadGame(id: String, ply: Int?) {
        try {
            val g: GameRecord = api.get("/api/games/${android.net.Uri.encode(id)}")
            val start = g.startFen.takeIf { it.isNotBlank() && it != "start" } ?: START_FEN
            if (fenError(normalizeFen(start), i18n(), rules) != null) throw IllegalStateException(i18n().t("analysis.load.badStart"))
            val headers = mapOf("White" to g.white, "Black" to g.black, "Result" to g.result, "Event" to "GrandMentor game")
            if (g.userColor == "black") orientation = Side.Black
            val t = withContext(Dispatchers.Default) { MoveTree.fromMoves(playableFen(start, rules) ?: start, g.moves, rules) }
            setTree(t, headers, g.id, ply ?: -1)
            toast(i18n().t("analysis.load.loaded", "white" to g.white, "black" to g.black), ToastKind.Success)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast(i18n().t("analysis.load.gameError", "error" to (e.message ?: "")), ToastKind.Error)
        }
    }

    /** The last analysis saved on this device (web localStorage `gm.analysis.v1`). */
    suspend fun restore(): Boolean {
        val raw = (local[STORE_KEY] as? JsonPrimitive)?.contentOrNull
        val restored = withContext(Dispatchers.Default) {
            runCatching {
                if (raw == null || raw.length >= 2_000_000) return@runCatching null
                val data = parseJsonObject(raw) ?: return@runCatching null
                val fen = (data["fen"] as? JsonPrimitive)?.contentOrNull ?: return@runCatching null
                if (fenError(fen, i18n(), rules) != null) return@runCatching null
                MoveTree.deserialize(data, rules)
            }.getOrNull()
        }
        setTree(restored ?: MoveTree(START_FEN), ply = if (restored != null) -1 else null)
        if (restored != null && restored.root.children.isNotEmpty()) {
            toast(i18n().t("analysis.load.restored"), ToastKind.Info)
            return true
        }
        return false
    }

    fun persist() {
        if (gameId != null) return // saved games live in the library
        runCatching { local.set(STORE_KEY, JsonPrimitive(tree.serialize().toString())) }
    }

    fun setEngine(on: Boolean) {
        engineOn = on
        local.set(ENGINE_KEY, JsonPrimitive(if (on) "on" else "off"))
        if (!on) {
            lines = emptyList()
            linesFen = null
            thinking = false
        }
    }

    // ---- Engine ------------------------------------------------------------------------------

    /** Starts (or skips) the search for the current position (web `runEngine`). */
    fun runEngine(engine: LiveEngine) {
        val fen = cur.fen
        if (!engineOn) {
            engine.stop()
            lines = emptyList()
            linesFen = null
            thinking = false
            return
        }
        val over = gameOverOf(game, i18n())
        if (over != null) {
            engine.stop()
            lines = emptyList()
            linesFen = fen
            depth = 0
            thinking = false
            barScore = if (over.mated) Score(mate = 0) else Score(cp = 0)
            engineMessage = over.text
            return
        }
        engineMessage = null
        thinking = true
        engine.analyze(
            fen,
            multipv = 3,
            movetimeMs = ENGINE_MOVETIME,
            onInfo = { info, done ->
                if (cur.fen == fen) {
                    if (info.lines.isNotEmpty()) {
                        lines = info.lines.take(3)
                        linesFen = fen
                        barScore = info.lines[0].score
                    }
                    if (info.depth > 0) depth = info.depth
                    nps = info.nps
                    if (done) thinking = false
                }
            },
            onError = { msg ->
                thinking = false
                engineMessage = i18n().t("analysis.engine.unavailable", "error" to (msg ?: i18n().t("common.errors.engineUnreachable")))
            },
        )
    }

    /** Engine lines as text for the coach (`"+0.3: e4 e5 Nf3"`). */
    fun engineLinesText(): List<String> =
        if (linesFen == cur.fen) lines.map { "${formatScore(it.score)}: ${it.san.take(8).joinToString(" ")}" } else emptyList()

    fun mentorContext(): MentorContext = MentorContext(cur.fen, tree.path(cur).mapNotNull { it.san }, engineLinesText())

    // ---- Opening banner ----------------------------------------------------------------------

    private suspend fun fetchOpening(fen: String): OpeningMatch? {
        val key = fenKey(fen)
        if (openingCache.containsKey(key)) return openingCache[key]
        val res: OpeningMatch? = api.get("/api/openings/lookup?fen=${android.net.Uri.encode(fen)}")
        openingCache[key] = res
        return res
    }

    /** Deepest named opening along the path to [node] (walks back up to 16 moves) and its book moves. */
    suspend fun updateOpening(node: TreeNode) {
        var named: OpeningRef? = null
        var match: OpeningMatch? = null
        try {
            match = fetchOpening(node.fen)
            if (match?.opening?.name?.isNotEmpty() == true) {
                named = match.opening
            } else {
                var n = node.parent
                var hops = 0
                while (n != null && hops < 16 && named == null) {
                    val anc = fetchOpening(n.fen)
                    if (anc?.opening?.name?.isNotEmpty() == true) named = anc.opening
                    n = n.parent
                    hops++
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiException) {
        } catch (_: Exception) {
        }
        openingName = named?.name
        openingEco = named?.eco.orEmpty()
        book = (match?.continuations ?: emptyList()).sortedByDescending { it.weight }.take(8)
    }

    /** Banner text when no opening is named (web `updateOpening` fallbacks). */
    fun openingFallbackKey(): String {
        val rootStart = isStartPosition(tree.root.fen)
        return when {
            rootStart && tree.root.children.isEmpty() -> "analysis.opening.start"
            cur === tree.root -> if (isStartPosition(cur.fen)) "analysis.opening.start" else "analysis.opening.custom"
            rootStart -> "analysis.opening.outOfBook"
            else -> "analysis.opening.custom"
        }
    }

    // ---- Export ------------------------------------------------------------------------------

    fun pgn(today: LocalDate = LocalDate.now()): String =
        tree.toPgn(headers, String.format(java.util.Locale.ROOT, "%04d.%02d.%02d", today.year, today.monthValue, today.dayOfMonth))

    /** `POST /api/games` body for "Save to your library". */
    fun newGameBody(white: String, black: String, result: String, notes: String): NewGame = NewGame(
        white = white.trim().ifEmpty { i18n().t("analysis.save.white") },
        black = black.trim().ifEmpty { i18n().t("analysis.save.black") },
        result = result,
        termination = if (result == "*") "analysis" else "",
        startFen = tree.root.fen,
        moves = tree.mainline().mapNotNull { it.uci },
        openingName = openingName,
        notes = notes.trim(),
        tags = listOf("analysis"),
    )

    fun markSaved(id: Long) {
        gameId = id
    }

    companion object {
        const val STORE_KEY = "gm.analysis.v1"
        const val ENGINE_KEY = "gm.analysis.engine"
        const val ENGINE_MOVETIME = 20_000L
        const val MAX_PGN_CHARS = 1_000_000
        private const val OPENING_CACHE_MAX = 300

        private fun parseJsonObject(raw: String): JsonObject? =
            runCatching { io.github.xheisenbugx.grandmentor.core.GmJson.parseToJsonElement(raw).jsonObject }.getOrNull()
    }
}
