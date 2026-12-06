package io.github.xheisenbugx.grandmentor.ui.home

import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.errorText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// API shapes used by Home, Profile and Insights (docs/CONTRACT.md §3 gm-store, "Daily plan").
// Every field has a default: the API adds fields over time and older data may lack some.

/** `/api/profile` (gm-store Profile). */
@Serializable
data class Profile(
    val name: String = "",
    val avatar: String = "",
    @SerialName("puzzle_rating") val puzzleRating: Double = 0.0,
    @SerialName("puzzle_rd") val puzzleRd: Double = 0.0,
    @SerialName("rush_best") val rushBest: Int = 0,
    @SerialName("puzzles_solved") val puzzlesSolved: Int = 0,
    @SerialName("puzzles_failed") val puzzlesFailed: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 0,
    @SerialName("last_active") val lastActive: String = "",
)

/** `/api/games` item (gm-store GameSummary). */
@Serializable
data class GameSummary(
    val id: Long = 0,
    val white: String = "",
    val black: String = "",
    val result: String = "*",
    @SerialName("bot_id") val botId: String? = null,
    @SerialName("user_color") val userColor: String? = null,
    @SerialName("opening_name") val openingName: String? = null,
    @SerialName("accuracy_white") val accuracyWhite: Double? = null,
    @SerialName("accuracy_black") val accuracyBlack: Double? = null,
    val favorite: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("move_count") val moveCount: Int = 0,
)

@Serializable
data class LessonRef(val id: String = "", val title: String = "")

/** `/api/courses` item. */
@Serializable
data class Course(
    val id: String = "",
    val title: String = "",
    val icon: String = "",
    @SerialName("lesson_count") val lessonCount: Int = 0,
    val lessons: List<LessonRef> = emptyList(),
)

/** `/api/progress` item. */
@Serializable
data class LessonProgress(
    @SerialName("course_id") val courseId: String = "",
    @SerialName("lesson_id") val lessonId: String = "",
    val completed: Boolean = false,
    @SerialName("updated_at") val updatedAt: String = "",
)

/** `/api/puzzles/daily`. */
@Serializable
data class Puzzle(
    val id: String = "",
    val fen: String = "",
    val moves: List<String> = emptyList(),
    val rating: Int = 0,
    val themes: List<String> = emptyList(),
)

/** `/api/endgames` item (only what the daily plan needs). */
@Serializable
data class EndgameRef(val id: String = "", val title: String = "", val level: String = "")

@Serializable
data class DailyGoal(val kind: String = "minutes", val target: Int = 10)

@Serializable
data class DailyProgress(val value: Int = 0, val target: Int = 10, val ratio: Double = 0.0, val met: Boolean = false)

@Serializable
data class DailyStreak(val current: Int = 0, val best: Int = 0, @SerialName("today_active") val todayActive: Boolean = false)

@Serializable
data class DailyDay(val day: String = "", val total: Int = 0, val active: Boolean = false)

/** `/api/daily` (DailySummary). */
@Serializable
data class DailySummary(
    val date: String = "",
    val goal: DailyGoal = DailyGoal(),
    val progress: DailyProgress = DailyProgress(),
    val streak: DailyStreak = DailyStreak(),
    val last7: List<DailyDay> = emptyList(),
    val today: Map<String, Int> = emptyMap(),
)

@Serializable
data class ActivityDay(val day: String = "", val total: Int = 0)

/** `/api/activity?days=N`. */
@Serializable
data class ActivityLog(val items: List<ActivityDay> = emptyList())

@Serializable
data class DueCount(val due: Double? = null)

@Serializable
data class Estimate(val rating: Double? = null)

/** The web's `settle(p)`: a request's value, or the failure (never throws). */
sealed interface Settled<out T> {
    data class Ok<T>(val value: T) : Settled<T>
    data class Err(val error: Exception) : Settled<Nothing>

    val valueOrNull: T? get() = (this as? Ok<T>)?.value
    val ok: Boolean get() = this is Ok
}

/** GET [path] decoded as [T], as a [Settled]. */
suspend inline fun <reified T> Api.settle(path: String): Settled<T> = try {
    val r = call("GET", path)
    if (!r.ok) Settled.Err(ApiException(r.status, errorText(r))) else Settled.Ok(GmJson.decodeFromString<T>(r.body))
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    Settled.Err(e)
}

// ---- Helpers shared with library.js / ui.js ------------------------------------------------

/** `displayName()`: the default "Player" counts as no name. */
fun displayName(name: String?): String = name?.trim()?.takeIf { it != "Player" }.orEmpty()

const val DEFAULT_AVATAR = "♟️"

fun userAvatar(p: Profile?): String = p?.avatar?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_AVATAR

/** `gameOutcome(g)`: win | loss | draw | ongoing | white | black. */
fun gameOutcome(g: GameSummary): String {
    val r = g.result
    if (r == "1/2-1/2") return "draw"
    if (r != "1-0" && r != "0-1") return "ongoing"
    val uc = g.userColor
    if (uc != "white" && uc != "black") return if (r == "1-0") "white" else "black"
    return if ((r == "1-0") == (uc == "white")) "win" else "loss"
}

/** The user's accuracy in a reviewed game, else null. */
fun userAccuracy(g: GameSummary): Double? = when (g.userColor) {
    "black" -> g.accuracyBlack
    "white" -> g.accuracyWhite
    else -> null
}?.takeIf { it.isFinite() }

fun fullMoves(g: GameSummary): Int = (g.moveCount + 1) / 2

/** Next lesson to suggest (home.js `nextLesson()`): continue the most recently touched course first. */
data class NextLesson(val course: Course, val lesson: LessonRef, val completed: Int, val total: Int, val started: Boolean)

fun nextLesson(courses: List<Course>, progress: List<LessonProgress>): NextLesson? {
    if (courses.isEmpty()) return null
    val done = progress.filter { it.completed }.map { "${it.courseId}/${it.lessonId}" }.toSet()
    val recent = progress.maxByOrNull { it.updatedAt }
    val order = courses.toMutableList()
    if (recent != null) {
        val i = order.indexOfFirst { it.id == recent.courseId }
        if (i > 0) order.add(0, order.removeAt(i))
    }
    for (c in order) {
        val next = c.lessons.firstOrNull { "${c.id}/${it.id}" !in done } ?: continue
        val completed = c.lessons.count { "${c.id}/${it.id}" in done }
        return NextLesson(c, next, completed, c.lessons.size.takeIf { it > 0 } ?: c.lessonCount, recent != null)
    }
    return null
}
