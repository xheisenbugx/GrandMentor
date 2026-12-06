package io.github.xheisenbugx.grandmentor.core

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.LinkedList

private class FakeTransport(private val openId: Long = 7) : EngineTransport {
    val sent = mutableListOf<String>()
    val queue = LinkedList<String?>()
    var closed = mutableListOf<Long>()
    override fun open() = openId
    override fun send(session: Long, message: String) { sent += message }
    override fun poll(session: Long, timeoutMs: Long): String? = if (queue.isEmpty()) null else queue.poll()
    override fun close(session: Long) { closed += session }
}

class EngineSessionTest {
    @Test fun noFreeSlotGivesNull() {
        assertNull(EngineSession.open(FakeTransport(openId = 0)))
    }

    @Test fun analyzeSendsTheSocketMessage() {
        val t = FakeTransport()
        val s = EngineSession.open(t)!!
        val id = s.analyze("8/8/8/8/8/8/8/K6k w - - 0 1", multipv = 2, movetimeMs = 500)
        s.stop()
        val msg = GmJson.parseToJsonElement(t.sent[0]).jsonObject
        assertEquals("analyze", msg["type"]!!.jsonPrimitive.content)
        assertEquals(id.toString(), msg["id"]!!.jsonPrimitive.content)
        assertEquals("2", msg["multipv"]!!.jsonPrimitive.content)
        assertEquals("500", msg["movetime_ms"]!!.jsonPrimitive.content)
        assertTrue("depth" !in msg)
        assertEquals("""{"type":"stop"}""", t.sent[1])
    }

    @Test fun messagesSkipTimeoutsAndBadJson() = runTest {
        val t = FakeTransport()
        t.queue.addAll(listOf(null, "not json", """{"type":"info","depth":3}""", null, """{"type":"done","depth":9,"lines":[{"score":{"cp":34},"moves":["e2e4"],"san":["e4"]}]}"""))
        val s = EngineSession.open(t, StandardTestDispatcher(testScheduler))!!
        val got = s.messages.take(2).toList()
        assertEquals(listOf("info", "done"), got.map { it["type"]!!.jsonPrimitive.content })
        val done = SearchInfo.of(got[1])
        assertEquals(9, done.depth)
        assertEquals("+0.34", done.best!!.score.label())
        assertEquals("e4", done.best!!.san.first())
    }

    @Test fun closeIsIdempotentAndStopsSending() = runTest {
        val t = FakeTransport()
        val s = EngineSession.open(t, StandardTestDispatcher(testScheduler))!!
        s.close()
        s.close()
        s.ping()
        assertEquals(listOf(7L), t.closed)
        assertTrue(t.sent.isEmpty())
        assertTrue(s.isClosed)
    }

    @Test fun scoreLabels() {
        assertEquals("+0.00", Score(cp = 0).label())
        assertEquals("-1.20", Score(cp = -120).label())
        assertEquals("#3", Score(mate = 3).label())
        assertEquals("#-2", Score(mate = -2).label())
    }

    @Test fun firstDoneEndsTheWait() = runTest {
        val t = FakeTransport()
        t.queue.addAll(listOf("""{"type":"info"}""", """{"type":"error","error":"bad fen"}"""))
        val s = EngineSession.open(t, StandardTestDispatcher(testScheduler))!!
        val end = s.messages.first { it["type"]!!.jsonPrimitive.content != "info" }
        assertEquals("bad fen", SearchInfo.of(end).error)
    }
}
