package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.runtime.Immutable
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Score
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sign
import kotlin.random.Random

// Pure helpers ported from web/js/pages/{learn,lesson,drills,classics}.js and
// web/js/components/firstweek.js. No Compose and no native code, so they are unit-tested on the JVM.

const val EMPTY_FEN = "8/8/8/8/8/8/8/8 w - - 0 1"
private val SQUARE_RE = Regex("^[a-h][1-8]$")

fun isSquare(s: String?): Boolean = s != null && SQUARE_RE.matches(s)

/** First four FEN fields (position identity, ignoring move counters). */
fun fenKey(fen: String): String = fen.trim().split(Regex("\\s+")).take(4).joinToString(" ")

/** `"white"` / `"black"` from a FEN's side-to-move field. */
fun sideToMoveName(fen: String): String = if (fen.trim().split(Regex("\\s+")).getOrNull(1) == "b") "black" else "white"

// =============================================================================== learn hub

@Immutable
data class Category(val key: String, val emoji: String)

val CATEGORIES = listOf(
    Category("basics", "♟️"),
    Category("openings", "📖"),
    Category("middlegame", "⚔️"),
    Category("tactics", "⚡"),
    Category("strategy", "🧠"),
    Category("endgame", "🏁"),
)
private val LEVEL_ORDER = mapOf("beginner" to 0, "intermediate" to 1, "advanced" to 2, "master" to 3)
const val LAST_LESSON_KEY = "gm.learn.last.v1"

fun completedSet(progress: List<LessonProgress>): Set<String> =
    progress.filter { it.completed }.mapTo(HashSet()) { "${it.courseId}/${it.lessonId}" }

@Immutable
data class CourseStats(val total: Int, val completed: Int, val pct: Double, val next: Lesson?)

fun courseStats(course: Course, done: Set<String>): CourseStats {
    val total = course.lessons.size.takeIf { it > 0 } ?: course.lessonCount
    var completed = 0
    var next: Lesson? = null
    for (l in course.lessons) {
        if ("${course.id}/${l.id}" in done) completed++ else if (next == null) next = l
    }
    return CourseStats(total, completed, if (total > 0) completed * 100.0 / total else 0.0, next)
}

/** Category order, then level, then title (web `sortCourses`). */
fun sortCourses(list: List<Course>): List<Course> {
    fun catIdx(c: Course) = CATEGORIES.indexOfFirst { it.key == c.category }.let { if (it < 0) 99 else it }
    return list.sortedWith(compareBy<Course>({ catIdx(it) }, { LEVEL_ORDER[it.level] ?: 9 }).thenBy { it.title })
}

@Immutable
data class LastLesson(val courseId: String, val lessonId: String, val step: Int)

fun readLastLesson(store: LocalStore): LastLesson? {
    val o = runCatching { store[LAST_LESSON_KEY]?.jsonObject }.getOrNull() ?: return null
    val c = o["course_id"]?.jsonPrimitive?.contentOrNull ?: return null
    val l = o["lesson_id"]?.jsonPrimitive?.contentOrNull ?: return null
    return LastLesson(c, l, o["step"]?.jsonPrimitive?.intOrNull ?: 0)
}

/** Remember the lesson opened most recently (web `rememberLesson`). */
fun rememberLesson(store: LocalStore, courseId: String, lessonId: String, step: Int = 0) {
    store.set(
        LAST_LESSON_KEY,
        buildJsonObject {
            put("course_id", courseId)
            put("lesson_id", lessonId)
            put("step", step)
            put("at", System.currentTimeMillis())
        },
    )
}

enum class ContinueKind { Resume, Next, Start }

@Immutable
data class ContinuePick(val course: Course, val lesson: Lesson, val kind: ContinueKind)

/**
 * The lesson to continue: last opened (if unfinished) → after the most recent progress → the first
 * lesson in [serverOrder] (curriculum order). Null when everything is done.
 */
