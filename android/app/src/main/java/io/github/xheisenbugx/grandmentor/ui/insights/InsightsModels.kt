package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// `GET /api/insights` (docs/CONTRACT.md "Insights"). Every field has a default.

@Immutable
@Serializable
data class Insights(
    @SerialName("games_analyzed") val gamesAnalyzed: Int = 0,
    @SerialName("min_games") val minGames: Int = 0,
    val ready: Boolean = false,
    @SerialName("total_games") val totalGames: Int = 0,
    val unreviewed: Int = 0,
    val reviewable: Int = 0,
    val weaknesses: List<Weakness> = emptyList(),
    val phases: List<PhaseStat> = emptyList(),
    val hanging: List<HangingStat> = emptyList(),
    val tactics: List<TacticStat> = emptyList(),
    @SerialName("accuracy_trend") val accuracyTrend: List<TrendPoint> = emptyList(),
    @SerialName("average_accuracy") val averageAccuracy: Double? = null,
    @SerialName("by_color") val byColor: Map<String, Record> = emptyMap(),
    @SerialName("by_opening") val byOpening: List<OpeningRecord> = emptyList(),
    val conversion: Conversion = Conversion(),
    @SerialName("time_trouble") val timeTrouble: TimeTrouble? = null,
) {
    /** The web's `num(data.min_games) || 3`. */
    val minOrDefault: Int get() = minGames.takeIf { it > 0 } ?: 3
}

@Serializable
data class Weakness(
    val id: String = "",
    val title: String = "",
    val explanation: String = "",
    val count: Int = 0,
    val games: Int = 0,
    val score: Double = 0.0,
    val theme: String? = null,
    val examples: List<Example> = emptyList(),
    val drill: Drill? = null,
)

@Serializable
data class Example(
    @SerialName("game_id") val gameId: Long = 0,
    val ply: Int = 0,
    val fen: String = "",
    @SerialName("move_uci") val moveUci: String = "",
    @SerialName("move_san") val moveSan: String = "",
    @SerialName("best_uci") val bestUci: String = "",
    @SerialName("best_san") val bestSan: String = "",
    val color: String = "white",
    val classification: String = "mistake",
)

@Serializable
data class Drill(val href: String = "", val label: String = "")

@Serializable
data class PhaseStat(
    val phase: String = "",
    val moves: Int = 0,
    val inaccuracies: Int = 0,
    val mistakes: Int = 0,
    val blunders: Int = 0,
) {
    val total: Int get() = inaccuracies + mistakes + blunders

    /** Errors (incl. inaccuracies) per 100 moves. */
    val rate: Double get() = if (moves > 0) total * 100.0 / moves else 0.0
}

@Serializable
data class HangingStat(val piece: String = "", val count: Int = 0)

@Serializable
data class TacticStat(val theme: String = "", val count: Int = 0)

@Serializable
data class TrendPoint(
    @SerialName("game_id") val gameId: Long = 0,
    val date: String = "",
    val accuracy: Double = 0.0,
    val outcome: String = "",
    val color: String = "",
)

@Serializable
data class Record(
    val games: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val accuracy: Double? = null,
)

@Serializable
data class OpeningRecord(
    val name: String = "",
    val games: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val accuracy: Double? = null,
) {
    val record: Record get() = Record(games, wins, losses, draws, accuracy)
}

@Serializable
data class Conversion(
    @SerialName("winning_games") val winningGames: Int = 0,
    val converted: Int = 0,
    val failed: List<FailedConversion> = emptyList(),
)

@Serializable
data class FailedConversion(
    @SerialName("game_id") val gameId: Long = 0,
    val ply: Int = 0,
    val fen: String = "",
    val color: String = "white",
    val outcome: String = "draw",
    @SerialName("best_cp") val bestCp: Int = 0,
)

@Serializable
data class TimeTrouble(
    @SerialName("games_with_clock") val gamesWithClock: Int = 0,
    @SerialName("low_time_secs") val lowTimeSecs: Int = 30,
    @SerialName("low_time_moves") val lowTimeMoves: Int = 0,
    @SerialName("low_time_errors") val lowTimeErrors: Int = 0,
    @SerialName("normal_moves") val normalMoves: Int = 0,
    @SerialName("normal_errors") val normalErrors: Int = 0,
)

@Serializable
data class ReviewNextBody(val skip: List<Long> = emptyList())

@Serializable
data class ReviewNextReply(@SerialName("game_id") val gameId: Long? = null, val remaining: Int = 0)

/** Most games reviewed per click of "Review my unreviewed games". */
const val MAX_BATCH = 10

/** Game Review link for one moment of a game (`momentHref`). */
fun momentHref(gameId: Long, ply: Int): String = "#/review/$gameId?ply=$ply"

/** "12." / "12…" for the side to move in [fen]. */
fun moveNumber(fen: String): String {
    val parts = fen.split(' ')
    val n = parts.getOrNull(5)?.toIntOrNull()?.takeIf { it > 0 } ?: 1
    return if (parts.getOrNull(1) == "b") "$n…" else "$n."
}

/** Errors (mistakes + blunders) per game, one decimal; null without games. */
fun errorsPerGame(d: Insights): Double? {
    if (d.gamesAnalyzed <= 0) return null
    val costly = d.phases.sumOf { it.mistakes + it.blunders }
    return Math.round(costly * 10.0 / d.gamesAnalyzed) / 10.0
}

/** Conversion advantage label: "M" for mate scores, else "+12.5" pawns. */
fun advantageLabel(cp: Int, format: (Double) -> String): String =
    if (cp >= 10000) "M" else "+" + format(Math.round(cp / 10.0) / 10.0)

/** Square (file 0..7, rank-from-top 0..7) of [sq] on a board seen from [flip] side, or null. */
fun squareXY(sq: String, flip: Boolean): Pair<Int, Int>? {
    if (sq.length < 2) return null
    val f = "abcdefgh".indexOf(sq[0])
    val r = sq[1].digitToIntOrNull() ?: return null
    if (f < 0 || r !in 1..8) return null
    return (if (flip) 7 - f else f) to (if (flip) r - 1 else 8 - r)
}

/** Pieces of a FEN placement as (code like "wN", x, y) on the displayed board. */
fun fenPieces(fen: String, flip: Boolean): List<Triple<String, Int, Int>> {
    val rows = fen.substringBefore(' ').split('/')
    val out = ArrayList<Triple<String, Int, Int>>(32)
    for (r in 0 until minOf(8, rows.size)) {
        var f = 0
        for (ch in rows[r]) {
            if (f > 7) break
            if (ch in '1'..'8') {
                f += ch - '0'
                continue
            }
            if (ch !in "prnbqkPRNBQK") {
                f++
                continue
            }
            val code = (if (ch.isUpperCase()) "w" else "b") + ch.uppercaseChar()
            out += Triple(code, if (flip) 7 - f else f, if (flip) 7 - r else r)
            f++
        }
    }
    return out
}

val UCI_RE = Regex("^[a-h][1-8][a-h][1-8]")
