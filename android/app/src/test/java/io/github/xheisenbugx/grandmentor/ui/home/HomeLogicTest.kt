package io.github.xheisenbugx.grandmentor.ui.home

import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeLogicTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"themes.fork":"Fork","library.gameTitle.you":"You vs {opponent}","library.gameTitle.players":"{white} – {black}",
               "library.gameTitle.opponent":"Opponent","library.gameTitle.white":"White","library.gameTitle.black":"Black"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private class FakeApi(val replies: Map<String, ApiResponse>) : Api {
        val calls = mutableListOf<String>()
        override suspend fun call(method: String, path: String, body: String?): ApiResponse {
            synchronized(calls) { calls += "$method $path" }
            return replies[path] ?: ApiResponse(500, """{"error":"boom"}""")
        }
    }

    @Test fun greetingByHour() {
        assertEquals("home.greeting.late", greetingKey(3))
        assertEquals("home.greeting.morning", greetingKey(5))
        assertEquals("home.greeting.afternoon", greetingKey(12))
        assertEquals("home.greeting.evening", greetingKey(18))
    }

    @Test fun tipOfTheDayUsesTheDayOfTheYear() {
        assertEquals(30, TIP_IDS.size)
        assertEquals(1, dayOfYear(LocalDate.of(2026, 1, 1)))
        assertEquals(340, dayOfYear(LocalDate.of(2026, 12, 6)))
    }

    @Test fun outcomesFromTheUsersSide() {
        assertEquals("win", gameOutcome(GameSummary(result = "1-0", userColor = "white")))
        assertEquals("loss", gameOutcome(GameSummary(result = "1-0", userColor = "black")))
        assertEquals("draw", gameOutcome(GameSummary(result = "1/2-1/2", userColor = "black")))
        assertEquals("ongoing", gameOutcome(GameSummary(result = "*", userColor = "white")))
        assertEquals("black", gameOutcome(GameSummary(result = "0-1")))
        assertEquals(87.5, userAccuracy(GameSummary(userColor = "black", accuracyBlack = 87.5, accuracyWhite = 50.0))!!, 0.0)
        assertNull(userAccuracy(GameSummary(userColor = "white")))
        assertEquals(21, fullMoves(GameSummary(moveCount = 41)))
    }

    @Test fun titlesNamesAndThemes() {
        val bots = mapOf("martin" to Bot("martin", "Martin", 250))
        assertEquals("You vs Martin", gameTitle(i18n, GameSummary(white = "Me", black = "Bot", userColor = "white", botId = "martin"), bots))
        assertEquals("You vs Opponent", gameTitle(i18n, GameSummary(white = "Me", black = "", userColor = "white"), emptyMap()))
        assertEquals("Carlsen – Black", gameTitle(i18n, GameSummary(white = "Carlsen"), emptyMap()))
        assertEquals("Fork", prettyTheme(i18n, "fork"))
        assertEquals("Mate In2", prettyTheme(i18n, "mateIn2"))
        assertEquals("Back rank mate", prettyTheme(i18n, "back_rank_mate"))
        assertEquals("", displayName("Player"))
        assertEquals("Ana", displayName(" Ana "))
        assertEquals(DEFAULT_AVATAR, userAvatar(Profile(avatar = " ")))
    }

    @Test fun nextLessonContinuesTheMostRecentCourse() {
        val courses = listOf(
            Course("a", "A", lessons = listOf(LessonRef("1"), LessonRef("2"))),
            Course("b", "B", lessons = listOf(LessonRef("1"), LessonRef("2"), LessonRef("3"))),
        )
        val fresh = nextLesson(courses, emptyList())!!
        assertEquals("a", fresh.course.id)
        assertFalse(fresh.started)
        val progress = listOf(
            LessonProgress("a", "1", true, "2026-01-01T00:00:00Z"),
            LessonProgress("b", "1", true, "2026-02-01T00:00:00Z"),
        )
        val nl = nextLesson(courses, progress)!!
        assertEquals("b", nl.course.id)
        assertEquals("2", nl.lesson.id)
        assertEquals(1, nl.completed)
        assertEquals(3, nl.total)
        assertTrue(nl.started)
        assertNull(nextLesson(emptyList(), progress))
    }

    @Test fun loadHomeIsOfflineOnlyWhenTheCoreRequestsAllFail() = runBlocking {
        val none = loadHome(FakeApi(emptyMap()))
        assertTrue(none.offline)
        assertFalse(none.gamesOk)
        val api = FakeApi(
            mapOf(
                "/api/profile" to ApiResponse(200, """{"name":"Ana","puzzle_rating":1512.4,"streak_days":3,"extra":1}"""),
                "/api/games?limit=6" to ApiResponse(200, """[{"id":7,"white":"Ana","black":"Bot","result":"1-0","user_color":"white"}]"""),
                "/api/puzzles/daily" to ApiResponse(200, """{"id":"p1","fen":"8/8/8/8/8/8/8/K6k w - - 0 1","moves":["a1a2"],"rating":1400,"themes":["fork"]}"""),
            ),
        )
        val d = loadHome(api)
        assertFalse(d.offline)
        assertEquals("Ana", d.profile?.name)
        assertEquals(3, d.profile?.streakDays)
        assertEquals(7L, d.games.single().id)
        assertEquals("p1", d.daily?.id)
        assertTrue(d.bots.isEmpty())
        assertEquals(6, api.calls.size)
    }
}