fun pickContinue(
    courses: List<Course>,
    progress: List<LessonProgress>,
    done: Set<String>,
    serverOrder: List<Course> = courses,
    last: LastLesson? = null,
): ContinuePick? {
    if (last != null) {
        val c = courses.firstOrNull { it.id == last.courseId }
        val l = c?.lessons?.firstOrNull { it.id == last.lessonId }
        if (c != null && l != null && "${c.id}/${l.id}" !in done) return ContinuePick(c, l, ContinueKind.Resume)
    }
    val sorted = progress.filter { it.completed }.sortedByDescending { it.updatedAt }
    if (sorted.isNotEmpty()) {
        val startIdx = maxOf(0, courses.indexOfFirst { it.id == sorted[0].courseId })
        for (i in courses.indices) {
            val c = courses[(startIdx + i) % courses.size]
            val next = courseStats(c, done).next
            if (next != null) return ContinuePick(c, next, ContinueKind.Next)
        }
        return null
    }
    val first = serverOrder.firstOrNull { it.lessons.isNotEmpty() } ?: return null
    return ContinuePick(first, first.lessons[0], ContinueKind.Start)
}

fun levelKey(level: String): String {
    val l = level.lowercase()
    return if (l in LEVEL_ORDER) l else "beginner"
}

// =============================================================================== lessons

enum class TaskKind(val key: String, val icon: String) {
    Moves("moves", "target"), Guess("guess", "star"), Count("count", "chart"),
    Hanging("hanging", "eye"), Choice("choice", "list"), Square("square", "grid");

    companion object {
        fun of(key: String): TaskKind? = entries.firstOrNull { it.key == key }
    }
}

/** A usable task (web `normalizeTask`): known kind, sane fields. */
@Immutable
data class Task(
    val kind: TaskKind,
    val prompt: String,
    val hint: String?,
    val success: String,
    val solution: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val game: String? = null,
    val answer: Int = 0,
    val choices: List<Int> = emptyList(),
    val squares: List<String> = emptyList(),
    val blind: Boolean = false,
    val options: List<ChoiceOption> = emptyList(),
)

fun normalizeTask(raw: RawTask?): Task? {
    if (raw == null) return null
    val kind = if (raw.kind.isEmpty()) TaskKind.Moves else TaskKind.of(raw.kind) ?: return null
    val hint = raw.hint?.takeIf { it.isNotEmpty() }
    val base = Task(kind, raw.prompt, hint, raw.success)
    val squares = raw.squares.map { it.lowercase() }.filter(::isSquare)
    return when (kind) {
        TaskKind.Moves, TaskKind.Guess ->
            if (raw.solution.isNotEmpty()) base.copy(solution = raw.solution, notes = raw.notes.map { it ?: "" }, game = raw.game) else null
        TaskKind.Count -> {
            val a = raw.answer
            if (a != null && a in raw.choices) base.copy(answer = a, choices = raw.choices) else null
        }
        TaskKind.Hanging, TaskKind.Square -> if (squares.isNotEmpty()) base.copy(squares = squares, blind = raw.blind) else null
        TaskKind.Choice -> {
            val opts = raw.options.filter { it.text.isNotEmpty() }
            if (opts.size >= 2 && opts.any { it.correct }) base.copy(options = opts) else null
        }
    }
}

val ARROW_KEYS = setOf("green", "red", "blue", "yellow")

/** Option arrows are recoloured by position so the colour never gives the answer away. */
val OPTION_COLORS = listOf("blue", "yellow", "red", "green")
const val GUESS_EXACT = 3

private val PIECE_VALUES = mapOf('p' to 1, 'n' to 3, 'b' to 3, 'r' to 5, 'q' to 9)
val PIECE_ORDER = listOf('q', 'r', 'b', 'n', 'p')

/** Counts per piece type and total points for one side. */
@Immutable
data class SideMaterial(val counts: Map<Char, Int>, val total: Int)

