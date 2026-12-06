package io.github.xheisenbugx.grandmentor.ui.board

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Premove
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class BoardUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"a11y.square.piece":"{square}, {piece}","a11y.square.empty":"{square}, empty","a11y.square.selected":"selected",
               "a11y.square.canMove":"legal move","a11y.square.canCapture":"capture","a11y.coloredPieces.wP":"white pawn",
               "a11y.coloredPieces.wN":"white knight","a11y.coloredPieces.bP":"black pawn","a11y.coloredPieces.wQ":"white queen",
               "a11y.coloredPieces.bK":"black king","a11y.coloredPieces.wK":"white king","a11y.square.premove":"premove"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private val e4 = MoveInfo("e2e4", "e4", "e2", "e4", flags = "b")
    private val e3 = MoveInfo("e2e3", "e3", "e2", "e3")

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n) { content() } }
    }

    @Test fun tapPieceThenTargetPlaysTheMove() {
        var played: MoveInfo? = null
        show { ChessBoard(START_FEN, Modifier.size(320.dp), legalMoves = listOf(e3, e4), onMove = { played = it }) }
        compose.onNodeWithContentDescription("e2, white pawn").performClick()
        compose.onNodeWithContentDescription("e2, white pawn").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("e4, empty").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "legal move"))
        compose.onNodeWithContentDescription("e4, empty").performClick()
        assertEquals(e4, played)
    }

    @Test fun viewOnlyBoardIgnoresTaps() {
        var played: MoveInfo? = null
        show { ChessBoard(START_FEN, Modifier.size(320.dp), onMove = { played = it }) }
        compose.onNodeWithContentDescription("e2, white pawn").performClick()
        compose.onNodeWithContentDescription("e4, empty").performClick()
        assertEquals(null, played)
    }

    @Test fun promotionOpensThePickerUnlessAutoQueen() {
        val fen = "7k/4P3/8/8/8/8/8/K7 w - - 0 1"
        val opts = listOf('q', 'r', 'b', 'n').map { MoveInfo("e7e8$it", "e8=${it.uppercaseChar()}", "e7", "e8", promotion = it, flags = "p") }
        var played: MoveInfo? = null
        show { ChessBoard(fen, Modifier.size(320.dp), legalMoves = opts, onMove = { played = it }) }
        compose.onNodeWithContentDescription("e7, white pawn").performClick()
        compose.onNodeWithContentDescription("e8, empty").performClick()
        assertEquals(null, played) // waiting for the picker (no piece art in tests: picker not shown)
    }

    @Test fun autoQueenPromotesDirectly() {
        val fen = "7k/4P3/8/8/8/8/8/K7 w - - 0 1"
        val opts = listOf('q', 'r', 'b', 'n').map { MoveInfo("e7e8$it", "e8=${it.uppercaseChar()}", "e7", "e8", promotion = it, flags = "p") }
        var played: MoveInfo? = null
        show { ChessBoard(fen, Modifier.size(320.dp), legalMoves = opts, onMove = { played = it }, prefs = BoardPrefs(autoQueen = true)) }
        compose.onNodeWithContentDescription("e7, white pawn").performClick()
        compose.onNodeWithContentDescription("e8, empty").performClick()
        assertEquals('q', played?.promotion)
    }

    @Test fun premovesWhileTheOpponentThinks() {
        val afterE4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        var pm: Premove? = null
        show {
            var current by androidx.compose.runtime.remember { mutableStateOf<Premove?>(null) }
            ChessBoard(afterE4, Modifier.size(320.dp), premoveSide = Side.White, premove = current, onPremove = { current = it; pm = it })
        }
        compose.onNodeWithContentDescription("g1, white knight").performClick()
        compose.onNodeWithContentDescription("f3, empty").performClick()
        assertEquals(Premove("g1", "f3"), pm)
    }
}
