package io.github.xheisenbugx.grandmentor.ui.home

import io.github.xheisenbugx.grandmentor.core.Bot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** daily.js ports; expected values were computed with the web code (node). */
class DailyLogicTest {
    @Test fun seededRandomMatchesTheWeb() {
        val r = seededRandom("plan:2026-12-06")
        assertEquals(0.6142907813191414, r(), 0.0)
        assertEquals(0.752104768762365, r(), 0.0)
        assertEquals(0.25204739533364773, r(), 0.0)
        val p = seededRandom("pick:2026-01-15")
        assertEquals(0.9378425902687013, p(), 0.0)
        assertEquals(0.5922613423317671, p(), 0.0)
    }

    @Test fun choosePlanMatchesTheWeb() {
        assertEquals(listOf("puzzle", "endgame", "drill", "classic"), choosePlan("2026-12-06"))
        assertEquals(listOf("puzzle", "mistakes", "repertoire", "lesson"), choosePlan("2026-12-06", mistakesDue = 3, repertoireDue = 2, hasLesson = true))
        assertEquals(listOf("puzzle", "lesson", "endgame", "drill"), choosePlan("2026-01-15", hasLesson = true))
        assertEquals(listOf("puzzle", "mistakes", "drill", "endgame"), choosePlan("2026-03-02", mistakesDue = 1))
    }

    @Test fun planHasThreeToFiveTasksWithinFifteenMinutes() {
        var day = dayNum("2026-01-01")
        repeat(120) {
            val plan = choosePlan(dayStr(day++), mistakesDue = it % 3, repertoireDue = it % 4, hasLesson = it % 2 == 0)
            assertTrue(plan.size in 3..5)
            assertEquals("puzzle", plan.first())
            assertEquals(plan.size, plan.toSet().size)
            assertTrue(plan.sumOf { id -> TASKS.getValue(id).minutes } <= 15 || plan.size == 3)
        }
    }

    @Test fun tasksAreDoneByTheirActivityKinds() {
        assertTrue(taskDone("puzzle", mapOf("puzzle" to 1)))
        assertFalse(taskDone("puzzle", mapOf("game" to 2)))
        assertFalse(taskDone("unknown", mapOf("puzzle" to 1)))
    }

    @Test fun heatLevels() {
        assertEquals(listOf(0, 1, 1, 2, 3, 4), listOf(0, 1, 2, 3, 6, 10).map(::heatLevel))
    }

    @Test fun heatmapIsTwelveMondayFirstWeeksEndingThisWeek() {
        // 2026-12-06 is a Sunday: the last column ends today, nothing is in the future.
        val grid = heatmapGrid(listOf(ActivityDay("2026-12-06", 5), ActivityDay("2026-12-01", 2)), "2026-12-06")
        assertEquals(12, grid.size)
        assertTrue(grid.all { it.size == 7 })
        val last = grid.last()
        assertEquals("2026-11-30", dayStr(last.first().day))
        assertTrue(last.last().today)
        assertEquals(5, last.last().total)
        assertEquals(2, last[1].total)
        assertTrue(grid.flatten().none { it.future })
        // On a Wednesday the rest of the week is in the future.
        val wed = heatmapGrid(emptyList(), "2026-12-02").last()
        assertEquals(listOf(false, false, false, true, true, true, true), wed.map { it.future })
    }

    @Test fun storedPlanIsReusedForTheSameDay() {
        val stored = StoredPlan("2026-12-06", listOf(PlanTask("puzzle"), PlanTask("drill")))
        val (tasks, fresh) = resolvePlan(stored, "2026-12-06", DailyExtra(), null, emptyList(), emptyList())
        assertFalse(fresh)
        assertEquals(stored.tasks, tasks)
        val (next, fresh2) = resolvePlan(stored, "2026-12-07", DailyExtra(), null, emptyList(), emptyList())
        assertTrue(fresh2)
        assertEquals(choosePlan("2026-12-07"), next.map { it.id })
        // A plan with an unknown task id is rebuilt.
        assertTrue(resolvePlan(StoredPlan("2026-12-06", listOf(PlanTask("bogus"))), "2026-12-06", DailyExtra(), null, emptyList(), emptyList()).second)
    }

    @Test fun planRoundTripsThroughJson() {
        val p = StoredPlan("2026-12-06", listOf(PlanTask("mistakes", count = 3), PlanTask("game", botId = "martin")))
        assertEquals(p, decodePlan(encodePlan(p)))
        assertNull(decodePlan(null))
    }

    @Test fun pickBotPrefersTheEstimateThenTheLastOpponent() {
        val bots = listOf(Bot("a", "A", 800), Bot("b", "B", 1200), Bot("c", "C", 1600), Bot("coach", "Coach", 1000, category = "coach"))
        assertEquals("b", pickBot(bots, 1250.0, emptyList())?.id)
        assertEquals("c", pickBot(bots, null, listOf(GameSummary(id = 1, botId = "c")))?.id)
        assertEquals("a", pickBot(bots, null, emptyList())?.id)
        assertNull(pickBot(listOf(Bot("coach", "Coach", 1000, category = "coach")), null, emptyList()))
    }

    @Test fun describeLinksEachTask() {
        val t: (String, Map<String, Any?>) -> String = { k, p -> if (p.isEmpty()) k else "$k$p" }
        val bots = listOf(Bot("martin", "Martin", 1000, avatar = "🧔"))
        val courses = listOf(Course("basics", "Basics", "📗", 2, listOf(LessonRef("l1", "Moves"))))
        assertEquals("#/puzzles/daily", describeTask(PlanTask("puzzle"), t, bots, courses, Puzzle("p", "fen", rating = 1300), DailyExtra())?.href)
        assertEquals("#/puzzles", describeTask(PlanTask("puzzle"), t, bots, courses, null, DailyExtra())?.href)
        assertEquals("#/learn/basics/l1", describeTask(PlanTask("lesson", courseId = "basics", lessonId = "l1"), t, bots, courses, null, DailyExtra())?.href)
        val game = describeTask(PlanTask("game", botId = "martin"), t, bots, courses, null, DailyExtra())
        assertEquals("#/play/martin", game?.href)
        assertEquals("🧔", game?.avatar)
        assertEquals("#/endgames", describeTask(PlanTask("endgame"), t, bots, courses, null, DailyExtra())?.href)
        assertNull(describeTask(PlanTask("bogus"), t, bots, courses, null, DailyExtra()))
    }
}
