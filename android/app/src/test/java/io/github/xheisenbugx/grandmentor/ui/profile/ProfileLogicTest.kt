package io.github.xheisenbugx.grandmentor.ui.profile

import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.ui.home.Course
import io.github.xheisenbugx.grandmentor.ui.home.GameSummary
import io.github.xheisenbugx.grandmentor.ui.home.LessonProgress
import io.github.xheisenbugx.grandmentor.ui.home.LessonRef
import io.github.xheisenbugx.grandmentor.ui.home.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileLogicTest {
    private val bots = listOf(Bot("easy", "Easy", 800), Bot("mid", "Mid", 1500), Bot("hard", "Hard", 2100))

    private fun data(stats: Stats = Stats(), games: List<GameSummary> = emptyList(), profile: Profile = Profile()) = ProfileData(
        profile = profile,
        stats = stats,
        bots = bots,
        progress = listOf(
            LessonProgress("c1", "a", true),
            LessonProgress("c1", "b", true),
            LessonProgress("c2", "a", true),
            LessonProgress("c2", "a", true),
        ),
        courses = listOf(
            Course("c1", lessons = listOf(LessonRef("a"), LessonRef("b"))),
            Course("c2", lessons = listOf(LessonRef("a"), LessonRef("b"), LessonRef("c"))),
            Course("c3", lessonCount = 4),
        ),
        games = games,
    )

    @Test fun decodesStats() {
        val s = GmJson.decodeFromString<Stats>(
            """{"games_played":5,"games_won":3,"games_lost":1,"games_drawn":1,"total_games":9,"win_rate":60.0,
               "per_bot":[{"bot_id":"mid","played":2,"won":1,"lost":1,"drawn":0}],"avg_accuracy":81.2,
               "rating_history":[{"at":"2026-11-01T00:00:00Z","rating":1500.0}],"recent_results":[],"lessons_completed":2}""",
        )
        assertEquals(5, s.gamesPlayed)
        assertEquals(81.2, s.avgAccuracy!!, 1e-9)
        assertEquals("mid", s.perBot.single().botId)
        assertEquals(1500.0, s.ratingHistory.single().rating, 0.0)
    }

    @Test fun contextNumbers() {
        val games = listOf(
            GameSummary(id = 1, result = "0-1", userColor = "black", accuracyBlack = 91.0, createdAt = "2026-11-02", favorite = true),
            GameSummary(id = 2, result = "1-0", userColor = "white", accuracyWhite = 70.0, createdAt = "2026-11-01"),
            GameSummary(id = 3, result = "1-0", userColor = "white", createdAt = "2026-11-03"),
        )
        val stats = Stats(
            gamesWon = 2, gamesLost = 1, gamesDrawn = 1,
            perBot = listOf(BotRecord("hard", 1, 1, 0, 0), BotRecord("mid", 2, 0, 2, 0), BotRecord("easy", 3, 2, 1, 0)),
            ratingHistory = listOf(RatingPoint("a", 1500.0), RatingPoint("b", Double.NaN), RatingPoint("c", 1520.0)),
            lessonsCompleted = 1,
        )
        val ctx = profileCtx(data(stats, games, Profile(puzzleRating = 1520.0, puzzlesSolved = 12, streakDays = 3)))
        assertEquals(4, ctx.played) // games_played missing: won + lost + drawn
        assertEquals(3, ctx.lessonsDone) // distinct completed lessons beat lessons_completed
        assertEquals(9, ctx.totalLessons)
        assertEquals(1, ctx.coursesDone)
        assertEquals(listOf(70.0, 91.0), ctx.accPoints.map { it.y }) // oldest first
        assertEquals(80.5, ctx.avgAcc!!, 1e-9)
        assertEquals(91.0, ctx.bestAcc, 0.0)
        assertEquals(2100, ctx.maxBeatElo)
        assertEquals(2, ctx.botsBeaten)
        assertEquals(1, ctx.favorites)
        assertEquals(1, ctx.wonAsBlack)
        assertEquals(listOf(1500.0, 1520.0), ctx.ratingPoints.map { it.y })
        assertNull(profileCtx(data()).avgAcc)
    }

    @Test fun achievementsSortEarnedFirstThenByProgress() {
        val ctx = profileCtx(data(Stats(gamesPlayed = 10, gamesWon = 1), profile = Profile(puzzlesSolved = 50, puzzleRating = 1400.0)))
        val list = achievements(ctx)
        assertEquals(ACHIEVEMENTS.size, list.size)
        assertEquals(27, list.size)
        val earned = list.takeWhile { it.earned }.map { it.id }.toSet()
        assertEquals(setOf("first-game", "first-win", "games-10", "puz-10", "lesson-1", "course-1"), earned)
        val rest = list.drop(earned.size)
        assertTrue(rest.none { it.earned })
        assertTrue(rest.zipWithNext().all { (a, b) -> a.ratio >= b.ratio })
        assertEquals("rating-1500", rest.first().id) // 1400 / 1500
        assertFalse(list.any { it.value < 0 })
    }

    @Test fun botRowsSkipUnplayedAndSortByElo() {
        val rows = botRows(
            Stats(perBot = listOf(BotRecord("hard", 1), BotRecord("unknown", 2), BotRecord("easy", 3), BotRecord("mid", 0))),
            bots.associateBy { it.id },
        )
        assertEquals(listOf("unknown", "easy", "hard"), rows.map { it.botId })
    }

    @Test fun avatarsAndNameLimit() {
        assertEquals(24, AVATARS.size)
        assertEquals(AVATARS.size, AVATARS.toSet().size)
        assertEquals(40, NAME_MAX)
    }
}
