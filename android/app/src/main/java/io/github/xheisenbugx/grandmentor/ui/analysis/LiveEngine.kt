package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The web's `EngineClient` on top of [EngineSession]: a lazily opened session, only the latest
 * [analyze] request gets callbacks (stale ids are dropped), updates are conflated and throttled
 * to [throttleMs] so a fast search does not recompose the screen for every info line. JSON is
 * decoded off the main thread; callbacks run on [scope]'s dispatcher (the UI).
 */
class LiveEngine(
    private val scope: CoroutineScope,
    private val throttleMs: Long = 60,
    private val open: () -> EngineSession? = { EngineSession.open() },
) {
    private var session: EngineSession? = null
    private var job: Job? = null
    private var activeId = -1
    private var onInfo: ((SearchInfo, Boolean) -> Unit)? = null
    private var onError: ((String?) -> Unit)? = null
    private var closed = false

    /**
     * Starts analysing [fen]; [onInfo] gets `(info, done)`, [onError] the engine's message (null
     * when no engine slot is free). A new call replaces the previous request.
     */
    fun analyze(
        fen: String,
        multipv: Int = 1,
        movetimeMs: Long = 3000,
        onInfo: (SearchInfo, Boolean) -> Unit,
        onError: (String?) -> Unit = {},
    ) {
        if (closed) return
        val s = session ?: open()?.also { session = it; collect(it) }
        if (s == null) {
            activeId = -1
            onError(null)
            return
        }
        this.onInfo = onInfo
        this.onError = onError
        activeId = s.analyze(fen, multipv = multipv, movetimeMs = movetimeMs)
    }

    /** Stops the current search; no more callbacks for it. */
    fun stop() {
        activeId = -1
        onInfo = null
        onError = null
        session?.stop()
    }

    fun close() {
        if (closed) return
        closed = true
        stop()
        job?.cancel()
        session?.close()
        session = null
    }

    private fun collect(s: EngineSession) {
        job = scope.launch {
            s.messages
                .mapNotNull { msg ->
                    val id = msg["id"]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }
                    val type = msg["type"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
                    if (type == null || type == "pong") return@mapNotNull null
                    Triple(id, type, runCatching { SearchInfo.of(msg) }.getOrNull())
                }
                .flowOn(Dispatchers.Default)
                .conflate()
                .collect { (id, type, info) ->
                    if (id != activeId) return@collect
                    when (type) {
                        "error" -> {
                            val cb = onError
                            activeId = -1
                            cb?.invoke(info?.error)
                        }
                        "info", "done" -> if (info != null) {
                            onInfo?.invoke(info, type == "done")
                            if (type == "done") activeId = -1
                        }
                    }
                    if (type == "info") delay(throttleMs)
                }
        }
    }
}
