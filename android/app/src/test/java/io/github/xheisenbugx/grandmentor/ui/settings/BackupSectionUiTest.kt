package io.github.xheisenbugx.grandmentor.ui.settings

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import io.github.xheisenbugx.grandmentor.ui.home.appEnglish
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupSectionUiTest {
    @get:Rule val compose = createComposeRule()

    private class StatusApi(private val status: ApiResponse) : Api {
        override suspend fun call(method: String, path: String, body: String?): ApiResponse =
            if (method == "GET" && path == "/api/backup/status") status else ApiResponse(404, """{"error":"not here"}""")
    }

    private object NoPrefs : BackupPrefs {
        override fun collect() = emptyMap<String, String>()
        override fun restore(entries: Map<String, String>) = 0
    }

    private object NoFiles : BackupFiles {
        override fun info(uri: Uri) = PickedFile(uri, "x.json", 0)
        override fun read(uri: Uri) = "{}"
        override fun write(uri: Uri, text: String) = Unit
    }

    private fun show(api: Api) = compose.setContent {
        GrandMentorTheme {
            CompositionLocalProvider(LocalI18n provides appEnglish(), LocalToaster provides Toaster()) {
                Column(Modifier.verticalScroll(rememberScrollState())) { BackupSection(api, NoPrefs, NoFiles) }
            }
        }
    }

    @Test fun neverBackedUpWithDataShowsTheReminderAndCounts() {
        show(StatusApi(ApiResponse(200, """{"last_backup_at":null,"tables":[{"name":"profile","rows":1},{"name":"games","rows":12},{"name":"puzzle_attempts","rows":1}],"total_rows":14}""")))
        compose.onNodeWithText("Your data").assertExists()
        compose.onNodeWithText("Keep your progress safe").assertExists()
        compose.onNodeWithText("You haven’t downloaded a backup yet.").assertExists()
        compose.onNodeWithText("12 games").assertExists()
        compose.onNodeWithText("1 puzzle attempt").assertExists()
        compose.onNode(hasText("Download my data") and hasClickAction()).assertExists()
        compose.onNode(hasText("Choose a file") and hasClickAction()).performScrollTo().assertExists()
        compose.onNodeWithText("Sync with another device").performScrollTo().assertExists()
    }

    @Test fun recentBackupHasNoReminder() {
        val recent = java.time.Instant.now().minusSeconds(3600).toString()
        show(StatusApi(ApiResponse(200, """{"last_backup_at":"$recent","tables":[{"name":"games","rows":3}]}""")))
        compose.onNodeWithText("Last backup: 1 h ago").assertExists()
        compose.onNodeWithText("Keep your progress safe").assertDoesNotExist()
        compose.onNodeWithText("It’s been a while since your last backup").assertDoesNotExist()
    }

    @Test fun unavailableStatus() {
        show(StatusApi(ApiResponse(500, """{"error":"internal error"}""")))
        compose.onNodeWithText("Couldn’t check your last backup.").assertExists()
    }
}
