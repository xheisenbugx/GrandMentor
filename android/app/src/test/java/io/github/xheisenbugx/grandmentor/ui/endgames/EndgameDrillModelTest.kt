package io.github.xheisenbugx.grandmentor.ui.endgames

import io.github.xheisenbugx.grandmentor.ui.openings.FakeApi
import io.github.xheisenbugx.grandmentor.ui.openings.FeedbackKind
import io.github.xheisenbugx.grandmentor.ui.openings.LearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.ScriptRules
import io.github.xheisenbugx.grandmentor.ui.openings.mv
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EndgameDrillModelTest {
    private val f0 = "4k3/8/8/8/8/8/8/3QK3 w - - 0 1"
    private val f1 = "4k3/3Q4/8/8/8/8/8/4K3 b - - 1 1"
    private val f2Take = "8/3k4/8/8/8/8/8/4K3 w - - 0 2"
    private val f2Run = "5k2/3Q4/8/8/8/8/8/4K3 w - - 2 2"
    private val qd7 = mv("d1d7", "Qd7+", 'q')
    private val kxd7 = mv("e8d7", "Kxd7", 'k', 'q')
    private val kf8 = mv("e8f8", "Kf8", 'k')

    private val rules = ScriptRules(
        f0,
        mapOf("" to f0, "d1d7" to f1, "d1d7,e8d7" to f2Take, "d1d7,e8f8" to f2Run),
        mapOf("" to listOf(qd7), "d1d7" to listOf(kxd7, kf8), "d1d7,e8f8" to listOf(mv("d7d8", "Qd8+", 'q'))),
        mapOf("d1d7,e8d7" to { r -> r.copy(insufficient = true, gameOver = true) }),
    )

    private val drill = EndgameDrill(
        id = "queen-mate", title = "Queen Checkmate", category = "basic", level = "beginner", fen = f0, goal = "win",
        hint = "Box the king in.", technique = listOf("Shrink the box"), pitfall = "Stalemate!",
        lesson = listOf(LessonStep("Step one", arrows = listOf(LessonArrow("d1", "d7", "blue")), highlights = listOf("e8")), LessonStep("Step two")),
        success = DrillSuccess("mate", 30),
    )

    private fun api(reply: String) = FakeApi()
        .on("POST", "/api/engine/analyze", """{"lines":[{"score":{"cp":-2000},"moves":["$reply"],"san":["x"]}]}""")
        .on("POST", "/api/training/queen-mate/attempt") { b ->
            val won = b!!.contains("\"success\":true")
            """{"drill_id":"queen-mate","attempts":1,"successes":${if (won) 1 else 0},"streak":${if (won) 1 else 0},"best_streak":0,"mastered":false,"just_mastered":false,"mastery_streak":3}"""
        }

    private fun TestScope.model(api: FakeApi, progress: DrillProgress? = null, sounds: MutableList<String> = mutableListOf()) =
        EndgameDrillModel(drill, null, progress, 3, LearnDeps(api, rules, null, { sounds += it }, { testScheduler.currentTime }, Random(1)), this)

    @Test fun firstVisitShowsTheLessonThenPractice() = runTest {
        val m = model(api("e8f8"))
        m.start()
        assertEquals(DrillPhase.Lesson, m.phase)
        assertEquals(1, m.arrows.size)
        assertEquals("e8", m.highlights.single().square)
        m.showLesson(1)
        assertEquals(1, m.lessonIdx)
        m.startPractice(true)
        advanceUntilIdle()
        assertEquals(DrillPhase.Practice, m.phase)
        assertTrue(m.myTurn)
        m.dispose()
    }

    @Test fun practisedDrillsStartWithPractice() = runTest {
        val m = model(api("e8f8"), DrillProgress("queen-mate", attempts = 2))
        m.start()
        assertEquals(DrillPhase.Practice, m.phase)
        m.dispose()
    }

    @Test fun losingTheQueenFailsAndIsRecorded() = runTest {
        val a = api("e8d7")
        val sounds = mutableListOf<String>()
        val m = model(a, DrillProgress("queen-mate", attempts = 1), sounds)
        m.start()
        assertTrue(m.onUserMove(qd7))
        assertTrue(m.busy)
        assertFalse(m.onUserMove(qd7)) // not while the engine thinks
        advanceUntilIdle()
        val r = m.result
        assertNotNull(r)
        assertFalse(r!!.won)
        assertEquals(listOf("endgames.reason.insufficient", "endgames.reason.neededWin"), r.reason.parts.map { it.first })
        assertEquals(DrillStatus.Lost, m.status)
        assertTrue(r.canUndo)
        assertTrue("wrong" in sounds)
        val post = a.calls("POST", "/api/training/queen-mate/attempt").single()
        assertEquals("""{"success":false,"moves":1}""", post.body)
        assertEquals(1, m.progress!!.attempts)
        // Undo after a recorded result is exploring, not help.
        m.undo()
        assertNull(m.result)
        assertEquals(DrillStatus.Play, m.status)
        assertEquals(0, m.sans.size)
        assertFalse(m.assisted)
        m.dispose()
    }

    @Test fun engineReplyKeepsPlaying() = runTest {
        val m = model(api("e8f8"), DrillProgress("queen-mate", attempts = 1))
        m.start()
        m.onUserMove(qd7)
        advanceUntilIdle()
        assertNull(m.result)
        assertEquals(listOf("Qd7+", "Kf8"), m.sans)
        assertTrue(m.myTurn)
        assertEquals("d1d7" to "e8f8", m.game!!.moves[0] to m.game!!.moves[1])
        m.dispose()
    }

    @Test fun hintsGoFromTextToTheEngineMove() = runTest {
        val a = api("d1d7")
        val m = model(a, DrillProgress("queen-mate", attempts = 1))
        m.start()
        advanceUntilIdle()
        m.showHint()
        assertEquals("Box the king in.", m.feedback!!.md)
        assertEquals("endgames.hintAgain", m.feedback!!.subtleKey)
        assertFalse(m.assisted)
        m.showHint()
        advanceUntilIdle()
        assertEquals("endgames.engineSuggests", m.feedback!!.key)
        assertEquals(SanParam("Qd7+"), m.feedback!!.params["san"])
        assertTrue(m.assisted)
        assertEquals("d1", m.arrows.single().from)
        m.dispose()
    }

    @Test fun assistedAttemptsAreNotRecorded() = runTest {
        val a = api("e8d7")
        val m = model(a, DrillProgress("queen-mate", attempts = 1))
        m.start()
        m.showHint()
        m.showHint()
        advanceUntilIdle()
        m.onUserMove(qd7)
        advanceUntilIdle()
        assertTrue(m.result!!.assisted)
        assertTrue(a.calls("POST", "/api/training").isEmpty())
        m.dispose()
    }

    @Test fun fallsBackToTheStrongestBot() = runTest {
        val a = FakeApi()
            .on("POST", "/api/engine/analyze", "{\"error\":\"no engine\"}", status = 500)
            .on("GET", "/api/bots", """[{"id":"weak","elo":400},{"id":"coach","elo":3000,"category":"coach"},{"id":"strong","elo":2500}]""")
            .on("POST", "/api/bot/move", """{"uci":"e8f8"}""")
        val m = model(a, DrillProgress("queen-mate", attempts = 1))
        m.start()
        m.onUserMove(qd7)
        advanceUntilIdle()
        assertEquals(listOf("Qd7+", "Kf8"), m.sans)
        val body = a.calls("POST", "/api/bot/move").single().body!!
        assertTrue(body, body.contains("\"bot_id\":\"strong\"") && body.contains("\"moves\":[\"d1d7\"]"))
        m.dispose()
    }

    @Test fun engineErrorsOfferARetry() = runTest {
        val a = FakeApi()
            .on("POST", "/api/engine/analyze", "{\"error\":\"x\"}", status = 500)
            .on("GET", "/api/bots", "[]")
        val m = model(a, DrillProgress("queen-mate", attempts = 1))
        m.start()
        m.onUserMove(qd7)
        advanceUntilIdle()
        val fb = m.feedback!!
        assertEquals(FeedbackKind.Bad, fb.kind)
        assertEquals("endgames.engineError", fb.key)
        assertEquals(ErrorParam("endgames.errors.noBots", null), fb.params["error"])
        assertTrue(fb.retry)
        assertFalse(m.busy)
        m.dispose()
    }

    @Test fun takebackDuringAnAttemptCountsAsHelp() = runTest {
        val m = model(api("e8f8"), DrillProgress("queen-mate", attempts = 1))
        m.start()
        m.onUserMove(qd7)
        advanceUntilIdle()
        m.undo()
        assertTrue(m.assisted)
        assertEquals(0, m.sans.size)
        assertEquals("endgames.practice.assisted", m.feedback!!.subtleKey)
        m.dispose()
    }
}
