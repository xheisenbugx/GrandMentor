package io.github.xheisenbugx.grandmentor.ui.home

import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.GmJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// Pure logic of the daily plan / goal / streak / heatmap (web/js/components/daily.js). Days are
// UTC calendar days, like the server.

const val PLAN_KEY = "grandmentor.daily.plan.v1"
const val CELEBRATED_KEY = "grandmentor.daily.celebrated.v1"
const val HEATMAP_KEY = "grandmentor.daily.heatmap.v1"
const val HEATMAP_WEEKS = 12
private const val PLAN_MAX_MINUTES = 15
private const val PLAN_MIN_MINUTES = 12
private const val PLAN_MIN_TASKS = 3
private const val PLAN_MAX_TASKS = 5

/** A goal preset of the picker. */
data class GoalPreset(val id: String, val kind: String, val target: Int)

val GOAL_PRESETS = listOf(
    GoalPreset("casual", "minutes", 5),
    GoalPreset("regular", "minutes", 10),
    GoalPreset("serious", "minutes", 20),
)

/** Task catalog: activity kinds that check it off today, estimated minutes, icon and accent token. */
data class TaskSpec(val kinds: List<String>, val minutes: Int, val icon: String, val accent: String)

val TASKS: Map<String, TaskSpec> = linkedMapOf(
    "puzzle" to TaskSpec(listOf("puzzle"), 2, "puzzle", "info"),
    "mistakes" to TaskSpec(listOf("mistake_review"), 4, "target", "cls-mistake"),
    "repertoire" to TaskSpec(listOf("repertoire_review"), 4, "book", "cls-book"),
    "lesson" to TaskSpec(listOf("lesson"), 5, "learn", "gold"),
    "drill" to TaskSpec(listOf("drill"), 3, "bolt", "cls-brilliant"),
    "endgame" to TaskSpec(listOf("endgame"), 4, "king", "cls-great"),
    "classic" to TaskSpec(listOf("classic"), 5, "trophy", "cls-book"),
    "game" to TaskSpec(listOf("game", "local_game"), 8, "play", "primary"),
)
private val OPTIONAL = listOf("drill", "endgame", "classic", "game")

/** Today as a UTC `YYYY-MM-DD`. */
fun utcToday(now: Instant = Instant.now()): String = now.atOffset(ZoneOffset.UTC).toLocalDate().toString()

fun dayNum(day: String): Long = LocalDate.parse(day).toEpochDay()

fun dayStr(n: Long): String = LocalDate.ofEpochDay(n).toString()

/** Deterministic PRNG seeded by a string (FNV-1a + mulberry32), bit-identical to the web's. */
fun seededRandom(seed: String): () -> Double {
    var a = 2166136261L.toInt()
    for (ch in seed) {
        a = a xor ch.code
        a *= 16777619
    }
    return {
        a += 0x6D2B79F5
        var x = (a xor (a ushr 15)) * (1 or a)
        x = (x + ((x xor (x ushr 7)) * (61 or x))) xor x
        (x xor (x ushr 14)).toUInt().toDouble() / 4294967296.0
    }
}

/** Today's task ids (3–5, ~12–15 min). Deterministic for the same inputs and date. */
fun choosePlan(
    date: String,
    mistakesDue: Int = 0,
    repertoireDue: Int = 0,
    hasLesson: Boolean = false,
    hasEndgame: Boolean = true,
    hasGame: Boolean = true,
): List<String> {
    val rnd = seededRandom("plan:$date")
    val required = buildList {
        add("puzzle")
        if (mistakesDue > 0) add("mistakes")
        if (repertoireDue > 0) add("repertoire")
        if (hasLesson) add("lesson")
    }
    val pool = OPTIONAL.filter { (it != "endgame" || hasEndgame) && (it != "game" || hasGame) }.toMutableList()
    for (i in pool.size - 1 downTo 1) {
        val j = kotlin.math.floor(rnd() * (i + 1)).toInt()
        pool[i] = pool[j].also { pool[j] = pool[i] }
    }
    val plan = mutableListOf<String>()
    var minutes = 0
    fun add(id: String) {
        plan += id
        minutes += TASKS.getValue(id).minutes
    }
    for (id in required) {
        if (plan.size >= PLAN_MAX_TASKS) break
        if (plan.isNotEmpty() && minutes + TASKS.getValue(id).minutes > PLAN_MAX_MINUTES) continue
        add(id)
    }
    for (id in pool) {
        if (plan.size >= PLAN_MAX_TASKS) break
        if (plan.size >= PLAN_MIN_TASKS && minutes >= PLAN_MIN_MINUTES) break
        if (minutes + TASKS.getValue(id).minutes <= PLAN_MAX_MINUTES) add(id)
    }
    val rest = pool.filter { it !in plan }.sortedBy { TASKS.getValue(it).minutes }.toMutableList()
    while (plan.size < PLAN_MIN_TASKS && rest.isNotEmpty()) add(rest.removeAt(0))
    return plan
}

