package io.github.xheisenbugx.grandmentor.ui.a11y

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.game.looksLikeMove
import io.github.xheisenbugx.grandmentor.ui.game.parseMoveText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncerTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"a11y.pieces.knight":"knight","a11y.pieces.pawn":"pawn","a11y.pieces.queen":"queen","a11y.pieces.bishop":"bishop",
               "a11y.moves.move.w":"White {piece} to {square}","a11y.moves.capture.b":"Black {piece} takes {captured} on {square}",
               "a11y.moves.castleShort.w":"White castles short","a11y.moves.promote.w":"White pawn promotes to {promo} on {square}",
               "a11y.moves.withCheck":"{move}, check","a11y.moves.withMate":"{move}, checkmate"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    @Test fun describesMoves() {
        assertEquals("White knight to f3", describeMove(i18n, MoveInfo("g1f3", "Nf3", "g1", "f3", piece = 'n'), Side.White))
        assertEquals("Black bishop takes knight on f3, check", describeMove(i18n, MoveInfo("g4f3", "Bxf3+", "g4", "f3", piece = 'b', captured = 'n', flags = "c"), Side.Black))
        assertEquals("White castles short", describeMove(i18n, MoveInfo("e1g1", "O-O", "e1", "g1", piece = 'k', flags = "k"), Side.White))
        assertEquals("White pawn promotes to queen on e8, checkmate", describeMove(i18n, MoveInfo("e7e8q", "e8=Q#", "e7", "e8", promotion = 'q', flags = "p"), Side.White))
    }

    private val legal = listOf(
        MoveInfo("e2e4", "e4", "e2", "e4"),
        MoveInfo("g1f3", "Nf3", "g1", "f3", piece = 'n'),
        MoveInfo("f1b5", "Bb5+", "f1", "b5", piece = 'b'),
        MoveInfo("e1g1", "O-O", "e1", "g1", piece = 'k', flags = "k"),
        MoveInfo("e1c1", "O-O-O", "e1", "c1", piece = 'k', flags = "q"),
        MoveInfo("d7d8q", "d8=Q", "d7", "d8", promotion = 'q', flags = "p"),
        MoveInfo("d7d8n", "d8=N", "d7", "d8", promotion = 'n', flags = "p"),
        MoveInfo("b2b4", "b4", "b2", "b4"),
    )

    @Test fun parsesTypedMoves() {
        assertEquals("e2e4", parseMoveText(legal, "e4")?.uci)
        assertEquals("g1f3", parseMoveText(legal, "nf3")?.uci)
        assertEquals("g1f3", parseMoveText(legal, "g1-f3")?.uci)
        assertEquals("f1b5", parseMoveText(legal, "bb5")?.uci)
        assertEquals("f1b5", parseMoveText(legal, "Bb5")?.uci)
        assertEquals("b2b4", parseMoveText(legal, "b4")?.uci)
        assertEquals("e1g1", parseMoveText(legal, "0-0")?.uci)
        assertEquals("e1c1", parseMoveText(legal, "ooo")?.uci)
        assertEquals("d7d8q", parseMoveText(legal, "d8")?.uci)
        assertEquals("d7d8n", parseMoveText(legal, "d8n")?.uci)
        assertEquals("d7d8q", parseMoveText(legal, "d7d8")?.uci)
        assertEquals("e2e4", parseMoveText(legal, "e4!?")?.uci)
        assertNull(parseMoveText(legal, "e5"))
        assertNull(parseMoveText(legal, "hello"))
        assertTrue(looksLikeMove("Qh5"))
        assertFalse(looksLikeMove("hello"))
    }
}