/** Material per side (web `materialOf`): white first, black second. */
fun materialOf(fen: String): Pair<SideMaterial, SideMaterial> {
    val w = HashMap<Char, Int>()
    val b = HashMap<Char, Int>()
    var wt = 0
    var bt = 0
    for (ch in fen.substringBefore(' ')) {
        val lower = ch.lowercaseChar()
        val v = PIECE_VALUES[lower] ?: continue
        if (ch == lower) { b[lower] = (b[lower] ?: 0) + 1; bt += v } else { w[lower] = (w[lower] ?: 0) + 1; wt += v }
    }
    return SideMaterial(w, wt) to SideMaterial(b, bt)
}

/** Score (White POV) → comparable centipawns. Mates dwarf any material score. */
fun scoreCp(score: Score?): Int? {
    if (score == null) return null
    score.cp?.let { return it }
    val n = score.mate ?: return null
    if (n == 0) return null
    return n.sign * (100000 - abs(n) * 100)
}

enum class GuessQuality(val key: String) { Close("close"), Ok("ok"), Miss("miss"), Unknown("unknown") }

/** Points for a non-exact guess from the two evaluations (mover's POV): ≤30 cp loss → 2, ≤90 → 1. */
fun guessPoints(mine: Int?, theirs: Int?): Pair<Int, GuessQuality> {
    if (mine == null || theirs == null) return 0 to GuessQuality.Unknown
    val loss = maxOf(0, theirs - mine)
    return when {
        loss <= 30 -> 2 to GuessQuality.Close
        loss <= 90 -> 1 to GuessQuality.Ok
        else -> 0 to GuessQuality.Miss
    }
}

/** Point cap for the current guess after hints: none → 3, piece shown → 2, arrow shown → 1. */
fun guessCap(hintStage: Int): Int = when { hintStage >= 2 -> 1; hintStage == 1 -> 2; else -> GUESS_EXACT }

fun learnerMoves(solutionSize: Int): Int = ceil(solutionSize / 2.0).toInt()

fun guessVerdict(score: Int, max: Int): String {
    val pct = if (max > 0) score.toDouble() / max else 0.0
    return when { pct >= 0.85 -> "great"; pct >= 0.5 -> "good"; else -> "keep" }
}

/** Castling written as king-takes-rook (`e1h1`) → the standard target square. */
val CASTLE_ALT = mapOf("e1h1" to "e1g1", "e1a1" to "e1c1", "e8h8" to "e8g8", "e8a8" to "e8c8")

/** Lesson progress-bar fraction (web `syncChrome`): an unsolved task counts as not done yet. */
fun lessonProgress(cur: Int, total: Int, hasTask: Boolean, solved: Boolean): Float =
    if (total <= 0) 0f else (cur + if (hasTask && !solved) 0 else 1).toFloat() / total

// =============================================================================== drills

const val FILES = "abcdefgh"

@Immutable
data class DrillMeta(val emoji: String, val tone: String, val seconds: Int, val server: Boolean)

val DRILL_IDS = listOf("coordinates", "hanging", "material", "checks", "knight")
val DRILL_META = mapOf(
    "coordinates" to DrillMeta("🎯", "green", 30, false),
    "hanging" to DrillMeta("🎁", "gold", 60, true),
    "material" to DrillMeta("⚖️", "blue", 60, true),
    "checks" to DrillMeta("⚡", "red", 60, true),
    "knight" to DrillMeta("🐴", "teal", 60, true),
)
const val DRILL_PREFS_KEY = "gm.drills.v1"
const val DRILL_BATCH = 20
const val DRILL_REFILL_AT = 6
const val DRILL_MAX_QUEUE = 60
const val DRILL_MAX_MISTAKES = 40

@Immutable
data class DrillPrefs(val mode: String = "find", val color: String = "white", val coords: Boolean = true, val variant: String = "")

fun defaultDrillPrefs(id: String): DrillPrefs = when (id) {
    "checks" -> DrillPrefs(variant = "checks")
    "knight" -> DrillPrefs(variant = "basic")
    else -> DrillPrefs()
}

