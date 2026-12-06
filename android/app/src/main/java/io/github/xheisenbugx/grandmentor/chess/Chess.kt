package io.github.xheisenbugx.grandmentor.chess

import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.Native
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

enum class Side(val code: Char) {
    White('w'), Black('b');

    val other: Side get() = if (this == White) Black else White

    companion object {
        fun of(c: Char): Side = if (c == 'b') Black else White
        fun of(s: String?): Side = if (s == "black" || s == "b") Black else White
    }
}

/** A piece: [side] and lowercase [type] (`p n b r q k`). [code] is the web's file name, e.g. `wN`. */
data class Piece(val side: Side, val type: Char) {
    val code: String get() = "${side.code}${type.uppercaseChar()}"

    companion object {
        fun ofFen(c: Char): Piece? {
            val t = c.lowercaseChar()
            if (t !in "pnbrqk") return null
            return Piece(if (c.isUpperCase()) Side.White else Side.Black, t)
        }
    }
}

/** Squares are 0..63 with a1 = 0, h1 = 7, a8 = 56 (file + 8 * rank). */
object Sq {
    fun of(name: String): Int? {
        if (name.length != 2) return null
        val f = name[0] - 'a'
        val r = name[1] - '1'
        return if (f in 0..7 && r in 0..7) r * 8 + f else null
    }

    fun name(sq: Int): String = "${'a' + sq % 8}${'1' + sq / 8}"
    fun file(sq: Int) = sq % 8
    fun rank(sq: Int) = sq / 8
    fun isLight(sq: Int) = (file(sq) + rank(sq)) % 2 == 1
}

/** Piece placement of a FEN (works for study positions that are not legal games, too). */
fun parsePlacement(fen: String): Array<Piece?> {
    val board = arrayOfNulls<Piece>(64)
    val placement = fen.trim().substringBefore(' ').ifEmpty { return board }
    var rank = 7
    var file = 0
    for (c in placement) {
        when {
            c == '/' -> { rank--; file = 0 }
            c.isDigit() -> file += c - '0'
            else -> {
                if (rank in 0..7 && file in 0..7) board[rank * 8 + file] = Piece.ofFen(c)
                file++
            }
        }
        if (rank < 0) break
    }
    return board
}

fun sideToMove(fen: String): Side = Side.of(fen.trim().split(' ').getOrNull(1)?.firstOrNull() ?: 'w')

/** One move with everything the UI needs (chess.js "verbose" shape). */
@Serializable
data class MoveInfo(
    val uci: String,
    val san: String,
    val from: String,
    val to: String,
    val promotion: Char? = null,
    val piece: Char = 'p',
    val captured: Char? = null,
    val flags: String = "n",
) {
    val isCapture: Boolean get() = 'c' in flags || 'e' in flags
    val isCastle: Boolean get() = 'k' in flags || 'q' in flags
    val isPromotion: Boolean get() = promotion != null
    val isCheck: Boolean get() = san.endsWith('+') || san.endsWith('#')
}

/** The replayed game (crates/gm-android/src/chess.rs). */
@Serializable
data class Replay(
    @SerialName("start_fen") val startFen: String = START_FEN,
    val fen: String = START_FEN,
    val fens: List<String> = listOf(START_FEN),
    val played: List<MoveInfo> = emptyList(),
    val legal: List<MoveInfo> = emptyList(),
    val turn: Char = 'w',
    val check: Boolean = false,
    val checkmate: Boolean = false,
    val stalemate: Boolean = false,
    val insufficient: Boolean = false,
    val threefold: Boolean = false,
    val fifty: Boolean = false,
    @SerialName("game_over") val gameOver: Boolean = false,
    val error: String? = null,
)

/** The move rules. [NativeRules] in the app; tests can use a fake. */
fun interface Rules {
    fun replay(fen: String, moves: List<String>): Replay
}

object NativeRules : Rules {
    override fun replay(fen: String, moves: List<String>): Replay {
        val req = buildJsonObject {
            put("fen", fen)
            put("moves", JsonArray(moves.map(::JsonPrimitive)))
        }
        return GmJson.decodeFromString(Replay.serializer(), Native.chess(req.toString()))
    }
}

/**
 * An immutable game: a start position plus moves. Every change replays through [Rules], so SAN,
 * legality and draw rules are the server's (shakmaty).
 */
class Game private constructor(val rules: Rules, val state: Replay, val moves: List<String>) {
    val startFen: String get() = state.startFen
    val fen: String get() = state.fen
    val turn: Side get() = Side.of(state.turn)
    val ply: Int get() = state.played.size
    val history: List<MoveInfo> get() = state.played
    val legal: List<MoveInfo> get() = state.legal
    val lastMove: MoveInfo? get() = state.played.lastOrNull()
    val isGameOver: Boolean get() = state.gameOver
    val sanList: List<String> get() = state.played.map { it.san }

    /** Plays a UCI or SAN move; `null` if illegal. */
    fun play(move: String): Game? {
        val uci = findLegal(move)?.uci ?: return null
        return Game(rules, rules.replay(startFen, moves + uci), moves + uci)
    }

    fun findLegal(move: String): MoveInfo? {
        val m = move.trim()
        return legal.firstOrNull { it.uci == m } ?: legal.firstOrNull { it.san == m || it.san.trimEnd('+', '#') == m.trimEnd('+', '#') }
    }

    fun legalFrom(square: String): List<MoveInfo> = legal.filter { it.from == square }

    fun undo(n: Int = 1): Game = if (n <= 0 || moves.isEmpty()) this else truncate(maxOf(0, moves.size - n))

    /** The game up to [plyCount] moves. */
    fun truncate(plyCount: Int): Game {
        val k = plyCount.coerceIn(0, moves.size)
        if (k == moves.size) return this
        return Game(rules, rules.replay(startFen, moves.take(k)), moves.take(k))
    }

    /** FEN after [ply] moves (0 = start). */
    fun fenAt(ply: Int): String = state.fens.getOrElse(ply.coerceIn(0, state.fens.size - 1)) { fen }

    companion object {
        /** A game from [fen] (default start) and [moves] (UCI or SAN). Invalid moves are dropped from the end. */
        fun of(fen: String = START_FEN, moves: List<String> = emptyList(), rules: Rules = NativeRules): Game? {
            val r = rules.replay(fen, moves)
            if (r.error != null && !r.error.startsWith("illegal move")) return null
            return Game(rules, r, r.played.map { it.uci })
        }
    }
}
