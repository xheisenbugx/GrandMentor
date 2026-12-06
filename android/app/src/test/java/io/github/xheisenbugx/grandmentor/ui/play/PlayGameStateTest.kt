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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayGameStateTest {
    private val botReply = 200 to """{"uci":"e7e5","san":"e5","chat":"Your move!","think_ms":400}"""

    private fun routes(vararg extra: Pair<String, Pair<Int, String>>) = mapOf(
        "POST /api/bot/move" to botReply,
        "GET /api/openings/lookup" to (200 to "null"),
        "POST /api/games" to (200 to """{"id":42}"""),
        "POST /api/adaptive/result" to (200 to """{"counted":true,"previous":800,"rating":815,"delta":15,"games":3}"""),
    ) + extra

    private class Setup(val state: PlayGameState, val api: FakeApi, val store: LocalStore, val rec: Recorder)

    private fun TestScope.setup(
        cfg: PlayConfig = PlayConfig(martin, 'w', "white", HelpOpts(coach = false), Extras(), "none", START_FEN, null),
        api: FakeApi = FakeApi(routes()),
        store: LocalStore = tempStore(),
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
            profile = { Profile("Ann") },
            now = { testScheduler.currentTime },
            nowIso = { "2026-12-06T00:00:00Z" },
        )
        return Setup(PlayGameState(cfg, env), api, store, rec)
    }

    @Test fun userMoveThenBotRepliesOverRest() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        assertEquals(listOf("gameStart"), s.rec.sounds)
        assertEquals("Hi!", st.botChat)
        assertTrue(st.canMove)
        assertTrue(st.onUserMove(FakeRules.info("e2e4")))
        assertTrue(st.botPending)
        assertFalse(st.canMove)
        advanceUntilIdle()
        assertFalse(st.botPending)
        assertEquals(listOf("e2e4", "e7e5"), st.game.moves)
        val req = GmJson.parseToJsonElement(s.api.bodiesOf("POST", "/api/bot/move").single()!!).jsonObject
        assertEquals("martin", req["bot_id"]!!.jsonPrimitive.content)
        assertEquals(START_FEN, req["start_fen"]!!.jsonPrimitive.content)
        assertEquals(listOf("e2e4"), req["moves"]!!.jsonArray.map { it.jsonPrimitive.content })
        // The unfinished game is kept in the web's storage shape.
        val saved = loadSavedPlayGame(s.store)!!
        assertEquals(listOf("e2e4", "e7e5"), saved.moves)
        assertEquals("w", saved.userColor)
        assertEquals("martin", saved.bot!!.id)
    }

    @Test fun botMovesFirstWhenTheUserIsBlack() = runTest {
        val s = setup(PlayConfig(martin, 'b', "black", HelpOpts(), Extras(), "none", START_FEN, null))
        s.state.start()
        assertEquals(Side.Black, s.state.orientation)
        assertTrue(s.state.botPending)
        advanceUntilIdle()
        assertEquals(1, s.state.plies)
        assertTrue(s.state.userToMove)
    }

    @Test fun botErrorsCanBeRetried() = runTest {
        val api = FakeApi(routes("POST /api/bot/move" to (500 to """{"error":"engine down"}""")))
        val s = setup(api = api)
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        assertEquals("engine down", s.state.botError)
        api.routes = routes()
        s.state.requestBotMove()
        advanceUntilIdle()
        assertNull(s.state.botError)
        assertEquals(2, s.state.plies)
    }

    @Test fun takebackUndoesTheUsersMoveAndTheReply() = runTest {
        val s = setup()
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        assertTrue(s.state.canTakeback)
        s.state.onTakeback()
        assertEquals(0, s.state.plies)
        assertEquals(1, s.state.takebacksUsed)
        assertFalse(s.state.canTakeback)
        s.state.onTakeback()
        assertEquals(ToastKind.Info, s.rec.toasts.last().second)
    }

    @Test fun confirmMoveWaitsForConfirmation() = runTest {
        val s = setup(PlayConfig(martin, 'w', "white", HelpOpts(), Extras(confirmMove = true), "none", START_FEN, null))
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        assertNotNull(s.state.pending)
        assertFalse(s.state.botPending)
        s.state.undoPending()
        assertEquals(0, s.state.plies)
        s.state.onUserMove(FakeRules.info("d2d4"))
        s.state.confirmPending()
        assertNull(s.state.pending)
        assertTrue(s.state.botPending)
        advanceUntilIdle()
        assertEquals(listOf("d2d4", "e7e5"), s.state.game.moves)
    }

    @Test fun typedMovesPlayOrExplain() = runTest {
        val s = setup(PlayConfig(martin, 'w', "white", HelpOpts(), Extras(typeMoves = true), "none", START_FEN, null))
        s.state.start()
        assertFalse(s.state.onTypedMove("zz"))
        assertEquals("error", s.state.feedback!!.kind)
        assertTrue(s.state.onTypedMove("Nf3"))
        assertEquals("ok", s.state.feedback!!.kind)
        assertEquals(listOf("g1f3"), s.state.game.moves)
        // While the bot thinks, a typed move becomes a premove.
        assertTrue(s.state.onTypedMove("d4"))
        assertEquals("d2", s.state.premove!!.from)
        advanceUntilIdle()
        assertEquals(listOf("g1f3", "e7e5", "d2d4"), s.state.game.moves.take(3))
    }

    @Test fun checkmateEndsSavesAndCountsTheGame() = runTest {
        val s = setup()
        val st = s.state
        st.start()
        st.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        st.onUserMove(FakeRules.info("d1h5"))
        advanceUntilIdle()
        st.onUserMove(FakeRules.info("h5f7"))
        assertEquals("1-0", st.result)
        assertEquals("checkmate", st.termination)
        assertEquals("win", st.userOutcome())
        assertTrue("gameEnd" in s.rec.sounds)
        assertFalse(st.showGameOver)
        advanceTimeBy(700)
        runCurrent()
        assertTrue(st.showGameOver)
        advanceUntilIdle()
        assertEquals(42L, st.savedId)
        val body = GmJson.parseToJsonElement(s.api.bodiesOf("POST", "/api/games").single()!!).jsonObject
        assertEquals("Ann", body["white"]!!.jsonPrimitive.content)
        assertEquals("Martin", body["black"]!!.jsonPrimitive.content)
        assertEquals("1-0", body["result"]!!.jsonPrimitive.content)
        assertEquals("martin", body["bot_id"]!!.jsonPrimitive.content)
        assertEquals("white", body["user_color"]!!.jsonPrimitive.content)
        assertEquals(listOf("vs-bot"), body["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("""{"game_id":42}""", s.api.bodiesOf("POST", "/api/adaptive/result").single())
        assertEquals(815, st.ratingUpdate!!.rating)
        assertNull(loadSavedPlayGame(s.store))
        assertTrue(st.goReview())
        assertEquals("#/review/42", s.rec.navigated.last())
    }

    @Test fun resigningAnAbortedGameDoesNotSave() = runTest {
        val s = setup()
        s.state.start()
        s.state.resign()
        assertEquals("0-1", s.state.result)
        assertEquals("resignation", s.state.termination)
        advanceUntilIdle()
        assertTrue(s.api.bodiesOf("POST", "/api/games").isEmpty())
        assertNull(s.state.savedId)
    }

    @Test fun coachExplainsOrSaysItIsUnavailable() = runTest {
        val api = FakeApi(routes("POST /api/mentor/explain" to (200 to """{"classification":"mistake","explanation":"Loses a pawn.","best_move_san":"Nf3"}""")))
        val s = setup(PlayConfig(martin, 'w', "white", HelpOpts(coach = true), Extras(), "none", START_FEN, null), api)
        s.state.start()
        assertNotNull(s.state.coach) // intro
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        assertEquals("mistake", s.state.cls[1])
        assertTrue(s.state.coach!!.text.startsWith("Loses a pawn."))
        // Mentor down: a quiet note, the game goes on.
        api.routes = routes("POST /api/mentor/explain" to (503 to """{"error":"mentor unavailable"}"""))
        s.state.onUserMove(FakeRules.info("d2d4"))
        advanceUntilIdle()
        assertEquals(testI18n.t("android.play.coachUnavailable"), s.state.coach!!.text)
        assertEquals(4, s.state.plies)
    }

    @Test fun hintsAreStaged() = runTest {
        val api = FakeApi(routes("POST /api/engine/analyze" to (200 to """{"type":"done","depth":12,"lines":[{"score":{"cp":30},"moves":["g1f3"]}]}""")))
        val s = setup(api = api)
        s.state.start()
        s.state.onHint()
        advanceUntilIdle()
        assertEquals(1, s.state.hint.stage)
        assertEquals("g1", s.state.highlights.single().square)
        assertTrue(s.state.arrows.isEmpty())
        assertEquals(1, s.state.hintsUsed)
        s.state.onHint()
        assertEquals(2, s.state.hint.stage)
        assertEquals(1, s.state.arrows.size)
        // Playing a move clears the hint.
        s.state.onUserMove(FakeRules.info("g1f3"))
        assertTrue(s.state.highlights.isEmpty())
    }

    @Test fun drawOffersNeedTwoMovesAndAreDeclinedEarly() = runTest {
        val api = FakeApi(routes("POST /api/engine/analyze" to (200 to """{"type":"done","depth":12,"lines":[{"score":{"cp":0},"moves":["g1f3"]}]}""")))
        val s = setup(api = api)
        s.state.start()
        assertFalse(s.state.canOfferDraw)
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        assertTrue(s.state.canOfferDraw)
        s.state.offerDraw()
        advanceUntilIdle()
        assertNull(s.state.result)
        assertTrue(s.rec.toasts.any { it.second == ToastKind.Info })
    }

    @Test fun browsingAndFlipping() = runTest {
        val s = setup()
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        s.state.goto(0)
        assertFalse(s.state.isLive)
        assertFalse(s.state.canMove)
        assertEquals(START_FEN, s.state.fenAt(s.state.currentPly))
        s.state.goto(99)
        assertTrue(s.state.isLive)
        s.state.flip()
        assertEquals(Side.Black, s.state.orientation)
    }

    @Test fun resumesAnUnfinishedGameWithClocks() = runTest {
        val store = tempStore()
        val saved = SavedPlayGame(
            v = 1, bot = martin, userColor = "w", colorChoice = "white", startFen = START_FEN, moves = listOf("e2e4", "e7e5"),
            opts = HelpOpts(), extras = Extras(), tcId = "5+0", clocks = SavedClocks(200_000, 250_000), takebacksUsed = 1,
        )
        val cfg = PlayConfig(martin, 'w', "white", HelpOpts(), Extras(), "5+0", START_FEN, null, resume = saved)
        val s = setup(cfg, store = store)
        s.state.start()
        assertEquals(2, s.state.plies)
        assertFalse("gameStart" in s.rec.sounds)
        assertEquals(200_000L, s.state.clock!!.timeOf(Side.White))
        assertEquals(Side.White, s.state.clock!!.running)
        assertEquals(1, s.state.takebacksUsed)
        assertTrue(s.rec.toasts.isNotEmpty())
    }

    @Test fun flagWinsOnlyWithMatingMaterial() = runTest {
        val cfg = PlayConfig(martin, 'w', "white", HelpOpts(), Extras(), "1+0", START_FEN, null)
        val s = setup(cfg)
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        // White's clock runs; let it fall.
        advanceTimeBy(61_000)
        s.state.clock!!.tick()
        assertEquals("0-1", s.state.result)
        assertEquals("timeout", s.state.termination)
    }

    @Test fun abandoningAFreshGameDiscardsIt() = runTest {
        val s = setup()
        s.state.start()
        s.state.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        assertTrue(s.state.newGameNeedsResign)
        s.state.abandonForNewGame()
        assertEquals("resignation", s.state.termination)
        val rematch = s.state.rematchConfig()
        assertEquals('w', rematch.userColor)
        assertEquals("martin", rematch.bot.id)
    }
}
