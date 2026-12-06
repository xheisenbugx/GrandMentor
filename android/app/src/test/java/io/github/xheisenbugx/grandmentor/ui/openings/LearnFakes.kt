package io.github.xheisenbugx.grandmentor.ui.openings

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Replay
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.LocalStore
import java.io.File

/** One recorded API call. */
data class Call(val method: String, val path: String, val body: String?)

/**
 * A scripted [Api]: the first registered route whose method matches and whose path starts with the prefix
 * answers; unknown calls are 404. Every call is recorded.
 */
class FakeApi(private val routes: MutableList<Triple<String, String, (String?) -> ApiResponse>> = mutableListOf()) : Api {
    val calls = mutableListOf<Call>()

    fun on(method: String, prefix: String, status: Int = 200, body: (String?) -> String): FakeApi {
        routes.add(Triple(method, prefix) { b -> ApiResponse(status, body(b)) })
        return this
    }

    fun on(method: String, prefix: String, json: String, status: Int = 200) = on(method, prefix, status) { json }

    fun calls(method: String, prefix: String) = calls.filter { it.method == method && it.path.startsWith(prefix) }

    override suspend fun call(method: String, path: String, body: String?): ApiResponse {
        calls += Call(method, path, body)
        val r = routes.firstOrNull { it.first == method && path.startsWith(it.second) } ?: return ApiResponse(404, """{"error":"not found: $path"}""")
        return r.third(body)
    }
}

/**
 * Scripted move rules: `positions[movesKey]` is the position after those UCI moves
 * (`""` = start); `moves[movesKey]` the legal moves there. Unknown sequences are illegal.
 */
class ScriptRules(
    private val start: String,
    private val positions: Map<String, String>,
    private val legal: Map<String, List<MoveInfo>>,
    private val flags: Map<String, (Replay) -> Replay> = emptyMap(),
) : Rules {
    override fun replay(fen: String, moves: List<String>): Replay {
        val key = moves.joinToString(",")
        val pos = positions[key] ?: return Replay(startFen = start, fen = start, fens = listOf(start), error = "illegal move ${moves.lastOrNull()}")
        val played = ArrayList<MoveInfo>()
        val fens = arrayListOf(start)
        for (i in moves.indices) {
            val before = moves.take(i).joinToString(",")
            played += legal[before].orEmpty().first { it.uci == moves[i] }
            fens += positions[moves.take(i + 1).joinToString(",")]!!
        }
        val turn = pos.split(' ').getOrNull(1)?.firstOrNull() ?: 'w'
        val r = Replay(startFen = start, fen = pos, fens = fens, played = played, legal = legal[key].orEmpty(), turn = turn)
        return flags[key]?.invoke(r) ?: r
    }
}

/** A [LocalStore] backed by a temp file. */
fun memStore(): LocalStore = LocalStore(File.createTempFile("gm-store", ".json").apply { delete(); deleteOnExit() })

/** The real English strings when the build generated them (else keys show raw). */
fun testI18n(): I18n {
    val f = File("build/generated/gm/assets/i18n/en.json")
    val cat = if (f.exists()) Catalog.parse(f.readText()) else Catalog(emptyMap())
    return I18n(Language.En, cat, Catalog(emptyMap()), I18n.EnglishPlurals)
}

fun mv(uci: String, san: String, piece: Char = 'p', captured: Char? = null) =
    MoveInfo(uci, san, uci.substring(0, 2), uci.substring(2, 4), promotion = uci.getOrNull(4), piece = piece, captured = captured, flags = if (captured != null) "c" else "n")
