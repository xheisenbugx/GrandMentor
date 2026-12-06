package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.core.Score
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire types of the endpoints used by Analysis, Review, Editor and Library (docs/CONTRACT.md §3–4,
// crates/gm-store, gm-analysis, gm-content, gm-mentor). Unknown fields are ignored by GmJson.

/** `GET /api/games/:id` (gm-store GameRecord). */
@Serializable
data class GameRecord(
    val id: Long = 0,
    val white: String = "",
    val black: String = "",
    val result: String = "*",
    val termination: String = "",
    @SerialName("start_fen") val startFen: String = "",
    val moves: List<String> = emptyList(),
    val pgn: String = "",
    @SerialName("bot_id") val botId: String? = null,
    @SerialName("user_color") val userColor: String? = null,
    @SerialName("time_control") val timeControl: String? = null,
    @SerialName("opening_name") val openingName: String? = null,
    @SerialName("accuracy_white") val accuracyWhite: Float? = null,
    @SerialName("accuracy_black") val accuracyBlack: Float? = null,
    @SerialName("review_json") val reviewJson: String? = null,
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

/** `GET /api/games` item (gm-store GameSummary). */
@Serializable
data class GameSummary(
    val id: Long = 0,
    val white: String = "",
    val black: String = "",
    val result: String = "*",
    val termination: String = "",
    @SerialName("start_fen") val startFen: String = "",
    @SerialName("bot_id") val botId: String? = null,
    @SerialName("user_color") val userColor: String? = null,
    @SerialName("time_control") val timeControl: String? = null,
    @SerialName("opening_name") val openingName: String? = null,
    @SerialName("accuracy_white") val accuracyWhite: Float? = null,
    @SerialName("accuracy_black") val accuracyBlack: Float? = null,
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("move_count") val moveCount: Int = 0,
    @SerialName("final_fen") val finalFen: String = "",
    @SerialName("last_move") val lastMove: String = "",
)

/** `POST /api/games` body (gm-store NewGame). */
@Serializable
data class NewGame(
    val white: String,
    val black: String,
    val result: String,
    val termination: String,
    @SerialName("start_fen") val startFen: String,
    val moves: List<String>,
    @SerialName("bot_id") val botId: String? = null,
    @SerialName("user_color") val userColor: String? = null,
    @SerialName("time_control") val timeControl: String? = null,
    @SerialName("opening_name") val openingName: String? = null,
    val notes: String = "",
    val tags: List<String> = emptyList(),
)

/** `PUT /api/games/:id` body; null fields are left out (GmJson has explicitNulls = false). */
@Serializable
data class GamePatch(
    val notes: String? = null,
    val tags: List<String>? = null,
    val favorite: Boolean? = null,
)

@Serializable
data class PgnBody(val pgn: String)

@Serializable
data class ReviewRequest(@SerialName("game_id") val gameId: Long)

/** gm-content OpeningRef / BookMove / OpeningMatch (`GET /api/openings/lookup`). */
@Serializable
data class OpeningRef(val id: String = "", val eco: String = "", val name: String = "")

@Serializable
data class BookMove(val uci: String = "", val san: String = "", val name: String? = null, val weight: Int = 0)

@Serializable
data class OpeningMatch(val opening: OpeningRef = OpeningRef(), val continuations: List<BookMove> = emptyList())

/** `GET /api/mentor/position`. */
@Serializable
data class PositionIdeas(
    val ideas: List<String> = emptyList(),
    val eval: Score? = null,
    @SerialName("best_line_san") val bestLineSan: List<String> = emptyList(),
)

/** `POST /api/mentor/explain`. */
@Serializable
data class ExplainRequest(val fen: String, @SerialName("move_uci") val moveUci: String)

@Serializable
data class ExplainResponse(
    val classification: String = "",
    val explanation: String = "",
    @SerialName("played_san") val playedSan: String = "",
    @SerialName("best_move_uci") val bestMoveUci: String = "",
    @SerialName("best_move_san") val bestMoveSan: String = "",
    @SerialName("best_line_san") val bestLineSan: List<String> = emptyList(),
)

/** `POST /api/mentor/chat` (gm-mentor ChatRequest / ChatResponse). */
@Serializable
data class ChatTurn(val role: String, val text: String)

@Serializable
data class ChatRequest(
    val question: String,
    val fen: String,
    @SerialName("moves_san") val movesSan: List<String>,
    @SerialName("engine_lines") val engineLines: List<String>,
    val history: List<ChatTurn>,
)

@Serializable
data class ChatResponse(val answer: String = "", val source: String = "")

/** gm-analysis MoveReason (the grounded "why" of a mistake). */
@Serializable
data class MoveReason(
    val kind: String = "",
    val text: String = "",
    @SerialName("refutation_uci") val refutationUci: List<String> = emptyList(),
    @SerialName("refutation_san") val refutationSan: List<String> = emptyList(),
    @SerialName("refutation_key") val refutationKey: Int? = null,
    @SerialName("better_uci") val betterUci: List<String> = emptyList(),
    @SerialName("better_san") val betterSan: List<String> = emptyList(),
    @SerialName("better_key") val betterKey: Int? = null,
)

/** gm-analysis MoveReview. */
@Serializable
data class MoveReview(
    val ply: Int = 0,
    val san: String = "",
    val uci: String = "",
    val color: String = "white",
    @SerialName("fen_before") val fenBefore: String = "",
    @SerialName("fen_after") val fenAfter: String = "",
    @SerialName("eval_before") val evalBefore: Score? = null,
    @SerialName("eval_after") val evalAfter: Score? = null,
    @SerialName("best_move_uci") val bestMoveUci: String = "",
    @SerialName("best_move_san") val bestMoveSan: String = "",
    @SerialName("best_line_san") val bestLineSan: List<String> = emptyList(),
    val classification: String = "good",
    val explanation: String = "",
    @SerialName("opening_name") val openingName: String? = null,
    val reason: MoveReason? = null,
)

@Serializable
data class SideStats(
    val accuracy: Float = 0f,
    @SerialName("estimated_elo") val estimatedElo: Int = 0,
    val counts: Map<String, Int> = emptyMap(),
)

/** gm-analysis GameReview (`POST /api/review`, or a game's cached `review_json`). */
@Serializable
data class GameReview(
    @SerialName("start_fen") val startFen: String = "",
    val moves: List<MoveReview> = emptyList(),
    val evals: List<Score?> = emptyList(),
    val white: SideStats = SideStats(),
    val black: SideStats = SideStats(),
    val opening: OpeningRef? = null,
    @SerialName("key_moments") val keyMoments: List<Int> = emptyList(),
    val summary: String = "",
)
