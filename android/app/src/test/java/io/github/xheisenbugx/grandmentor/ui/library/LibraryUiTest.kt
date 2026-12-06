package io.github.xheisenbugx.grandmentor.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.analysis.GameSummary
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class LibraryUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"library.gameTitle.you":"You vs {opponent}","library.row.review":"Review","library.row.analyze":"Analyze",
               "library.row.favorite":"Add to favorites","library.row.unfavorite":"Remove from favorites","library.row.delete":"Delete",
               "library.row.notes":"Notes and tags","library.row.download":"Download PGN","library.accuracy.yours":"Your accuracy",
               "library.outcomeShort.win":"W","library.outcome.win":"Won"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private val game = GameSummary(
        id = 7, white = "Me", black = "Pawnny", result = "1-0", userColor = "white", botId = "pawnny",
        openingName = "Sicilian Defense", tags = listOf("vs-bot"), notes = "Good game", moveCount = 41, accuracyWhite = 91.25f,
    )
    private val bots = mapOf("pawnny" to Bot(id = "pawnny", name = "Pawnny", elo = 250, avatar = "🐣"))

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n) { content() } }
    }

    @Test fun rowShowsTheGameAndRoutesActions() {
        val calls = ArrayList<String>()
        show {
            GameRow(
                game, bots, narrow = true, medium = true, locale = Locale.US,
                onOpen = { calls += "open" }, onAnalyze = { calls += "analyze" }, onFav = { calls += "fav" },
                onDownload = { calls += "download" }, onEdit = { calls += "edit" }, onDelete = { calls += "delete" },
            )
        }
        compose.onNodeWithText("You vs Pawnny").assertIsDisplayed()
        compose.onNodeWithText("(250)").assertIsDisplayed()
        compose.onNodeWithText("#vs-bot").assertIsDisplayed()
        compose.onNodeWithText("Good game").assertIsDisplayed()
        compose.onNodeWithContentDescription("Your accuracy: 91.3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Won").assertIsDisplayed()
        compose.onNodeWithText("Review").performClick()
        compose.onNodeWithContentDescription("Analyze").performClick()
        compose.onNodeWithContentDescription("Add to favorites").performClick()
        compose.onNodeWithContentDescription("Download PGN").performClick()
        compose.onNodeWithContentDescription("Notes and tags").performClick()
        compose.onNodeWithContentDescription("Delete").performClick()
        assertEquals(listOf("open", "analyze", "fav", "download", "edit", "delete"), calls)
    }

    @Test fun favoriteRowOffersRemoval() {
        show {
            GameRow(game.copy(favorite = true, accuracyWhite = null), bots, narrow = true, medium = true, locale = Locale.US, {}, {}, {}, {}, {}, {})
        }
        compose.onNodeWithContentDescription("Remove from favorites").assertIsDisplayed()
        compose.onNodeWithContentDescription("library.accuracy.notReviewed").assertIsDisplayed()
    }
}
