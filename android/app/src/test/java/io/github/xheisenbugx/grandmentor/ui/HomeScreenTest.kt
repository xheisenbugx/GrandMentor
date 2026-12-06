package io.github.xheisenbugx.grandmentor.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.BackendState
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.home.BotList
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
// A plain Application: GrandMentorApp would load the native bridge, which is not built for the JVM.
@Config(sdk = [35], application = android.app.Application::class)
class HomeScreenTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = I18n(
        Language.Es,
        Catalog.parse("""{"play.title":"Jugar contra bots","play.loading":"Despertando a los bots…"}"""),
        Catalog.parse("""{"play.title":"Play vs Bots"}"""),
        I18n.EnglishPlurals,
    )

    private fun show(state: BackendState, bots: List<Bot>?, error: String? = null, dark: Boolean = true) {
        compose.setContent {
            GrandMentorTheme(dark = dark) {
                CompositionLocalProvider(LocalI18n provides i18n) { BotList(state, bots, error, "d12 · +0.25 · e4") }
            }
        }
    }

    @Test fun showsLocalizedTitleAndBots() {
        show(BackendState.Ready(420), listOf(Bot(id = "martin", name = "Martin", elo = 250, avatar = "🙂", description = "Aprende las reglas")))
        compose.onNodeWithText("Jugar contra bots").assertIsDisplayed()
        compose.onNodeWithText("Martin").assertIsDisplayed()
        compose.onNodeWithText("250").assertIsDisplayed()
        compose.onNodeWithTag("status").assertIsDisplayed()
        compose.onNodeWithText("420 ms · d12 · +0.25 · e4").assertIsDisplayed()
    }

    @Test fun loadingState() {
        show(BackendState.Starting, null, dark = false)
        compose.onNodeWithText("Despertando a los bots…").assertIsDisplayed()
    }

    @Test fun errorState() {
        show(BackendState.Failed("no content"), null, error = "no content")
        // Once in the status line, once as the list's error message.
        compose.onAllNodesWithText("no content").assertCountEquals(2)
    }
}
