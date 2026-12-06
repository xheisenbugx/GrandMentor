package io.github.xheisenbugx.grandmentor.ui.profile

import androidx.compose.runtime.Immutable
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.ui.home.Course
import io.github.xheisenbugx.grandmentor.ui.home.GameSummary
import io.github.xheisenbugx.grandmentor.ui.home.LessonProgress
import io.github.xheisenbugx.grandmentor.ui.home.Profile
import io.github.xheisenbugx.grandmentor.ui.home.gameOutcome
import io.github.xheisenbugx.grandmentor.ui.home.userAccuracy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Data and pure logic of the Profile page (web/js/pages/profile.js).

/** Avatars offered by the profile editor (profile.js `AVATARS`). */
val AVATARS = listOf(
    "♟️", "♞", "👑", "🦁", "🐯", "🦊", "🐼", "🐨", "🐸", "🐙", "🦄", "🐲",
    "🤖", "🧙", "🦸", "🥷", "🧑‍🎓", "🧑‍🚀", "🎩", "🌟", "🔥", "⚡", "🍀", "🎯",
)

const val NAME_MAX = 40

@Serializable
data class BotRecord(
    @SerialName("bot_id") val botId: String = "",
    val played: Int = 0,
    val won: Int = 0,
    val lost: Int = 0,
    val drawn: Int = 0,
)

@Serializable
data class RatingPoint(val at: String = "", val rating: Double = Double.NaN)

/** `/api/stats` (gm-store Stats; only what the page reads). */
@Serializable
data class Stats(
    @SerialName("games_played") val gamesPlayed: Int = 0,
    @SerialName("games_won") val gamesWon: Int = 0,
    @SerialName("games_lost") val gamesLost: Int = 0,
    @SerialName("games_drawn") val gamesDrawn: Int = 0,
    @SerialName("per_bot") val perBot: List<BotRecord> = emptyList(),
    @SerialName("avg_accuracy") val avgAccuracy: Double? = null,
    @SerialName("rating_history") val ratingHistory: List<RatingPoint> = emptyList(),
    @SerialName("lessons_completed") val lessonsCompleted: Int = 0,
)

@Serializable
data class ProfileUpdate(val name: String, val avatar: String)

/** Everything the page loaded. */
@Immutable
data class ProfileData(
    val profile: Profile,
    val stats: Stats = Stats(),
    val bots: List<Bot> = emptyList(),
    val progress: List<LessonProgress> = emptyList(),
    val courses: List<Course> = emptyList(),
    val games: List<GameSummary> = emptyList(),
) {
    val botsById: Map<String, Bot> by lazy { bots.associateBy { it.id } }
}

/** A chart point: x label (a date) and value. */
@Immutable
data class Point(val at: String, val y: Double)

/** Derived numbers of the page (profile.js `render()` → `ctx`). */
@Immutable
data class ProfileCtx(
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val solved: Int,
    val failed: Int,
    val lessonsDone: Int,
    val totalLessons: Int,
    val rating: Double,
    val rush: Int,
    val streak: Int,
    val bestAcc: Double,
    val maxBeatElo: Int,
    val botsBeaten: Int,
    val favorites: Int,
    val wonAsBlack: Int,
    val coursesDone: Int,
    /** User accuracy in reviewed games, oldest → newest (last 30). */
    val accPoints: List<Point>,
    val avgAcc: Double?,
    /** Puzzle rating history (last 120 points). */
    val ratingPoints: List<Point>,
)

fun profileCtx(d: ProfileData): ProfileCtx {
    val s = d.stats
    val won = s.gamesWon
    val lost = s.gamesLost
    val drawn = s.gamesDrawn
    val played = s.gamesPlayed.takeIf { it > 0 } ?: (won + lost + drawn)
    val doneKeys = d.progress.filter { it.completed }.map { "${it.courseId}/${it.lessonId}" }.toSet()
    val lessonsDone = maxOf(s.lessonsCompleted, doneKeys.size)
    val totalLessons = d.courses.sumOf { if (it.lessons.isNotEmpty()) it.lessons.size else it.lessonCount }
    val accPoints = d.games
        .mapNotNull { g -> userAccuracy(g)?.let { g to it } }
        .sortedBy { it.first.createdAt }
        .takeLast(30)
        .map { (g, a) -> Point(g.createdAt, a) }
    val avgAcc = s.avgAccuracy ?: accPoints.takeIf { it.isNotEmpty() }?.let { p -> p.sumOf { it.y } / p.size }
    val ratingPoints = s.ratingHistory.filter { it.rating.isFinite() }.takeLast(120).map { Point(it.at, it.rating) }
    val beaten = s.perBot.filter { it.won > 0 }
    return ProfileCtx(
        played = played,
        won = won,
        drawn = drawn,
        lost = lost,
        solved = d.profile.puzzlesSolved,
        failed = d.profile.puzzlesFailed,
        lessonsDone = lessonsDone,
        totalLessons = totalLessons,
        rating = d.profile.puzzleRating,
        rush = d.profile.rushBest,
        streak = d.profile.streakDays,
        bestAcc = accPoints.maxOfOrNull { it.y }?.coerceAtLeast(0.0) ?: 0.0,
        maxBeatElo = beaten.maxOfOrNull { d.botsById[it.botId]?.elo ?: 0 } ?: 0,
        botsBeaten = beaten.size,
        favorites = d.games.count { it.favorite },
        wonAsBlack = d.games.count { it.userColor == "black" && gameOutcome(it) == "win" },
        coursesDone = d.courses.count { c ->
            c.lessons.isNotEmpty() && c.lessons.all { l -> d.progress.any { it.completed && it.courseId == c.id && it.lessonId == l.id } }
        },
        accPoints = accPoints,
        avgAcc = avgAcc,
        ratingPoints = ratingPoints,
    )
}

