package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.a11y.pieceName
import io.github.xheisenbugx.grandmentor.ui.analysis.GameRecord
import io.github.xheisenbugx.grandmentor.ui.analysis.GameSummary
import io.github.xheisenbugx.grandmentor.ui.analysis.parseCachedReview
import io.github.xheisenbugx.grandmentor.ui.insights.Example
import io.github.xheisenbugx.grandmentor.ui.insights.Insights
import io.github.xheisenbugx.grandmentor.ui.insights.Weakness
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val PROGRESS = "grandmentor.training.v1"
const val VOICE_COACH = "grandmentor.voiceCoach.v1"

@Serializable
data class Rivalry(val wins: Int = 0, val draws: Int = 0, val losses: Int = 0)

@Serializable
data class Progress(
    val solved: List<String> = emptyList(),
    val season: Int = 1,
    val division: Int = 1,
    val round: Int = 1,
    val points: Int = 0,
    val cups: Int = 0,
    val rivals: Map<String, Rivalry> = emptyMap(),
) {
    val fixture get() = "$season-$round"

    fun score(i: I18n) = i.t("play.mentorLab.score", "round" to round,
        "points" to i.t("play.mentorLab.points", "count" to points),
        "cups" to i.t("play.mentorLab.cups", "count" to cups))

    // Each division has a stronger pool. Rotate the order each season for return matches.
    fun opponents(bots: List<Bot>): List<Bot> {
        val pool = bots.filter { it.id != ADAPTIVE_ID }.sortedBy { it.elo }.ifEmpty { bots }
        val offset = (pool.size - 3).coerceAtLeast(0) * (division - 1) / 2
        return List(3) { pool[(offset + (it + season - 1) % 3) % pool.size] }
    }

    fun finish(id: String, bot: String, outcome: String): Progress {
        if (id != fixture) return this
        val record = rivals[bot] ?: Rivalry()
        val (earned, updated) = when (outcome) {
            "win" -> 2 to record.copy(wins = record.wins + 1)
            "draw" -> 1 to record.copy(draws = record.draws + 1)
            else -> 0 to record.copy(losses = record.losses + 1)
        }
        val next = copy(points = points + earned, rivals = rivals + (bot to updated))
        if (round < 3) return next.copy(round = round + 1)
        val won = if (next.points >= 4) 1 else 0
        return next.copy(season = season + 1, round = 1, points = 0, division = minOf(3, division + won), cups = cups + won)
    }
}

internal fun LocalStore.progress() = read(PROGRESS, Progress.serializer())
    ?.takeIf { it.round in 1..3 && it.division in 1..3 && it.season in 1..1_000_000 } ?: Progress()

internal fun LocalStore.saveProgress(p: Progress) = write(PROGRESS, Progress.serializer(), p)

@Serializable
data class Challenge(
    val id: String,
    val fen: String,
    val side: Char,
    val answer: String,
    val lead: String? = null,
    val topic: String? = null,
) {
    val targetPly get() = if (lead == null) 1 else 2
}

// After 1.e4 e5 2.Qh5 Nc6, let the bot deliver the threat 3.Bc4.
internal val starter = Challenge(
    "f7", "r1bqkbnr/pppp1ppp/2n5/4p2Q/4P3/8/PPPP1PPP/RNB1KBNR w KQkq - 2 3", 'b', "g7g6", "f1c4",
)

internal data class Goal(val weakness: Weakness?, val positions: List<Challenge>) {
    // Once the set is complete, rotate through the least recently solved positions.
    fun next(p: Progress) = positions.minBy { p.solved.indexOf(it.id) }
}

/** Only script the preceding reply if replay leads to exactly the reviewed position. */
internal fun challenge(e: Example, source: Game?, rules: Rules = NativeRules): Challenge? {
    val board = Game.of(e.fen, rules = rules) ?: return null
    if (board.turn != Side.of(e.color) || board.legal.none { it.uci == e.bestUci } || e.bestUci == e.moveUci) return null
    val index = e.ply - 1
    val target = Challenge("${e.gameId}:${e.ply}:${e.bestUci}", e.fen, board.turn.code, e.bestUci)
    if (source == null || index !in 1 until source.ply || source.state.fens.getOrNull(index) != e.fen) return target
    return target.copy(fen = source.state.fens[index - 1], lead = source.moves[index - 1])
}

