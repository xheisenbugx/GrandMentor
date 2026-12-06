package io.github.xheisenbugx.grandmentor.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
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
class HomeUiTest {
    @get:Rule val compose = createComposeRule()

    private val nav = Navigator()

    private val sample = HomeData(
        profile = Profile(name = "Ana", puzzleRating = 1512.0, puzzleRd = 80.0, puzzlesSolved = 30, puzzlesFailed = 10, rushBest = 14, streakDays = 4),
        games = listOf(
            GameSummary(id = 7, white = "Ana", black = "Martin", result = "1-0", userColor = "white", botId = "martin", openingName = "Italian Game", accuracyWhite = 88.4, moveCount = 41, createdAt = "2026-12-01T10:00:00Z"),
            GameSummary(id = 6, white = "Nelson", black = "Ana", result = "1-0", userColor = "black", botId = "nelson", moveCount = 20, createdAt = "2026-11-20T10:00:00Z"),
        ),
        bots = listOf(Bot("nelson", "Nelson", 1300, "🧑", category = "intermediate"), Bot("martin", "Martin", 250, "🧔", category = "beginner")),
        courses = listOf(Course("basics", "Basics", "📗", lessons = listOf(LessonRef("l1", "How pieces move"), LessonRef("l2", "Check")))),
    )

    private fun show(data: HomeData?) = compose.setContent {
        GrandMentorTheme {
            CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) { HomeContent(data, showDaily = false) }
        }
    }

    @Test fun dashboardShowsProfileGamesBotsAndRating() {
        show(sample)
        compose.onNodeWithText("Ana", substring = true).assertExists()
        compose.onNodeWithText("You vs Martin").performScrollTo().assertExists()
        compose.onNodeWithText("You vs Nelson").assertExists()
        compose.onNodeWithText("Italian Game · 21 moves").assertExists()
        compose.onNodeWithContentDescription("Play Martin, rated 250").performScrollTo().assertExists()
        compose.onNodeWithText("Review last game").performScrollTo().assertExists()
        compose.onNodeWithText("How pieces move").assertExists()
        compose.onNodeWithText("Train tactics").performScrollTo().assertExists()
        compose.onNodeWithText("Today’s puzzle isn’t available right now.").performScrollTo().assertExists()
    }

    @Test fun openingAGameGoesToItsReview() {
        show(sample)
        compose.onNodeWithText("You vs Nelson").performScrollTo().performClick()
        assertEquals("/review/6", nav.current.path)
    }

    @Test fun botTileOpensPlay() {
        show(sample)
        // performScrollTo only scrolls the closest scroll parent (the bots row): bring the row on screen first.
        compose.onNodeWithText("Recent games").performScrollTo()
        compose.onNodeWithContentDescription("Play Nelson, rated 1300").performClick()
        assertEquals("/play/nelson", nav.current.path)
    }

    @Test fun emptyAndUnavailableStates() {
        show(HomeData(gamesOk = true))
        compose.onNodeWithText("No games yet").performScrollTo().assertExists()
        compose.onNodeWithText("Choose an opponent →").performScrollTo().assertExists()
        compose.onNodeWithText("Solve puzzles to get a rating.").performScrollTo().assertExists()
    }

    @Test fun offlineHeroAndUnavailableGames() {
        show(HomeData(gamesOk = false, offline = true))
        compose.onNodeWithText("We can’t reach the GrandMentor server", substring = true).assertExists()
        compose.onNodeWithText("Games unavailable").performScrollTo().assertExists()
    }

    @Test fun anotherTipShowsTheNextOne() {
        show(sample)
        val first = TIP_IDS[dayOfYear() % TIP_IDS.size]
        val next = TIP_IDS[(dayOfYear() + 1) % TIP_IDS.size]
        val i18n = appEnglish()
        compose.onNodeWithText(i18n.t("home.tips.$first.title")).performScrollTo().assertExists()
        compose.onNode(hasClickAction() and (hasText("Another") or hasContentDescriptionNextTip())).performScrollTo().performClick()
        compose.onNodeWithText(i18n.t("home.tips.$next.title")).assertExists()
    }

    private fun hasContentDescriptionNextTip() = androidx.compose.ui.test.hasContentDescription("Next tip")
}
