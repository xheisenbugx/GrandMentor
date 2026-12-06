package io.github.xheisenbugx.grandmentor.ui.nav

import androidx.compose.runtime.saveable.SaverScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class RouterTest {
    @Test fun parsesWebHrefs() {
        val r = Route.parse("#/analysis?fen=8%2F8%2F8%2F8%2F8%2F8%2F8%2FK6k%20w%20-%20-%200%201&x=1")
        assertEquals("/analysis", r.path)
        assertEquals("8/8/8/8/8/8/8/K6k w - - 0 1", r.query["fen"])
        assertEquals("/", Route.parse("#/").path)
        assertEquals("/learn/basics/l1", Route.parse("learn/basics/l1").path)
        // A '+' in a query value stays a plus (time controls like 5+3).
        assertEquals("5+3", Route.parse("#/play?tc=5+3").query["tc"])
    }

    @Test fun matchesTheWebRouteTable() {
        assertEquals(Match("play", "play", "nav.routes.play", mapOf("botId" to "martin")), match(Route.parse("#/play/martin")))
        assertEquals("rush", match(Route.parse("#/puzzles/rush"))!!.params["mode"])
        assertEquals("lesson", match(Route.parse("#/learn/c1/l2"))!!.page)
        assertEquals("analysis", match(Route.parse("#/review/12"))!!.nav)
        assertEquals("q", match(Route.parse("#/openings/x?tab=q"))!!.params.let { it["tab"] })
        assertNull(match(Route.parse("#/nope/1/2/3")))
    }

    @Test fun backStackTabsResetAndHomeStays() {
        val nav = Navigator()
        nav.go("#/learn")
        nav.go("#/learn/basics")
        nav.go("#/learn/basics/l1")
        assertEquals(4, nav.stack.size)
        nav.tab("/puzzles")
        assertEquals(listOf("/", "/puzzles"), nav.stack.map { it.path })
        assertTrue(nav.back())
        assertFalse(nav.back())
        nav.go("#/")
        assertEquals(1, nav.stack.size)
        nav.go("#/analysis?fen=x")
        nav.replace("#/editor")
        assertEquals("/editor", nav.current.path)
    }

    @Test fun linksToATabRootPushSoBackReturns() {
        val nav = Navigator()
        nav.tab("/insights")
        nav.go("#/repertoire")
        assertEquals(listOf("/", "/insights", "/repertoire"), nav.stack.map { it.path })
        assertTrue(nav.back())
        assertEquals("/insights", nav.current.path)
        // Home from a link still resets, and the tab bar still resets to the tab.
        nav.go("#/library")
        nav.go("#/")
        assertEquals(listOf("/"), nav.stack.map { it.path })
        nav.tab("/more")
        nav.tab("/library")
        assertEquals(listOf("/", "/library"), nav.stack.map { it.path })
        nav.tab("/puzzles?play=1")
        assertEquals(listOf("/", "/library", "/puzzles"), nav.stack.map { it.path })
    }

    @Test fun savedBackStackKeepsRouteIds() {
        val nav = Navigator()
        nav.go("#/library")
        nav.go("#/review/12?ply=3")
        val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }
        val saved = with(Navigator.Saver) { scope.save(nav) }!!
        val restored = Navigator.Saver.restore(saved)!!
        assertEquals(nav.stack.map { it.id }, restored.stack.map { it.id })
        assertEquals(nav.stack.map { it.href() }, restored.stack.map { it.href() })
        assertEquals("3", restored.current.query["ply"])
        // New routes never reuse a restored id (screen state is keyed by it).
        restored.go("#/analysis")
        assertTrue(restored.current.id > nav.stack.maxOf { it.id })
        // Entries saved without an id (older format) still restore.
        assertEquals("/learn", Navigator.Saver.restore(listOf("#/", "#/learn"))!!.current.path)
    }
}
