package io.github.xheisenbugx.grandmentor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.BackendState
import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.Health
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.errorText
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.get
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
        withTimeout(30_000) { app.backend.state.first { it !is BackendState.Starting } }
    }

    @Test fun startsAndServesTheApi() = runBlocking {
        val s = ready()
        assertTrue("backend: $s", s is BackendState.Ready)
        val health: Health = app.backend.api.get("/api/health")
        assertTrue(health.ok)
        assertTrue(health.engines >= 1)
        val bots: List<Bot> = app.backend.api.get("/api/bots")
        assertTrue(bots.size >= 5)
    }

    @Test fun apiIsLocalized() = runBlocking {
        ready()
        val before = app.language.value
        try {
            app.setLanguage(Language.En)
            val en = app.backend.api.call("GET", "/api/games/999999")
            app.setLanguage(Language.Es)
            val es = app.backend.api.call("GET", "/api/games/999999")
            assertEquals(404, en.status)
            assertEquals(404, es.status)
            // Same error, in the request language.
            assertNotEquals(errorText(en), errorText(es))
        } finally {
            app.setLanguage(before)
        }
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
