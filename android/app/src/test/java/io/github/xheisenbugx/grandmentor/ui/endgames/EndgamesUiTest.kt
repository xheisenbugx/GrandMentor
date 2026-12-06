package io.github.xheisenbugx.grandmentor.ui.endgames

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.openings.FakeApi
import io.github.xheisenbugx.grandmentor.ui.openings.LearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.LocalLearnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.ScriptRules
import io.github.xheisenbugx.grandmentor.ui.openings.mv
import io.github.xheisenbugx.grandmentor.ui.openings.testI18n
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class EndgamesUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = testI18n()
    private val nav = Navigator()
    private val qFen = "4k3/8/8/8/8/8/8/3QK3 w - - 0 1"
    private val rFen = "4k3/8/8/8/8/8/8/R3K3 w - - 0 1"
    private val pFen = "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1"
    private val rules = ScriptRules(
        qFen,
        mapOf("" to qFen),
        mapOf("" to listOf(mv("d1d7", "Qd7+", 'q'))),
    )
    // ScriptRules answers by move list only, so every drill FEN validates (the list screen only
    // needs that); the drill screen uses the queen position.
    private val drills = """[
        {"id":"rook-mate","title":"Rook Checkmate","category":"basic","level":"beginner","fen":"$rFen","goal":"win","description":"King and rook.","hint":"","technique":[],"variants":[],"lesson":[],"success":{"kind":"mate","moves":40},"pitfall":""},
        {"id":"queen-mate","title":"Queen Checkmate","category":"basic","level":"beginner","fen":"$qFen","goal":"win","description":"King and queen.","hint":"Box it in.",
         "technique":["Shrink the box"],"variants":[],"lesson":[{"text":"The queen **boxes** the king.","arrows":[{"from":"d1","to":"d7","color":"green"}],"highlights":["e8"]},{"text":"Then bring the king."}],
         "success":{"kind":"mate","moves":30},"pitfall":"Stalemate!"},
        {"id":"opposition","title":"Opposition","category":"pawn","level":"intermediate","fen":"$pFen","goal":"draw","description":"","hint":"","technique":[],"variants":[],"lesson":[],"success":{"kind":"hold","moves":20},"pitfall":""}]"""

    private fun api(progressOk: Boolean = true) = FakeApi()
        .on("GET", "/api/endgames", drills)
        .on("GET", "/api/training", if (progressOk) """{"mastery_streak":3,"drills":[{"drill_id":"rook-mate","attempts":4,"successes":3,"streak":3,"best_streak":3,"mastered":true},{"drill_id":"queen-mate","attempts":0}]}""" else """{"error":"x"}""", status = if (progressOk) 200 else 500)
        .on("POST", "/api/engine/analyze", """{"lines":[{"score":{"cp":-900},"moves":["e8f8"]}]}""")

    private fun show(a: FakeApi, id: String? = null) = compose.setContent {
        GrandMentorTheme(dark = false) {
            CompositionLocalProvider(LocalI18n provides i18n, LocalNavigator provides nav, LocalLearnDeps provides LearnDeps(a, rules)) {
                EndgamesScreen(Match("endgames", "endgames", "x", listOfNotNull(id?.let { "id" to it }).toMap()))
            }
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    @Test fun listShowsHeroGroupsAndProgress() {
        show(api())
        waitFor(i18n.t("endgames.masteredCount", "done" to 1, "total" to 3))
        // The next drill is the first one not mastered (drills sort by category, level, title).
        compose.onNodeWithText(i18n.t("endgames.nextDrill").uppercase()).assertExists()
        compose.onNodeWithText(i18n.t("endgames.groupMastered", "done" to 1, "total" to 2)).assertExists()
        compose.onNodeWithText(i18n.t("endgames.startDrill")).performScrollTo().performClick()
        assertEquals("/endgames/queen-mate", nav.current.path)
    }

    @Test fun categoryChipsFilterSections() {
        show(api())
        // The grid is lazy: only the first section is composed at first.
        waitFor(i18n.t("endgames.categories.basic.blurb"))
        compose.onNodeWithText("♟️ " + i18n.t("endgames.categories.pawn.label")).performClick()
        waitFor(i18n.t("endgames.categories.pawn.blurb"))
        compose.onNodeWithText(i18n.t("endgames.categories.basic.blurb")).assertDoesNotExist()
    }

    @Test fun offlineProgressStillListsDrills() {
        show(api(progressOk = false))
        waitFor(i18n.t("endgames.progressOffline"))
        waitFor(i18n.t("endgames.masteredCount", "done" to 0, "total" to 3))
    }

    @Test fun drillShowsTheLessonThenPractice() {
        show(api(), "queen-mate")
        waitFor("boxes")
        compose.onNodeWithText(i18n.t("endgames.lesson.step", "n" to 1, "total" to 2)).assertExists()
        compose.onNodeWithText(i18n.t("endgames.banner.whiteWin")).assertExists()
        compose.onNodeWithText(i18n.t("endgames.lesson.next")).performScrollTo().performClick()
        waitFor("Then bring the king.")
        compose.onNodeWithText(i18n.t("endgames.lesson.start")).performScrollTo().performClick()
        waitFor(i18n.t("endgames.practice.kicker").uppercase())
        compose.onNodeWithText("Shrink the box").assertExists()
        compose.onNodeWithText(i18n.t("endgames.goodLuck")).assertExists()
        compose.onNodeWithText(i18n.t("endgames.hint")).performScrollTo().performClick()
        waitFor("Box it in.")
        compose.onNodeWithText(i18n.t("endgames.playBot")).performScrollTo().performClick()
        assertEquals("/play", nav.current.path)
        assertEquals(mapOf("fen" to qFen, "color" to "w"), nav.current.query)
    }

    @Test fun unknownDrillShowsNotFound() {
        show(api(), "nope")
        waitFor(i18n.t("endgames.notFound.title"))
        compose.onNodeWithText(i18n.t("endgames.allDrills")).performClick()
        assertEquals("/endgames", nav.current.path)
    }
}
