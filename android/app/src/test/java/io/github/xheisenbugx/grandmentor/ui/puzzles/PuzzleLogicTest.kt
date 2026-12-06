package io.github.xheisenbugx.grandmentor.ui.puzzles

import io.github.xheisenbugx.grandmentor.core.GmJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class PuzzleLogicTest {
    private fun p(id: String, rating: Int, moves: List<String> = listOf("e2e4", "e7e5")) = Puzzle(id, "fen", moves, rating)

    @Test fun validPuzzleNeedsTheSetUpMoveUnlessUserFirst() {
        assertTrue(validPuzzle(p("a", 1500)))
        assertFalse(validPuzzle(p("a", 1500, listOf("e2e4"))))
        assertTrue(validPuzzle(Puzzle("a", "fen", listOf("e2e4"), userFirst = true)))
        assertFalse(validPuzzle(Puzzle("", "fen", listOf("e2e4", "e7e5"))))
        assertFalse(validPuzzle(null))
    }

    @Test fun analysisHrefEncodesSpacesAsPercent20() {
        assertEquals("#/analysis?fen=8%2F8%20w%20-%20-", analysisHref("8/8 w - -"))
    }

    @Test fun rushPickPrefersHarderPuzzlesWhenEnoughQualify() {
        val fetched = (0 until 8).map { p("p$it", 1000 + it * 100) } + p("bad", 2000, listOf("e2e4"))
        // Floor 1350 - 50 = 1300: p3..p7 qualify (5), so the easy ones are dropped.
        assertEquals(listOf("p3", "p4", "p5", "p6", "p7"), rushPick(fetched, emptySet(), 1350, 600).map { it.id })
        // Only 2 at or above the floor → keep everything fresh, sorted by rating.
        assertEquals(listOf("p0", "p1", "p2", "p3", "p4", "p5", "p6", "p7"), rushPick(fetched, emptySet(), 1650, 600).map { it.id })
        // Seen ones are skipped; the user's rating is the floor before anything is queued.
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5", "p6", "p7"), rushPick(fetched, setOf("p0"), null, 600).map { it.id })
        assertTrue(rushPick(listOf(p("x", 900)), setOf("x"), null, 600).isEmpty())
    }

    @Test fun mistakeCardsBecomePuzzles() {
        val withPrev = MistakeCard(id = 7, fen = "F1", prevFen = "F0", prevUci = "e7e5", bestUci = "g1f3", solution = listOf("g1f3", "b8c6", "f1c4"))
        assertEquals(Puzzle("mistake-7", "F0", listOf("e7e5", "g1f3", "b8c6", "f1c4")), cardPuzzle(withPrev))
        val bare = MistakeCard(id = 8, fen = "F1", bestUci = "d2d4")
        assertEquals(Puzzle("mistake-8", "F1", listOf("d2d4"), userFirst = true), cardPuzzle(bare))
        assertEquals("??", sanSuffix("blunder"))
        assertEquals("?", sanSuffix("miss"))
        assertEquals("", sanSuffix("inaccuracy"))
    }

    @Test fun themeLabelsAndFilters() {
        val i18n = testI18n()
        assertEquals("Fork", themeLabel(i18n, "fork"))
        assertEquals("Back Rank Mate", themeLabel(i18n, "backRankMate"))
        assertEquals("Mate in 2", themeLabel(i18n, "mateIn2"))
        val shown = filterThemes(listOf(ThemeCount("fork", 10), ThemeCount("", 99), ThemeCount("pin", 30)))
        assertEquals(listOf("pin", "fork"), shown.map { it.theme })
    }

    @Test fun dailyKeyUsesTheLocalDay() {
        val utc = TimeZone.getTimeZone("UTC")
        val ms = 1_790_000_000_000L // 2026-09-21T14:13:20Z
        assertEquals("2026-09-21", todayKey(ms, utc))
        assertEquals("2026-09-22", todayKey(ms, TimeZone.getTimeZone("Pacific/Kiritimati")))
        assertTrue(dailyKey(ms).startsWith("gm.puzzles.daily."))
    }

    @Test fun stopwatchCountsOnlyVisibleRunningTime() {
        var now = 1_000L
        val sw = Stopwatch { now }
        sw.run()
        now += 500
        sw.setVisible(false)
        now += 10_000 // in the background: not counted
        sw.setVisible(true)
        now += 250
        assertEquals(750, sw.ms)
        sw.stop()
        now += 1_000
        assertEquals(750, sw.ms)
        assertFalse(sw.running)
        sw.reset()
        assertEquals(0, sw.ms)
    }

    private val set = GmJson.decodeFromString<WeeklySet>(
        """{"week":"2026-W40","week_start":"2026-09-28","set_id":3,
            "focus":[{"theme":"fork","reason":"games","game_misses":2},{"theme":"pin","reason":"puzzles","puzzle_attempts":5,"puzzle_fails":3},{"theme":"mateIn2"}],
            "items":[
              {"index":0,"kind":"puzzle","theme":"fork","puzzle":{"id":"a","fen":"f","moves":["e2e4","e7e5"]},"result":"solved"},
              {"index":1,"kind":"puzzle","theme":"fork","puzzle":{"id":"b","fen":"f","moves":["e2e4","e7e5"]},"result":"failed"},
              {"index":2,"kind":"mistake","theme":"","puzzle":{"id":"c","fen":"f","moves":["e2e4"],"userFirst":true},"game":{"game_id":42,"opponent":"Martin","played_san":"Qh5","best_san":"Nf3"}},
              {"index":3,"kind":"puzzle","theme":"","puzzle":{"id":"d","fen":"f","moves":["e2e4","e7e5"]},"result":"solved"},
              {"index":4,"kind":"puzzle","theme":"pin","puzzle":{"id":"e","fen":"f","moves":["e2e4","e7e5"]}}
            ],
            "progress":{"total":5,"done":3,"solved":2},"finished":false,"extra":true}""",
    )

    @Test fun weeklySetNavigation() {
        assertEquals(2, firstOpen(set))
        assertEquals(4, nextOpen(set, 2))
        assertEquals(2, nextOpen(set, 4)) // wraps around
        val done = set.copy(items = set.items.map { it.copy(result = "solved") })
        assertNull(firstOpen(done))
        assertNull(nextOpen(done, 0))
        assertEquals("42", set.items[2].game?.gameRef)
        assertTrue(set.items[2].puzzle.userFirst)
    }

    @Test fun weeklySummaryGroupsByThemeThenMixedThenOwnGames() {
        val rows = weeklySummaryRows(set)
        assertEquals(
            listOf(WeeklyRow("fork", false, 1, 2), WeeklyRow("pin", false, 0, 1), WeeklyRow(null, false, 1, 1), WeeklyRow(null, true, 0, 1)),
            rows,
        )
    }

    @Test fun weeklyReasons() {
        val i18n = testI18n()
        assertEquals("You missed this 2 times in your games this month.", weeklyReason(i18n, set.focus[0]))
        assertEquals("You missed 3 of 5 recent puzzles like this.", weeklyReason(i18n, set.focus[1]))
        assertEquals("A key pattern every player needs. A great place to start.", weeklyReason(i18n, set.focus[2]))
        // "games" with no misses falls back to the starter text.
        assertEquals(weeklyReason(i18n, set.focus[2]), weeklyReason(i18n, FocusTheme("x", "games")))
    }

    @Test fun weeklyInsightsTable() {
        fun wk(n: Int, progress: WeeklyProgress?, vararg s: WeeklyThemeStat) = WeeklyWeek("2026-W$n", "", progress, s.toList())
        val pr = WeeklyProgress(10, 10, 6)
        val t = weeklyTable(
            listOf(
                wk(37, pr, WeeklyThemeStat("fork", 4, 1), WeeklyThemeStat("pin", 2, 2)),
                wk(38, null), // no set that week: skipped
                wk(39, pr, WeeklyThemeStat("fork", 4, 3), WeeklyThemeStat("pin", 2, 2), WeeklyThemeStat("skewer", 0, 0)),
                wk(40, null), // this week always shows
            ),
        )
        assertEquals(listOf("2026-W37", "2026-W39", "2026-W40"), t.weeks.map { it.week })
        assertNull(t.current)
        assertEquals(listOf("fork", "pin"), t.rows.map { it.theme })
        assertEquals(listOf(25, 75, null), t.rows[0].rates)
        assertEquals("up", t.rows[0].trend)
        assertEquals("same", t.rows[1].trend)
        assertEquals(3 to 4, t.rows[0].counts[1])
        assertEquals("40", weekNum("2026-W40"))
        assertEquals("", weekNum("bogus"))
        assertTrue(weeklyTable(emptyList()).rows.isEmpty())
    }
}
