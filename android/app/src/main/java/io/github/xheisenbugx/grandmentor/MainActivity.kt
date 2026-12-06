package io.github.xheisenbugx.grandmentor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.home.HomeScreen
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = app
        // A language change recreates the activity (locale is not in configChanges).
        app.syncLanguage(resources.configuration)
        setContent {
            val lang by app.language.collectAsStateWithLifecycle()
            val i18n = remember(lang) { app.strings.i18n(lang) }
            GrandMentorTheme(dark = isSystemInDarkTheme()) {
                CompositionLocalProvider(LocalI18n provides i18n) {
                    HomeScreen(app.backend)
                }
            }
        }
    }
}
