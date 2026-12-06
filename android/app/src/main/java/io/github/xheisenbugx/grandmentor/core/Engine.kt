package io.github.xheisenbugx.grandmentor.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The native engine-session calls; swapped for a fake in tests. */
interface EngineTransport {
    fun open(): Long
    fun send(session: Long, message: String)
    fun poll(session: Long, timeoutMs: Long): String?
    fun close(session: Long)
}

object NativeEngineTransport : EngineTransport {
    override fun open() = Native.engineOpen()
    override fun send(session: Long, message: String) = Native.engineSend(session, message)
    override fun poll(session: Long, timeoutMs: Long) = Native.enginePoll(session, timeoutMs)
    override fun close(session: Long) = Native.engineClose(session)
}

/**
 * Live analysis, the app's version of the web's `/api/engine/ws` socket. One collector reads
 * [messages] (`info` while searching, then `done`, or `error`); a new [analyze] stops the
 * previous search. The search runs on the engine pool's threads, never the main thread.
 *
 * Messages are the socket's JSON objects: `{type, id, depth, score_cp|mate, pv, multipv, ...}`.
 */
class EngineSession private constructor(
    private val transport: EngineTransport,
    private val id: Long,
    private val io: CoroutineDispatcher,
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val nextId = AtomicInteger(0)

    val isClosed: Boolean get() = closed.get()

    /** Server messages until the session is closed. Collect once. */
    val messages: Flow<JsonObject> = flow {
        while (currentCoroutineContext().isActive && !closed.get()) {
            // poll() blocks up to POLL_MS; yield() keeps the loop cancellable between polls.
            val raw = transport.poll(id, POLL_MS)
            if (raw == null) {
                yield()
                continue
            }
            val msg = runCatching { GmJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: continue
            emit(msg)
        }
    }.flowOn(io)

    /**
     * Starts analysing [fen]; returns the request id echoed in its replies. [movetimeMs],
     * [depth] and [nodes] are clamped by the backend exactly as for the web.
     */
    fun analyze(fen: String, multipv: Int = 1, movetimeMs: Long? = null, depth: Int? = null, nodes: Long? = null): Int {
        val rid = nextId.incrementAndGet()
        send(
            buildJsonObject {
                put("type", "analyze")
                put("id", rid)
                put("fen", fen)
                put("multipv", multipv)
                movetimeMs?.let { put("movetime_ms", it) }
                depth?.let { put("depth", it) }
                nodes?.let { put("nodes", it) }
            },
        )
        return rid
    }

    fun stop() = send(buildJsonObject { put("type", "stop") })

    fun ping() = send(buildJsonObject { put("type", "ping") })

    private fun send(msg: JsonObject) {
        if (!closed.get()) transport.send(id, msg.toString())
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) transport.close(id)
    }

    companion object {
        private const val POLL_MS = 250L

        /** A new session, or `null` when every slot is taken (the web shows "engine busy"). */
        fun open(transport: EngineTransport = NativeEngineTransport, io: CoroutineDispatcher = Dispatchers.IO): EngineSession? {
            val id = transport.open()
            return if (id == 0L) null else EngineSession(transport, id, io)
        }
    }
}

/** A score from White's point of view: centipawns or mate in N (negative = Black mates). */
@kotlinx.serialization.Serializable
data class Score(val cp: Int? = null, val mate: Int? = null) {
    /** "+0.34", "-1.20", "#3", "#-2" (the web's eval label). */
    fun label(): String = when {
        mate != null -> "#$mate"
        else -> {
            val v = (cp ?: 0) / 100.0
            (if (v >= 0) "+" else "-") + String.format(java.util.Locale.ROOT, "%.2f", kotlin.math.abs(v))
        }
    }
}

@kotlinx.serialization.Serializable
data class PvLine(val score: Score = Score(cp = 0), val moves: List<String> = emptyList(), val san: List<String> = emptyList())

/** An `info` / `done` message (gm-engine SearchInfo plus `type` and `id`). */
@kotlinx.serialization.Serializable
data class SearchInfo(
    val type: String = "",
    val id: kotlinx.serialization.json.JsonElement? = null,
    val depth: Int = 0,
    val seldepth: Int = 0,
    val nodes: Long = 0,
    val nps: Long = 0,
    @kotlinx.serialization.SerialName("time_ms") val timeMs: Long = 0,
    val lines: List<PvLine> = emptyList(),
    val error: String? = null,
) {
    val best: PvLine? get() = lines.firstOrNull()

    companion object {
        fun of(msg: JsonObject): SearchInfo = GmJson.decodeFromJsonElement(serializer(), msg)
    }
}
