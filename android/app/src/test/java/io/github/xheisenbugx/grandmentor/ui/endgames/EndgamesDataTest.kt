package io.github.xheisenbugx.grandmentor.ui.endgames

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.ui.openings.ScriptRules
import io.github.xheisenbugx.grandmentor.ui.openings.mv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndgamesDataTest {
    private fun drill(id: String, cat: String, level: String, title: String = id) = EndgameDrill(id = id, title = title, category = cat, level = level, fen = "k7/8/8/8/8/8/8/K7 w - - 0 1")

    @Test fun sortsByCategoryLevelTitle() {
        val list = listOf(
            drill("r1", "rook", "beginner"),
            drill("x", "weird", "beginner"),
            drill("b2", "basic", "advanced"),
            drill("b1", "basic", "beginner", "Zeta"),
            drill("b0", "basic", "beginner", "Alpha"),
            drill("p1", "pawn", "intermediate"),
        )
        assertEquals(listOf("b0", "b1", "b2", "p1", "r1", "x"), sortDrills(list).map { it.id })
        assertEquals("♟️", categoryEmoji("weird"))
        assertEquals("👑", categoryEmoji("basic"))
    }

    @Test fun successDefaults() {
        assertEquals(DrillSuccess("mate", 50), successOf(EndgameDrill(goal = "win")))
        assertEquals(DrillSuccess("hold", 30), successOf(EndgameDrill(goal = "draw")))
        assertEquals(DrillSuccess("promote", 100), successOf(EndgameDrill(success = DrillSuccess("promote", 400))))
        assertEquals(DrillSuccess("mate", 12), successOf(EndgameDrill(success = DrillSuccess("nonsense", 12))))
    }

    @Test fun progressAndNextDrill() {
        val p = progressMap(TrainingProgress(3, listOf(DrillProgress("a", attempts = 2), DrillProgress("b", mastered = true))))
        assertTrue(p.ok)
        assertEquals(3, p.need)
        val offline = progressMap(null)
        assertFalse(offline.ok)
        assertEquals(DEFAULT_MASTERY, offline.need)
        val drills = listOf(drill("b", "basic", "beginner"), drill("c", "basic", "beginner"), drill("a", "basic", "beginner"))
        // A drill in progress comes first, then the first one not mastered.
        assertEquals("a", nextDrill(drills, p.map)!!.id)
        assertEquals("c", nextDrill(drills, mapOf("b" to DrillProgress("b", mastered = true)))!!.id)
        assertNull(nextDrill(drills, drills.associate { it.id to DrillProgress(it.id, mastered = true) }))
    }

    @Test fun lessonStepsKeepOnlyValidMarks() {
        val d = GmJson.decodeFromString<EndgameDrill>(
            """{"id":"q","lesson":[{"text":"Hi","arrows":[{"from":"d1","to":"d7","color":"purple"},{"from":"z9","to":"d7"}],"highlights":["e8","x"]},{"fen":"8/8/8/8/8/8/8/8 w - - 0 1"}]}""",
        )
        assertEquals(1, d.lessonSteps.size)
        val s = d.lessonSteps[0]
        assertEquals(listOf(LessonArrow("d1", "d7", "green")), s.validArrows)
        assertEquals(listOf("e8"), s.validHighlights)
    }

    @Test fun engineVerdicts() {
        val mate = DrillSuccess("mate", 10)
        val hold = DrillSuccess("hold", 5)
        // Engine mates the user → lost.
        assertFalse(engineOutcome(EngineScore(mate = -3), Side.White, false, null, 0, 1, mate).first!!.won)
        // Black user: white-POV +600 is -600 for the user → lost (fixed threshold, no baseline).
        assertEquals("endgames.reason.slipped", engineOutcome(EngineScore(cp = 600), Side.Black, false, null, 0, 1, mate).first!!.reason.parts[0].first)
        // Draw drills: without a baseline only mates count.
        assertNull(engineOutcome(EngineScore(cp = -900), Side.White, true, null, 0, 1, hold).first)
        // With a baseline of -300 the limit is -900.
        assertNull(engineOutcome(EngineScore(cp = -800), Side.White, true, EngineScore(cp = -300), 0, 1, hold).first)
        assertEquals("endgames.reason.engineWinning", engineOutcome(EngineScore(cp = -950), Side.White, true, EngineScore(cp = -300), 0, 1, hold).first!!.reason.parts[0].first)
        // Two drawish replies in a row in a win drill → lost.
        val (o1, s1) = engineOutcome(EngineScore(cp = 10), Side.White, false, null, 0, 1, mate)
        assertNull(o1)
        assertEquals(1, s1)
        assertEquals("endgames.reason.drawnNow", engineOutcome(EngineScore(cp = -5), Side.White, false, null, s1, 2, mate).first!!.reason.parts[0].first)
        assertEquals(0, engineOutcome(EngineScore(cp = 300), Side.White, false, null, 1, 2, mate).second)
        // Move limits.
        val survived = engineOutcome(null, Side.White, true, null, 0, 5, hold).first!!
        assertTrue(survived.won)
        assertEquals("count" to 5, survived.reason.parts[0].second.entries.single().toPair())
        assertFalse(engineOutcome(null, Side.White, false, null, 0, 10, mate).first!!.won)
    }

    private val kqk = "4k3/8/8/8/8/8/8/3QK3 w - - 0 1"

    private fun game(fen: String, flags: (io.github.xheisenbugx.grandmentor.chess.Replay) -> io.github.xheisenbugx.grandmentor.chess.Replay = { it }): Game =
        Game.of(fen, emptyList(), ScriptRules(fen, mapOf("" to fen), emptyMap(), mapOf("" to flags)))!!

    @Test fun positionVerdicts() {
        val mate = DrillSuccess("mate", 50)
        // Black is mated (black to move) → the white user won.
        val mated = game("3Qk3/8/4K3/8/8/8/8/8 b - - 0 1") { it.copy(checkmate = true, gameOver = true) }
        assertTrue(positionOutcome(mated, false, mate, Side.White, true, null)!!.won)
        // The user is mated.
        val lost = game("8/8/8/8/8/4k3/8/3qK3 w - - 0 1") { it.copy(checkmate = true, gameOver = true) }
        assertFalse(positionOutcome(lost, false, mate, Side.White, true, null)!!.won)
        // Stalemate in a win drill: lost, two sentences.
        val stale = game("k7/2Q5/1K6/8/8/8/8/8 b - - 0 1") { it.copy(stalemate = true, gameOver = true) }
        val so = positionOutcome(stale, false, mate, Side.White, true, null)!!
        assertFalse(so.won)
        assertEquals(listOf("endgames.reason.stalemate", "endgames.reason.neededWin"), so.reason.parts.map { it.first })
        // ...and won in a draw drill.
        assertTrue(positionOutcome(stale, true, DrillSuccess("hold", 30), Side.Black, true, null)!!.won)
        // Nothing decided yet.
        assertNull(positionOutcome(game(kqk), false, mate, Side.White, false, null))
        // The user lost all material in a win drill.
        assertEquals("endgames.reason.noPieces", positionOutcome(game("4k3/8/8/8/8/8/8/4K2r w - - 0 1"), false, mate, Side.White, false, null)!!.reason.parts[0].first)
        // Bare king: the engine had material and now only a king.
        val bare = game("4k3/8/8/8/8/8/8/3QK3 b - - 0 1")
        assertTrue(positionOutcome(bare, false, DrillSuccess("bare_king", 50), Side.White, true, null)!!.won)
        // Draw drill: the engine has only a lone minor piece left.
        val minor = game("4k3/8/8/8/8/8/8/2b1K3 w - - 0 1")
        assertEquals("endgames.reason.cantWin", positionOutcome(minor, true, DrillSuccess("hold", 30), Side.White, true, null)!!.reason.parts[0].first)
    }

    @Test fun safePromotionWins() {
        val start = "8/4P3/8/8/8/8/k7/4K3 w - - 0 1"
        val after = "4Q3/8/8/8/8/8/k7/4K3 b - - 0 1"
        val promo = mv("e7e8q", "e8=Q", 'p')
        val rules = ScriptRules(start, mapOf("" to start, "e7e8q" to after), mapOf("" to listOf(promo), "e7e8q" to listOf(mv("a2b2", "Kb2", 'k'))))
        val g = Game.of(start, emptyList(), rules)!!.play("e7e8q")!!
        val out = positionOutcome(g, false, DrillSuccess("promote", 30), Side.White, false, g.lastMove)!!
        assertEquals("endgames.reason.promoted", out.reason.parts[0].first)
        // If the king can take the new queen, it is not safe (yet).
        val unsafeRules = ScriptRules(start, mapOf("" to start, "e7e8q" to after), mapOf("" to listOf(promo), "e7e8q" to listOf(mv("a2e8", "Kxe8", 'k', 'q'))))
        val g2 = Game.of(start, emptyList(), unsafeRules)!!.play("e7e8q")!!
        assertNull(positionOutcome(g2, false, DrillSuccess("promote", 30), Side.White, false, g2.lastMove))
    }

    @Test fun moveListAndLinks() {
        assertEquals(listOf("1." to true, "Qd7+" to false, "Kf8" to false, "2." to true, "Qd8#" to false), moveListTokens(kqk, listOf("Qd7+", "Kf8", "Qd8#"), { it }))
        assertEquals(listOf("40…" to true, "Kf8" to false, "41." to true, "Qd8" to false), moveListTokens("4k3/8/8/8/8/8/8/3QK3 b - - 0 40", listOf("Kf8", "Qd8"), { it }))
        assertEquals("#/play?fen=4k3%2F8%2F8%2F8%2F8%2F8%2F8%2F3QK3%20w%20-%20-%200%201&color=w", playHref(kqk, Side.White))
        assertEquals("#/analysis?fen=8%2F8%20b", analysisHref("8/8 b"))
        assertEquals("a!b'(c)~d", encodeUriComponent("a!b'(c)~d"))
    }
}