/** Saved prefs for [id] merged over the defaults and sanitized (web `prefsFor`). */
fun drillPrefsFrom(id: String, saved: JsonObject?): DrillPrefs {
    val d = defaultDrillPrefs(id)
    if (saved == null) return d
    fun str(k: String) = (saved[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    var p = d.copy(
        mode = str("mode") ?: d.mode,
        color = str("color") ?: d.color,
        coords = (saved["coords"] as? JsonPrimitive)?.booleanOrNull ?: d.coords,
        variant = str("variant") ?: d.variant,
    )
    if (id == "coordinates") {
        if (p.mode !in listOf("find", "name")) p = p.copy(mode = "find")
        if (p.color !in listOf("white", "black")) p = p.copy(color = "white")
    }
    if (id == "checks" && p.variant !in listOf("checks", "captures")) p = p.copy(variant = "checks")
    if (id == "knight" && p.variant !in listOf("basic", "advanced")) p = p.copy(variant = "basic")
    return p
}

fun readDrillPrefs(store: LocalStore, id: String): DrillPrefs =
    drillPrefsFrom(id, runCatching { store[DRILL_PREFS_KEY]?.jsonObject?.get(id)?.jsonObject }.getOrNull())

fun saveDrillPrefs(store: LocalStore, id: String, p: DrillPrefs) {
    val all = runCatching { store[DRILL_PREFS_KEY]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
    val mine = buildJsonObject {
        when (id) {
            "coordinates" -> { put("mode", p.mode); put("color", p.color); put("coords", p.coords) }
            "checks", "knight" -> put("variant", p.variant)
        }
    }
    store.set(DRILL_PREFS_KEY, JsonObject(all + (id to mine)))
}

fun drillVariant(id: String, p: DrillPrefs): String = when {
    id == "coordinates" -> "${p.mode}-${p.color}"
    p.variant.isNotEmpty() -> p.variant
    else -> "standard"
}

fun randomSquare(except: String?, rnd: Random = Random.Default): String {
    while (true) {
        val sq = "${FILES[rnd.nextInt(8)]}${1 + rnd.nextInt(8)}"
        if (sq != except) return sq
    }
}

/** Four distinct square names including [sq], with tricky neighbours as distractors. */
fun squareOptions(sq: String, rnd: Random = Random.Default): List<String> {
    val f = sq[0] - 'a'
    val r = sq[1] - '1'
    val near = ArrayList<String>()
    for ((df, dr) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0, 1 to 1, -1 to -1, 7 - 2 * f to 0, 0 to 7 - 2 * r, 2 to 0, 0 to 2)) {
        val nf = f + df
        val nr = r + dr
        if (nf in 0..7 && nr in 0..7 && (df != 0 || dr != 0)) near.add("${FILES[nf]}${nr + 1}")
    }
    val opts = LinkedHashSet<String>().apply { add(sq) }
    for (s in near.shuffled(rnd)) { if (opts.size >= 4) break; opts.add(s) }
    while (opts.size < 4) opts.add(randomSquare(sq, rnd))
    return opts.toList().shuffled(rnd)
}

fun isKnightHop(a: String, b: String): Boolean {
    val df = abs(a[0] - b[0])
    val dr = abs(a[1] - b[1])
    return (df == 1 && dr == 2) || (df == 2 && dr == 1)
}

/** 64 entries (a8..h1 row-major) from a FEN placement. */
fun fenGrid(fen: String): Array<Char?> {
    val grid = ArrayList<Char?>(64)
    for (c in fen.substringBefore(' ')) {
        when {
            c == '/' -> {}
            c.isDigit() -> repeat(c - '0') { grid.add(null) }
            else -> grid.add(c)
        }
    }
    return if (grid.size == 64) grid.toTypedArray() else arrayOfNulls(64)
}

fun gridFen(grid: Array<Char?>, rest: String = "w - - 0 1"): String {
    val rows = (0 until 8).map { r ->
        buildString {
            var empty = 0
            for (c in 0 until 8) {
                val p = grid[r * 8 + c]
                if (p != null) { if (empty > 0) { append(empty); empty = 0 }; append(p) } else empty++
            }
            if (empty > 0) append(empty)
        }
    }
    return "${rows.joinToString("/")} $rest"
}

fun sqIndex(sq: String): Int = (8 - (sq[1] - '0')) * 8 + (sq[0] - 'a')

fun moveKnight(fen: String, from: String, to: String): String {
    val g = fenGrid(fen)
    g[sqIndex(to)] = g[sqIndex(from)] ?: 'N'
    g[sqIndex(from)] = null
    return gridFen(g)
}

fun accuracyOf(correct: Int, wrong: Int): Int? {
    val total = correct + wrong
    return if (total > 0) Math.round(correct * 100.0 / total).toInt() else null
}

/** Result headline key (web `cheerKey`). */
fun cheerKey(correct: Int, wrong: Int, score: Int, best: Int?): String {
    if (correct == 0) return "zero"
    val acc = accuracyOf(correct, wrong) ?: 0
    if (best != null && score >= best * 0.8) return "close"
    return if (acc >= 90) "sharp" else "good"
}

/** Best score over all variants and total runs (hub card). */
fun bestOf(stats: DrillStats?): Pair<Int?, Int>? {
    if (stats == null) return null
    var best: Int? = null
    var plays = 0
    for (v in stats.variants) {
        plays += v.plays
        if (v.best != null && (best == null || v.best > best)) best = v.best
    }
    return best to plays
}

/** Recent scores of the most played variant (hub sparkline). */
fun recentOf(stats: DrillStats?): List<Int> = stats?.variants?.maxByOrNull { it.plays }?.recent ?: emptyList()

fun drillRulesKey(id: String, p: DrillPrefs): String = when (id) {
    "coordinates" -> "drills.coordinates.rules.${p.mode}"
    "checks" -> "drills.checks.rules.${p.variant}"
    "knight" -> "drills.knight.rules.${p.variant}"
    else -> "drills.$id.rules"
}

/** Material balance label key + n (web `diffLabel`). */
fun diffLabelKey(d: Int): Pair<String, Int> = when {
    d > 0 -> "drills.material.whitePlus" to d
    d < 0 -> "drills.material.blackPlus" to -d
    else -> "drills.material.equal" to 0
}

// =============================================================================== classics

val CLASSIC_LEVELS = listOf("beginner", "intermediate", "advanced")
val CLASSIC_ERAS = listOf("romantic", "classical", "modern", "computer")
val CLASSIC_SPEEDS = linkedMapOf("slow" to 3200L, "normal" to 1900L, "fast" to 1000L)
const val CLASSIC_PREFS_KEY = "grandmentor.classics.v1"
const val NOTE_MS_PER_CHAR = 32L
const val NOTE_MAX_EXTRA_MS = 7000L
const val CLASSIC_MAX_SEARCH = 60

/** "11.Bxb5+" / "11...Nbd7" for a 1-based ply ([san] already formatted). */
fun classicMoveLabel(ply: Int, san: String): String {
    val n = (ply + 1) / 2
    return "$n${if (ply % 2 == 1) "." else "..."}$san"
}

@Immutable
data class ClassicFilter(val level: String = "", val theme: String = "", val era: String = "", val q: String = "") {
    val isEmpty: Boolean get() = level.isEmpty() && theme.isEmpty() && era.isEmpty() && q.isBlank()
}

fun classicMatches(g: Classic, f: ClassicFilter): Boolean {
    if (f.level.isNotEmpty() && g.level != f.level) return false
    if (f.era.isNotEmpty() && g.era != f.era) return false
    if (f.theme.isNotEmpty() && f.theme !in g.themes) return false
    val q = f.q.trim().lowercase()
    if (q.isNotEmpty()) {
        val hay = listOf(g.title, g.white, g.black, g.event, g.opening, g.year.toString()).joinToString(" ").lowercase()
        if (q !in hay) return false
    }
    return true
}

/** The game as PGN for "Open in Analysis" (web `pgnText`). */
fun classicPgn(g: Classic, sans: List<String>): String {
    fun tag(k: String, v: String) = "[$k \"${v.replace("\"", "").replace("\\", "")}\"]"
    val moves = sans.mapIndexed { i, s -> if (i % 2 == 0) "${i / 2 + 1}. $s" else s }.joinToString(" ")
    return listOf(
        tag("Event", g.event), tag("Date", "${g.year}.??.??"), tag("White", g.white), tag("Black", g.black),
        tag("Result", g.result), "", "$moves ${g.result}",
    ).joinToString("\n")
}