/** Whether a task counts as done from today's activity counts. */
fun taskDone(id: String, counts: Map<String, Int>): Boolean = TASKS[id]?.kinds?.any { (counts[it] ?: 0) > 0 } == true

/** Heat level 0..4 for a day total. */
fun heatLevel(total: Int): Int = when {
    total <= 0 -> 0
    total < 3 -> 1
    total < 6 -> 2
    total < 10 -> 3
    else -> 4
}

/** One task of the stored plan (`{id, count?, courseId?, lessonId?, endgameId?, botId?}`). */
@Serializable
data class PlanTask(
    val id: String,
    val count: Int? = null,
    val courseId: String? = null,
    val lessonId: String? = null,
    val endgameId: String? = null,
    val botId: String? = null,
)

@Serializable
data class StoredPlan(val date: String = "", val tasks: List<PlanTask> = emptyList())

fun decodePlan(e: JsonElement?): StoredPlan? = e?.let { runCatching { GmJson.decodeFromJsonElement<StoredPlan>(it) }.getOrNull() }

fun encodePlan(p: StoredPlan): JsonElement = GmJson.encodeToJsonElement(p)

/** Extra inputs of the plan from optional endpoints (0 / empty when missing). */
data class DailyExtra(
    val mistakesDue: Int = 0,
    val repertoireDue: Int = 0,
    val estimate: Double? = null,
    val endgames: List<EndgameRef> = emptyList(),
)

/** Opponent for today's game: closest to the estimate, else the last bot played, else the gentlest. */
fun pickBot(bots: List<Bot>, estimate: Double?, games: List<GameSummary>): Bot? {
    val pool = bots.filter { it.id.isNotEmpty() && it.category != "coach" }
    if (pool.isEmpty()) return null
    if (estimate != null) return pool.reduce { best, b -> if (kotlin.math.abs(b.elo - estimate) < kotlin.math.abs(best.elo - estimate)) b else best }
    val last = games.firstOrNull { g -> g.botId != null && pool.any { it.id == g.botId } }
    if (last != null) return pool.first { it.id == last.botId }
    return pool.minBy { it.elo }
}

/**
 * Today's plan: the stored one when it is for [date] and valid (stable across visits), else a new
 * one, which the caller stores.
 */
fun resolvePlan(
    stored: StoredPlan?,
    date: String,
    extra: DailyExtra,
    lesson: NextLesson?,
    bots: List<Bot>,
    games: List<GameSummary>,
): Pair<List<PlanTask>, Boolean> {
    if (stored != null && stored.date == date && stored.tasks.isNotEmpty() && stored.tasks.all { it.id in TASKS }) return stored.tasks to false
    val rnd = seededRandom("pick:$date")
    val beginner = extra.endgames.filter { it.level == "beginner" }
    val egPool = beginner.ifEmpty { extra.endgames }
    val endgame = if (egPool.isEmpty()) null else egPool[kotlin.math.floor(rnd() * egPool.size).toInt()]
    val bot = pickBot(bots, extra.estimate, games)
    val ids = choosePlan(date, extra.mistakesDue, extra.repertoireDue, hasLesson = lesson != null)
    val tasks = ids.map { id ->
        when (id) {
            "mistakes" -> PlanTask(id, count = extra.mistakesDue)
            "repertoire" -> PlanTask(id, count = extra.repertoireDue)
            "lesson" -> PlanTask(id, courseId = lesson?.course?.id, lessonId = lesson?.lesson?.id)
            "endgame" -> PlanTask(id, endgameId = endgame?.id)
            "game" -> PlanTask(id, botId = bot?.id)
            else -> PlanTask(id)
        }
    }
    return tasks to true
}

/** A task as shown: where it goes, its title/subtitle keys already resolved by [describeTask]. */
data class TaskView(
    val id: String,
    val href: String,
    val title: String,
    val sub: String,
    val minutes: Int,
    val icon: String,
    val accent: String,
    val avatar: String? = null,
)

