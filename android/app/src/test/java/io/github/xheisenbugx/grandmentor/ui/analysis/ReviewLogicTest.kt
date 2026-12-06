package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReviewLogicTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"review.phrase.blunder":"{move} is a blunder","review.phrase.best":"{move} is the best move",
               "review.phrase.good":"{move} is good"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private fun mv(ply: Int, uci: String, cls: String = "good", after: Score? = null) =
        MoveReview(ply = ply, san = uci.uppercase(), uci = uci, color = if (ply % 2 == 1) "white" else "black", fenBefore = "b$ply", fenAfter = "a$ply", evalAfter = after, classification = cls)

    @Test fun phrases() {
        assertEquals("Qh5 is a blunder", phrase(i18n, "blunder", "Qh5"))
        assertEquals("Nf3 is good", phrase(i18n, "unknown", "Nf3", fallback = "good"))
        assertEquals("", phrase(i18n, null, "Nf3"))
        assertEquals(listOf("", " is the best move"), phraseParts(i18n, "best"))
        assertNull(phraseParts(i18n, "weird"))
        assertEquals("bold", escapeMd("**bold**"))
    }

    @Test fun accuracyFormattingAndBands() {
        assertEquals("100", fmtAcc(99.96f, Locale.US))
        assertEquals("87.5", fmtAcc(87.5f, Locale.US))
        assertEquals("87,5", fmtAcc(87.5f, Locale.GERMANY))
        assertEquals("best", accClass(95f))
        assertEquals("excellent", accClass(80f))
        assertEquals("inaccuracy", accClass(60f))
        assertEquals("mistake", accClass(50f))
        assertEquals("blunder", accClass(10f))
    }

    @Test fun normalizeDropsBrokenMovesAndPadsEvals() {
        assertNull(normalizeReview(null))
        assertNull(normalizeReview(GameReview()))
        val r = GameReview(
            moves = listOf(
                mv(1, "e2e4", after = Score(cp = 30)),
                MoveReview(ply = 2, uci = ""), // broken: dropped
                mv(2, "e7e5", cls = "").copy(san = "", color = "purple"),
            ),
            evals = listOf(Score(cp = 10)),
            keyMoments = listOf(5, 2),
        )
        val n = normalizeReview(r)!!
        assertEquals(START_FEN, n.startFen)
        assertEquals(2, n.moves.size)
        assertEquals("e7e5", n.moves[1].san)
        assertEquals("good", n.moves[1].classification)
        assertEquals("white", n.moves[1].color)
        assertEquals(3, n.evals.size)
        assertEquals(Score(cp = 30), n.evals[1])
        assertEquals(Score(cp = 30), n.evals[2])
        assertEquals(listOf(2, 5), n.keyMoments)
    }

    @Test fun cachedReviewJson() {
        assertNull(parseCachedReview(null))
        assertNull(parseCachedReview("not json"))
        assertNull(parseCachedReview("""{"moves":[]}"""))
        val r = parseCachedReview(
            """{"start_fen":"$START_FEN","moves":[{"ply":1,"san":"e4","uci":"e2e4","color":"white","fen_before":"x","fen_after":"y",
               "classification":"book","extra":"ignored"}],"evals":[{"cp":20},{"cp":25}],"white":{"accuracy":91.5,"counts":{"book":1}},
               "key_moments":[],"summary":"Nice"}""",
        )!!
        assertEquals("book", r.moves[0].classification)
        assertEquals(91.5f, r.white.accuracy)
        assertEquals("Nice", r.summary)
    }

    @Test fun reasons() {
        val m = mv(1, "e2e4")
        assertFalse(hasReason(m))
        assertFalse(hasReason(m.copy(reason = MoveReason(kind = "unknown_kind", text = "x"))))
        assertFalse(hasReason(m.copy(reason = MoveReason(kind = "hangs_piece"))))
        assertTrue(hasReason(m.copy(reason = MoveReason(kind = "hangs_piece", refutationUci = listOf("d8h4")))))
        assertTrue(hasReason(m.copy(reason = MoveReason(kind = "positional", text = "Weakens the king"))))
    }

    @Test fun linesReplayUntilTheFirstBadMove() {
        val line = buildLine("F", listOf("e2e4", "e7e5", "zzzz", "g1f3"), rules = scriptRules)
        assertEquals(listOf("e2e4", "e7e5"), line.map { it.uci })
        assertEquals("F|e2e4|e7e5", line[1].fen)
        assertEquals("e2", line[0].from)
        // Supplied SANs win over the replayed ones; non-UCI tokens stop a UCI-only line.
        val named = buildLine("F", listOf("e2e4", "Nf3"), sans = listOf("e4"), rules = scriptRules)
        assertEquals(listOf("e4"), named.map { it.san })
        assertEquals(12, buildLine("F", List(20) { "a2a3" }, rules = scriptRules).size)
        assertTrue(buildLine("", listOf("e2e4"), rules = scriptRules).isEmpty())
        assertTrue(buildLine("F", emptyList(), rules = scriptRules).isEmpty())
    }
}
