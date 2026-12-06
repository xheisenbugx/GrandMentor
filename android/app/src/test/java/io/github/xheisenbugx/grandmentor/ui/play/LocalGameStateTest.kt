package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalGameStateTest {
    private class Setup(val state: LocalGameState, val api: FakeApi, val store: LocalStore, val rec: Recorder)

    private fun TestScope.setup(
        cfg: LocalConfig = LocalConfig("Ann", "Bob", START_FEN, "none", LocalOpts(autoFlip = true)),
        profileName: String = "Ann",
        store: LocalStore = tempStore(),
        api: FakeApi = FakeApi(mapOf("POST /api/games" to (200 to """{"id":7}"""))),
    ): Setup {
        val rec = Recorder()
        val env = GameEnv(
            api = api,
            local = store,
            scope = this,
            i18n = { testI18n },
            rules = FakeRules(),
            toast = { t, k -> rec.toasts += t to k },
            sound = { rec.sounds += it },
            announce = { t, _ -> rec.announced += t },
            navigate = { rec.navigated += it },
            profile = { Profile(profileName) },
            now = { testScheduler.currentTime },
            nowIso = { "2026-12-06T00:00:00Z" },
        )
        return Setup(LocalGameState(cfg, env, animationMs = { 200 }), api, store, rec)
    }

    @Test fun bothSidesMoveAndTheBoardFollowsTheTurn() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        assertEquals(listOf("gameStart"), s.rec.sounds)
        assertEquals(Side.White, st.orientation)
        assertEquals(testI18n.t("local.turn.start", "name" to "Ann"), st.turnText().second)
        assertTrue(st.onMove(FakeRules.info("e2e4")))
        assertEquals(Side.Black, st.turn)
        // Auto-flip waits for the move animation.
        assertEquals(Side.White, st.orientation)
        advanceTimeBy(700)
        runCurrent()
        assertEquals(Side.Black, st.orientation)
        assertEquals(testI18n.t("local.turn.pass", "name" to "Bob"), st.turnText().second)
        assertTrue(st.onMove(FakeRules.info("e7e5")))
        val saved = loadSavedLocalGame(s.store, FakeRules())!!
        assertEquals(listOf("e2e4", "e7e5"), saved.moves)
        assertEquals("Ann", saved.white)
        assertEquals(LocalOpts(autoFlip = true), saved.opts)
    }

    @Test fun takebackNeedsTheOpponentsConsent() = runTest {
        val s = setup(LocalConfig("Ann", "Bob", START_FEN, "5+0", LocalOpts()))
        val st = s.state
        st.start()
        st.onMove(FakeRules.info("e2e4"))
        assertEquals(Side.Black, st.clock!!.running)
        st.onTakeback()
        val ask = st.ask as LocalAsk.Takeback
        assertEquals(Side.Black, ask.decider)
        assertEquals(Side.White, ask.asker)
        assertEquals("e4", ask.san)
        assertTrue("notify" in s.rec.sounds)
        assertNull("clock paused while asking", st.clock!!.running)
        assertFalse(st.canMove)
        st.answerTakeback(false)
        assertEquals(1, st.plies)
        assertEquals(Side.Black, st.clock!!.running)
        assertEquals(testI18n.t("local.takeback.declined"), s.rec.toasts.last().first)
        st.onTakeback()
        st.answerTakeback(true)
        assertEquals(0, st.plies)
        assertEquals(1, st.takebacks)
        assertNull(st.clock!!.running)
        assertEquals(ToastKind.Success, s.rec.toasts.last().second)
        assertNull(loadSavedLocalGame(s.store, FakeRules()))
    }

    @Test fun nothingToTakeBack() = runTest {
        val s = setup()
        s.state.start()
        s.state.onTakeback()
        assertNull(s.state.ask)
        assertEquals(testI18n.t("local.takeback.nothing"), s.rec.toasts.single().first)
    }

    @Test fun drawByAgreementIsSaved() = runTest {
        val s = setup(profileName = "Bob")
        val st = s.state
        st.start()
        st.onMove(FakeRules.info("e2e4"))
        assertFalse(st.canDraw)
        st.onMove(FakeRules.info("e7e5"))
        st.onOfferDraw()
        val ask = st.ask as LocalAsk.Draw
        assertEquals(Side.White, ask.offerer)
        assertEquals(Side.Black, ask.decider)
        st.answerDraw(true)
        assertEquals("1/2-1/2", st.result)
        assertEquals("agreement", st.termination)
        advanceUntilIdle()
        assertTrue(st.showGameOver)
        assertEquals(7L, st.savedId)
        val body = GmJson.parseToJsonElement(s.api.bodiesOf("POST", "/api/games").single()!!).jsonObject
        assertEquals("Ann", body["white"]!!.jsonPrimitive.content)
        assertEquals("Bob", body["black"]!!.jsonPrimitive.content)
        assertEquals("black", body["user_color"]!!.jsonPrimitive.content)
        assertEquals(listOf("local"), body["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("", body["notes"]!!.jsonPrimitive.content)
        assertTrue(body["bot_id"] == null || body["bot_id"] == JsonNull)
        assertEquals(testI18n.t("local.save.saved"), s.rec.toasts.last().first)
        assertTrue(st.goReview())
        assertEquals("#/review/7", s.rec.navigated.last())
    }

    @Test fun eitherSideCanResign() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        st.onMove(FakeRules.info("e2e4"))
        st.onResign()
        assertEquals(Side.Black, (st.ask as LocalAsk.Resign).first)
        st.answerResign(null)
        assertNull(st.ask)
        assertNull(st.result)
        st.onResign()
        st.answerResign(Side.White)
        assertEquals("0-1", st.result)
        assertEquals("resignation", st.termination)
        assertEquals(Side.Black, st.winner)
        advanceUntilIdle()
        // One ply only: too short to save.
        assertTrue(s.api.calls.isEmpty())
        assertFalse(st.goReview())
    }

    @Test fun checkmateAndRematchSwapsNames() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        for (m in listOf("e2e4", "e7e5", "d1h5", "b8c6", "h5f7")) st.onMove(FakeRules.info(m))
        assertEquals("1-0", st.result)
        assertEquals("checkmate", st.termination)
        assertEquals(testI18n.t("local.result.wins", "name" to "Ann"), st.resultHeadline())
        assertTrue(s.rec.announced.isNotEmpty())
        assertTrue("gameEnd" in s.rec.sounds)
        val r = st.rematchConfig()
        assertEquals("Bob", r.white)
        assertEquals("Ann", r.black)
        assertFalse(st.onMove(FakeRules.info("a2a3")))
    }

    @Test fun flagFallsToTheOpponent() = runTest {
        val s = setup(LocalConfig("", "", START_FEN, "1+0", LocalOpts()))
        val st = s.state
        st.start()
        assertNull(st.clock!!.running)
        st.onMove(FakeRules.info("e2e4"))
        advanceTimeBy(61_000)
        st.clock!!.tick()
        assertEquals("1-0", st.result)
        assertEquals("timeout", st.termination)
        assertEquals(testI18n.t("local.white"), st.nameOf(Side.White))
    }

    @Test fun resumeRestoresMovesClocksAndOrientation() = runTest {
        val saved = SavedLocalGame(
            v = 1, white = "Ann", black = "Bob", startFen = START_FEN, moves = listOf("e2e4", "e7e5", "g1f3"), tcId = "5+0",
            opts = LocalOpts(autoFlip = false, evalBar = false), orientation = "black", clocks = SavedClocks(100_000, 90_000), takebacks = 2,
        )
        val s = setup(LocalConfig(resume = saved))
        val st = s.state
        st.start()
        assertEquals(3, st.plies)
        assertEquals(Side.Black, st.orientation)
        assertEquals(2, st.takebacks)
        assertEquals(90_000L, st.clock!!.timeOf(Side.Black))
        assertEquals(Side.Black, st.clock!!.running)
        assertFalse("gameStart" in s.rec.sounds)
        assertEquals(testI18n.t("local.resume.restored"), s.rec.toasts.single().first)
        st.dispose()
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), loadSavedLocalGame(s.store, FakeRules())!!.moves)
    }

    @Test fun newGameDiscardsTheUnfinishedGame() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        st.onMove(FakeRules.info("e2e4"))
        assertTrue(st.newGameNeedsConfirm)
        st.discardForNewGame()
        st.dispose()
        assertNull(loadSavedLocalGame(s.store, FakeRules()))
    }

    @Test fun takebackNotesAndCustomStart() = runTest {
        val fen = "8/8/8/8/8/8/8/K6k b - - 0 12"
        val s = setup(LocalConfig("Ann", "Bob", fen, "none", LocalOpts()))
        val st = s.state
        st.start()
        assertTrue(st.customStart)
        assertEquals(Side.Black, st.turn)
        st.onMove(FakeRules.info("e7e5"))
        st.onMove(FakeRules.info("e2e4"))
        st.onTakeback()
        st.answerTakeback(true)
        st.onMove(FakeRules.info("d2d4"))
        st.onResign()
        st.answerResign(Side.Black)
        advanceUntilIdle()
        val body = GmJson.parseToJsonElement(s.api.bodiesOf("POST", "/api/games").single()!!).jsonObject
        assertEquals(fen, body["start_fen"]!!.jsonPrimitive.content)
        assertEquals(testI18n.t("local.notes.takebacks", "count" to 1), body["notes"]!!.jsonPrimitive.content)
        assertEquals("1-0", body["result"]!!.jsonPrimitive.content)
    }

    @Test fun browsingBlocksMoves() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        st.onMove(FakeRules.info("e2e4"))
        st.goto(0)
        assertFalse(st.canMove)
        assertFalse(st.onMove(FakeRules.info("e7e5")))
        st.goto(st.plies)
        assertTrue(st.canMove)
    }
}
