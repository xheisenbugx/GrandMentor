package io.github.xheisenbugx.grandmentor.ui.nav

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * A screen address in the web's hash-route format (`/play/martin?tc=5`), so links in content,
 * API data and the web code port as they are. See web/js/app.js ROUTES.
 */
@Immutable
data class Route(val path: String, val query: Map<String, String> = emptyMap(), val id: Long = nextId()) {
    val segments: List<String> get() = path.split('/').filter { it.isNotEmpty() }

    /** Same screen and arguments (ignores [id]). */
    fun sameAs(other: Route) = path == other.path && query == other.query

    fun href(): String = "#" + path + if (query.isEmpty()) "" else "?" + query.entries.joinToString("&") { (k, v) -> "${Uri.encode(k)}=${Uri.encode(v)}" }

    companion object {
        private var counter = 0L
        private fun nextId(): Long = synchronized(this) { ++counter }

        /** Makes sure new routes get ids above [id] (a restored back stack keeps its ids). */
        internal fun reserve(id: Long) = synchronized(this) { if (counter < id) counter = id }

        /** Parses `#/a/b?x=1`, `/a/b`, or `a/b`. */
        fun parse(href: String): Route {
            var raw = href.trim().removePrefix("#")
            if (!raw.startsWith("/")) raw = "/$raw"
            val qi = raw.indexOf('?')
            val pathPart = if (qi >= 0) raw.substring(0, qi) else raw
            val queryPart = if (qi >= 0) raw.substring(qi + 1) else ""
            val segs = pathPart.split('/').filter { it.isNotEmpty() }.map { runCatching { Uri.decode(it) }.getOrDefault(it) }
            val query = queryPart.split('&').filter { it.isNotEmpty() }.associate { kv ->
                val i = kv.indexOf('=')
                val k = if (i >= 0) kv.substring(0, i) else kv
                val v = if (i >= 0) kv.substring(i + 1) else ""
                Uri.decode(k) to Uri.decode(v.replace("+", "%2B"))
            }
            return Route("/" + segs.joinToString("/"), query)
        }
    }
}

/** A matched route: page id, the nav tab it highlights, the title key and its parameters. */
data class Match(val page: String, val nav: String, val titleKey: String, val params: Map<String, String>)

private data class Pattern(val pattern: String, val page: String, val nav: String, val titleKey: String, val fixed: Map<String, String> = emptyMap()) {
    val segs = pattern.split('/').filter { it.isNotEmpty() }
}

/** The web route table, in the same order (first match wins). */
private val ROUTES = listOf(
    Pattern("/", "home", "home", "nav.routes.home"),
    Pattern("/play", "play", "play", "nav.routes.play"),
    Pattern("/play/:botId", "play", "play", "nav.routes.play"),
    Pattern("/analysis", "analysis", "analysis", "nav.routes.analysis"),
    Pattern("/editor", "editor", "analysis", "nav.routes.editor"),
    Pattern("/review/:gameId", "review", "analysis", "nav.routes.review"),
    Pattern("/puzzles/rush", "puzzles", "puzzles", "nav.routes.puzzleRush", mapOf("mode" to "rush")),
    Pattern("/puzzles/daily", "puzzles", "puzzles", "nav.routes.dailyPuzzle", mapOf("mode" to "daily")),
    Pattern("/puzzles/mistakes", "puzzles", "puzzles", "nav.routes.mistakes", mapOf("mode" to "mistakes")),
    Pattern("/puzzles/weekly", "puzzles", "puzzles", "weekly.title", mapOf("mode" to "weekly")),
    Pattern("/puzzles", "puzzles", "puzzles", "nav.routes.puzzles"),
    Pattern("/local", "local", "play", "nav.routes.local"),
    Pattern("/start", "start", "learn", "firstweek.title"),
    Pattern("/drills", "drills", "learn", "nav.routes.drills"),
    Pattern("/drills/:drillId", "drills", "learn", "nav.routes.drills"),
    Pattern("/classics", "classics", "learn", "nav.routes.classics"),
    Pattern("/classics/:classicId", "classics", "learn", "nav.routes.classics"),
    Pattern("/repertoire", "repertoire", "repertoire", "nav.routes.repertoire"),
    Pattern("/repertoire/:side", "repertoire", "repertoire", "nav.routes.repertoire"),
    Pattern("/insights", "insights", "insights", "nav.routes.insights"),
    Pattern("/learn", "learn", "learn", "nav.routes.learn"),
    Pattern("/learn/:courseId", "learn", "learn", "nav.routes.learn"),
    Pattern("/learn/:courseId/:lessonId", "lesson", "learn", "nav.routes.lesson"),
    Pattern("/openings", "openings", "openings", "nav.routes.openings"),
    Pattern("/openings/:id", "openings", "openings", "nav.routes.openings"),
    Pattern("/endgames", "endgames", "endgames", "nav.routes.endgames"),
    Pattern("/endgames/:id", "endgames", "endgames", "nav.routes.endgames"),
    Pattern("/library", "library", "library", "nav.routes.library"),
    Pattern("/profile", "profile", "profile", "nav.routes.profile"),
    Pattern("/settings", "settings", "settings", "nav.routes.settings"),
    // Android only: the phone "More" list (the web uses a sheet over the page).
    Pattern("/more", "more", "more", "nav.more"),
)

