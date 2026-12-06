package io.github.xheisenbugx.grandmentor

import android.os.Bundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.Screen
import io.github.xheisenbugx.grandmentor.ui.a11y.Announcer
import io.github.xheisenbugx.grandmentor.ui.a11y.AnnouncerHost
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.BoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardSound
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastHost
import io.github.xheisenbugx.grandmentor.ui.components.Toaster
import io.github.xheisenbugx.grandmentor.ui.nav.AppShell
import io.github.xheisenbugx.grandmentor.ui.nav.Navigator
import io.github.xheisenbugx.grandmentor.ui.theme.BoardTheme
import io.github.xheisenbugx.grandmentor.ui.theme.GrandMentorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = app
        // A language change recreates the activity (locale is not in configChanges).
        app.syncLanguage(resources.configuration)
        val services = app.services
        setContent {
            val settings by services.settings.flow.collectAsStateWithLifecycle()
            val lang by app.language.collectAsStateWithLifecycle()
            val i18n = remember(lang) { services.strings.i18n(lang) }
            val dark = when (settings.theme) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                else -> true
            }
            // Status / navigation bar icons follow the app theme, not the system one.
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val systemReduced = remember {
                SystemSettings.Global.getFloat(contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }
            val prefs = BoardPrefs(
                theme = BoardTheme.of(settings.boardTheme),
                pieceSet = settings.pieceSet,
                showCoords = settings.showCoords,
                showLegal = settings.showLegal,
                animationMs = settings.effectiveAnimationMs(systemReduced),
                autoQueen = settings.autoQueen,
                sounds = settings.sounds,
                notation = settings.moveNotation,
            )
            val nav = rememberSaveable(saver = Navigator.Saver) { Navigator() }
            val toaster = remember { Toaster() }
            val currentI18n by rememberUpdatedState(i18n)
            val announcer = remember { Announcer({ services.settings.value }, { currentI18n }, services.speech) }
            // Leaving a screen drops its pending announcements and stops speech (web clearAnnouncements).
            LaunchedEffect(nav.current.id) { announcer.clear() }
            val density = LocalDensity.current
            val scaled = remember(density, settings.uiScale) { Density(density.density, density.fontScale * settings.uiScale / 100f) }
            GrandMentorTheme(dark = dark) {
                CompositionLocalProvider(
                    LocalServices provides services,
                    LocalI18n provides i18n,
                    LocalBoardPrefs provides prefs,
                    LocalPieceArt provides services.pieceArt,
                    LocalBoardSound provides { name: String -> services.playSound(name) },
                    LocalToaster provides toaster,
                    LocalAnnouncer provides announcer,
                    LocalDensity provides scaled,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AppShell(nav) { m, r -> Screen(m, r) }
                        ToastHost(toaster)
                        AnnouncerHost(announcer)
                    }
                }
            }
        }
    }
}
