package io.github.xheisenbugx.grandmentor.ui.play

import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class PlayUiTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val i18n = testI18n
    private val anna = Bot(id = "anna", name = "Anna", elo = 900, avatar = "🦊", greeting = "Shall we?", category = "intermediate")

    @After fun tearDown() = scope.cancel()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n) { content() } }
    }

    private fun idleMain(ms: Long = 1000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        compose.waitForIdle()
    }

    private fun env(store: LocalStore, api: FakeApi = FakeApi(mapOf("GET /api/openings/lookup" to (200 to "null"))), rec: Recorder = Recorder()) = GameEnv(
        api = api,
        local = store,
        scope = scope,
        i18n = { i18n },
        rules = FakeRules(),
        toast = { t, k -> rec.toasts += t to k },
        sound = { rec.sounds += it },
        navigate = { rec.navigated += it },
        profile = { Profile("Ann") },
        now = { 0L },
    )

    @Test fun setupPicksABotAndStartsTheGame() {
        val store = tempStore()
        val ctx = PlayCtx().apply { bots = listOf(martin, anna) }
        var started: PlayConfig? = null
        show { PlaySetup(ctx, null, store, showEvalBar = true) { started = it } }
        // Martin (the weakest unbeaten bot) is recommended and preselected.
        compose.onNodeWithText(i18n.t("play.setup.playBot", "name" to "Martin")).assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Anna (900)"))
        compose.onNodeWithContentDescription("Anna (900)").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(i18n.t("play.color.black")))
        compose.onNodeWithText(i18n.t("play.color.black")).performClick()
        compose.onNodeWithText(i18n.t("play.setup.playBot", "name" to "Anna")).performClick()
        val cfg = started!!
        assertEquals("anna", cfg.bot.id)
        assertEquals('b', cfg.userColor)
        assertEquals("black", cfg.colorChoice)
        val prefs = loadPlayPrefs(store, true)
        assertEquals("anna", prefs.botId)
        assertEquals("black", prefs.color)
    }

    @Test fun preselectedBotFromTheRoute() {
        val ctx = PlayCtx().apply { bots = listOf(martin, anna) }
        show { PlaySetup(ctx, "anna", tempStore(), showEvalBar = true) {} }
        compose.onNodeWithText(i18n.t("play.setup.playBot", "name" to "Anna")).assertIsDisplayed()
    }

    @Test fun unfinishedGameCanBeResumed() {
        val store = tempStore()
        store.write(PLAY_SAVE_KEY, SavedPlayGame.serializer(), SavedPlayGame(v = 1, bot = anna, userColor = "b", moves = listOf("e2e4", "e7e5", "g1f3")))
        val ctx = PlayCtx().apply { bots = listOf(martin, anna) }
        var started: PlayConfig? = null
        show { PlaySetup(ctx, null, store, showEvalBar = true) { started = it } }
        compose.onNodeWithText(i18n.t("play.resume.title", "name" to "Anna")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("play.resume.resume")).performClick()
        assertNotNull(started!!.resume)
        assertEquals('b', started!!.userColor)
    }

    @Test fun gameScreenFlipsResignsAndOffersTheNextSteps() {
        val store = tempStore()
        val state = PlayGameState(PlayConfig(anna, 'w', "white", HelpOpts(), Extras(), "5+0", START_FEN, null), env(store))
        var newBot: String? = null
        show { PlayGameScreen(state, Profile("Ann"), onNewBot = { newBot = it }, onRematch = {}) }
        compose.onNodeWithText("Anna").assertIsDisplayed()
        compose.onNodeWithText("Ann").assertIsDisplayed()
        compose.onNodeWithText(i18n.t("play.status.yourMoveWhite")).assertIsDisplayed()
        compose.onNodeWithContentDescription(i18n.t("play.actions.hintAria")).assertIsEnabled()
        compose.onNodeWithContentDescription(i18n.t("play.actions.drawAria")).assertIsNotEnabled()
        compose.onNodeWithContentDescription(i18n.t("play.actions.flip")).performClick()
        assertEquals(Side.Black, state.orientation)
        compose.onNodeWithContentDescription(i18n.t("play.actions.resign")).performClick()
        compose.onNode(hasText(i18n.t("play.resign.confirm")) and hasAnyAncestor(isDialog())).performClick()
        assertEquals("0-1", state.result)
        idleMain()
        compose.onNodeWithText(i18n.t("play.gameOver.title")).assertIsDisplayed()
        compose.onNodeWithText(i18n.t("play.gameOver.tooShort")).assertIsDisplayed()
        compose.onNode(hasText(i18n.t("play.after.newBot")) and hasAnyAncestor(isDialog())).performClick()
        assertEquals("anna", newBot)
    }

    @Test fun coachUnavailableIsShownQuietly() {
        val api = FakeApi(mapOf("POST /api/mentor/explain" to (503 to """{"error":"down"}"""), "POST /api/bot/move" to (500 to "{}")))
        val state = PlayGameState(PlayConfig(anna, 'w', "white", HelpOpts(coach = true), Extras(), "none", START_FEN, null), env(tempStore(), api))
        show { PlayGameScreen(state, null, onNewBot = {}, onRematch = {}) }
        compose.runOnIdle { state.onUserMove(FakeRules.info("e2e4")) }
        idleMain()
        compose.onNodeWithText(i18n.t("android.play.coachUnavailable")).assertIsDisplayed()
        assertNull(state.result)
    }
}