fun match(route: Route): Match? {
    val segs = route.segments
    for (p in ROUTES) {
        if (p.segs.size != segs.size) continue
        val params = HashMap<String, String>(p.fixed)
        var ok = true
        for ((a, b) in p.segs.zip(segs)) {
            if (a.startsWith(':')) params[a.substring(1)] = b else if (a != b) { ok = false; break }
        }
        if (ok) return Match(p.page, p.nav, p.titleKey, params + route.query.filterKeys { it !in params })
    }
    return null
}

/** A navigation tab / sidebar item (web NAV). */
data class NavItem(val key: String, val icon: String, val path: String, val primary: Boolean = false, val section: String? = null)

val NAV = listOf(
    NavItem("home", "home", "/", primary = true),
    NavItem("play", "play", "/play", primary = true),
    NavItem("puzzles", "puzzle", "/puzzles", primary = true),
    NavItem("learn", "learn", "/learn", primary = true),
    NavItem("openings", "openings", "/openings"),
    NavItem("repertoire", "book", "/repertoire"),
    NavItem("endgames", "endgames", "/endgames"),
    NavItem("analysis", "analysis", "/analysis", primary = true),
    NavItem("library", "library", "/library"),
    NavItem("insights", "chart", "/insights", section = "you"),
    NavItem("profile", "profile", "/profile", section = "you"),
    NavItem("settings", "settings", "/settings", section = "you"),
)

/**
 * The back stack. [go] follows an in-page link and pushes, like web history (Home resets the stack);
 * [tab] is a sidebar / tab bar / More pick and resets the stack to that tab, like Android tab bars;
 * [back] pops; [replace] swaps the top (redirects).
 */
class Navigator(start: Route = Route("/")) {
    val stack = mutableStateListOf(start)
    val current: Route get() = stack.last()

    fun go(href: String) = go(Route.parse(href))

    /** A link inside a page (e.g. Insights → `#/repertoire`): Back returns to the page it came from. */
    fun go(route: Route) {
        if (current.sameAs(route)) return
        if (route.path == "/" && route.query.isEmpty()) return resetTo(route)
        stack.add(route)
    }

    /** A navigation tab: a tab root (or More) resets the stack to Home + that tab. */
    fun tab(href: String) {
        val route = Route.parse(href)
        if (current.sameAs(route)) return
        // A tab root with a query (e.g. `#/puzzles?play=1`) is a sub-page: it pushes, so Back returns.
        if ((NAV.any { it.path == route.path } && route.query.isEmpty()) || route.path == "/more") resetTo(route) else stack.add(route)
    }

    private fun resetTo(route: Route) {
        // Home stays at the bottom (keeping its state), so Back from a tab returns home.
        val home = stack.firstOrNull { it.path == "/" && it.query.isEmpty() } ?: Route("/")
        stack.clear()
        stack.add(home)
        if (route.path != "/") stack.add(route)
    }

    fun replace(href: String) {
        val r = Route.parse(href)
        stack[stack.lastIndex] = r
    }

    /** False when there is nothing to go back to (the system then closes the app). */
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    companion object {
        /**
         * Saves each entry as `<id><href>` (e.g. `12#/review/3`). Keeping the ids keeps each screen's
         * saved state (the shell keys it by [Route.id]) with its own entry after the activity is recreated
         * or the process is restored, and new routes never reuse an id from before.
         */
        val Saver: Saver<Navigator, List<String>> = Saver(
            save = { nav -> nav.stack.map { "${it.id}${it.href()}" } },
            restore = { saved ->
                val routes = saved.map { entry ->
                    val digits = entry.takeWhile { it.isDigit() }
                    val r = Route.parse(entry.substring(digits.length))
                    digits.toLongOrNull()?.let { id -> Route.reserve(id); r.copy(id = id) } ?: r
                }
                Navigator(routes.firstOrNull() ?: Route("/")).also { n -> n.stack.addAll(routes.drop(1)) }
            },
        )
    }
}

val LocalNavigator = staticCompositionLocalOf { Navigator() }
