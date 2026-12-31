package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.ui.analysis.GameRecord
import io.github.xheisenbugx.grandmentor.ui.analysis.GameReview
import io.github.xheisenbugx.grandmentor.ui.analysis.MoveReview
import io.github.xheisenbugx.grandmentor.ui.analysis.ReviewSession
import io.github.xheisenbugx.grandmentor.ui.insights.Example
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingTest {
    private val rules = FakeRules()
    private val game = Game.of(moves = listOf("e2e4", "e7e5", "a2a3"), rules = rules)!!
    private val cfg = PlayConfig(martin, 'w', "white", HelpOpts(coach = true), Extras(), "none", START_FEN, null)

    @Test fun personalChallengeReplaysOnlyAnExactPredecessor() {
        val e = Example(42, 3, game.state.fens[2], "a2a3", bestUci = "g1f3")
        val first = challenge(e, game, rules)!!
        assertEquals("e7e5", first.lead)
        assertEquals(game.state.fens[1], first.fen)
        assertEquals(2, first.targetPly)
        val next = challenge(e.copy(gameId = 43), null, rules)!!
        assertNull(next.lead)
        assertEquals(next, Goal(null, listOf(first, next)).next(Progress(solved = listOf(first.id))))
        assertNull(challenge(e.copy(bestUci = "a2a3"), game, rules))
        assertNull(challenge(e.copy(bestUci = "a1h8"), game, rules))
        assertNull(challenge(e.copy(color = "black"), game, rules))
    }

    @Test fun onlyConfirmedSolutionsCountAndResumeKeepsTheChallenge() = runTest {
        val store = tempStore()
        val mode = Training(Challenge("42", START_FEN, 'w', "e2e4"))
        val state = PlayGameState(cfg.copy(training = mode, extras = Extras(confirmMove = true)),
            GameEnv(FakeApi(), store, this, { testI18n }, rules = rules, now = { 0L }))
        state.start()
        state.onUserMove(FakeRules.info("e2e4"))
        assertTrue(store.progress().solved.isEmpty())
        state.confirmPending()
        assertEquals(listOf("42"), store.progress().solved)
        assertEquals(mode, loadSavedPlayGame(store)?.training)
        state.dispose()
    }

    @Test fun doubleUsesMySideAndExcludesItsOwnGames() = runTest {
        val record = GameRecord(userColor = "white", moves = listOf("e2e4", "e7e5"))
        val excluded = record.copy(tags = listOf("double"))
        assertNull(learnDouble(listOf(excluded), rules))
        val profile = learnDouble(listOf(excluded, record), rules)!!
        assertEquals(1, profile.games)
        assertEquals(1, profile.moves)
        assertEquals("e2e4", profile.choose(Game.of(rules = rules)!!))
        assertNull(profile.choose(game))
        val api = FakeApi()
        val store = tempStore()
        val state = PlayGameState(cfg.copy(userColor = 'b', training = Training(double = profile)),
            GameEnv(api, store, this, { testI18n }, rules = rules, now = { 0L }))
        state.start()
        advanceUntilIdle()
        assertEquals(listOf("e2e4"), state.game.moves)
        assertTrue(api.bodiesOf("POST", "/api/bot/move").isEmpty())
        assertEquals(profile, loadSavedPlayGame(store)?.training?.double)
        assertTrue("double" in state.saveBody().tags)
        assertNull(state.saveBody().botId)
        state.dispose()
    }

    @Test fun tournamentResumesAndRecordsExactlyOneResultOutsideAdaptiveRatings() = runTest {
        val store = tempStore()
        val api = FakeApi(mapOf(
            "POST /api/bot/move" to (200 to """{"uci":"e7e5"}"""),
            "POST /api/games" to (200 to """{"id":3}"""),
        ))
        val env = GameEnv(api, store, this, { testI18n }, rules = rules, now = { 0L })
        val match = PlayGameState(cfg.copy(training = Training(fixture = "1-1")), env)
        match.start()
        match.onUserMove(FakeRules.info("e2e4"))
        advanceUntilIdle()
        match.dispose()
        val saved = loadSavedPlayGame(store)!!
        val resumed = PlayGameState(cfg.copy(resume = saved), env)
        assertTrue(resumed.career)
        resumed.start()
        resumed.resign()
        resumed.resign()
        advanceUntilIdle()
        assertEquals(2, store.progress().round)
        assertEquals(1, store.progress().rivals[martin.id]?.losses)
        assertTrue(api.bodiesOf("POST", "/api/adaptive/result").isEmpty())
        assertEquals(1, api.bodiesOf("POST", "/api/games").size)
        assertTrue("career" in resumed.saveBody().tags)
        resumed.dispose()
    }

    @Test fun tournamentsTrackRivalsAndRejectReplayedFixtures() {
        val first = Progress().finish("1-1", "a", "win")
        assertEquals(first, first.finish("1-1", "a", "win"))
        val second = first.finish("1-2", "b", "draw")
        val won = second.finish("1-3", "c", "draw")
        assertEquals(2, won.division)
        assertEquals(1, won.cups)
        assertEquals(0, won.points)
        val lost = won.finish("2-1", "a", "loss").finish("2-2", "b", "loss").finish("2-3", "c", "win")
        assertEquals(2, lost.division)
        assertEquals("3-1", lost.fixture)
        assertEquals(Rivalry(1, 0, 1), lost.rivals["a"])
        assertEquals(3, second.copy(division = 3).finish("1-3", "c", "win").division)
    }

    @Test fun readsChessNotationWithoutMarkdown() {
        val spoken = spokenTip("**Qxf7#** Nf3 exd5", testI18n)
        assertTrue(spoken, spoken.contains("queen", ignoreCase = true))
        assertTrue(spoken, spoken.contains("knight", ignoreCase = true))
        assertTrue(spoken, spoken.contains("pawn", ignoreCase = true))
        assertFalse(spoken.contains("*"))
        assertFalse(spoken.contains("#"))
    }

    @Test fun voiceIsOptInAndStopsOnLeaving() = runTest {
        val spoken = mutableListOf<String>()
        var cancelled = false
        val env = GameEnv(FakeApi(), tempStore(), this, { testI18n }, rules = rules,
            speak = { spoken += it }, silence = { cancelled = true })
        val state = PlayGameState(cfg, env)
        state.start()
        assertTrue(spoken.isEmpty())
        state.readTip()
        assertFalse(state.voice)
        assertEquals(1, spoken.size)
        state.toggleVoice()
        assertEquals(2, spoken.size)
        state.dispose()
        assertTrue(cancelled)
        assertTrue(PlayGameState(cfg, env).voice)
    }

    @Test fun quizHidesAnswersSkipsOpponentAndDoesNotCreditReveals() = runTest {
        val moves = game.history.mapIndexed { i, m ->
            MoveReview(i + 1, m.san, m.uci, if (i == 1) "black" else "white", game.state.fens[i],
                game.state.fens[i + 1], bestMoveUci = "g1f3", bestMoveSan = "Nf3", classification = "mistake", explanation = "secret")
        }
        val s = ReviewSession(1, GameRecord(userColor = "white"), GameReview(moves = moves), this, FakeApi(),
            { testI18n }, { "san" }, {}, { error("no engine") }, rules)
        s.start(null)
        assertEquals(listOf(1, 3), s.questions)
        s.nextQuestion()
        assertEquals(START_FEN, s.boardFen)
        assertFalse(s.retry!!.text.contains("Nf3"))
        assertTrue(s.arrows.isEmpty())
        s.nextQuestion()
        assertEquals(0, s.question)
        s.onBoardMove(FakeRules.info("g1f3"))
        s.nextQuestion()
        assertEquals(3, s.ply)
        s.retryAnswer()
        s.nextQuestion()
        assertFalse(s.inQuiz)
        assertEquals(1, s.solvedCount)
        assertNull(s.retry)
        s.dispose()
    }
}
