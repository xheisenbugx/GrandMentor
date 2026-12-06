package io.github.xheisenbugx.grandmentor.ui.game

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameWidgetsTest {
    @Test fun clockFormatMatchesWeb() {
        assertEquals("5:00", formatClock(300_000))
        assertEquals("1:00:00", formatClock(3_600_000))
        assertEquals("1:02:03", formatClock(3_723_000))
        assertEquals("0:09.9", formatClock(9_950))
        assertEquals("0:09", formatClock(9_950, tenths = false))
        assertEquals("0:00.0", formatClock(-5))
        assertEquals("0:10", formatClock(10_000))
    }

    @Test fun figurineSan() {
        assertEquals("♘f3", formatSan("Nf3", "figurine"))
        assertEquals("e8=♕+", formatSan("e8=Q+", "figurine"))
        assertEquals("O-O", formatSan("O-O", "figurine"))
        assertEquals("Nf3", formatSan("Nf3", "san"))
    }

    @Test fun clockRunsPressesAndFlags() {
        var t = 0L
        val clock = ClockState(60_000, incrementMs = 2_000, now = { t })
        var flagged: Side? = null
        val low = mutableListOf<Side>()
        clock.onFlag = { flagged = it }
        clock.onLowTime = { low += it }
        clock.start(Side.White)
        t = 5_000
        assertEquals(55_000, clock.timeOf(Side.White))
        clock.press()
        assertEquals(Side.Black, clock.running)
        assertEquals(57_000, clock.timeOf(Side.White))
        t = 55_000
        clock.tick()
        assertEquals(listOf(Side.Black), low)
        assertNull(flagged)
        t = 70_000
        clock.tick()
        assertEquals(Side.Black, flagged)
        assertNull(clock.running)
        assertEquals(0, clock.timeOf(Side.Black))
        clock.start(Side.White) // no-op once flagged
        assertNull(clock.running)
    }

    @Test fun clockPauseResumeAndLowThreshold() {
        var t = 0L
        val clock = ClockState(600_000, 300_000, now = { t })
        assertEquals(20_000, clock.lowMs)
        clock.start(Side.Black)
        t = 1_000
        clock.pause()
        t = 50_000
        assertEquals(299_000, clock.timeOf(Side.Black))
        clock.resume()
        assertEquals(Side.Black, clock.running)
        t = 50_250
        assertTrue(clock.nextDelay() in 16..1000)
        clock.setTimes(white = 1_000)
        assertEquals(1_000, clock.times().first)
    }

    @Test fun capturesFromFen() {
        val start = captures(START_FEN)
        assertTrue(start.getValue(Side.White).groups.isEmpty())
        assertEquals(0, start.getValue(Side.White).lead)
        // White has taken a knight and a pawn, Black a pawn.
        val fen = "r1bqkbnr/ppp1pppp/8/8/8/8/PPPP1PPP/RNBQKBNR w KQkq - 0 1"
        val caps = captures(fen)
        assertEquals(listOf('p' to 1, 'n' to 1), caps.getValue(Side.White).groups)
        assertEquals(Side.Black, caps.getValue(Side.White).capturedSide)
        assertEquals(3, caps.getValue(Side.White).lead)
        assertEquals(listOf('p' to 1), caps.getValue(Side.Black).groups)
        assertEquals(0, caps.getValue(Side.Black).lead)
    }

    @Test fun graphPlyMapping() {
        assertEquals(-1, plyAt(10f, 100f, 0, 4f))
        assertEquals(0, plyAt(0f, 100f, 11, 4f))
        assertEquals(10, plyAt(100f, 100f, 11, 4f))
        assertEquals(5, plyAt(50f, 100f, 11, 4f))
        assertEquals("start", plyLabel(0, listOf("e4"), "start"))
        assertEquals("1. e4", plyLabel(1, listOf("e4", "e5"), "start"))
        assertEquals("1… e5", plyLabel(2, listOf("e4", "e5"), "start"))
    }
}
