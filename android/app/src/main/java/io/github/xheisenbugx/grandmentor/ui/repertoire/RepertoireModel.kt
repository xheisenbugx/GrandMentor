package io.github.xheisenbugx.grandmentor.ui.repertoire

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.sideToMove
import io.github.xheisenbugx.grandmentor.ui.board.Arrow
import io.github.xheisenbugx.grandmentor.ui.openings.BoardFx
import io.github.xheisenbugx.grandmentor.ui.openings.FeedbackKind
import io.github.xheisenbugx.grandmentor.ui.openings.LearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.Msg
import io.github.xheisenbugx.grandmentor.ui.openings.fenKey
import io.github.xheisenbugx.grandmentor.ui.openings.readObject
import io.github.xheisenbugx.grandmentor.ui.openings.writeElement
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

const val SIDE_KEY = "gm.repertoire.side.v1"
private const val OPP_DELAY_MS = 520L
private const val NEXT_DELAY_MS = 700L
private const val MAX_RETRY = 20

/** A confirm dialog the page shows; [answer] completes with the user's choice. */
class ConfirmRequest(val title: Msg, val message: Msg, val confirm: String, val danger: Boolean) {
    val answer = CompletableDeferred<Boolean>()
}

/** A toast to show (translation key + params, kind). */
data class ToastMsg(val key: String, val params: Map<String, Any?> = emptyMap(), val kind: String = "info", val raw: String? = null, val seq: Long = System.nanoTime())

/** The drill session (web `startDrill`). */
@Stable
class DrillState(val practice: Boolean) {
    var line by mutableStateOf<DrillLine?>(null)
    var at by mutableIntStateOf(0)
    var reviewed by mutableIntStateOf(0)
    var correct by mutableIntStateOf(0)
    var dueTotal by mutableIntStateOf(0)
    var waiting by mutableStateOf(false)
    var failedHere = false
    var isRetry = false
    val retry = ArrayDeque<DrillLine>()
    /** `mine` / `theirs` / `done` + text. */
    var prompt by mutableStateOf<Pair<String, Msg>?>(null)
    var feedback by mutableStateOf<Msg?>(null)
    var note by mutableStateOf<String?>(null)
    var finished by mutableStateOf(false)
    var arrows by mutableStateOf<List<Arrow>>(emptyList())
    var orientation by mutableStateOf(Side.White)
    var token = 0

    val fen: String get() = line?.nodes?.getOrNull(at - 1)?.fen ?: START_FEN
    val lastMove: Pair<String, String>? get() = line?.nodes?.getOrNull(at - 1)?.uci?.takeIf { it.length >= 4 }?.let { it.substring(0, 2) to it.substring(2, 4) }
    val pct: Int get() = if (reviewed > 0) Math.round(correct * 100.0 / reviewed).toInt() else 0
}

/**
 * State and behaviour of `#/repertoire/:side` (web `pages/repertoire.js`): build mode (a move
 * tree per side), drill mode (spaced repetition) and the recent-games check.
 */
