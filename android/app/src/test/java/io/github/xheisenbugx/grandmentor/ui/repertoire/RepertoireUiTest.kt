package io.github.xheisenbugx.grandmentor.ui.repertoire

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.openings.FakeApi
import io.github.xheisenbugx.grandmentor.ui.openings.LearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.LocalLearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.ScriptRules
import io.github.xheisenbugx.grandmentor.ui.openings.memStore
import io.github.xheisenbugx.grandmentor.ui.openings.mv
import io.github.xheisenbugx.grandmentor.ui.openings.testI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepertoireUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = testI18n()
    private val e4Fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
    private val e5Fen = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2"
    private val rules = ScriptRules(START_FEN, mapOf("" to START_FEN), mapOf("" to listOf(mv("e2e4", "e4"))))
    private val nav = Navigator()

    private val tree = """{"side":"white","max_nodes":5000,"stats":{"nodes":2,"cards":1,"lines":1,"due":1,"new":0,"learned":0,"depth":2},"nodes":[
        {"id":1,"parent_id":0,"side":"white","ply":1,"uci":"e2e4","san":"e4","fen":"$e4Fen","note":"Centre!","mine":true,"reps":1,"lapses":0,"due":0,"is_due":true},
        {"id":2,"parent_id":1,"side":"white","ply":2,"uci":"e7e5","san":"e5","fen":"$e5Fen","note":"","mine":false,"reps":0,"lapses":0,"due":0,"is_due":false}]}"""
    private val summary = """{"due":1,"lines":1,"new":0,"cards":1,"white":{"nodes":2,"cards":1,"lines":1,"due":1},"black":{"nodes":0,"cards":0,"lines":0,"due":0}}"""
    private val deviation = """[{"game_id":42,"side":"white","white":"Me","black":"Bot Bob","result":"1-0","created_at":"2026-01-01T10:00:00Z",
        "opening_name":"Open Game","status":"unprepared","ply":4,"played_uci":"g8f6","played_san":"Nf6","expected":[],"parent_id":2,"book_plies":3}]"""

    private fun api(treeJson: String = tree, sum: String = summary, devs: String = deviation) = FakeApi()
        .on("GET", "/api/repertoire/summary", sum)
        .on("GET", "/api/repertoire/starters", """[{"id":"italian","side":"white","openings":[{"id":"italian","name":"Italian Game"}],"lines":12}]""")
        .on("GET", "/api/repertoire/deviations", devs)
        .on("GET", "/api/repertoire/drill/next", """{"line":null}""")
        .on("POST", "/api/repertoire/nodes", """{"added":1,"removed":0,"path":[3]}""")
        .on("GET", "/api/repertoire", treeJson)

    private fun show(a: FakeApi, side: String? = "white", content: @Composable () -> Unit = { RepertoireScreen(Match("repertoire", "repertoire", "x", listOfNotNull(side?.let { "side" to it }).toMap())) }) =
        compose.setContent {
            GrandMentorTheme {
                CompositionLocalProvider(
                    LocalI18n provides i18n,
                    LocalNavigator provides nav,
                    LocalLearnDeps provides LearnDeps(a, rules, memStore(), now = { 1_000_000_000L }),
                ) { content() }
            }
        }

    @Test fun showsTreeStatsAndDeviations() {
        val a = api()
        show(a)
        compose.waitUntilAtLeastOneExists(hasContentDescription("1. e4", substring = true), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.drill.startDue", "count" to 1)).assertIsEnabled()
        // Selecting a move shows its details with the note.
        // performScrollTo can't reach into the nested tree scroller: bring the move box below it into view.
        compose.onNode(hasSetTextAction()).performScrollTo()
        compose.onNodeWithContentDescription("1. e4 · " + i18n.t("repertoire.tree.yourMove")).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Centre!"), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.card.dueNow")).assertExists()
        // Recent games: an unprepared reply can be added.
        compose.onNodeWithText(i18n.t("repertoire.recent.vs", "name" to "Bot Bob")).performScrollTo()
        compose.onNodeWithText(i18n.t("repertoire.recent.add")).performScrollTo().performClick()
        compose.waitUntil(5_000) { a.calls("POST", "/api/repertoire/nodes").isNotEmpty() }
        assertEquals("""{"side":"white","parent_id":2,"uci":"g8f6","replace":false}""", a.calls("POST", "/api/repertoire/nodes").single().body)
        assertTrue(a.calls.any { it.path == "/api/repertoire?side=white" })
    }

    @Test fun emptyTreeOffersStartersAndDisablesPractice() {
        val empty = """{"side":"white","nodes":[],"stats":{}}"""
        show(api(empty, """{"white":{},"black":{}}""", "[]"))
        compose.waitUntilAtLeastOneExists(hasText(i18n.t("repertoire.starters.titleEmpty")), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.drill.start")).assertIsNotEnabled()
        compose.onNodeWithText(i18n.t("repertoire.tree.emptyTitle")).performScrollTo()
        compose.onNodeWithText(i18n.t("repertoire.recent.emptyTitle")).performScrollTo()
    }

    @Test fun sideTabsNavigate() {
        show(api())
        compose.waitUntilAtLeastOneExists(hasText(i18n.t("repertoire.side.black")), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.side.black")).performScrollTo().performClick()
        assertEquals("/repertoire/black", nav.current.path)
    }

    @Test fun drillWithNothingDueShowsTheDoneCard() {
        show(api())
        compose.waitUntilAtLeastOneExists(hasText(i18n.t("repertoire.drill.startDue", "count" to 1)), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.drill.startDue", "count" to 1)).performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText(i18n.t("repertoire.drill.nothingDue")), 5_000)
        compose.onNodeWithText(i18n.t("repertoire.drill.backToTree")).performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText(i18n.t("repertoire.tree.legendMine")), 5_000)
    }
}
