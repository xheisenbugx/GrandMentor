package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Replay
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import java.io.File
import java.nio.file.Files

/** SANs for the fake rules (the same moves are "legal" for both sides). */
val FAKE_SANS = linkedMapOf(
    "e2e4" to "e4", "e7e5" to "e5", "g1f3" to "Nf3", "b8c6" to "Nc6", "d2d4" to "d4", "d7d5" to "d5",
    "f1c4" to "Bc4", "g8f6" to "Nf6", "d1h5" to "Qh5", "h5f7" to "Qxf7#", "a2a3" to "a3", "a7a6" to "a6",
)

/**
 * Scripted move rules for JVM tests (the native library is not loaded there): every move of
 * [FAKE_SANS] is legal in every position, the side to move alternates, FENs keep the start
 * placement with the side and a move counter (so they differ per ply), and marker moves end
 * the game. A start FEN beginning with "bad" is invalid.
 */
class FakeRules(
    private val mateOn: Set<String> = setOf("h5f7"),
    private val stalemateOn: Set<String> = emptySet(),
    private val checkOn: Set<String> = emptySet(),
    private val overFens: Set<String> = emptySet(),
) : Rules {
    var calls = 0
        private set

    override fun replay(fen: String, moves: List<String>): Replay {
        calls++
        val parts = fen.trim().split(Regex("\\s+"))
        if (fen.startsWith("bad") || parts.size < 2 || parts[1] !in setOf("w", "b")) return Replay(error = "invalid fen")
        val placement = parts[0]
        val first = parts[1][0]
        val castling = parts.getOrElse(2) { "-" }
        val startNo = parts.getOrNull(5)?.toIntOrNull() ?: 1
        fun sideAt(k: Int): Char = if (k % 2 == 0) first else if (first == 'w') 'b' else 'w'
        fun fenAt(k: Int): String = if (k == 0) parts.joinToString(" ").let { if (parts.size == 6) it else "$placement $first $castling - 0 $startNo" }
        else "$placement ${sideAt(k)} $castling - $k ${startNo + k}"
        val played = mutableListOf<MoveInfo>()
        var error: String? = null
        for (m in moves) {
            val san = FAKE_SANS[m]
            if (san == null) {
                error = "illegal move: $m"
                break
            }
            played += info(m)
            if (m in mateOn) break
        }
        val n = played.size
        val last = played.lastOrNull()?.uci
        val mate = last != null && last in mateOn
        val stale = last != null && last in stalemateOn
        val over = mate || stale || (n == 0 && fenAt(0) in overFens)
        return Replay(
            startFen = fenAt(0),
            fen = fenAt(n),
            fens = (0..n).map(::fenAt),
            played = played,
            legal = if (over) emptyList() else FAKE_SANS.keys.map(::info),
            turn = sideAt(n),
            check = mate || (last != null && last in checkOn),
            checkmate = mate,
            stalemate = stale,
            gameOver = over,
            error = error,
        )
    }

    companion object {
        fun info(uci: String) = MoveInfo(
            uci = uci,
            san = FAKE_SANS.getValue(uci),
            from = uci.take(2),
            to = uci.substring(2, 4),
            piece = FAKE_SANS.getValue(uci).first().let { if (it.isUpperCase()) it.lowercaseChar() else 'p' },
        )
    }
}

/** An [Api] answering from [routes] (`"METHOD /path"` prefix to `status to body`); records calls. */
class FakeApi(var routes: Map<String, Pair<Int, String>> = emptyMap()) : Api {
    val calls = mutableListOf<Triple<String, String, String?>>()

    override suspend fun call(method: String, path: String, body: String?): ApiResponse {
        calls += Triple(method, path, body)
        val key = "$method $path"
        val hit = routes.entries.filter { key.startsWith(it.key) }.maxByOrNull { it.key.length }?.value ?: (404 to """{"error":"not found"}""")
        return ApiResponse(hit.first, hit.second)
    }

    fun bodiesOf(method: String, path: String): List<String?> = calls.filter { it.first == method && it.second == path }.map { it.third }
}

fun tempStore(): LocalStore = LocalStore(File(Files.createTempDirectory("gm-play-test").toFile(), "local.json"))

/** English strings: the exported catalog when the build produced it, else keys come back as-is. */
val testI18n: I18n by lazy {
    val f = File("build/generated/gm/assets/i18n/en.json")
    val cat = if (f.exists()) Catalog.parse(f.readText()) else Catalog(emptyMap())
    I18n(Language.En, cat, cat, I18n.EnglishPlurals)
}

val martin = Bot(id = "martin", name = "Martin", elo = 250, avatar = "🙂", greeting = "Hi!", category = "beginner")
val adaptiveBot = Bot(id = ADAPTIVE_ID, name = "Adaptive", elo = 900, category = "coach")

/** Side effects seen by a test. */
class Recorder {
    val toasts = mutableListOf<Pair<String, ToastKind>>()
    val sounds = mutableListOf<String>()
    val announced = mutableListOf<String>()
    val navigated = mutableListOf<String>()
}
