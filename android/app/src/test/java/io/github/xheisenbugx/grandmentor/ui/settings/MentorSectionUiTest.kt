package io.github.xheisenbugx.grandmentor.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.MentorKeyStore
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class MentorSectionUiTest {
    @get:Rule val compose = createComposeRule()

    // The real English strings of this section (android/i18n/home) plus the web words it uses.
    private val i18n = I18n(
        Language.En,
        Catalog.parse(File("../i18n/home/en.json").readText().trimEnd().removeSuffix("}") + ""","common.save":"Save","common.cancel":"Cancel","common.loading":"Loading…"}"""),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    /** In-memory controller; records what the section asked for. A dummy key only. */
    private class FakeController(var stored: Pair<String, String?>? = null, val llm: Boolean = true) : MentorController {
        var tests = 0
        override suspend fun status() = stored?.let { MentorStatus(true, MentorKeyStore.masked(it.first), it.second) } ?: MentorStatus()
        override suspend fun save(key: String, model: String?): MentorSaveResult {
            val k = key.trim().ifEmpty { stored?.first ?: "" }
            if (!MentorKeyStore.isValidKey(k)) return MentorSaveResult.InvalidKey
            stored = k to MentorKeyStore.normalizeModel(model)
            return MentorSaveResult.Saved
        }
        override suspend fun test(): Boolean { tests++; return llm }
        override suspend fun remove() { stored = null }
    }

    private val toaster = Toaster()

    private fun show(controller: MentorController) = compose.setContent {
        GrandMentorTheme {
            CompositionLocalProvider(LocalI18n provides i18n, LocalToaster provides toaster) {
                Column(Modifier.verticalScroll(rememberScrollState())) { MentorSection(controller) }
            }
        }
    }

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction()).performScrollTo()

    @Test fun saveStoresTheKeyAndNeverShowsItAgain() {
        val fake = FakeController()
        show(fake)
        compose.onNodeWithText("No key saved: the offline coach answers.").assertExists()
        button("Save").assertIsNotEnabled()
        button("Test").assertIsNotEnabled()
        button("Remove").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Claude API key").performScrollTo().performTextInput("sk-ant-test-0000-aaaa-bbbb-cccc-dddd")
        button("Save").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals("sk-ant-test-0000-aaaa-bbbb-cccc-dddd", fake.stored?.first)
        assertNull(fake.stored?.second)
        compose.onNodeWithText("Saved: sk-ant-…dddd · claude-opus-5-5").assertExists()
        // The field is cleared and the full key is nowhere on screen.
        compose.onNode(hasText("sk-ant-test-0000-aaaa-bbbb-cccc-dddd", substring = true)).assertDoesNotExist()
        assertEquals(ToastKind.Success, toaster.current?.kind)
        button("Test").assertIsEnabled()
    }

    @Test fun malformedKeyIsRefused() {
        val fake = FakeController()
        show(fake)
        compose.onNodeWithContentDescription("Claude API key").performScrollTo().performTextInput("not a key")
        button("Save").performClick()
        compose.waitForIdle()
        assertNull(fake.stored)
        assertEquals("That doesn’t look like an API key. Paste the whole key, without spaces.", toaster.current?.text)
    }

    @Test fun testReportsWhetherClaudeAnswered() {
        val fake = FakeController(stored = "sk-ant-test-0000-aaaa-bbbb-cccc-dddd" to "claude-haiku-5-5", llm = false)
        show(fake)
        compose.onNodeWithText("Saved: sk-ant-…dddd · claude-haiku-5-5").assertExists()
        button("Test").performClick()
        compose.waitForIdle()
        assertEquals(1, fake.tests)
        assertEquals(ToastKind.Error, toaster.current?.kind)
    }

    @Test fun removeAsksFirst() {
        val fake = FakeController(stored = "sk-ant-test-0000-aaaa-bbbb-cccc-dddd" to null)
        show(fake)
        button("Remove").performClick()
        compose.onNodeWithText("Remove the API key?").assertExists()
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        assertFalse(fake.stored == null)
        button("Remove").performClick()
        compose.onAllNodes(hasText("Remove") and hasClickAction())[1].performClick()
        compose.waitForIdle()
        assertNull(fake.stored)
        compose.onNodeWithText("No key saved: the offline coach answers.").assertExists()
    }
}
