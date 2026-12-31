package io.github.xheisenbugx.grandmentor.ui.play

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class LocalUiTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val i18n = testI18n
    private val rules = FakeRules()

    @After fun tearDown() = scope.cancel()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n) { content() } }
    }

    private fun idleMain(ms: Long = 1000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        compose.waitForIdle()
    }

    private fun game(cfg: LocalConfig = LocalConfig("Ann", "Bob", START_FEN, "none", LocalOpts())): LocalGameState {
        val env = GameEnv(
            api = FakeApi(mapOf("POST /api/games" to (200 to """{"id":3}"""))),
            local = tempStore(),
            scope = scope,
            i18n = { i18n },
            rules = rules,
            profile = { Profile("Ann") },
            now = { 0L },
        )
        return LocalGameState(cfg, env)
    }

    @Test fun setupValidatesTheCustomPositionAndStarts() {
        val store = tempStore()
        var started: LocalConfig? = null
        show { LocalSetup(Profile("Ann"), null, rules, store, showLegal = true) { started = it } }
        // The profile name fills White the first time.
        compose.onNodeWithText("Ann").assertIsDisplayed()
        compose.onNodeWithContentDescription(i18n.t("local.setup.blackName")).performTextInput("Bob")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(i18n.t("local.setup.custom")))
        compose.onNodeWithText(i18n.t("local.setup.custom")).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(i18n.t("local.setup.fenHelp")))
        compose.onNodeWithText(i18n.t("local.setup.fenHelp")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.setup.start")).assertIsNotEnabled()
        compose.onNodeWithContentDescription(i18n.t("local.setup.fenLabel")).performTextInput("bad position")
        compose.onNodeWithText(i18n.t("local.setup.fenInvalid")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.setup.standard")).performClick()
        compose.onNodeWithText(i18n.t("local.setup.start")).assertIsEnabled().performClick()
        assertEquals("Ann", started!!.white)
        assertEquals("Bob", started!!.black)
        assertEquals(START_FEN, started!!.startFen)
        val prefs = loadLocalPrefs(store, touch = false, showLegal = false)
        assertEquals("Bob", prefs.black)
        assertEquals(true, prefs.opts.autoFlip)
    }

    @Test fun invalidLinkFenWarnsAndKeepsTheBox() {
        var started: LocalConfig? = null
        show { LocalSetup(null, "8/8/8/8/8/8/8/K6k b - - 0 1", rules, tempStore(), showLegal = true) { started = it } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(i18n.t("local.setup.fenOkBlack")))
        compose.onNodeWithText(i18n.t("local.setup.fenOkBlack")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.setup.start")).performClick()
        assertEquals("8/8/8/8/8/8/8/K6k b - - 0 1", started!!.startFen)
    }

    @Test fun shortPhoneKeepsFullWidthWithEvaluationAndHistory() {
        val state = game()
        show {
            Box(Modifier.size(360.dp, 568.dp)) {
                LocalGameScreen(state, onNewGame = {}, onRematch = {})
            }
        }
        compose.onNodeWithContentDescription("e2, white pawn").assertWidthIsEqualTo(45.dp)
        compose.onNodeWithContentDescription(i18n.t("local.actions.evalAria")).assertIsDisplayed().performClick()
        compose.runOnIdle { state.onMove(FakeRules.info("e2e4")) }
        compose.onNodeWithContentDescription(i18n.t("ui.evalbar.label")).assertWidthIsEqualTo(360.dp)
        compose.onNodeWithContentDescription("e2, white pawn").assertWidthIsEqualTo(45.dp)
        compose.onNodeWithContentDescription("h1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription(i18n.t("local.actions.flip")).assertIsDisplayed()
        compose.onNodeWithContentDescription(i18n.t("local.nav.prev")).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(0, state.currentPly)
        compose.onNodeWithContentDescription(i18n.t("local.nav.last")).performScrollTo().performClick()
        assertEquals(1, state.currentPly)
    }

    @Test fun takebackAsksTheOpponent() {
        val state = game()
        show { LocalGameScreen(state, onNewGame = {}, onRematch = {}) }
        compose.onNodeWithContentDescription(i18n.t("local.actions.takebackAria")).assertIsNotEnabled()
        compose.runOnIdle { state.onMove(FakeRules.info("e2e4")) }
        compose.onNodeWithText(i18n.t("local.turn.toMove.black")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.turn.pass", "name" to "Bob")).assertIsDisplayed()
        compose.onNodeWithContentDescription(i18n.t("local.actions.takebackAria")).performClick()
        compose.onNodeWithText(i18n.t("local.takeback.title", "name" to "Bob")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.takeback.allow")).performClick()
        assertEquals(0, state.plies)
        assertNull(state.ask)
        compose.onNodeWithText(i18n.t("local.game.noMoves")).assertIsDisplayed()
    }

    @Test fun resignPicksTheSideAndShowsTheResult() {
        val state = game()
        var rematch: LocalConfig? = null
        show { LocalGameScreen(state, onNewGame = {}, onRematch = { rematch = it }) }
        compose.runOnIdle {
            state.onMove(FakeRules.info("e2e4"))
            state.onMove(FakeRules.info("e7e5"))
        }
        compose.onNodeWithContentDescription(i18n.t("nav.more")).performClick()
        compose.onNodeWithContentDescription(i18n.t("local.actions.resign")).performClick()
        compose.onNodeWithText(i18n.t("local.resign.title")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.resign.side", "name" to "Bob")).performClick()
        assertEquals("1-0", state.result)
        idleMain()
        compose.onNodeWithText(i18n.t("local.gameOver.title")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("local.gameOver.tip")).assertIsDisplayed()
        // The modal's rematch swaps the players.
        compose.onNode(hasText(i18n.t("local.after.rematch")) and hasAnyAncestor(isDialog())).performClick()
        assertEquals("Bob", rematch!!.white)
        assertEquals("Ann", rematch!!.black)
    }
}
