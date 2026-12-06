package io.github.xheisenbugx.grandmentor.ui.learn

import io.github.xheisenbugx.grandmentor.core.Score
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LearnLogicTest {
    private fun lesson(id: String) = Lesson(id = id, title = id)
    private val basics = Course(id = "basics", title = "Basics", category = "basics", level = "beginner", lessons = listOf(lesson("a"), lesson("b"), lesson("c")))
    private val tactics = Course(id = "tactics", title = "Tactics", category = "tactics", level = "intermediate", lessons = listOf(lesson("x"), lesson("y")))
    private val endgame = Course(id = "end", title = "Endings", category = "endgame", level = "beginner", lessons = listOf(lesson("k")))

    @Test fun courseStatsCountsAndFindsNext() {
        val done = setOf("basics/a", "basics/c")
        val st = courseStats(basics, done)
        assertEquals(3, st.total)
        assertEquals(2, st.completed)
        assertEquals("b", st.next?.id)
        assertEquals(200.0 / 3, st.pct, 0.001)
        assertEquals(5, courseStats(Course(id = "e", lessonCount = 5), emptySet()).total)
    }

    @Test fun completedSetUsesOnlyCompleted() {
        val set = completedSet(listOf(LessonProgress("basics", "a", true), LessonProgress("basics", "b", false)))
        assertEquals(setOf("basics/a"), set)
    }

    @Test fun sortCoursesByCategoryThenLevel() {
        val sorted = sortCourses(listOf(endgame, tactics, basics))
        assertEquals(listOf("basics", "tactics", "end"), sorted.map { it.id })
    }

    @Test fun pickContinuePrefersUnfinishedLastLesson() {
        val courses = listOf(basics, tactics)
        val pick = pickContinue(courses, emptyList(), emptySet(), last = LastLesson("tactics", "y", 2))
        assertEquals(ContinueKind.Resume, pick?.kind)
        assertEquals("y", pick?.lesson?.id)
    }

    @Test fun pickContinueFollowsMostRecentProgress() {
        val courses = listOf(basics, tactics)
        val progress = listOf(
            LessonProgress("basics", "a", true, "2026-01-01T00:00:00Z"),
            LessonProgress("tactics", "x", true, "2026-02-01T00:00:00Z"),
        )
        val pick = pickContinue(courses, progress, completedSet(progress), last = LastLesson("tactics", "x", 0))
        assertEquals(ContinueKind.Next, pick?.kind)
        assertEquals("tactics", pick?.course?.id)
        assertEquals("y", pick?.lesson?.id)
    }

    @Test fun pickContinueStartsAtCurriculumOrderAndEndsWhenAllDone() {
        val pick = pickContinue(listOf(tactics, basics), emptyList(), emptySet(), serverOrder = listOf(basics, tactics))
        assertEquals(ContinueKind.Start, pick?.kind)
        assertEquals("basics", pick?.course?.id)
        val all = listOf(LessonProgress("end", "k", true, "x"))
        assertNull(pickContinue(listOf(endgame), all, completedSet(all)))
    }

    @Test fun normalizeTaskValidatesEachKind() {
        assertEquals(TaskKind.Moves, normalizeTask(RawTask(solution = listOf("e2e4")))?.kind)
        assertNull(normalizeTask(RawTask(kind = "moves")))
        assertNull(normalizeTask(RawTask(kind = "nope", solution = listOf("e2e4"))))
        assertNull(normalizeTask(RawTask(kind = "count", answer = 3, choices = listOf(1, 2))))
        assertEquals(3, normalizeTask(RawTask(kind = "count", answer = 3, choices = listOf(1, 3)))?.answer)
        assertEquals(listOf("e4"), normalizeTask(RawTask(kind = "hanging", squares = listOf("E4", "z9")))?.squares)
        assertNull(normalizeTask(RawTask(kind = "choice", options = listOf(ChoiceOption("a", correct = true)))))
        assertEquals(2, normalizeTask(RawTask(kind = "choice", options = listOf(ChoiceOption("a", correct = true), ChoiceOption("b"), ChoiceOption(""))))?.options?.size)
        assertNull(normalizeTask(RawTask(kind = "choice", options = listOf(ChoiceOption("a"), ChoiceOption("b")))))
    }

    @Test fun materialCountsBothSides() {
        val (w, b) = materialOf("4k3/pp6/8/8/8/8/1Q6/4K2R w - - 0 1")
        assertEquals(14, w.total)
        assertEquals(1, w.counts['q'])
        assertEquals(1, w.counts['r'])
        assertEquals(2, b.total)
        assertEquals(2, b.counts['p'])
    }

    @Test fun guessScoring() {
        assertEquals(2 to GuessQuality.Close, guessPoints(10, 40))
        assertEquals(1 to GuessQuality.Ok, guessPoints(0, 90))
        assertEquals(0 to GuessQuality.Miss, guessPoints(0, 91))
        assertEquals(2 to GuessQuality.Close, guessPoints(100, 50))
        assertEquals(0 to GuessQuality.Unknown, guessPoints(null, 10))
        assertEquals(3, guessCap(0)); assertEquals(2, guessCap(1)); assertEquals(1, guessCap(2))
        assertEquals("great", guessVerdict(9, 9)); assertEquals("good", guessVerdict(5, 9)); assertEquals("keep", guessVerdict(1, 9))
        assertEquals(2, learnerMoves(3))
        assertEquals(150, scoreCp(Score(cp = 150)))
        assertTrue(scoreCp(Score(mate = 2))!! > 90000)
        assertTrue(scoreCp(Score(mate = -2))!! < -90000)
        assertNull(scoreCp(Score(mate = 0)))
    }

    @Test fun lessonProgressCountsUnsolvedTaskAsNotDone() {
        assertEquals(0.25f, lessonProgress(1, 4, hasTask = true, solved = false))
        assertEquals(0.5f, lessonProgress(1, 4, hasTask = true, solved = true))
        assertEquals(0f, lessonProgress(0, 0, false, false))
    }

    @Test fun squareHelpers() {
        assertTrue(isSquare("a1")); assertTrue(isSquare("h8")); assertFalse(isSquare("i1")); assertFalse(isSquare("a9")); assertFalse(isSquare(null))
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -", fenKey("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"))
        assertEquals("black", sideToMoveName("8/8/8/8/8/8/8/8 b - - 0 1"))
    }

    @Test fun squareOptionsAreFourDistinctIncludingTarget() {
        repeat(50) { i ->
            val rnd = Random(i)
            val sq = randomSquare(null, rnd)
            val opts = squareOptions(sq, rnd)
            assertEquals(4, opts.size)
            assertEquals(4, opts.toSet().size)
            assertTrue(sq in opts)
            assertTrue(opts.all(::isSquare))
        }
        assertTrue((0 until 30).none { randomSquare("e4", Random(it)) == "e4" })
    }

    @Test fun knightBoardHelpers() {
        assertTrue(isKnightHop("g1", "f3")); assertTrue(isKnightHop("b1", "d2")); assertFalse(isKnightHop("g1", "g3"))
        val fen = "8/8/8/8/8/8/8/6N1 w - - 0 1"
        val grid = fenGrid(fen)
        assertEquals('N', grid[sqIndex("g1")])
        assertEquals(fen, gridFen(grid))
        val moved = moveKnight(fen, "g1", "f3")
        assertEquals("8/8/8/8/8/5N2/8/8 w - - 0 1", moved)
        assertEquals(64, fenGrid("bad").size)
    }

    @Test fun drillPrefsSanitized() {
        assertEquals(DrillPrefs(variant = "checks"), drillPrefsFrom("checks", null))
        val saved = buildJsonObject { put("mode", "name"); put("color", "purple"); put("coords", false) }
        val p = drillPrefsFrom("coordinates", saved)
        assertEquals("name", p.mode)
        assertEquals("white", p.color)
        assertFalse(p.coords)
        assertEquals("basic", drillPrefsFrom("knight", buildJsonObject { put("variant", JsonPrimitive("hard")) }).variant)
        assertEquals("name-white", drillVariant("coordinates", p))
        assertEquals("standard", drillVariant("hanging", DrillPrefs()))
        assertEquals("drills.coordinates.rules.name", drillRulesKey("coordinates", p))
        assertEquals("drills.hanging.rules", drillRulesKey("hanging", DrillPrefs()))
    }

    @Test fun drillResults() {
        assertNull(accuracyOf(0, 0))
        assertEquals(75, accuracyOf(3, 1))
        assertEquals("zero", cheerKey(0, 2, 0, null))
        assertEquals("close", cheerKey(8, 2, 8, 10))
        assertEquals("sharp", cheerKey(10, 1, 10, 30))
        assertEquals("good", cheerKey(5, 5, 5, 30))
        val stats = DrillStats("checks", listOf(DrillVariantStats("checks", 12, 3, listOf(4, 12)), DrillVariantStats("captures", 20, 1, listOf(20))))
        assertEquals(20 to 4, bestOf(stats))
        assertEquals(listOf(4, 12), recentOf(stats))
        assertEquals("drills.material.whitePlus" to 3, diffLabelKey(3))
        assertEquals("drills.material.blackPlus" to 2, diffLabelKey(-2))
        assertEquals("drills.material.equal" to 0, diffLabelKey(0))
    }

    @Test fun classicsFilterAndPgn() {
        val g = Classic(
            id = "immortal", title = "The Immortal Game", white = "Anderssen", black = "Kieseritzky", event = "London", year = 1851,
            result = "1-0", opening = "King's Gambit", level = "intermediate", themes = listOf("sacrifice", "attack"), era = "romantic",
        )
        assertTrue(classicMatches(g, ClassicFilter()))
        assertTrue(classicMatches(g, ClassicFilter(level = "intermediate", theme = "attack", era = "romantic", q = " ANDERS ")))
        assertTrue(classicMatches(g, ClassicFilter(q = "1851")))
        assertFalse(classicMatches(g, ClassicFilter(level = "beginner")))
        assertFalse(classicMatches(g, ClassicFilter(theme = "endgame")))
        assertFalse(classicMatches(g, ClassicFilter(q = "kasparov")))
        assertTrue(ClassicFilter(q = "  ").isEmpty)
        val pgn = classicPgn(g.copy(event = "London \"casual\""), listOf("e4", "e5", "f4"))
        assertTrue(pgn.startsWith("[Event \"London casual\"]\n[Date \"1851.??.??\"]"))
        assertTrue(pgn.endsWith("\n\n1. e4 e5 2. f4 1-0"))
        assertEquals("1", resultPart("1-0", true)); assertEquals("0", resultPart("1-0", false)); assertEquals("½", resultPart("1/2-1/2", false))
        assertEquals("11.Bxb5+", classicMoveLabel(21, "Bxb5+"))
        assertEquals("11...Nbd7", classicMoveLabel(22, "Nbd7"))
        assertEquals(0, noteExtraMs(null)); assertEquals(320, noteExtraMs("x".repeat(10))); assertEquals(NOTE_MAX_EXTRA_MS, noteExtraMs("x".repeat(1000)))
    }

    private val week = parseFirstWeek(
        """{"started":true,"today":"2026-03-10","eligible":true,"unlocked_days":2,"completed_days":1,"current_day":2,
            "days":[
              {"day":1,"id":"meet","emoji":"♟️","unlock_on":"2026-03-09","unlocked":true,"done":true,"steps":[{"id":"s1","kind":"lesson","href":"#/learn","done":true}]},
              {"day":2,"id":"move","emoji":"🐴","unlock_on":"2026-03-10","unlocked":true,"done":false,"steps":[
                 {"id":"s2","kind":"drill","href":"#/drills/knight","done":true,"manual":true},
                 {"id":"s3","kind":"puzzles","href":"#/puzzles","done":false,"progress":{"have":1,"need":3}}]},
              {"day":3,"id":"mate","emoji":"👑","unlock_on":"2026-03-11","unlocked":false,"done":false,"steps":[]},
              {"day":4,"id":"later","emoji":"🎯","unlock_on":"2026-03-14","unlocked":false,"done":false,"steps":[]}],
            "newly_done":["s2"],"some_future_field":1}""",
    )

    @Test fun firstWeekParsingAndStatus() {
        assertEquals(4, week.days.size)
        assertEquals(listOf(DayStatus.Done, DayStatus.Today, DayStatus.Locked, DayStatus.Locked), week.days.map { dayStatus(week, it) })
        assertEquals(DayStatus.Open, dayStatus(week.copy(currentDay = 3), week.days[1]))
        assertEquals(1L, daysUntilUnlock(week, week.days[2]))
        assertEquals(4L, daysUntilUnlock(week, week.days[3]))
        assertNull(daysUntilUnlock(week.copy(started = false), week.days[3]))
        val (day, step) = nextFirstWeekStep(week)!!
        assertEquals(2, day.day)
        assertEquals("s3", step.id)
        assertEquals(3, step.progress?.need)
        assertEquals(listOf("s2"), week.newlyDone)
        assertNull(nextFirstWeekStep(week.copy(currentDay = null)))
    }
}
