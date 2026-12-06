package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.BoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class AnalysisUiTest {
    @get:Rule val compose = createComposeRule()

    // Keys without a string show raw, which keeps the assertions readable.
    private val i18n = I18n(
        Language.En,
        Catalog.parse("""{"editor.clear":"Clear board","editor.blackToMove":"Black to move","editor.whiteToMove":"White to move"}"""),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme {
            CompositionLocalProvider(LocalI18n provides i18n, LocalBoardPrefs provides BoardPrefs(notation = "figurine")) { content() }
        }
    }

    @Composable
    private fun Scrolling(content: @Composable () -> Unit) {
        androidx.compose.foundation.layout.Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { content() }
    }

    @Test fun panelTabsSwitch() {
        show {
            var tab by androidx.compose.runtime.remember { mutableStateOf("analysis") }
            Panel {
                PanelTabs(listOf(Triple("analysis", "analysis", "Analysis"), Triple("mentor", "mentor", "Mentor")), tab, { tab = it })
                Text("showing $tab")
            }
        }
        compose.onNodeWithText("showing analysis").assertIsDisplayed()
        compose.onNodeWithText("Mentor").performClick()
        compose.onNodeWithText("showing mentor").assertIsDisplayed()
    }

    @Test fun moveTreeSelectsMovesAndMarksTheCurrentOne() {
        val t = MoveTree()
        val (e4, _) = t.add(t.root, "e4", "e2e4", "a")!!
        val (nf6, _) = t.add(e4, "Nf6", "g8f6", "b")!!
        t.add(e4, "c5", "c7c5", "c")
        var picked = -1
        show { MoveTreeView(treeBlocks(t), nf6.id, LocalBoardPrefs.current.notation, onSelect = { picked = it }, modifier = Modifier.width(320.dp)) }
        compose.onNodeWithText("1.").assertIsDisplayed()
        compose.onNodeWithText("♘f6").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nf6").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("e4").performClick()
        assertEquals(e4.id, picked)
        compose.onNodeWithText("1…").assertIsDisplayed()
    }

    @Test fun emptyStateWithAction() {
        var clicked = false
        show {
            EmptyState("No games yet", text = "Play a game first", icon = "library") {
                androidx.compose.material3.TextButton({ clicked = true }) { Text("Play") }
            }
        }
        compose.onNodeWithText("No games yet").assertIsDisplayed()
        compose.onNodeWithText("Play a game first").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()
        assertTrue(clicked)
    }

    @Test fun editorControlsEditThePosition() {
        var pos by mutableStateOf(parseEditorFen(START_FEN)!!)
        val announced = ArrayList<String>()
        show { Scrolling { Controls(pos, emptyList(), null, onPos = { pos = it }, onFlip = {}, onAnnounce = { announced += it }) } }
        compose.onNodeWithText("editor.validWhite").performScrollTo().assertIsDisplayed()
        // Castling: all four rights are on in the start position.
        compose.onNodeWithText("editor.castle.wK").performScrollTo().performClick()
        assertEquals("Qkq", pos.castlingStr())
        compose.onNodeWithText("Black to move").performScrollTo().performClick()
        assertEquals('b', pos.turn)
        compose.onNodeWithText("Clear board").performScrollTo().performClick()
        assertTrue(pos.arr.all { it == null })
        assertEquals(listOf("editor.announce.cleared"), announced)
        // With no rooks on the board the castling toggles are disabled.
        compose.onNodeWithText("editor.castle.bQ").performScrollTo().assertIsNotEnabled()
    }

    @Test fun editorShowsErrors() {
        show { Scrolling { Controls(EditorPos.empty(), listOf("No white king", "No black king"), null, onPos = {}, onFlip = {}, onAnnounce = {}) } }
        compose.onNodeWithText("editor.invalidTitle").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No white king").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("editor.castle.wK").performScrollTo().assertIsNotEnabled()
    }
}