@Serializable
data class DoubleProfile(
    val side: Char,
    val games: Int,
    val moves: Int,
    val captures: Int,
    val checks: Int,
    val errors: Int,
    val reviewed: Int,
    val pieces: Map<Char, Int>,
    val book: Map<String, List<String>>,
) {
    /** Keep real choices (including blunders) in familiar positions. Away from those positions
     * defer most moves to the strength-matched bot and sample the rest from learned tendencies. */
    fun choose(game: Game, rng: Random = Random.Default): String? {
        if (game.turn.code != side || game.legal.isEmpty()) return null
        val known = book[fenKey(game.fen)].orEmpty().filter { uci -> game.legal.any { it.uci == uci } }
        if (known.isNotEmpty()) return known.random(rng)
        game.legal.firstOrNull { it.san.endsWith('#') }?.let { return it.uci }
        val errorRate = (errors + 1.0) / (reviewed + 10.0)
        if (rng.nextDouble() > minOf(.5, .12 + errorRate)) return null
        fun weight(m: MoveInfo): Double {
            val piece = (pieces[m.piece] ?: 0) + 1.0
            val capture = if (m.isCapture) captures else moves - captures
            val check = if (m.isCheck) checks else moves - checks
            return piece * (1.0 + capture) * (1.0 + check)
        }
        var pick = rng.nextDouble() * game.legal.sumOf(::weight)
        return game.legal.firstOrNull { pick -= weight(it); pick <= 0 }?.uci
    }
}

private val Side.firstIndex get() = if (this == Side.White) 0 else 1

internal fun learnDouble(records: List<GameRecord>, rules: Rules = NativeRules): DoubleProfile? {
    val samples = records.filter {
        it.userColor in listOf("white", "black") && it.moves.isNotEmpty() && isStandardStart(it.startFen.ifBlank { START_FEN }) &&
            "double" !in it.tags && "opening-practice" !in it.tags
    }.mapNotNull { r ->
        val game = Game.of(moves = r.moves.take(100), rules = rules) ?: return@mapNotNull null
        val side = Side.of(r.userColor)
        if (game.ply <= side.firstIndex || game.state.error != null) return@mapNotNull null
        Triple(side, game, parseCachedReview(r.reviewJson))
    }
    val group = samples.groupBy { it.first }.values.maxByOrNull { it.size } ?: return null
    val color = group.first().first
    val played = mutableListOf<MoveInfo>()
    val book = mutableMapOf<String, MutableList<String>>()
    var reviewed = 0
    var errors = 0
    for ((_, game, review) in group) {
        for (i in color.firstIndex until game.ply step 2) {
            val m = game.history[i]
            played += m
            book.getOrPut(fenKey(game.state.fens[i])) { mutableListOf() } += m.uci
            review?.moves?.getOrNull(i)?.let {
                reviewed++
                if (it.classification in setOf("mistake", "blunder", "miss")) errors++
            }
        }
    }
    return DoubleProfile(color.code, group.size, played.size, played.count { it.isCapture }, played.count { it.isCheck },
        errors, reviewed, played.groupingBy { it.piece }.eachCount(), book)
}

@Serializable
data class Training(val challenge: Challenge? = null, val double: DoubleProfile? = null, val fixture: String? = null) {
    fun move(game: Game): String? {
        val lead = challenge?.lead
        if (lead != null && game.ply == 0 && game.legal.any { it.uci == lead }) return lead
        return double?.choose(game)
    }
}

internal data class TrainingData(val goals: List<Goal>, val double: DoubleProfile?, val insights: Insights)

internal suspend fun loadTraining(api: Api): TrainingData = withContext(Dispatchers.Default) {
    val insights = api.get<Insights>("/api/insights")
    val recent = api.get<List<GameSummary>>("/api/games?limit=40")
    val records = mutableMapOf<Long, GameRecord?>()
    suspend fun record(id: Long): GameRecord? {
        if (id !in records) records[id] = try {
            api.get<GameRecord>("/api/games/$id")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // A game can be deleted between the list and the detail requests.
        }
        return records[id]
    }
    val goals = insights.weaknesses.sortedByDescending { it.score }.take(3).mapNotNull { w ->
        val positions = w.examples.take(3).mapNotNull { e ->
            val source = record(e.gameId)?.let { Game.of(it.startFen.ifBlank { START_FEN }, it.moves.take(512)) }
            challenge(e, source)?.copy(topic = w.title)
        }.distinctBy { it.id }
        if (positions.isEmpty()) null else Goal(w, positions)
    }
    val sample = recent.filter { it.botId != null && it.userColor != null && "double" !in it.tags && "custom-position" !in it.tags }
        .take(12).mapNotNull { record(it.id) }
    TrainingData(goals.ifEmpty { listOf(Goal(null, listOf(starter))) }, learnDouble(sample), insights)
}

private val notation = Regex("""(?<![\p{L}\d])([KQRBN]|[a-h](?=x))?(x?)([a-h][1-8])([+#]?)(?![\p{L}\d])""")

/** Read a threat like Qxf7# as words, even when it isn't the move just played. */
internal fun spokenTip(text: String, i: I18n): String =
    notation.replace(text.replace("**", "").replace("`", "")) { match ->
        val (role, capture, square, suffix) = match.destructured
        val piece = when {
            role.isEmpty() -> ""
            role.first().isLowerCase() -> pieceName(i, 'p')
            else -> pieceName(i, role.first())
        }
        val move = if (capture.isEmpty()) "$piece $square".trim() else
            i.t("play.mentorLab.capture", "piece" to piece, "square" to square)
        when (suffix) {
            "+" -> i.t("a11y.moves.withCheck", "move" to move)
            "#" -> i.t("a11y.moves.withMate", "move" to move)
            else -> move
        }
    }
