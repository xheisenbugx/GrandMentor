package io.github.xheisenbugx.grandmentor.ui.openings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class OpeningsUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = testI18n()
    private val e4Fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
    private val rules = ScriptRules(START_FEN, mapOf("" to START_FEN, "e2e4" to e4Fen), mapOf("" to listOf(mv("e2e4", "e4"))))

    private val italian = """{"id":"italian","eco":"C50","name":"Italian Game","family":"Italian","moves":"1. e4","side":"white","popularity":9,
        "level":"beginner","description":"Develop fast.","ideas":["Control the centre"],"traps":[],"uci":["e2e4"],"fen":"$e4Fen"}"""
    private val sicilian = """{"id":"sicilian","eco":"B20","name":"Sicilian Defense","family":"Sicilian","moves":"1. e4 c5","side":"black","popularity":10,
        "level":"beginner","description":"","ideas":[],"traps":[],"uci":[],"fen":"$START_FEN"}"""

    private val api = FakeApi()
        .on("GET", "/api/openings/lookup", """{"opening":null,"continuations":[]}""")
        .on("GET", "/api/openings/italian", italian)
        .on("GET", "/api/openings/nope", """{"error":"not found"}""", status = 404)
        .on("GET", "/api/openings", "[$italian,$sicilian]")
    private val nav = Navigator()

    @Before fun reset() = OpeningBook.reset()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme(dark = false) {
            CompositionLocalProvider(
                LocalI18n provides i18n,
                LocalNavigator provides nav,
                LocalLearnDeps provides LearnDeps(api, rules, memStore(), now = { 1_000_000L }),
            ) { content() }
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    @Test fun libraryListsSearchesAndOpens() {
        show { OpeningsScreen(Match("openings", "openings", "x", emptyMap())) }
        // The grid is lazy and the phone-size test window is short: scroll to what we check.
        compose.waitUntilAtLeastOneExists(hasSetTextAction(), 5_000)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(i18n.t("openings.count", "count" to 2)))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Italian Game"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput("sicil")
        compose.waitUntilDoesNotExist(hasText("Italian Game"), 5_000)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(i18n.t("openings.count", "count" to 1)))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Sicilian Defense"))
        compose.onNodeWithText("Sicilian Defense").performClick()
        assertEquals("/openings/sicilian", nav.current.path)
    }

    @Test fun detailPracticeLinkUsesThePlayQueryFormat() {
        show { OpeningsScreen(Match("openings", "openings", "x", mapOf("id" to "italian"))) }
        waitFor(i18n.t("practice.cta.practice"))
        compose.onNodeWithText(i18n.t("practice.cta.practice")).performScrollTo().performClick()
        assertEquals("/play", nav.current.path)
        assertEquals(mapOf("opening" to "italian", "color" to "w"), nav.current.query)
        assertEquals("GET", api.calls.first { it.path == "/api/openings/italian" }.method)
    }

    @Test fun detailTabsSwitchModes() {
        show { OpeningsScreen(Match("openings", "openings", "x", mapOf("id" to "italian"))) }
        waitFor(i18n.t("openings.tabs.explore"))
        compose.onNodeWithText(i18n.t("openings.tabs.explore")).performScrollTo().performClick()
        waitFor(i18n.t("openings.explore.bookMoves").uppercase())
    }

    @Test fun unknownOpeningShowsNotFound() {
        show { OpeningsScreen(Match("openings", "openings", "x", mapOf("id" to "nope"))) }
        waitFor(i18n.t("openings.notFound.title"))
        compose.onNodeWithText(i18n.t("openings.allOpenings")).performClick()
        assertEquals("/openings", nav.current.path)
    }
}
