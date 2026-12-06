package io.github.xheisenbugx.grandmentor.ui.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.analysis.GameSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class LibraryModelTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"library.gameTitle.you":"You vs {opponent}","library.gameTitle.players":"{white} vs {black}",
               "library.gameTitle.opponent":"Opponent","library.gameTitle.white":"White","library.gameTitle.black":"Black",
               "library.time.justNow":"just now"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private fun g(id: Long, result: String = "*", uc: String? = null, created: String = "2026-03-0${id}T10:00:00Z", moves: Int = 10, accW: Float? = null) =
        GameSummary(id = id, white = "W$id", black = "B$id", result = result, userColor = uc, createdAt = created, moveCount = moves, accuracyWhite = accW)

    @Test fun outcomesFromTheUsersSide() {
        assertEquals("win", gameOutcome(g(1, "1-0", "white")))
        assertEquals("loss", gameOutcome(g(1, "1-0", "black")))
        assertEquals("win", gameOutcome(g(1, "0-1", "black")))
        assertEquals("draw", gameOutcome(g(1, "1/2-1/2", "white")))
        assertEquals("ongoing", gameOutcome(g(1, "*", "white")))
        assertEquals("white", gameOutcome(g(1, "1-0")))
        assertEquals("black", gameOutcome(g(1, "0-1")))
    }

    @Test fun titlesAndAccuracy() {
        val bots = mapOf("pawnny" to Bot(id = "pawnny", name = "Pawnny"))
        assertEquals("You vs Pawnny", gameTitle(g(1, uc = "white").copy(botId = "pawnny"), bots, i18n))
        assertEquals("You vs B1", gameTitle(g(1, uc = "white"), bots, i18n))
        assertEquals("You vs Opponent", gameTitle(g(1, uc = "black").copy(white = ""), bots, i18n))
        assertEquals("W1 vs Black", gameTitle(g(1).copy(black = ""), bots, i18n))
        assertEquals(88f, userAccuracy(g(1, uc = "white", accW = 88f)))
        assertNull(userAccuracy(g(1, accW = 88f)))
        assertNull(userAccuracy(g(1, uc = "white", accW = Float.NaN)))
        assertEquals(5, fullMoves(g(1, moves = 9)))
    }

    @Test fun tagsAreNormalised() {
        assertEquals(listOf("endgame", "my-favourite", "opening"), parseTags(" #Endgame, My Favourite ,, opening, endgame"))
        assertEquals(24, parseTags("x".repeat(40)).single().length)
        assertEquals(MAX_TAGS, parseTags((1..20).joinToString(",") { "t$it" }).size)
        assertTrue(parseTags("  ,  ").isEmpty())
    }

    @Test fun filterAndSort() {
        val games = listOf(
            g(1, "1-0", "white", moves = 40, accW = 70f),
            g(2, "0-1", "white", moves = 10, accW = 95f),
            g(3, "1/2-1/2", "white", moves = 80),
        )
        assertEquals(listOf(3L, 2L, 1L), visibleGames(games, "all", "newest").map { it.id })
        assertEquals(listOf(1L, 2L, 3L), visibleGames(games, "all", "oldest").map { it.id })
        assertEquals(listOf(3L, 1L, 2L), visibleGames(games, "all", "longest").map { it.id })
        assertEquals(listOf(2L, 1L, 3L), visibleGames(games, "all", "accuracy").map { it.id })
        assertEquals(listOf(1L), visibleGames(games, "win", "newest").map { it.id })
        assertEquals(listOf(2L), visibleGames(games, "loss", "newest").map { it.id })
        assertEquals(listOf(3L), visibleGames(games, "draw", "newest").map { it.id })
    }

    @Test fun queryLeavesEmptyValuesOut() {
        assertEquals("/api/games?limit=100&offset=0", gamesQuery("", "", false, 0))
        assertEquals("/api/games?search=Sicilian%20Najdorf&bot_id=pawnny&favorite=true&limit=100&offset=200", gamesQuery("Sicilian Najdorf", "pawnny", true, 200))
    }

    @Test fun datesAndRelativeTimes() {
        assertEquals(Instant.parse("2026-03-01T10:00:00Z"), parseInstant("2026-03-01T10:00:00Z"))
        assertEquals(Instant.parse("2026-03-01T10:00:00Z"), parseInstant("2026-03-01 10:00:00"))
        assertNull(parseInstant("yesterday"))
        val now = Instant.parse("2026-03-10T12:00:00Z")
        assertEquals("just now", formatRelative("2026-03-10T11:59:40Z", i18n, Locale.US, now))
        assertEquals("5 minutes ago", formatRelative("2026-03-10T11:55:00Z", i18n, Locale.US, now))
        assertEquals("3 hours ago", formatRelative("2026-03-10T09:00:00Z", i18n, Locale.US, now))
        assertEquals("yesterday", formatRelative("2026-03-09T12:00:00Z", i18n, Locale.US, now))
        assertEquals("3 days ago", formatRelative("2026-03-07T12:00:00Z", i18n, Locale.US, now))
        assertEquals("", formatRelative("garbage", i18n, Locale.US, now))
        assertTrue(formatGameDate("2025-03-01T10:00:00Z", Locale.US).contains("2025"))
    }
}
