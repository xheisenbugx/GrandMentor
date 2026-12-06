package io.github.xheisenbugx.grandmentor.ui.board

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.chess.Sq
import io.github.xheisenbugx.grandmentor.chess.parsePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardLogicTest {
    private fun sq(n: String) = Sq.of(n)!!

    @Test fun visualMapping() {
        assertEquals(0 to 7, toVisual(sq("a1"), Side.White))
        assertEquals(7 to 0, toVisual(sq("a1"), Side.Black))
        for (s in 0 until 64) for (o in Side.entries) {
            val (c, r) = toVisual(s, o)
            assertEquals(s, fromVisual(c, r, o))
        }
    }

    @Test fun diffSlidesTheMoveAndTheCastlingRook() {
        val before = parsePlacement("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val after = parsePlacement("r3k2r/8/8/8/8/8/8/R4RK1 b kq - 1 1")
        val anims = diffPlacements(before, after, sq("e1") to sq("g1"))
        assertEquals(2, anims.size)
        assertTrue(anims.any { it.from == sq("e1") && it.to == sq("g1") })
        assertTrue(anims.any { it.from == sq("h1") && it.to == sq("f1") })
    }

    @Test fun diffFadesCapturesAndSlidesPromotions() {
        val before = parsePlacement("3r4/4P3/8/8/8/8/8/K6k w - - 0 1")
        val after = parsePlacement("3Q4/8/8/8/8/8/8/K6k b - - 0 1")
        val anims = diffPlacements(before, after, sq("e7") to sq("d8"))
        assertTrue(anims.any { it.from == sq("e7") && it.to == sq("d8") && it.piece.code == "wQ" })
        assertTrue(anims.any { it.fadeOut && it.from == sq("d8") && it.piece.code == "bR" })
    }

    @Test fun unrelatedPositionsDoNotAnimate() {
        assertTrue(diffPlacements(parsePlacement(START_FEN), parsePlacement("8/8/8/8/8/8/8/K6k w - - 0 1"), null).isEmpty())
    }

    @Test fun landingSounds() {
        val start = parsePlacement(START_FEN)
        val e4 = parsePlacement("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1")
        assertEquals("move", soundForTransition(start, e4, "e2" to "e4", false))
        assertEquals("check", soundForTransition(start, e4, "e2" to "e4", true))
        val before = parsePlacement("4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1")
        val after = parsePlacement("4k3/8/8/3P4/8/8/8/4K3 b - - 0 1")
        assertEquals("capture", soundForTransition(before, after, "e4" to "d5", false))
        val c1 = parsePlacement("4k3/8/8/8/8/8/8/4K2R w K - 0 1")
        val c2 = parsePlacement("4k3/8/8/8/8/8/8/5RK1 b - - 1 1")
        assertEquals("castle", soundForTransition(c1, c2, "e1" to "g1", false))
    }

    @Test fun classifications() {
        assertEquals("??", Classification.of("Blunder")!!.symbol)
        assertEquals(11, Classification.entries.size)
    }
}
