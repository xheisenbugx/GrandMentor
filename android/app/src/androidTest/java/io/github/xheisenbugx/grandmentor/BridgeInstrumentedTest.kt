package io.github.xheisenbugx.grandmentor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.core.BackendState
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.Health
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.errorText
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.analysis.GameRecord
import io.github.xheisenbugx.grandmentor.ui.play.Training
import io.github.xheisenbugx.grandmentor.ui.play.learnDouble
import io.github.xheisenbugx.grandmentor.ui.play.starter
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real Rust backend on a device: start-up, the localized API and live analysis. */
@RunWith(AndroidJUnit4::class)
class BridgeInstrumentedTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as GrandMentorApp

    private fun ready() = runBlocking {
        withTimeout(30_000) { app.services.backend.state.first { it !is BackendState.Starting } }
    }

    @Test fun startsAndServesTheApi() = runBlocking {
        val s = ready()
        assertTrue("backend: $s", s is BackendState.Ready)
        val health: Health = app.services.backend.api.get("/api/health")
        assertTrue(health.ok)
        assertTrue(health.engines >= 1)
        val bots: List<Bot> = app.services.backend.api.get("/api/bots")
        assertTrue(bots.size >= 5)
    }

    @Test fun apiIsLocalized() = runBlocking {
        ready()
        val before = app.services.settings.value.language
        try {
            app.services.settings.update { it.copy(language = "en") }
            app.language.first { it == Language.En }
            val en = app.services.backend.api.call("GET", "/api/games/999999")
            app.services.settings.update { it.copy(language = "es") }
            app.language.first { it == Language.Es }
            val es = app.services.backend.api.call("GET", "/api/games/999999")
            assertEquals(404, en.status)
            assertEquals(404, es.status)
            // Same error, in the request language.
            assertNotEquals(errorText(en), errorText(es))
        } finally {
            app.services.settings.update { it.copy(language = before) }
        }
    }

    @Test fun chessRulesRunNatively() {
        val g = io.github.xheisenbugx.grandmentor.chess.Game.of(moves = listOf("e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#"))!!
        assertEquals(7, g.ply)
        assertTrue(g.state.checkmate)
        assertEquals("Qxf7#", g.history.last().san)
        assertEquals(20, io.github.xheisenbugx.grandmentor.chess.Game.of()!!.legal.size)
    }

    @Test fun trainingPlaysRealLegalMoves() {
        val board = Game.of(starter.fen)!!
        val position = board.play(Training(starter).move(board)!!)!!
        assertEquals(starter.side, position.turn.code)
        assertTrue(position.play("g8f6")!!.play("h5f7")!!.state.checkmate)
        assertTrue(position.play(starter.answer)!!.legal.none { it.san == "Qxf7#" })

        val record = GameRecord(userColor = "white", moves = listOf("f2f4", "d7d5", "g1f3"))
        val profile = learnDouble(listOf(record))!!
        assertEquals("f2f4", profile.choose(Game.of()!!))
        assertEquals("g1f3", profile.choose(Game.of(moves = record.moves.take(2))!!))
        val unseen = Game.of(moves = listOf("f2f4", "c7c5"))!!
        val rng = Random(47)
        val choices = List(100) { profile.choose(unseen, rng) }
        assertTrue(choices.any { it == null })
        assertTrue(choices.any { it != null })
        assertTrue(choices.filterNotNull().all { unseen.findLegal(it) != null })
    }

    @Test fun liveAnalysisFindsAMove() = runBlocking {
        ready()
        val session = EngineSession.open()!!
        try {
            session.analyze("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", depth = 10)
            val done = withTimeout(20_000) { session.messages.first { it["type"]?.jsonPrimitive?.content == "done" } }
            val info = SearchInfo.of(done)
            assertTrue(info.depth >= 10)
            assertTrue(info.best!!.moves.isNotEmpty())
        } finally {
            session.close()
        }
    }
}
