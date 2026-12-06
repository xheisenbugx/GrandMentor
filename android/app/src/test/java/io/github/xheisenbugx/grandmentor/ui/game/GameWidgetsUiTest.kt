package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.BoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class GameWidgetsUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"ui.movelist.empty":"No moves yet","ui.cls.blunder.label":"Blunder","ui.evalgraph.label":"Evaluation graph",
               "ui.evalgraph.start":"Start","ui.clock.white":"White clock","ui.clock.black":"Black clock"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private fun show(prefs: BoardPrefs = BoardPrefs(), content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n, LocalBoardPrefs provides prefs) { content() } }
    }

    @Test fun moveListSelectsAndMarksCurrent() {
        var picked = -1
        show {
            MoveList(
                listOf(ListedMove("e4"), ListedMove("e5"), ListedMove("Qh5", "blunder")),
                current = 2,
                onSelect = { picked = it },
                modifier = Modifier.height(300.dp).width(320.dp),
            )
        }
        compose.onNodeWithText("1.").assertIsDisplayed()
        compose.onNodeWithContentDescription("e5").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("Qh5, Blunder").performClick()
        assertEquals(3, picked)
    }

    @Test fun moveListFigurinesAndEmptyText() {
        show(BoardPrefs(notation = "figurine")) {
            MoveList(listOf(ListedMove("Nf3")), current = 1, onSelect = null, strip = true)
        }
        compose.onNodeWithText("♘f3").assertIsDisplayed()
    }

    @Test fun emptyMoveList() {
        show { MoveList(emptyList(), current = 0, onSelect = null) }
        compose.onNodeWithText("No moves yet").assertIsDisplayed()
    }

    @Test fun clockFaceShowsTime() {
        val clock = ClockState(300_000, now = { 0L })
        show { ClockFace(clock, Side.Black) }
        compose.onNodeWithContentDescription("Black clock, 5:00").assertIsDisplayed()
    }

    @Test fun evalGraphReportsCurrentPly() {
        show {
            EvalGraph(
                listOf(Score(cp = 20), Score(cp = 30), Score(cp = -400)),
                current = 2,
                onSelect = {},
                classifications = listOf(null, "blunder"),
                labels = listOf("e4", "f6"),
                modifier = Modifier.width(300.dp),
            )
        }
        compose.onNodeWithContentDescription("Evaluation graph")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1… f6, -4.0, Blunder"))
    }
}
