package io.github.xheisenbugx.grandmentor.ui.puzzles

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.board.HighlightKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PuzzleRunnerTest {
    // Black to move in the FEN; black plays e7e5, the solver (White) answers d1h5, black b8c6, Qxf7#.
    private val puzzle = Puzzle("p1", "start b", listOf("e7e5", "d1h5", "b8c6", "h5f7"), 1500)
    private val rules = FakeRules(listOf("e7e5", "d1h5", "b8c6", "h5f7", "f1c4", "a2a3", "h5e8"), mates = setOf("h5f7", "h5e8"))

    private class Log {
        val events = mutableListOf<String>()
        val sounds = mutableListOf<String>()
        val moves = mutableListOf<Triple<String, Side, Boolean>>()
    }

    private fun TestScope.runner(log: Log, opts: RunnerOpts = RunnerOpts()) = PuzzleRunner(
        backgroundScope,
        RunnerHooks(
            onReady = { log.events += "ready" },
            onCorrect = { log.events += "correct" },
            onWrong = { log.events += "wrong:$it" },
            onSolved = { log.events += "solved" },
            onSolutionDone = { log.events += "solutionDone" },
            onError = { log.events += "error:$it" },
        ),
        opts,
        rules,
        { log.sounds += it },
        { m, side, mine -> log.moves += Triple(m.uci, side, mine) },
    )

    private fun mv(uci: String) = MoveInfo(uci, uci, uci.take(2), uci.substring(2, 4))

    @Test fun playsTheSetUpMoveThenWaitsForTheUser() = runTest {
        val log = Log()
        val r = runner(log)
        assertTrue(r.load(puzzle))
        assertEquals(RunnerState.Intro, r.state)
        assertEquals(Side.White, r.userColor)
        assertEquals(Side.White, r.orientation)
        assertTrue("view-only during the intro", r.legal.isEmpty())
        advanceTimeBy(549)
        runCurrent()
        assertEquals(RunnerState.Intro, r.state)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(RunnerState.User, r.state)
        assertEquals(listOf("ready"), log.events)
        assertEquals(Triple("e7e5", Side.Black, false), log.moves.single())
        assertEquals("e7" to "e5", r.lastMove)
        assertTrue(r.legal.isNotEmpty())
        r.destroy()
    }

    @Test fun correctMovesGetARepliedAndTheLastOneSolves() = runTest {
        val log = Log()
        val r = runner(log)
        r.load(puzzle)
        advanceTimeBy(600)
        assertTrue(r.handleMove(mv("d1h5")))
        assertEquals(RunnerState.Reply, r.state)
        assertEquals(HighlightKind.Good, r.highlights.single().kind)
        assertEquals("best", r.badges.single().classification)
        assertEquals(listOf("correct"), log.sounds)
        assertFalse("no input while the opponent replies", r.handleMove(mv("h5f7")))
        advanceTimeBy(400)
        assertEquals(RunnerState.User, r.state)
        assertTrue(r.highlights.isEmpty())
        assertEquals(listOf("e7e5", "d1h5", "b8c6"), log.moves.map { it.first })
        assertEquals(listOf(false, true, false), log.moves.map { it.third })
        r.handleMove(mv("h5f7"))
        assertEquals(RunnerState.Solved, r.state)
        assertEquals(listOf("ready", "correct", "ready", "solved"), log.events)
    }

    @Test fun anyMateCountsOnTheLastMove() = runTest {
        val log = Log()
        val r = runner(log)
        r.load(puzzle)
        advanceTimeBy(600)
        r.handleMove(mv("d1h5"))
        advanceTimeBy(400)
        r.handleMove(mv("h5e8"))
        assertEquals(RunnerState.Solved, r.state)
    }

    @Test fun aWrongMoveShowsThenGoesBack() = runTest {
        val log = Log()
        val r = runner(log)
        r.load(puzzle)
        advanceTimeBy(600)
        val before = r.fen
        r.handleMove(mv("a2a3"))
        assertEquals(RunnerState.Wrong, r.state)
        assertEquals(HighlightKind.Bad, r.highlights.single().kind)
        assertEquals("miss", r.badges.single().classification)
        assertEquals(listOf("wrong"), log.sounds)
        assertTrue(r.fen != before)
        advanceTimeBy(700)
        assertEquals(RunnerState.User, r.state)
        assertEquals(before, r.fen)
        assertFalse("the take-back is silent", r.boardSounds)
        assertEquals("e7" to "e5", r.lastMove)
        assertEquals(listOf("ready", "wrong:a2a3"), log.events)
    }

    @Test fun withoutRetryAWrongMoveFails() = runTest {
        val r = runner(Log(), RunnerOpts(firstMoveDelay = 320, replyDelay = 260, allowRetry = false))
        r.load(puzzle)
        advanceTimeBy(400)
        r.handleMove(mv("f1c4"))
        advanceTimeBy(700)
        assertEquals(RunnerState.Failed, r.state)
        assertTrue(r.legal.isEmpty())
    }

    @Test fun hintsHaveTwoStages() = runTest {
        val r = runner(Log())
        r.load(puzzle)
        assertEquals("no hint before the user's turn", 0, r.hint())
        advanceTimeBy(600)
        assertEquals(1, r.hint())
        assertEquals(HighlightKind.Hint, r.highlights.single().kind)
        assertEquals("d1", r.highlights.single().square)
        assertTrue(r.arrows.isEmpty())
        assertEquals("puzzles.pieces.q", r.hintPieceKey())
        assertEquals(2, r.hint())
        assertEquals("d1", r.arrows.single().from)
        assertEquals(2, r.hint())
        r.destroy()
    }

    @Test fun solutionPlaysTheRestThenReportsDone() = runTest {
        val log = Log()
        val r = runner(log)
        r.load(puzzle)
        advanceTimeBy(600)
        r.showSolution()
        assertEquals(RunnerState.Solution, r.state)
        advanceTimeBy(350 + 850 * 3 + 10)
        assertEquals(RunnerState.Shown, r.state)
        assertEquals("solutionDone", log.events.last())
        assertEquals(listOf("e7e5", "d1h5", "b8c6", "h5f7"), log.moves.map { it.first })
        // The user's last move is drawn as a green arrow.
        assertEquals("h5", r.arrows.single().from)
    }

    @Test fun retryReloadsAndBadPuzzlesReportErrors() = runTest {
        val log = Log()
        val r = runner(log)
        assertFalse(r.load(Puzzle("x", "fen", listOf("e7e5"))))
        assertEquals("error:puzzles.errors.loadFailed", log.events.last())
        assertEquals(RunnerState.Broken, r.state)
        // A set-up move the rules reject.
        r.load(Puzzle("y", "fen", listOf("zzzz", "d1h5")))
        advanceTimeBy(600)
        assertEquals("error:puzzles.errors.illegalMove", log.events.last())
        r.load(puzzle)
        advanceTimeBy(600)
        r.handleMove(mv("d1h5"))
        r.retry()
        assertEquals(RunnerState.Intro, r.state)
        advanceTimeBy(600)
        assertEquals(RunnerState.User, r.state)
        r.flip()
        assertEquals(Side.Black, r.orientation)
        r.destroy()
        assertEquals(RunnerState.Dead, r.state)
    }

    @Test fun userFirstPuzzlesStartAtOnce() = runTest {
        val log = Log()
        val r = runner(log)
        r.load(Puzzle("m", "fen", listOf("e7e5"), userFirst = true))
        assertEquals(Side.Black, r.userColor)
        advanceTimeBy(130)
        assertEquals(RunnerState.User, r.state)
        assertTrue(log.moves.isEmpty())
        r.handleMove(mv("e7e5"))
        assertEquals(RunnerState.Solved, r.state)
    }
}