/** daily.js `describe(task)`; [t] is the translator. */
fun describeTask(
    task: PlanTask,
    t: (String, Map<String, Any?>) -> String,
    bots: List<Bot>,
    courses: List<Course>,
    dailyPuzzle: Puzzle?,
    extra: DailyExtra,
): TaskView? {
    val spec = TASKS[task.id] ?: return null
    fun v(href: String, title: String, sub: String, avatar: String? = null) = TaskView(task.id, href, title, sub, spec.minutes, spec.icon, spec.accent, avatar)
    return when (task.id) {
        "puzzle" -> v(
            if (dailyPuzzle != null) "#/puzzles/daily" else "#/puzzles",
            if (dailyPuzzle != null) t("daily.task.puzzle", emptyMap()) else t("daily.task.anyPuzzle", emptyMap()),
            if (dailyPuzzle != null && dailyPuzzle.rating > 0) "${t("common.rated", mapOf("rating" to dailyPuzzle.rating))} · ${t("daily.task.puzzleSub", emptyMap())}" else t("daily.task.puzzleSub", emptyMap()),
        )
        "mistakes" -> {
            val n = extra.mistakesDue.takeIf { it > 0 } ?: task.count ?: 0
            v("#/puzzles/mistakes", t("daily.task.mistakes", mapOf("count" to n)), t("daily.task.mistakesSub", emptyMap()))
        }
        "repertoire" -> {
            val n = extra.repertoireDue.takeIf { it > 0 } ?: task.count ?: 0
            v("#/repertoire", t("daily.task.repertoire", mapOf("count" to n)), t("daily.task.repertoireSub", emptyMap()))
        }
        "lesson" -> {
            val course = courses.firstOrNull { it.id == task.courseId }
            val lesson = course?.lessons?.firstOrNull { it.id == task.lessonId }
            if (course == null || lesson == null) {
                v("#/learn", t("daily.task.anyLesson", emptyMap()), t("daily.task.lessonSub", emptyMap()))
            } else {
                v("#/learn/${enc(course.id)}/${enc(lesson.id)}", t("daily.task.lesson", mapOf("title" to lesson.title)), "${course.icon.ifEmpty { "📘" }} ${course.title}")
            }
        }
        "drill" -> v("#/drills", t("daily.task.drill", emptyMap()), t("daily.task.drillSub", emptyMap()))
        "endgame" -> {
            val eg = extra.endgames.firstOrNull { it.id == task.endgameId }
            v(
                if (eg != null) "#/endgames/${enc(eg.id)}" else "#/endgames",
                if (eg != null) t("daily.task.endgame", mapOf("title" to eg.title)) else t("daily.task.anyEndgame", emptyMap()),
                t("daily.task.endgameSub", emptyMap()),
            )
        }
        "classic" -> v("#/classics", t("daily.task.classic", emptyMap()), t("daily.task.classicSub", emptyMap()))
        "game" -> {
            val bot = bots.firstOrNull { it.id == task.botId }
            if (bot == null) {
                v("#/play", t("daily.task.anyGame", emptyMap()), t("daily.task.gameSub", emptyMap()))
            } else {
                v(
                    "#/play/${enc(bot.id)}",
                    t("daily.task.game", mapOf("name" to bot.name)),
                    if (extra.estimate != null) t("daily.task.gameNear", mapOf("elo" to bot.elo)) else t("daily.task.gameElo", mapOf("elo" to bot.elo)),
                    avatar = bot.avatar.ifEmpty { "🤖" },
                )
            }
        }
        else -> null
    }
}

/** One heatmap column cell: the UTC day number, its total, and whether it is in the future. */
data class HeatCell(val day: Long, val total: Int, val future: Boolean, val today: Boolean)

/** 12 Monday-first week columns ending with the current week (daily.js `renderHeatmap`). */
fun heatmapGrid(items: List<ActivityDay>, today: String): List<List<HeatCell>> {
    val byDay = items.associate { it.day to it.total }
    val t = dayNum(today)
    val dow = (LocalDate.ofEpochDay(t).dayOfWeek.value - 1).toLong() // Monday = 0
    val start = t - dow - (HEATMAP_WEEKS - 1) * 7L
    return (0 until HEATMAP_WEEKS).map { w ->
        (0 until 7).map { d ->
            val n = start + w * 7 + d
            HeatCell(n, if (n > t) 0 else byDay[dayStr(n)] ?: 0, n > t, n == t)
        }
    }
}

/** `encodeURIComponent` for route segments. */
fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** A JSON value the web would have written with `JSON.stringify(true|false)`. */
fun boolJson(v: Boolean): JsonElement = JsonPrimitive(v)
