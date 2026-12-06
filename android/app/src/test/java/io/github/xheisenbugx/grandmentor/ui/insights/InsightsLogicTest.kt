package io.github.xheisenbugx.grandmentor.ui.insights

import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.core.GmJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class InsightsLogicTest {
    /** The example of docs/CONTRACT.md "GET /api/insights" (plus an unknown field). */
    private val sample = """
        { "games_analyzed": 9, "min_games": 3, "ready": true, "total_games": 12, "unreviewed": 3, "reviewable": 3,
          "weaknesses": [{ "id": "hanging_pieces", "title": "Leaving pieces unprotected", "explanation": "…", "count": 28, "games": 8, "score": 4.1,
            "theme": "fork",
            "examples": [{ "game_id": 7, "ply": 19, "fen": "r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3", "move_uci": "d1d3", "move_san": "Qd3",
                           "best_uci": "b5c4", "best_san": "bxc4", "color": "white", "classification": "blunder" }],
            "drill": { "href": "#/drills/hanging", "label": "Practice spotting hanging pieces" } }],
          "phases": [{ "phase": "opening", "moves": 90, "inaccuracies": 15, "mistakes": 5, "blunders": 4 },
                     { "phase": "endgame", "moves": 0, "inaccuracies": 0, "mistakes": 0, "blunders": 0 }],
          "hanging": [{ "piece": "pawn", "count": 13 }], "tactics": [{ "theme": "hangingPiece", "count": 5 }],
          "accuracy_trend": [{ "game_id": 3, "date": "2026-11-01T10:00:00Z", "accuracy": 72.6, "outcome": "win", "color": "white" }],
          "average_accuracy": 73.8,
          "by_color": { "white": { "games": 6, "wins": 2, "losses": 4, "draws": 0, "accuracy": 73.0 } },
          "by_opening": [{ "name": "Italian Game", "games": 2, "wins": 1, "losses": 1, "draws": 0, "accuracy": 72.4 }],
          "conversion": { "winning_games": 3, "converted": 2,
                          "failed": [{ "game_id": 9, "ply": 41, "fen": "8/8/8/8/8/8/8/K6k w - - 0 1", "color": "white", "outcome": "draw", "best_cp": 1250 }] },
          "time_trouble": null, "future_field": [1, 2] }
    """.trimIndent()

    @Test fun decodesTheContractExample() {
        val d = GmJson.decodeFromString<Insights>(sample)
        assertTrue(d.ready)
        assertEquals(3, d.reviewable)
        assertEquals("blunder", d.weaknesses.single().examples.single().classification)
        assertEquals("#/drills/hanging", d.weaknesses.single().drill?.href)
        assertEquals(6, d.byColor["white"]?.games)
        assertEquals(1250, d.conversion.failed.single().bestCp)
        assertNull(d.timeTrouble)
        assertEquals(3, GmJson.decodeFromString<Insights>("{}").minOrDefault)
    }

    @Test fun derivedNumbers() {
        val d = GmJson.decodeFromString<Insights>(sample)
        // (5 + 4) costly moves over 9 games.
        assertEquals(1.0, errorsPerGame(d)!!, 0.0)
        assertNull(errorsPerGame(Insights()))
        assertEquals(26.7, Math.round(d.phases[0].rate * 10) / 10.0, 0.0)
        assertEquals(0.0, d.phases[1].rate, 0.0)
        assertEquals("+12.5", advantageLabel(1250) { it.toString() })
        assertEquals("M", advantageLabel(10000) { it.toString() })
    }

    @Test fun moveNumbersAndLinks() {
        assertEquals("3…", moveNumber("r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3"))
        assertEquals("1.", moveNumber("8/8/8/8/8/8/8/K6k w - - 0 1"))
        assertEquals("1.", moveNumber("garbage"))
        assertEquals("#/review/7?ply=19", momentHref(7, 19))
    }

    @Test fun boardGeometry() {
        assertEquals(0 to 7, squareXY("a1", flip = false))
        assertEquals(7 to 0, squareXY("a1", flip = true))
        assertEquals(4 to 4, squareXY("e4", flip = false))
        assertNull(squareXY("z9", false))
        val pieces = fenPieces("8/8/8/8/8/8/8/K6k w - - 0 1", flip = false)
        assertEquals(listOf(Triple("wK", 0, 7), Triple("bK", 7, 7)), pieces)
        assertEquals(listOf(Triple("wK", 7, 0), Triple("bK", 0, 0)), fenPieces("8/8/8/8/8/8/8/K6k w - - 0 1", flip = true))
        assertEquals(32, fenPieces("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", false).size)
    }

    @Test fun chartRanges() {
        assertEquals(0.0 to 100.0, chartRange(listOf(50.0, 60.0), 0.0, 100.0))
        // Padded by max(10, 12% of the spread) and rounded out to tens.
        assertEquals(1480.0 to 1630.0, chartRange(listOf(1500.0, 1612.0), null, null))
        assertEquals(1490.0 to 1510.0, chartRange(listOf(1500.0), null, null))
        assertEquals(0, nearestIndex(0f, 5, 10f, 110f))
        assertEquals(2, nearestIndex(60f, 5, 10f, 110f))
        assertEquals(4, nearestIndex(500f, 5, 10f, 110f))
        assertEquals(0, nearestIndex(50f, 1, 10f, 110f))
    }

    private class ReviewApi(private val ids: MutableList<Long?>, private val failWith: Int? = null) : Api {
        var calls = 0
        override suspend fun call(method: String, path: String, body: String?): ApiResponse {
            calls++
            assertEquals("POST", method)
            assertEquals("/api/insights/review-next", path)
            assertEquals("""{"skip":[]}""", body)
            if (failWith != null) return ApiResponse(failWith, """{"error":"busy"}""")
            val id = ids.removeAt(0)
            return ApiResponse(200, """{"game_id":${id ?: "null"},"remaining":${ids.size}}""")
        }
    }

    @Test fun reviewBatchStopsAtTheTotalOrWhenNothingIsLeft() = runBlocking {
        val api = ReviewApi(mutableListOf(1, 2, 3, 4))
        val b = ReviewBatch(total = 2)
        runReviewBatch(api, b)
        assertEquals(2, b.done)
        assertEquals(2, api.calls)
        val api2 = ReviewApi(mutableListOf(5, null))
        val b2 = ReviewBatch(total = 10)
        runReviewBatch(api2, b2)
        assertEquals(1, b2.done)
        assertEquals(2, api2.calls)
    }

    @Test fun reviewBatchReportsBusy() = runBlocking {
        try {
            runReviewBatch(ReviewApi(mutableListOf(), failWith = 409), ReviewBatch(3))
            fail("expected 409")
        } catch (e: ApiException) {
            assertEquals(409, e.status)
        }
    }
}