@Stable
class RepertoireModel(
    initialSide: String?,
    private val deps: LearnDeps,
    private val scope: CoroutineScope,
    private val onMoveLanded: (MoveInfo, Side, Boolean) -> Unit = { _, _, _ -> },
    private val fx: BoardFx? = null,
) {
    val side: String = when (initialSide) {
        "white", "black" -> initialSide
        else -> deps.local.readObject(SIDE_KEY)?.get("side")?.jsonPrimitive?.content.takeIf { it == "black" } ?: "white"
    }
    val sideColor: Side get() = if (side == "black") Side.Black else Side.White

    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var tree by mutableStateOf(RepTree(side = side))
        private set
    var idx by mutableStateOf(TreeIndex(emptyList()))
        private set
    var summary by mutableStateOf<RepSummary?>(null)
        private set
    var starters by mutableStateOf<List<Starter>>(emptyList())
        private set
    var selected by mutableLongStateOf(0L)
        private set
    var drill by mutableStateOf<DrillState?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var starterBusy by mutableStateOf<String?>(null)
        private set
    var feedback by mutableStateOf<Msg?>(null)
        private set
    /** Arrows shown in build mode on top of the prepared moves (deviation "Show me"). */
    var extraArrows by mutableStateOf<List<Arrow>?>(null)
        private set
    var orientation by mutableStateOf(sideColor)
    var recent by mutableStateOf<List<Deviation>?>(null)
        private set
    var recentFailed by mutableStateOf(false)
        private set
    var confirm by mutableStateOf<ConfirmRequest?>(null)
        private set
    var toast by mutableStateOf<ToastMsg?>(null)
        private set
    /** Incremented when the page should scroll the workspace into view. */
    var scrollToWorkspace by mutableIntStateOf(0)
        private set
    /** Navigation request (another side's tree). */
    var navigate by mutableStateOf<String?>(null)
        private set
    var deviationBusy by mutableStateOf<Long?>(null)
        private set

    private val timers = ArrayList<Job>()

    init {
        deps.local.writeElement(SIDE_KEY, JsonObject(mapOf("side" to JsonPrimitive(side))))
    }

    fun nowS(): Long = deps.now() / 1000

    fun sideStats(s: String): SideStats = summary?.of(s) ?: if (s == side) tree.stats else SideStats()

    // ------------------------------------------------------------------ data
    private suspend fun loadTree() {
        val t = RepertoireApi.tree(deps.api, side)
        tree = t
        idx = TreeIndex(t.nodes)
        if (selected != 0L && !idx.byId.containsKey(selected)) selected = 0
    }

    private suspend fun loadSummary() {
        summary = try { RepertoireApi.summary(deps.api) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    private suspend fun loadStarters() {
        starters = try { RepertoireApi.starters(deps.api) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    fun load(node: String?, drillNow: Boolean) {
        loading = true
        error = null
        scope.launch {
            try {
                val a = async { loadTree() }
                val b = async { loadSummary() }
                val c = async { loadStarters() }
                a.await(); b.await(); c.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: ""
                loading = false
                return@launch
            }
            node?.toLongOrNull()?.let { if (idx.byId.containsKey(it)) selected = it }
            loading = false
            loadRecent()
            if (drillNow) startDrill(false)
        }
    }

    private suspend fun refreshAll() {
        val prev = selected
        try {
            val a = scope.async { loadTree() }
            val b = scope.async { loadSummary() }
            a.await(); b.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showError(e)
        }
        if (idx.byId.containsKey(prev)) selected = prev
        extraArrows = null
    }

    fun loadRecent() {
        recent = null
        recentFailed = false
        scope.launch {
            recent = try { RepertoireApi.deviations(deps.api, 8) } catch (e: CancellationException) { throw e } catch (_: Exception) { recentFailed = true; emptyList() }
        }
    }

    private fun showError(e: Exception) {
        toast = ToastMsg("", raw = e.message ?: "", kind = "error")
    }

    fun consumeToast() { toast = null }
    fun consumeNavigate() { navigate = null }

    private suspend fun ask(title: Msg, message: Msg, confirmKey: String, danger: Boolean): Boolean {
        val req = ConfirmRequest(title, message, confirmKey, danger)
        confirm = req
        return try { req.answer.await() } finally { if (confirm === req) confirm = null }
    }

    // ------------------------------------------------------------------ build: selection
    fun fenOf(id: Long): String = idx.byId[id]?.fen ?: START_FEN

    val fen: String get() = drill?.fen ?: fenOf(selected)

    val lastMove: Pair<String, String>?
        get() = drill?.lastMove ?: idx.byId[selected]?.uci?.takeIf { it.length >= 4 }?.let { it.substring(0, 2) to it.substring(2, 4) }

    /** Your prepared move (green) or the opponent replies you have (blue), max 8. */
    val arrows: List<Arrow>
        get() = drill?.arrows ?: extraArrows ?: idx.children(selected).take(8).map {
            Arrow(it.uci.substring(0, 2), it.uci.substring(2, 4), if (it.mine) BoardColors.arrowGreen else BoardColors.arrowBlue)
        }

    fun select(id: Long) {
        selected = if (id != 0L && !idx.byId.containsKey(id)) 0 else id
        extraArrows = null
    }

    fun back() { select(idx.byId[selected]?.parentId ?: 0) }
    fun forward() { idx.children(selected).firstOrNull()?.let { select(it.id) } }
    fun flip() { orientation = orientation.other }

    // ------------------------------------------------------------------ build: editing
    /** A move on the board (or typed) in build mode. */
    fun onBuildMove(mv: MoveInfo): Boolean {
        if (busy) return false
        val after = Game.of(fenOf(selected), emptyList(), deps.rules)?.play(mv.uci)?.fen ?: return false
        val existing = idx.children(selected).firstOrNull { sameUci(it.uci, mv.uci) || fenKey(it.fen) == fenKey(after) }
        if (existing != null) { select(existing.id); return true }
        if (tree.nodes.size >= tree.maxNodes) {
            toast = ToastMsg("repertoire.full", kind = "warning")
            return false
        }
        onMoveLanded(mv, sideToMove(fenOf(selected)), true)
        addMove(selected, mv.uci)
        return true
    }

    private fun addMove(parentId: Long, uci: String) {
        busy = true
        scope.launch {
            try {
                var res = RepertoireApi.addNode(deps.api, side, parentId, uci, false)
                val c = res.conflict
                if (c != null) {
                    val ok = ask(
                        Msg(FeedbackKind.Info, "repertoire.conflict.title"),
                        Msg(FeedbackKind.Info, "repertoire.conflict.text", mapOf("existing" to MoveText(c.ply, c.existingSan), "next" to MoveText(c.ply, c.newSan))),
                        "repertoire.conflict.replace",
                        false,
                    )
                    if (!ok) return@launch
                    res = RepertoireApi.addNode(deps.api, side, parentId, uci, true)
                }
                val last = res.path.lastOrNull() ?: return@launch
                selected = last
                refreshAll()
                if (res.added > 0) {
                    idx.byId[last]?.let { n ->
                        feedback = Msg(FeedbackKind.Good, if (n.mine) "repertoire.details.addedMine" else "repertoire.details.addedTheirs", mapOf("move" to MoveText(n.ply, n.san)))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            } finally {
                busy = false
            }
        }
    }

    fun saveNote(n: RepNode, text: String) {
        val v = text.trim()
        if (v == n.note) return
        scope.launch {
            try {
                RepertoireApi.setNote(deps.api, n.id, v)
                loadTree()
                feedback = Msg(FeedbackKind.Good, "repertoire.details.noteSaved")
                later(1600) { if (feedback?.key == "repertoire.details.noteSaved") feedback = null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun deleteNode(n: RepNode) {
        val count = idx.countSubtree(n.id)
        scope.launch {
            val ok = ask(
                Msg(FeedbackKind.Info, "repertoire.delete.title", mapOf("move" to MoveText(n.ply, n.san))),
                if (count > 1) Msg(FeedbackKind.Info, "repertoire.delete.textMany", mapOf("count" to count - 1)) else Msg(FeedbackKind.Info, "repertoire.delete.textOne"),
                "repertoire.delete.confirm",
                true,
            )
            if (!ok) return@launch
            try {
                RepertoireApi.deleteNode(deps.api, n.id)
                selected = n.parentId
                feedback = null
                refreshAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun clearSide() {
        scope.launch {
            val ok = ask(
                Msg(FeedbackKind.Info, "repertoire.clear.title", mapOf("side" to SideInline(side))),
                Msg(FeedbackKind.Info, "repertoire.clear.text", mapOf("count" to tree.nodes.size)),
                "repertoire.clear.confirm",
                true,
            )
            if (!ok) return@launch
            try {
                RepertoireApi.clear(deps.api, side)
                selected = 0
                feedback = null
                refreshAll()
                loadRecent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun applyStarter(s: Starter) {
        if (busy) return
        busy = true
        starterBusy = s.id
        scope.launch {
            try {
                val r = RepertoireApi.applyStarter(deps.api, s.id)
                toast = if (r.added > 0) ToastMsg("repertoire.starters.added", mapOf("count" to r.lines), "success") else ToastMsg("repertoire.starters.nothing", kind = "info")
                if (r.skipped > 0) {
                    val first = toast
                    later(1800) { if (toast == first || toast == null) toast = ToastMsg("repertoire.starters.skipped", mapOf("count" to r.skipped), "info") }
                }
                refreshAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            } finally {
                busy = false
                starterBusy = null
            }
        }
    }

    // ------------------------------------------------------------------ recent games
    fun showInTree(d: Deviation) {
        if (d.side != side) { navigate = "#/repertoire/${d.side}?node=${d.parentId}"; return }
        scope.launch {
            if (drill != null) exitDrillNow()
            select(d.parentId)
            if (d.status == "deviated") {
                val arr = d.expected.filter { it.uci.length >= 4 }.map { Arrow(it.uci.substring(0, 2), it.uci.substring(2, 4), BoardColors.arrowGreen) }.toMutableList()
                if (d.playedUci.length >= 4) arr += Arrow(d.playedUci.substring(0, 2), d.playedUci.substring(2, 4), BoardColors.arrowRed)
                extraArrows = arr
                feedback = Msg(FeedbackKind.Info, "repertoire.recent.arrowsHint")
            }
            scrollToWorkspace++
        }
    }

    fun addDeviation(d: Deviation) {
        deviationBusy = d.gameId
        scope.launch {
            try {
                val r = RepertoireApi.addNode(deps.api, d.side, d.parentId, d.playedUci, false)
                val id = r.path.lastOrNull() ?: 0
                toast = ToastMsg("repertoire.recent.added", kind = "success")
                if (d.side == side) {
                    selected = id
                    refreshAll()
                    loadRecent()
                    scrollToWorkspace++
                } else {
                    navigate = "#/repertoire/${d.side}?node=$id"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            } finally {
                deviationBusy = null
            }
        }
    }

    // ------------------------------------------------------------------ timers
    private fun later(ms: Long, block: () -> Unit) {
        timers.removeAll { !it.isActive }
        timers += scope.launch { delay(ms); block() }
    }

    private fun clearTimers() {
        timers.forEach { it.cancel() }
        timers.clear()
    }

    fun dispose() {
        clearTimers()
        drill?.let { it.token++ }
    }

    // ------------------------------------------------------------------ drill
    fun startDrill(practice: Boolean) {
        clearTimers()
        drill?.let { it.token++ }
        feedback = null
        extraArrows = null
        val d = DrillState(practice)
        d.dueTotal = sideStats(side).due
        d.orientation = sideColor
        drill = d
        scrollToWorkspace++
        nextLine(d)
    }

    fun exitDrill() {
        scope.launch { exitDrillNow() }
    }

    private suspend fun exitDrillNow() {
        clearTimers()
        drill?.let { it.token++ }
        drill = null
        try {
            val a = scope.async { loadTree() }
            val b = scope.async { loadSummary() }
            a.await(); b.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun skipLine() { drill?.let { nextLine(it) } }

    private fun nextLine(d: DrillState) {
        val my = ++d.token
        d.waiting = false
        d.arrows = emptyList()
        d.note = null
        val retry = d.retry.removeFirstOrNull()
        if (retry != null) {
            d.line = retry
            d.isRetry = true
            d.feedback = Msg(FeedbackKind.Info, "repertoire.drill.retryIntro")
            beginLine(d, my)
            return
        }
        d.isRetry = false
        scope.launch {
            val res = try {
                RepertoireApi.drillNext(deps.api, side, d.practice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (my == d.token) d.feedback = Msg(FeedbackKind.Bad, "", mapOf("raw" to (e.message ?: "")))
                return@launch
            }
            if (my != d.token || drill !== d) return@launch
            val line = res.line
            if (line != null) d.dueTotal = line.dueTotal
            if (line == null || line.nodes.isEmpty()) { finish(d); return@launch }
            d.line = line
            d.feedback = null
            beginLine(d, my)
        }
    }

    private fun beginLine(d: DrillState, my: Int) {
        d.at = 0
        d.failedHere = false
        d.orientation = if (d.line?.side == "black") Side.Black else Side.White
        step(d, my)
    }

    private fun step(d: DrillState, my: Int) {
        if (my != d.token || drill !== d) return
        val line = d.line ?: return
        if (d.at >= line.nodes.size) {
            d.prompt = "done" to Msg(FeedbackKind.Good, "repertoire.drill.lineDone")
            if (!d.failedHere) deps.sound("correct")
            later(NEXT_DELAY_MS + 300) { if (my == d.token) nextLine(d) }
            return
        }
        val n = line.nodes[d.at]
        if (!n.mine) {
            d.waiting = false
            d.prompt = "theirs" to Msg(FeedbackKind.Info, "repertoire.drill.opponentThinking")
            later(OPP_DELAY_MS) {
                if (my != d.token || drill !== d) return@later
                val before = d.fen
                d.at++
                Game.of(before, emptyList(), deps.rules)?.findLegal(n.uci)?.let { onMoveLanded(it, sideToMove(before), false) }
                step(d, my)
            }
            return
        }
        d.failedHere = false
        d.waiting = true
        d.prompt = "mine" to Msg(FeedbackKind.Info, "repertoire.drill.yourMove", mapOf("side" to SideName(line.side), "n" to (n.ply + 1) / 2))
    }

    /** First miss on this card: record it (server reschedules) and queue the line for a retry. */
    private fun markWrong(d: DrillState, n: RepNode, uci: String) {
        if (d.failedHere) return
        d.failedHere = true
        d.reviewed++
        if (!d.isRetry) {
            scope.launch {
                try {
                    val r = RepertoireApi.attempt(deps.api, n.id, uci)
                    if (r.card != null && n.isDue && d.dueTotal > 0) d.dueTotal--
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
        val line = d.line ?: return
        if (d.retry.size < MAX_RETRY && !d.isRetry) d.retry.addLast(line.copy(nodes = line.nodes.take(d.at + 1)))
    }

    private fun showAnswer(d: DrillState, n: RepNode, msg: Msg) {
        d.arrows = listOf(Arrow(n.uci.substring(0, 2), n.uci.substring(2, 4), BoardColors.arrowGreen))
        d.feedback = msg
    }

    fun reveal() {
        val d = drill ?: return
        if (!d.waiting) return
        val n = d.line?.nodes?.getOrNull(d.at) ?: return
        if (!n.mine) return
        markWrong(d, n, "")
        showAnswer(d, n, Msg(FeedbackKind.Bad, "repertoire.drill.revealed", mapOf("move" to MoveText(n.ply, n.san))))
    }

    /** A move on the board (or typed) in drill mode; false = rejected. */
    fun onDrillMove(mv: MoveInfo): Boolean {
        val d = drill ?: return false
        if (!d.waiting) return false
        val n = d.line?.nodes?.getOrNull(d.at) ?: return false
        if (!n.mine) return false
        val before = d.fen
        val after = Game.of(before, emptyList(), deps.rules)?.play(mv.uci)?.fen
        val correct = sameUci(mv.uci, n.uci) || (after != null && fenKey(after) == fenKey(n.fen))
        if (!correct) {
            markWrong(d, n, mv.uci)
            deps.sound("wrong")
            fx?.shake()
            showAnswer(d, n, Msg(FeedbackKind.Bad, "repertoire.drill.wrong", mapOf("played" to SanText(mv.san), "move" to MoveText(n.ply, n.san))))
            return false
        }
        d.waiting = false
        d.arrows = emptyList()
        if (!d.failedHere) {
            d.reviewed++
            d.correct++
            if (!d.isRetry) {
                scope.launch {
                    try {
                        RepertoireApi.attempt(deps.api, n.id, mv.uci)
                        if (n.isDue && d.dueTotal > 0) d.dueTotal--
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
            d.feedback = Msg(FeedbackKind.Good, if (d.isRetry) "repertoire.drill.fixed" else "repertoire.drill.correct", mapOf("move" to MoveText(n.ply, n.san)))
        } else {
            d.feedback = Msg(FeedbackKind.Info, "repertoire.drill.nowYouKnow")
        }
        d.note = n.note.takeIf { it.isNotBlank() }
        onMoveLanded(mv, sideToMove(before), true)
        d.at++
        val my = d.token
        later(380) { step(d, my) }
        return true
    }

    private fun finish(d: DrillState) {
        d.waiting = false
        d.prompt = "done" to Msg(FeedbackKind.Good, "repertoire.drill.allDone")
        d.feedback = null
        d.finished = true
        if (d.reviewed > 0) {
            deps.sound("gameEnd")
            fx?.confetti()
        }
        scope.launch { loadSummary() }
    }
}

/** A move label param ("7… Nf6") rendered with the user's notation. */
data class MoveText(val ply: Int, val san: String)

/** A bare SAN param rendered with the user's notation. */
data class SanText(val san: String)

/** "White" / "Black" inside a sentence. */
data class SideInline(val side: String)

/** "White" / "Black" as a name. */
data class SideName(val side: String)