/** An achievement: `profile.achievements.items.<id>.{title,desc}`; [get] = (current, target). */
class AchievementDef(val id: String, val emoji: String, val get: (ProfileCtx) -> Pair<Double, Double>)

private fun n(v: Int) = v.toDouble()

val ACHIEVEMENTS = listOf(
    AchievementDef("first-game", "♟️") { n(it.played) to 1.0 },
    AchievementDef("first-win", "🏆") { n(it.won) to 1.0 },
    AchievementDef("games-10", "🎲") { n(it.played) to 10.0 },
    AchievementDef("games-50", "🏟️") { n(it.played) to 50.0 },
    AchievementDef("wins-25", "🥇") { n(it.won) to 25.0 },
    AchievementDef("black-win", "🌑") { n(it.wonAsBlack) to 1.0 },
    AchievementDef("draw", "🤝") { n(it.drawn) to 1.0 },
    AchievementDef("beat-1000", "🥉") { (if (it.maxBeatElo >= 1000) 1.0 else 0.0) to 1.0 },
    AchievementDef("beat-1500", "🥈") { (if (it.maxBeatElo >= 1500) 1.0 else 0.0) to 1.0 },
    AchievementDef("beat-2000", "👑") { (if (it.maxBeatElo >= 2000) 1.0 else 0.0) to 1.0 },
    AchievementDef("bots-5", "🤖") { n(it.botsBeaten) to 5.0 },
    AchievementDef("acc-80", "🎯") { minOf(it.bestAcc, 80.0) to 80.0 },
    AchievementDef("acc-90", "💎") { minOf(it.bestAcc, 90.0) to 90.0 },
    AchievementDef("puz-10", "🧩") { n(it.solved) to 10.0 },
    AchievementDef("puz-100", "🧠") { n(it.solved) to 100.0 },
    AchievementDef("puz-500", "⚔️") { n(it.solved) to 500.0 },
    AchievementDef("rating-1500", "📈") { minOf(it.rating, 1500.0) to 1500.0 },
    AchievementDef("rating-2000", "🚀") { minOf(it.rating, 2000.0) to 2000.0 },
    AchievementDef("rush-15", "⚡") { n(it.rush) to 15.0 },
    AchievementDef("rush-30", "🌪️") { n(it.rush) to 30.0 },
    AchievementDef("streak-3", "🔥") { n(it.streak) to 3.0 },
    AchievementDef("streak-7", "📅") { n(it.streak) to 7.0 },
    AchievementDef("streak-30", "🗓️") { n(it.streak) to 30.0 },
    AchievementDef("lesson-1", "📘") { n(it.lessonsDone) to 1.0 },
    AchievementDef("lesson-10", "🎓") { n(it.lessonsDone) to 10.0 },
    AchievementDef("course-1", "🏅") { n(it.coursesDone) to 1.0 },
    AchievementDef("fav", "⭐") { n(it.favorites) to 1.0 },
)

@Immutable
data class Achievement(val id: String, val emoji: String, val value: Double, val target: Double) {
    val earned: Boolean get() = value >= target
    val ratio: Double get() = value / target
}

/** Achievements with progress: earned first, then by progress (profile.js `renderAchievements`). */
fun achievements(ctx: ProfileCtx): List<Achievement> = ACHIEVEMENTS
    .map { a ->
        val (cur, target) = a.get(ctx)
        Achievement(a.id, a.emoji, maxOf(0.0, if (cur.isFinite()) cur else 0.0), target)
    }
    .sortedWith(compareByDescending<Achievement> { it.earned }.thenByDescending { it.ratio })

/** Bot rows with games, easiest bot first (unknown bots count as Elo 0). */
fun botRows(stats: Stats, botsById: Map<String, Bot>): List<BotRecord> =
    stats.perBot.filter { it.played > 0 }.sortedBy { botsById[it.botId]?.elo ?: 0 }
