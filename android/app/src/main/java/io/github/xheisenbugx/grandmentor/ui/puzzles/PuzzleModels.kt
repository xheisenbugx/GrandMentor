package io.github.xheisenbugx.grandmentor.ui.puzzles

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

// API shapes used by the puzzle pages (docs/CONTRACT.md §4 "Puzzles", "Learn from your mistakes",
// "Weekly personal set"). Unknown fields are ignored (GmJson), so only what the UI reads is here.

/**
 * A pack puzzle (or a mistake card / weekly item turned into one). `moves[0]` is the opponent's
 * set-up move unless [userFirst], in which case the solver moves first from [fen].
 */
@Serializable
data class Puzzle(
    val id: String = "",
    val fen: String = "",
    val moves: List<String> = emptyList(),
    val rating: Int? = null,
    val themes: List<String> = emptyList(),
    @SerialName("userFirst") val userFirst: Boolean = false,
)

@Serializable
data class ThemeCount(val theme: String = "", val count: Int? = null)

/** The fields of `/api/profile` the puzzle pages read. */
@Serializable
data class PuzzleProfile(
    @SerialName("puzzle_rating") val puzzleRating: Double? = null,
    @SerialName("puzzles_solved") val puzzlesSolved: Int = 0,
    @SerialName("puzzles_failed") val puzzlesFailed: Int = 0,
    @SerialName("rush_best") val rushBest: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 0,
)

@Serializable
data class AttemptBody(val solved: Boolean, @SerialName("time_ms") val timeMs: Long)

/** `POST /api/puzzles/:id/attempt` → `{rating, delta}`. */
@Serializable
data class RatingResult(val rating: Double = 0.0, val delta: Double = 0.0)

@Serializable
data class RushScoreBody(val score: Int, val mode: String)

@Serializable
data class RushScoreResult(
    val best: Int? = null,
    @SerialName("mode_best") val modeBest: Int? = null,
    @SerialName("previous_mode_best") val previousModeBest: Int? = null,
)

@Serializable
data class RushBests(val bests: Map<String, Int> = emptyMap(), val overall: Int = 0)

@Serializable
data class RushBestsBody(val bests: Map<String, Int>)

// ----- Learn from your mistakes ------------------------------------------------------------

@Serializable
data class MistakeSummary(
    val due: Int = 0,
    val total: Int = 0,
    val graduated: Int = 0,
    val learning: Int = 0,
    @SerialName("next_due_in_secs") val nextDueInSecs: Long? = null,
)

@Serializable
data class MistakeCard(
    val id: Long = 0,
    val fen: String = "",
    @SerialName("prev_fen") val prevFen: String? = null,
    @SerialName("prev_uci") val prevUci: String? = null,
    @SerialName("played_uci") val playedUci: String = "",
    @SerialName("played_san") val playedSan: String = "",
    @SerialName("best_uci") val bestUci: String = "",
    @SerialName("best_san") val bestSan: String = "",
    val solution: List<String> = emptyList(),
    @SerialName("game_id") val gameId: Long? = null,
    @SerialName("move_number") val moveNumber: Int = 0,
    val classification: String = "",
    val phase: String = "",
    val opponent: String = "",
    @SerialName("bot_id") val botId: String? = null,
    val explanation: String = "",
    @SerialName("due_in_secs") val dueInSecs: Long? = null,
    val streak: Int = 0,
)

@Serializable
data class MistakeNext(val card: MistakeCard? = null, val due: Boolean = false, val summary: MistakeSummary? = null)

@Serializable
data class MistakeSync(val added: Int = 0, val more: Boolean = false, val summary: MistakeSummary? = null)

@Serializable
data class MistakeOutcome(
    val card: MistakeCard? = null,
    val counted: Boolean = false,
    @SerialName("graduated_now") val graduatedNow: Boolean = false,
    val summary: MistakeSummary? = null,
)

@Serializable
data class SummaryOnly(val summary: MistakeSummary? = null)

// ----- Weekly set ---------------------------------------------------------------------------

@Serializable
data class WeeklyProgress(val total: Int = 0, val done: Int = 0, val solved: Int = 0)

@Serializable
data class FocusTheme(
    val theme: String = "",
    val reason: String = "starter",
    @SerialName("game_misses") val gameMisses: Int = 0,
    @SerialName("puzzle_attempts") val puzzleAttempts: Int = 0,
    @SerialName("puzzle_fails") val puzzleFails: Int = 0,
)

/** Own-game context of a weekly "mistake" item. */
@Serializable
data class WeeklyGame(
    @SerialName("game_id") val gameId: JsonElement? = null,
    val opponent: String = "",
    @SerialName("played_san") val playedSan: String = "",
    @SerialName("best_san") val bestSan: String = "",
) {
    /** The game id as a route segment (the API sends a number). */
    val gameRef: String?
        get() = (gameId as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
}

@Serializable
data class WeeklyItem(
    val index: Int = 0,
    val kind: String = "puzzle",
    val theme: String = "",
    val puzzle: Puzzle = Puzzle(),
    val game: WeeklyGame? = null,
    val result: String? = null,
)

@Serializable
data class WeeklySet(
    val week: String = "",
    @SerialName("week_start") val weekStart: String = "",
    @SerialName("set_id") val setId: Long = 0,
    val focus: List<FocusTheme> = emptyList(),
    val items: List<WeeklyItem> = emptyList(),
    val progress: WeeklyProgress? = null,
    val finished: Boolean = false,
)

@Serializable
data class WeeklyAttemptBody(
    @SerialName("set_id") val setId: Long,
    val index: Int,
    val solved: Boolean,
    @SerialName("time_ms") val timeMs: Long,
)

@Serializable
data class WeeklyAttemptResult(
    val item: WeeklyItem? = null,
    val progress: WeeklyProgress? = null,
    val finished: Boolean = false,
    val rating: RatingResult? = null,
)

@Serializable
data class WeeklyThemeStat(val theme: String = "", val attempted: Int = 0, val solved: Int = 0)

@Serializable
data class WeeklyWeek(
    val week: String = "",
    @SerialName("week_start") val weekStart: String = "",
    val progress: WeeklyProgress? = null,
    val themes: List<WeeklyThemeStat> = emptyList(),
)

@Serializable
data class WeeklyHistory(val weeks: List<WeeklyWeek> = emptyList())

@Serializable
class EmptyBody