/** "1", "0", "½" for each side from "1-0" / "0-1" / "1/2-1/2". */
fun resultPart(result: String, white: Boolean): String {
    val parts = result.split('-')
    return (if (white) parts.getOrNull(0) else parts.getOrNull(1)).orEmpty().replace("1/2", "½")
}

/** Extra auto-play pause after a commented move. */
fun noteExtraMs(note: String?): Long = if (note == null) 0 else minOf(NOTE_MAX_EXTRA_MS, note.length * NOTE_MS_PER_CHAR)

fun readClassicPrefs(store: LocalStore): Pair<String, Boolean> {
    val o = runCatching { store[CLASSIC_PREFS_KEY]?.jsonObject }.getOrNull()
    val speed = o?.get("speed")?.let { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it in CLASSIC_SPEEDS } ?: "normal"
    val eval = (o?.get("eval") as? JsonPrimitive)?.booleanOrNull == true
    return speed to eval
}

fun writeClassicPrefs(store: LocalStore, speed: String? = null, eval: Boolean? = null) {
    val o = runCatching { store[CLASSIC_PREFS_KEY]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
    val patch = buildMap {
        putAll(o)
        if (speed != null) put("speed", JsonPrimitive(speed))
        if (eval != null) put("eval", JsonPrimitive(eval))
    }
    store.set(CLASSIC_PREFS_KEY, JsonObject(patch))
}

// =============================================================================== first week

enum class DayStatus(val key: String) { Done("done"), Today("today"), Open("open"), Locked("locked") }

fun dayStatus(state: FirstWeekState, day: FirstWeekDay): DayStatus = when {
    day.done -> DayStatus.Done
    !day.unlocked -> DayStatus.Locked
    state.currentDay == day.day -> DayStatus.Today
    else -> DayStatus.Open
}

/** Days between today and the day's unlock date, or null when unknown (not started). */
fun daysUntilUnlock(state: FirstWeekState, day: FirstWeekDay): Long? {
    if (!state.started || day.unlockOn.isEmpty()) return null
    return runCatching {
        java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(state.today), java.time.LocalDate.parse(day.unlockOn))
    }.getOrNull()
}

/** Next step to do: (day, step) on the current day. */
fun nextFirstWeekStep(state: FirstWeekState): Pair<FirstWeekDay, FirstWeekStep>? {
    val day = state.days.firstOrNull { it.day == state.currentDay } ?: return null
    val step = day.steps.firstOrNull { !it.done } ?: return null
    return day to step
}

/** Parses a first-week JSON body (tests, previews). */
fun parseFirstWeek(json: String): FirstWeekState = GmJson.decodeFromString(FirstWeekState.serializer(), json)

/**
 * Scope for "record a fact" requests that must outlive the screen (the web's `{keepalive: true}`):
 * lesson completion, drill scores, classic-game progress.
 */
val keepAliveScope: kotlinx.coroutines.CoroutineScope by lazy {
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
}

/**
 * An array message (web `t(key)` returning a list). The asset exporter flattens arrays to
 * `key.0`, `key.1`, …, so read those when the key itself is not a list.
 */
fun io.github.xheisenbugx.grandmentor.core.I18n.linesOf(key: String): List<String> {
    if (has(key)) return lines(key)
    val out = ArrayList<String>()
    while (has("$key.${out.size}")) out.add(t("$key.${out.size}"))
    return out
}
