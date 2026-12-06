package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.home.appEnglish
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class InsightsUiTest {
    @get:Rule val compose = createComposeRule()

    private val nav = Navigator()

    private val ready = Insights(
        gamesAnalyzed = 9, minGames = 3, ready = true, totalGames = 12, reviewable = 3,
        weaknesses = listOf(
            Weakness(
                "hanging_pieces", "Leaving pieces unprotected", "You often leave pieces where they can be taken.", 28, 8,
                examples = listOf(Example(7, 19, "r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3", "d7d6", "d6", "a7a6", "a6", "black", "blunder")),
                drill = Drill("#/drills/hanging", "Practice spotting hanging pieces"),
            ),
        ),
        phases = listOf(PhaseStat("opening", 90, 15, 5, 4), PhaseStat("endgame")),
        hanging = listOf(HangingStat("pawn", 13), HangingStat("queen", 2)),
        tactics = listOf(TacticStat("fork", 5)),
        accuracyTrend = listOf(TrendPoint(3, "2026-11-01T10:00:00Z", 72.6, "win"), TrendPoint(4, "2026-11-02T10:00:00Z", 64.0, "loss")),
        averageAccuracy = 73.8,
        byColor = mapOf("white" to Record(6, 2, 4, 0, 73.0)),
        byOpening = listOf(OpeningRecord("Italian Game", 2, 1, 1, 0, 72.4)),
        conversion = Conversion(3, 2, listOf(FailedConversion(9, 41, "8/8/8/8/8/8/8/K6k w - - 0 1", "white", "draw", 1250))),
    )

    private fun show(state: InsightsState, onRetry: () -> Unit = {}, onReview: () -> Unit = {}) = compose.setContent {
        GrandMentorTheme {
            CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) {
                InsightsContent(state, null, onRetry = onRetry, onReview = onReview, showWeekly = false)
            }
        }
    }

    @Test fun readyPageShowsEverySection() {
        show(InsightsState.Loaded(ready))
        compose.onNodeWithText("3 games aren’t reviewed yet").assertExists()
        compose.onNodeWithContentDescription("Games analyzed: 9").assertExists()
        compose.onNodeWithText("Your top 3 weaknesses").performScrollTo().assertExists()
        compose.onNodeWithText("Leaving pieces unprotected").performScrollTo().assertExists()
        compose.onNodeWithText("Mistakes by game phase").performScrollTo().assertExists()
        compose.onNodeWithText("Accuracy over time").performScrollTo().assertExists()
        compose.onNodeWithText("Results by opening").performScrollTo().assertExists()
        compose.onNodeWithText("You won 2 of 3").performScrollTo().assertExists()
        compose.onNodeWithText("Time trouble").assertDoesNotExist()
    }

    @Test fun drillAndExampleLinks() {
        show(InsightsState.Loaded(ready))
        compose.onNodeWithText("Practice spotting hanging pieces").performScrollTo().performClick()
        assertEquals("/drills/hanging", nav.current.path)
        compose.onNodeWithContentDescription("Open move 3… d6 of this game in Game Review").performScrollTo().performClick()
        assertEquals("/review/7", nav.current.path)
        assertEquals("19", nav.current.query["ply"])
    }

    @Test fun reviewBannerStartsABatch() {
        var started = 0
        show(InsightsState.Loaded(ready), onReview = { started++ })
        compose.onNode(hasText("Review my unreviewed games") and hasClickAction()).performClick()
        assertEquals(1, started)
    }

    @Test fun emptyStateShowsProgressSteps() {
        show(InsightsState.Loaded(Insights(gamesAnalyzed = 1, minGames = 3, totalGames = 1)))
        compose.onNodeWithText("Your insights are on the way").assertExists()
        compose.onNodeWithText("1 of 3 reviewed games").assertExists()
        compose.onNodeWithText("Open your games").assertExists()
        compose.onNodeWithText("Your top 3 weaknesses").assertDoesNotExist()
    }

    @Test fun errorStateRetries() {
        var retried = 0
        show(InsightsState.Failed(null), onRetry = { retried++ })
        compose.onNodeWithText("We couldn’t load your insights").assertExists()
        compose.onNodeWithText("Is the GrandMentor server running?").assertExists()
        compose.onNode(hasText("Try again") and hasClickAction()).performClick()
        assertEquals(1, retried)
    }

    @Test fun profileCardListsTopWeaknesses() {
        compose.setContent {
            GrandMentorTheme {
                CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) {
                    TopWeaknessesContent(ready, loading = false)
                }
            }
        }
        compose.onNodeWithText("Top weaknesses").assertExists()
        compose.onNodeWithText("Leaving pieces unprotected").performClick()
        assertEquals("/drills/hanging", nav.current.path)
    }
}
