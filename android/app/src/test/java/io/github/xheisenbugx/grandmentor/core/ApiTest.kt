package io.github.xheisenbugx.grandmentor.core

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ApiTest {
    @Test fun parsesStatusAndBody() {
        assertEquals(ApiResponse(200, """{"ok":true}"""), parseReply("200\n{\"ok\":true}"))
        // Bodies may contain newlines; only the first one separates the status.
        assertEquals(ApiResponse(201, "a\nb"), parseReply("201\na\nb"))
        assertEquals(ApiResponse(204, ""), parseReply("204\n"))
        assertEquals(ApiResponse(500, ""), parseReply("garbage"))
    }

    @Test fun okRange() {
        assertTrue(ApiResponse(200, "").ok)
        assertTrue(ApiResponse(299, "").ok)
        assertFalse(ApiResponse(404, "").ok)
    }

    @Test fun errorTextPrefersTheServerMessage() {
        assertEquals("Partida no encontrada", errorText(ApiResponse(404, """{"error":"Partida no encontrada"}""")))
        assertEquals("plain", errorText(ApiResponse(500, "plain")))
        assertEquals("HTTP 502", errorText(ApiResponse(502, "")))
    }

    @Test fun nativeApiPassesMethodPathLanguageAndBody() = runTest {
        val seen = mutableListOf<List<String?>>()
        var lang = "en"
        val api = NativeApi({ lang }, StandardTestDispatcher(testScheduler)) { m, p, l, b ->
            seen += listOf(m, p, l, b)
            "200\n[{\"id\":\"martin\",\"name\":\"Martin\",\"elo\":250,\"extra\":1}]"
        }
        val bots: List<Bot> = api.get("/api/bots")
        assertEquals("martin", bots.single().id)
        assertEquals(250, bots.single().elo)
        lang = "es"
        api.call("POST", "/api/x", "{}")
        assertEquals(listOf("GET", "/api/bots", "en", null), seen[0])
        assertEquals(listOf("POST", "/api/x", "es", "{}"), seen[1])
    }

    @Test fun non2xxThrowsWithTheMessage() = runTest {
        val api = NativeApi({ "en" }, StandardTestDispatcher(testScheduler)) { _, _, _, _ -> "400\n{\"error\":\"bad fen\"}" }
        try {
            api.get<Health>("/api/health")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertEquals("bad fen", e.message)
        }
    }
}
