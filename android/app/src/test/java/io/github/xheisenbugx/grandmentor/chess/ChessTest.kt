package io.github.xheisenbugx.grandmentor.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessTest {
    @Test fun squares() {
        assertEquals(0, Sq.of("a1"))
        assertEquals(63, Sq.of("h8"))
        assertEquals("e4", Sq.name(Sq.of("e4")!!))
        assertNull(Sq.of("i9"))
        assertFalse(Sq.isLight(Sq.of("a1")!!))
        assertTrue(Sq.isLight(Sq.of("h1")!!))
    }

    @Test fun placementParsesEvenStudyPositions() {
        val b = parsePlacement(START_FEN)
        assertEquals(Piece(Side.White, 'k'), b[Sq.of("e1")!!])
        assertEquals("bQ", b[Sq.of("d8")!!]!!.code)
        assertNull(b[Sq.of("e4")!!])
        assertEquals(32, b.count { it != null })
        // No kings, malformed tail: still drawn.
        val s = parsePlacement("8/8/8/3Q4/8/8/8/8")
        assertEquals(1, s.count { it != null })
        assertEquals(Side.Black, sideToMove("8/8/8/8/8/8/8/8 b - - 0 1"))
    }

    @Test fun premoveTargetsIgnoreBlockersButNotOwnPieces() {
        // White to premove while black thinks; the bishop on c1 is blocked by d2 in reality.
        val t = premoveTargets(START_FEN, "c1")
        assertTrue("b2 own pawn", "b2" !in t)
        assertTrue("rays pass through own pieces", "e3" in t && "h6" in t)
        val pawn = premoveTargets(START_FEN, "e2")
        assertEquals(setOf("e3", "e4", "d3", "f3"), pawn)
        val king = premoveTargets("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", "e1")
        assertTrue("g1" in king && "c1" in king)
        val noRights = premoveTargets("r3k2r/8/8/8/8/8/8/R3K2R w - - 0 1", "e1")
        assertFalse("g1" in noRights)
        assertTrue(premoveTargets(START_FEN, "e4").isEmpty())
    }

    @Test fun promotionSquares() {
        assertTrue(isPromotionSquare(Piece(Side.White, 'p'), "a8"))
        assertTrue(isPromotionSquare(Piece(Side.Black, 'p'), "h1"))
        assertFalse(isPromotionSquare(Piece(Side.White, 'q'), "a8"))
        assertEquals("e7e8q", Premove("e7", "e8", 'q').uci)
    }

    /** Scripted rules: every move is legal; enough to test Game's bookkeeping. */
    private val rules = Rules { fen, moves ->
        val played = moves.map { MoveInfo(uci = it, san = it.uppercase(), from = it.take(2), to = it.substring(2, 4)) }
        Replay(
            startFen = fen,
            fen = "fen${moves.size}",
            fens = listOf(fen) + moves.indices.map { "fen${it + 1}" },
            played = played,
            legal = listOf(MoveInfo("e2e4", "e4", "e2", "e4"), MoveInfo("g1f3", "Nf3", "g1", "f3"), MoveInfo("e7e8q", "e8=Q+", "e7", "e8", promotion = 'q')),
            turn = if (moves.size % 2 == 0) 'w' else 'b',
        )
    }

    @Test fun gamePlayUndoTruncate() {
        val g = Game.of(START_FEN, rules = rules)!!
        assertEquals(Side.White, g.turn)
        assertNull(g.play("a2a5"))
        val g1 = g.play("Nf3")!!
        assertEquals(listOf("g1f3"), g1.moves)
        val g2 = g1.play("e2e4")!!
        assertEquals(2, g2.ply)
        assertEquals("fen2", g2.fen)
        assertEquals("fen1", g2.fenAt(1))
        assertEquals(START_FEN, g2.fenAt(0))
        assertEquals(1, g2.undo().ply)
        assertEquals(0, g2.undo(5).ply)
        assertEquals(g2, g2.truncate(2))
        assertEquals("e8=Q+", g.findLegal("e8=Q")!!.san)
        assertEquals(1, g.legalFrom("e2").size)
    }

    @Test fun invalidStartPositionGivesNull() {
        val bad = Rules { _, _ -> Replay(error = "invalid FEN: x") }
        assertNull(Game.of("x", rules = bad))
        val partial = Rules { f, _ -> Replay(startFen = f, error = "illegal move zz at ply 1") }
        assertTrue(Game.of(START_FEN, listOf("zz"), partial) != null)
    }
}
