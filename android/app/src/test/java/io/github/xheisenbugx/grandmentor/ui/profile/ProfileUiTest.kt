package io.github.xheisenbugx.grandmentor.ui.profile

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.home.GameSummary
import io.github.xheisenbugx.grandmentor.ui.home.Profile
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
class ProfileUiTest {
    @get:Rule val compose = createComposeRule()

    private val nav = Navigator()

    private val data = ProfileData(
        profile = Profile(name = "Ana", avatar = "🦊", puzzleRating = 1512.0, puzzlesSolved = 30, puzzlesFailed = 10, rushBest = 14, streakDays = 4),
        stats = Stats(
            gamesPlayed = 5, gamesWon = 3, gamesLost = 1, gamesDrawn = 1,
            perBot = listOf(BotRecord("martin", 3, 2, 1, 0)),
            ratingHistory = listOf(RatingPoint("2026-11-01T00:00:00Z", 1480.0), RatingPoint("2026-11-05T00:00:00Z", 1512.0)),
        ),
        bots = listOf(Bot("martin", "Martin", 250, "🧔")),
        games = listOf(
            GameSummary(id = 1, result = "1-0", userColor = "white", accuracyWhite = 82.0, createdAt = "2026-11-01T00:00:00Z"),
            GameSummary(id = 2, result = "0-1", userColor = "black", accuracyBlack = 91.0, createdAt = "2026-11-03T00:00:00Z"),
        ),
    )

    @Test fun loadedProfileShowsStatsChartsTableAndAchievements() {
        compose.setContent {
            GrandMentorTheme {
                CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) {
                    ProfileContent(ProfileState.Loaded(data), showWeaknesses = false)
                }
            }
        }
        compose.onNodeWithText("Ana").assertExists()
        compose.onNodeWithContentDescription("Games played, 5").assertExists()
        compose.onNodeWithText("Results").performScrollTo().assertExists()
        compose.onAllNodesWithText("Puzzle rating", useUnmergedTree = true).onFirst().assertExists()
        compose.onNodeWithText("Accuracy trend").performScrollTo().assertExists()
        compose.onNodeWithText("Martin").performScrollTo().assertExists()
        compose.onNode(hasText("Rematch") and hasClickAction()).performScrollTo().performClick()
        assertEquals("/play/martin", nav.current.path)
        compose.onNodeWithText("Achievements").performScrollTo().assertExists()
        compose.onNodeWithText("${achievements(profileCtx(data)).count { it.earned }} / 27 unlocked").assertExists()
    }

    @Test fun editingSavesNameAndAvatar() {
        var saved: Pair<String, String>? = null
        compose.setContent {
            var state by remember { mutableStateOf<ProfileState>(ProfileState.Loaded(data)) }
            GrandMentorTheme {
                CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) {
                    ProfileContent(state, showWeaknesses = false, onSave = { name, avatar, done ->
                        saved = name to avatar
                        state = ProfileState.Loaded(data.copy(profile = data.profile.copy(name = name, avatar = avatar)))
                        done(true)
                    })
                }
            }
        }
        compose.onNode(hasText("Edit profile") and hasClickAction()).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("  Bea  ")
        compose.onNode(hasContentDescription("🦁") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Save") and hasClickAction()).performScrollTo().performClick()
        assertEquals("Bea" to "🦁", saved)
        compose.onNodeWithText("Bea").assertExists()
        compose.onNode(hasText("Edit profile") and hasClickAction()).assertExists()
    }

    @Test fun errorStateRetries() {
        var retried = 0
        compose.setContent {
            GrandMentorTheme {
                CompositionLocalProvider(LocalI18n provides appEnglish(), LocalNavigator provides nav) {
                    ProfileContent(ProfileState.Failed(null), onRetry = { retried++ })
                }
            }
        }
        compose.onNodeWithText("We couldn’t load your profile").assertExists()
        compose.onNode(hasText("Try again") and hasClickAction()).performClick()
        assertEquals(1, retried)
    }
}
