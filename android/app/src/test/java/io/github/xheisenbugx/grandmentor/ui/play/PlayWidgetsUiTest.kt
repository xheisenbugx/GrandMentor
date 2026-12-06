package io.github.xheisenbugx.grandmentor.ui.play

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
// Native graphics: real text measurement, so widths and ellipsis behave as on a device.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayWidgetsUiTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val i18n = testI18n

    @After fun tearDown() = scope.cancel()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n) { content() } }
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    @Test fun badgeThatDoesNotFitWrapsWholeInsteadOfShrinking() {
        // The phone game-over rating row: the badge used to be squeezed to "..".
        show {
            Box(Modifier.width(300.dp)) {
                WrapRow(hGap = 8.dp, center = true) {
                    Text("Your estimated rating:")
                    Text("~723")
                    Text("first estimate")
                    GmBadge("provisional")
                }
            }
        }
        val badge = compose.onNodeWithText("provisional").assertIsDisplayed()
        val text = badge.layout()
        val first = compose.onNodeWithText("Your estimated rating:").getUnclippedBoundsInRoot()
        val b = badge.getUnclippedBoundsInRoot()
        val info = "badge=$b first=$first width=${text.size.width} line=${text.getLineRight(0)}"
        assertFalse(info, text.isLineEllipsized(0))
        assertTrue(info, text.getLineRight(0) <= text.size.width)
        assertTrue(info, b.top >= first.bottom)
    }

    @Test fun narrowResumeCardPutsTheButtonsUnderTheTitle() {
        val title = "Ann vs a very long opponent name"
        show {
            Box(Modifier.width(320.dp)) {
                ResumeShell({}, title, "12 moves played", "Resume", {}, "Discard", {})
            }
        }
        val t = compose.onNodeWithText(title).getUnclippedBoundsInRoot()
        val b = compose.onNodeWithText("Resume").getUnclippedBoundsInRoot()
        assertTrue(b.top >= t.bottom)
        compose.onNodeWithContentDescription("Discard").assertIsDisplayed()
    }

    @Test fun wideResumeCardKeepsOneRow() {
        show {
            Box(Modifier.width(520.dp)) {
                ResumeShell({}, "Ann vs Bob", "12 moves played", "Resume", {}, "Discard", {})
            }
        }
        val t = compose.onNodeWithText("Ann vs Bob").getUnclippedBoundsInRoot()
        val b = compose.onNodeWithText("Resume").getUnclippedBoundsInRoot()
        assertTrue(b.left >= t.right)
        assertTrue(b.top < t.bottom)
    }

    @Test fun confettiFillsTheDialogBehindItsContent() {
        val env = GameEnv(
            api = FakeApi(mapOf("POST /api/games" to (200 to """{"id":3}"""))),
            local = tempStore(),
            scope = scope,
            i18n = { i18n },
            rules = FakeRules(),
            profile = { Profile("Ann") },
            now = { 0L },
        )
        val state = LocalGameState(LocalConfig("Ann", "Bob", START_FEN, "none", LocalOpts()), env)
        show { LocalGameScreen(state, onNewGame = {}, onRematch = {}) }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { for (m in listOf("e2e4", "e7e5", "d1h5", "b8c6", "h5f7")) state.onMove(FakeRules.info(m)) }
        // The modal opens after a short pause (Robolectric main looper); the confetti clock stays paused meanwhile.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText(i18n.t("local.gameOver.title")).assertIsDisplayed()
        val confetti = compose.onNodeWithTag(CONFETTI_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val headline = compose.onNode(hasText(i18n.t("local.result.wins", "name" to "Ann")) and hasAnyAncestor(isDialog())).getUnclippedBoundsInRoot()
        // It spans the whole dialog card (not a strip drawn over the body), and the text lies inside it.
        assertTrue((confetti.bottom - confetti.top) > (headline.bottom - headline.top) * 4)
        assertTrue(headline.top >= confetti.top && headline.bottom <= confetti.bottom)
    }

    @Test fun gameOverRatingRowShowsTheWholeProvisionalBadge() {
        val bot = martin
        val env = GameEnv(
            api = FakeApi(mapOf("GET /api/openings/lookup" to (200 to "null"))),
            local = tempStore(),
            scope = scope,
            i18n = { i18n },
            rules = FakeRules(),
            profile = { Profile("Player") },
            now = { 0L },
        )
        val state = PlayGameState(PlayConfig(bot, 'w', "white", HelpOpts(), Extras(), "none", START_FEN, null), env)
        show { PlayGameScreen(state, Profile("Player"), onNewBot = {}, onRematch = {}) }
        compose.runOnIdle {
            state.resign()
            state.ratingUpdate = AdaptiveResult(counted = true, rating = 723, games = 1, provisional = true)
            state.showGameOver = true
        }
        val label = i18n.t("play.estimate.provisional")
        val badge = compose.onNode(hasText(label) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        val text = badge.layout()
        assertFalse(text.isLineEllipsized(0))
        assertTrue(text.getLineRight(0) <= text.size.width)
        compose.onNode(hasText(i18n.t("play.estimate.first")) and hasAnyAncestor(isDialog())).assertIsDisplayed()
    }
}
