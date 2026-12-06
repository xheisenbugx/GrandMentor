package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The web's `EngineClient` (api.js) on top of [EngineSession]: one active request at a time, its
 * `info` / `done` replies go to `onInfo(info, done)` on the caller's (main) dispatcher, an `error`
 * to `onError(message)`. The session is opened lazily off the main thread and reopened after a
 * failure, like the web socket reconnecting on the next `analyze`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveEngine(
    private val scope: CoroutineScope,
    private val unreachable: () -> String,
    private val open: () -> EngineSession? = { EngineSession.open() },
) {
    /** [after]: the id of the request before this one (replies to it are stale). */
    private class Req(val after: Int, val onInfo: (SearchInfo, Boolean) -> Unit, val onError: (String) -> Unit) {
        var id: Int = -1
    }

    // One engine command at a time, in call order.
    private val io = Dispatchers.IO.limitedParallelism(1)
    private var session: EngineSession? = null
    private var collector: Job? = null
    private var active: Req? = null
    private var closed = false
    private var lastId = 0

    fun analyze(fen: String, movetimeMs: Long, onInfo: (SearchInfo, Boolean) -> Unit, onError: (String) -> Unit) {
        if (closed) return
        val req = Req(lastId, onInfo, onError)
        active = req
        scope.launch {
            val s = withContext(io) { ensureSession() }
            if (s == null) {
                if (active === req) {
                    active = null
                    onError(unreachable())
                }
                return@launch
            }
            if (collector == null) collector = scope.launch { collect(s) }
            val id = withContext(io) { runCatching { s.analyze(fen, multipv = 1, movetimeMs = movetimeMs) }.getOrDefault(-1) }
            req.id = id
            if (id > lastId) lastId = id
        }
    }

    fun stop() {
        active = null
        val s = session ?: return
        scope.launch { withContext(io) { runCatching { s.stop() } } }
    }

    fun close() {
        closed = true
        active = null
        collector?.cancel()
        collector = null
        val s = session
        session = null
        if (s != null) {
            // Fire and forget: the scope may already be cancelled when the screen leaves.
            CoroutineScope(io).launch { runCatching { s.close() } }
        }
    }

    private fun ensureSession(): EngineSession? {
        session?.takeIf { !it.isClosed }?.let { return it }
        if (closed) return null
        return runCatching { open() }.getOrNull()?.also { session = it }
    }

    private suspend fun collect(s: EngineSession) {
        s.messages.collect { msg ->
            val req = active ?: return@collect
            val type = msg["type"]?.jsonPrimitive?.contentOrNull ?: return@collect
            val id = msg["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            if (id != null && (if (req.id >= 0) id != req.id else id <= req.after)) return@collect
            when (type) {
                "info", "done" -> {
                    val info = runCatching { SearchInfo.of(msg) }.getOrNull() ?: return@collect
                    req.onInfo(info, type == "done")
                }
                "error" -> {
                    active = null
                    req.onError(msg["error"]?.jsonPrimitive?.contentOrNull ?: unreachable())
                }
            }
        }
    }
}
