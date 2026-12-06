package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.Replay
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorModelTest {
    private val i18n = I18n(Language.En, Catalog(emptyMap()), Catalog(emptyMap()), I18n.EnglishPlurals)
    private val legal = Rules { fen, _ -> Replay(startFen = fen, fen = fen) }

    @Test fun indexingMatchesTheWeb() {
        assertEquals(0, edIndex("a8"))
        assertEquals(63, edIndex("h1"))
        assertEquals(60, edIndex("e1"))
        assertEquals("e1", edName(60))
        val arr = edParsePlacement(START_FEN.substringBefore(' '))!!
        assertEquals("bR", arr[0])
        assertEquals("wK", arr[60])
        assertEquals(START_FEN.substringBefore(' '), edPlacementOf(arr))
        assertNull(edParsePlacement("8/8/8"))
        assertNull(edParsePlacement("9/8/8/8/8/8/8/8"))
        assertNull(edParsePlacement("7/8/8/8/8/8/8/8"))
    }

    @Test fun parsesPartialFens() {
        val p = parseEditorFen("  rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR   b  ")!!
        assertEquals('b', p.turn)
        assertEquals("-", p.castlingStr())
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b - - 0 1", p.fen())
        assertEquals(START_FEN, parseEditorFen(START_FEN)!!.fen())
        assertNull(parseEditorFen(""))
        assertNull(parseEditorFen("x".repeat(200)))
        assertNull(parseEditorFen("not a fen"))
        // Clocks are clamped, unknown castling dropped.
        val c = parseEditorFen("4k3/8/8/8/8/8/8/4K3 w XY - 999 0")!!
        assertEquals(150, c.half)
        assertEquals(1, c.full)
        assertTrue(c.castling.isEmpty())
    }

    @Test fun castlingNeedsKingAndRookAtHome() {
        val p = parseEditorFen(START_FEN)!!
        assertEquals("KQkq", p.castlingStr())
        val moved = p.put("h1", null)
        assertEquals("Qkq", moved.castlingStr())
        assertEquals("Kkq", p.toggleCastle('Q').castlingStr())
    }

    @Test fun enPassantCandidates() {
        // Black pawn just went d7-d5 next to a white pawn on e5.
        val fen = "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"
        val p = parseEditorFen(fen)!!
        assertEquals(listOf("d6"), epCandidates(p.arr.toTypedArray(), 'w'))
        assertEquals("d6", p.epStr())
        assertEquals(fen, p.fen())
        // Switching the side to move clears it; removing the capturer drops it.
        assertEquals("-", p.withTurn('b').ep)
        assertEquals("-", p.put("e5", null).ep)
        assertEquals("-", parseEditorFen("4k3/8/8/3p4/8/8/8/4K3 w - d6 0 1")!!.ep)
    }

    @Test fun kingsAreUnique() {
        val p = parseEditorFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1")!!
        val moved = p.put("a1", "wK")
        assertEquals("wK", moved.at("a1"))
        assertNull(moved.at("e1"))
        assertEquals(1, moved.arr.count { it == "wK" })
        assertEquals(64, EditorPos.empty().arr.size)
        assertEquals("8/8/8/8/8/8/8/8 b - - 0 1", EditorPos.empty('b').displayFen())
    }

    @Test fun positionErrorsExplainWhy() {
        assertTrue(positionErrors(parseEditorFen(START_FEN)!!, i18n, legal).isEmpty())
        val empty = positionErrors(EditorPos.empty(), i18n, legal)
        assertEquals(listOf("editor.errors.noKing.w", "editor.errors.noKing.b"), empty)
        val pawns = positionErrors(parseEditorFen("P3k3/8/8/8/8/8/8/4K2p w - - 0 1")!!, i18n, legal)
        assertEquals(listOf("editor.errors.pawnsBackRank"), pawns)
        val inCheck = Rules { fen, _ -> Replay(startFen = fen, fen = fen, check = fen.split(' ')[1] == "b") }
        assertEquals(listOf("editor.errors.wrongSideInCheck.b"), positionErrors(parseEditorFen(START_FEN)!!, i18n, inCheck))
        val broken = Rules { fen, _ -> Replay(startFen = fen, fen = fen, error = "invalid FEN: nope") }
        assertEquals(listOf("editor.errors.generic"), positionErrors(parseEditorFen(START_FEN)!!, i18n, broken))
    }

    @Test fun gameOverAndPieceNames() {
        assertEquals("checkmate", editorGameOver("x", Rules { f, _ -> Replay(startFen = f, checkmate = true) }))
        assertEquals("stalemate", editorGameOver("x", Rules { f, _ -> Replay(startFen = f, stalemate = true) }))
        assertNull(editorGameOver("x", legal))
        assertNull(editorGameOver("x", Rules { _, _ -> Replay(error = "bad") }))
        assertEquals("a11y.coloredPieces.wQ", coloredPiece(i18n, "wQ"))
        assertEquals("", coloredPiece(i18n, "xx"))
    }
}
