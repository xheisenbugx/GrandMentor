package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.BoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class LearnUiTest {
    @get:Rule val compose = createComposeRule()

    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"firstweek.dotsLabel":"First week progress: {done} of 7 days done","firstweek.dot.done":"Day {day}: done",
               "firstweek.dot.today":"Day {day}: today","firstweek.dot.open":"Day {day}: open","firstweek.dot.locked":"Day {day}: not open yet",
               "firstweek.dayShort":"Day {day}","firstweek.celebrate.week":"Week done","firstweek.celebrate.day":"Day {day} complete!",
               "firstweek.celebrate.step":"Nice! {step} is done.","firstweek.steps.s2.title":"Knight drill",
               "firstweek.status.locked":"Coming soon","firstweek.status.tomorrow":"Opens tomorrow","firstweek.status.opensOn":"Opens {date}",
               "learn.levels.beginner":"Beginner","drills.hanging.rules.0":"Tap every hanging piece.","drills.hanging.rules.1":"Watch the counter.","drills.list":["a","b"],"learn.levels.intermediate":"Intermediate"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        GrandMentorTheme { CompositionLocalProvider(LocalI18n provides i18n, LocalBoardPrefs provides BoardPrefs()) { content() } }
    }

    private val week = parseFirstWeek(
        """{"started":true,"today":"2026-03-10","eligible":true,"unlocked_days":2,"completed_days":1,"current_day":2,
            "days":[{"day":1,"id":"a","unlocked":true,"done":true},{"day":2,"id":"b","unlocked":true},
                    {"day":3,"id":"c","unlock_on":"2026-03-11"},{"day":4,"id":"d","unlock_on":"2026-03-13"}]}""",
    )

    @Test fun markdownParsesTheWebSubset() {
        val paras = Md.parse("Hello **bold** and *it* `e4`\n\nSecond<br>line")
        assertEquals(2, paras.size)
        assertEquals("Hello bold and it e4", paras[0].text)
        assertEquals("Second\nline", paras[1].text)
        val bold = paras[0].spanStyles.first { it.item.fontWeight == FontWeight.Bold }
        assertEquals("bold", paras[0].text.substring(bold.start, bold.end))
        val italic = paras[0].spanStyles.first { it.item.fontStyle == FontStyle.Italic }
        assertEquals("it", paras[0].text.substring(italic.start, italic.end))
        // Unknown markup stays literal; nested emphasis works; HTML tags from translations too.
        assertEquals("<script>x</script>", Md.plain("<script>x</script>"))
        assertEquals("a b c", Md.parse("<strong>a <em>b</em></strong> c")[0].text)
        assertEquals("one\n\ntwo", Md.plain("<p>one</p><p>two</p>"))
        assertEquals("2 * 3 = 6", Md.plain("2 * 3 = 6"))
    }

    @Test fun arrayMessagesReadFlattenedKeys() {
        assertEquals(listOf("Tap every hanging piece.", "Watch the counter."), i18n.linesOf("drills.hanging.rules"))
        assertEquals(listOf("a", "b"), i18n.linesOf("drills.list"))
        assertEquals(emptyList<String>(), i18n.linesOf("drills.nothing"))
    }

    @Test fun mdTextShowsParagraphs() {
        show { MdText("First **part**\n\nSecond part") }
        compose.onNodeWithText("First part").assertIsDisplayed()
        compose.onNodeWithText("Second part").assertIsDisplayed()
    }

    @Test fun answerButtonClicksWhenEnabledOnly() {
        var clicks = 0
        show { AnswerButton("e4", "1", AnswerState.Idle, enabled = true, modifier = Modifier.width(120.dp)) { clicks++ } }
        compose.onNodeWithText("e4").performClick()
        assertEquals(1, clicks)
    }

    @Test fun dotPathLabelsEveryDay() {
        show { FirstWeekDotPath(week, Modifier.width(360.dp)) }
        compose.onNodeWithContentDescription("First week progress: 1 of 7 days done").assertIsDisplayed()
        compose.onNodeWithContentDescription("Day 1: done").assertIsDisplayed()
        compose.onNodeWithContentDescription("Day 2: today").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("not open yet", substring = true).assertCountEquals(2)
    }

    @Test fun dotPathBeforeStartShowsDayOneAsToday() {
        show { FirstWeekDotPath(week.copy(started = false), Modifier.width(360.dp), compact = true) }
        compose.onNodeWithContentDescription("Day 1: today").assertIsDisplayed()
        compose.onNodeWithContentDescription("Day 2: not open yet").assertIsDisplayed()
    }

    @Test fun celebrationPicksTheBiggestNews() {
        val toaster = Toaster()
        assertEquals(120, celebrateFirstWeek(week.copy(weekJustCompleted = true, newlyCompletedDays = listOf(7)), toaster, i18n)?.pieces)
        assertEquals("Week done", toaster.current?.text)
        assertEquals(ToastKind.Success, toaster.current?.kind)
        assertEquals(70, celebrateFirstWeek(week.copy(newlyCompletedDays = listOf(1, 2)), toaster, i18n)?.pieces)
        assertEquals("Day 2 complete!", toaster.current?.text)
        assertNull(celebrateFirstWeek(week.copy(newlyDone = listOf("s2")), toaster, i18n))
        assertEquals("Nice! Knight drill is done.", toaster.current?.text)
        // Home is quiet about single steps.
        toaster.dismiss()
        assertNull(celebrateFirstWeek(week.copy(newlyDone = listOf("s2")), toaster, i18n, quietSteps = true))
        assertNull(toaster.current)
        assertNull(celebrateFirstWeek(week.copy(started = false, weekJustCompleted = true), toaster, i18n))
    }

    @Test fun opensLabelReadsRelativeDates() {
        assertEquals("Opens tomorrow", opensLabel(i18n, week, week.days[2]))
        val far = opensLabel(i18n, week, week.days[3])
        assertTrue(far, far.startsWith("Opens ") && far.contains("Friday") && far.contains("13"))
        assertEquals("Coming soon", opensLabel(i18n, week.copy(started = false), week.days[3]))
    }

    @Test fun filterChipAndLevelPill() {
        show {
            androidx.compose.foundation.layout.Column {
                FilterChip("Tactics", active = true, onClick = {})
                LevelPill("intermediate")
                LevelPill("grandmaster")
            }
        }
        compose.onNodeWithText("Tactics").assertIsDisplayed()
        compose.onNodeWithText("Intermediate").assertIsDisplayed()
        compose.onNodeWithText("Grandmaster").assertIsDisplayed()
    }

    @Test fun emptyStateRunsItsAction() {
        var hit = false
        show { EmptyState("No games match", "Try another level", icon = "filter", actionLabel = "Clear filters", onAction = { hit = true }) }
        compose.onNodeWithText("Try another level").assertIsDisplayed()
        compose.onNodeWithText("Clear filters").performClick()
        assertTrue(hit)
    }

    @Test fun filterChipReportsSelection() {
        show { FilterChip("All themes", active = true, onClick = {}) }
        compose.onNodeWithText("All themes").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }

    @Test fun keyboardHintHiddenWithoutHardwareKeyboard() {
        show { if (hasHardwareKeyboard()) Text("Keys hint") }
        compose.onAllNodesWithText("Keys hint").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "keysexposed-qwerty")
    fun keyboardHintShownWithHardwareKeyboard() {
        show { if (hasHardwareKeyboard()) Text("Keys hint") }
        compose.onNodeWithText("Keys hint").assertIsDisplayed()
    }

    @Test fun minMiddleColumnKeepsTheMiddleTall() {
        show {
            Box(Modifier.width(300.dp).height(400.dp)) {
                MinMiddleColumn(
                    middleMin = 200.dp,
                    gap = 12.dp,
                    top = { Box(Modifier.fillMaxWidth().height(900.dp).testTag("top")) },
                    middle = { Box(Modifier.fillMaxWidth().testTag("middle")) },
                    bottom = { Box(Modifier.fillMaxWidth().height(60.dp).testTag("bottom")) },
                )
            }
        }
        val mid = compose.onNodeWithTag("middle").getUnclippedBoundsInRoot()
        val h = mid.bottom - mid.top
        assertTrue("middle height $h", h >= 200.dp)
        assertEquals(400.dp, compose.onNodeWithTag("bottom").getUnclippedBoundsInRoot().bottom)
    }

    @Test fun minMiddleColumnGivesSpareSpaceToTheMiddle() {
        show {
            Box(Modifier.width(300.dp).height(400.dp)) {
                MinMiddleColumn(
                    middleMin = 200.dp,
                    gap = 0.dp,
                    top = { Box(Modifier.fillMaxWidth().height(100.dp)) },
                    middle = { Box(Modifier.fillMaxWidth().testTag("middle")) },
                    bottom = { Box(Modifier.fillMaxWidth().height(50.dp)) },
                )
            }
        }
        val mid = compose.onNodeWithTag("middle").getUnclippedBoundsInRoot()
        assertEquals(250.dp, mid.bottom - mid.top)
    }

    @Test fun minMiddleColumnKeepsTheTopMinimum() {
        show {
            Box(Modifier.width(300.dp).height(400.dp)) {
                MinMiddleColumn(
                    middleMin = 300.dp,
                    gap = 0.dp,
                    topMin = 120.dp,
                    top = { Box(Modifier.fillMaxWidth().height(900.dp).testTag("top")) },
                    middle = { Box(Modifier.fillMaxWidth().testTag("middle")) },
                    bottom = { Box(Modifier.fillMaxWidth().height(60.dp)) },
                )
            }
        }
        val top = compose.onNodeWithTag("top").getUnclippedBoundsInRoot()
        val mid = compose.onNodeWithTag("middle").getUnclippedBoundsInRoot()
        assertEquals(120.dp, mid.top - top.top)
        assertEquals(220.dp, mid.bottom - mid.top)
    }
}
