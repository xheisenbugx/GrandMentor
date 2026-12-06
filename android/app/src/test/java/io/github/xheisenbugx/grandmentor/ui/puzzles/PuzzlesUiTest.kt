package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class PuzzlesUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = testI18n()
    private val nav = Navigator()

    private fun show(api: FakeApi, dark: Boolean = true, content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme(dark) {
            CompositionLocalProvider(
                LocalI18n provides i18n,
                LocalNavigator provides nav,
                LocalPuzzleEnv provides PuzzleEnv(api, null, {}, FakeRules(emptyList())),
            ) { content() }
        }
    }

    private val weeklySet = """{"week":"2026-W40","week_start":"2026-09-28","set_id":3,
        "focus":[{"theme":"fork","reason":"games","game_misses":2},{"theme":"pin","reason":"puzzles","puzzle_attempts":5,"puzzle_fails":3}],
        "items":[
          {"index":0,"kind":"puzzle","theme":"fork","puzzle":{"id":"a","fen":"f","moves":["e2e4","e7e5"]},"result":"solved"},
          {"index":1,"kind":"puzzle","theme":"fork","puzzle":{"id":"b","fen":"f","moves":["e2e4","e7e5"]},"result":"failed"},
          {"index":2,"kind":"mistake","theme":"","puzzle":{"id":"c","fen":"f","moves":["e2e4"],"userFirst":true}},
          {"index":3,"kind":"puzzle","theme":"pin","puzzle":{"id":"d","fen":"f","moves":["e2e4","e7e5"]}}
        ],
        "progress":{"total":4,"done":2,"solved":1},"finished":false}"""

    @Test fun hubShowsModesThemesAndTheWeeklyEntry() {
        val api = FakeApi(
            mapOf(
                "/api/profile" to (200 to """{"puzzle_rating":1534.6,"puzzles_solved":12,"puzzles_failed":4,"rush_best":9,"streak_days":3}"""),
                "/api/puzzles/themes" to (200 to """[{"theme":"short","count":500},{"theme":"fork","count":120}]"""),
                "/api/mistakes/summary" to (200 to """{"due":2,"total":5,"graduated":1,"learning":4}"""),
                "/api/weekly/history" to (200 to """{"weeks":[{"week":"2026-W40","week_start":"2026-09-28","progress":null,"themes":[]}]}"""),
            ),
        )
        show(api) { PuzzleHub() }
        compose.waitForIdle()
        compose.onNodeWithText("Rated puzzles").assertIsDisplayed()
        compose.onNodeWithText("1,535").assertExists()
        compose.onNodeWithText("Review 2 cards").assertExists()
        compose.onNodeWithText("Fresh set ready").assertExists()
        // Hidden filter themes ("short") are not offered.
        assertTrue(compose.onAllNodesWithText("Short").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Fork").performScrollTo().performClick()
        assertEquals("#/puzzles?play=1&theme=fork", nav.current.href())
        assertTrue(api.calls.any { it.second == "/api/weekly/history?weeks=1" })
    }

    @Test fun weeklyOverviewExplainsTheFocusAndConfirmsANewSet() {
        val api = FakeApi(mapOf("/api/weekly" to (200 to weeklySet)))
        show(api, dark = false) { WeeklyScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("2 of 4 done").assertIsDisplayed()
        compose.onNodeWithText("Continue").assertIsDisplayed()
        compose.onNodeWithText("You missed this 2 times in your games this month.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("You missed 3 of 5 recent puzzles like this.").assertExists()
        compose.onNodeWithText("New set").performClick()
        compose.onNodeWithText("Get a new set?").assertIsDisplayed()
        assertTrue("nothing regenerated before confirming", api.calls.none { it.second == "/api/weekly/regenerate" })
    }

    @Test fun finishedWeekShowsTheSummary() {
        val finished = weeklySet.replace("\"finished\":false", "\"finished\":true")
        show(FakeApi(mapOf("/api/weekly" to (200 to finished)))) { WeeklyScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("Week complete!").assertIsDisplayed()
        compose.onNodeWithText("From your games").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("1/2").assertExists() // fork: 1 of 2 solved
    }

    @Test fun weeklyErrorCanBeRetried() {
        val api = FakeApi(mapOf("/api/weekly" to (500 to """{"error":"boom"}""")))
        show(api) { WeeklyScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("Couldn’t load your weekly set").assertIsDisplayed()
        compose.onNodeWithText("boom").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()
        assertEquals(2, api.calls.count { it.second == "/api/weekly" })
    }

    @Test fun rushPickerShowsPersonalBests() {
        val api = FakeApi(mapOf("/api/puzzles/rush/bests" to (200 to """{"bests":{"3":14,"5":0,"survival":6},"overall":14}""")))
        show(api) { RushScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("3 minutes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Survival").assertExists()
        assertTrue(compose.onAllNodesWithText("14").fetchSemanticsNodes().size >= 2) // all-time best + mode best
        compose.onNodeWithText("6").assertExists()
    }

    @Test fun emptyMistakeDeckExplainsHowToFillIt() {
        val api = FakeApi(
            mapOf(
                "POST /api/mistakes/sync" to (200 to """{"added":0,"more":false,"summary":{"due":0,"total":0}}"""),
                "/api/mistakes/next" to (200 to """{"card":null,"due":false,"summary":{"due":0,"total":0}}"""),
            ),
        )
        show(api) { MistakesScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("No mistakes yet").assertIsDisplayed()
        assertEquals(listOf("POST /api/mistakes/sync", "GET /api/mistakes/next"), api.calls.map { "${it.first} ${it.second}" })
    }

    @Test fun insightsCardShowsNoneTextAndHidesOnFailure() {
        show(FakeApi(mapOf("/api/weekly/history" to (200 to """{"weeks":[{"week":"2026-W40","progress":null,"themes":[]}]}""")))) { WeeklyInsightsCard() }
        compose.waitForIdle()
        compose.onNodeWithText("Weekly set").assertIsDisplayed()
        compose.onNodeWithText("Finish a weekly set to see how your themes improve over time.").assertIsDisplayed()
    }

    @Test fun insightsCardDisappearsWhenHistoryFails() {
        show(FakeApi(emptyMap())) { WeeklyInsightsCard() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Weekly set").fetchSemanticsNodes().isEmpty())
    }
}
