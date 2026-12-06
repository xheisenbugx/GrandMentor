package io.github.xheisenbugx.grandmentor

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.core.os.ConfigurationCompat
import io.github.xheisenbugx.grandmentor.core.Backend
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Strings
import io.github.xheisenbugx.grandmentor.settings.SettingsStore
import io.github.xheisenbugx.grandmentor.sound.SoundCatalog
import io.github.xheisenbugx.grandmentor.sound.SoundPlayer
import io.github.xheisenbugx.grandmentor.ui.a11y.Speech
import io.github.xheisenbugx.grandmentor.ui.board.PieceArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** Process-wide objects. The backend starts here so it overlaps the first frame. */
class GrandMentorApp : Application() {
    lateinit var services: AppServices
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val systemLanguage = MutableStateFlow(Language.Default)

    /** The UI language: the user's choice in Settings, else the device's. */
    lateinit var language: StateFlow<Language>
        private set

    override fun onCreate() {
        super.onCreate()
        syncLanguage(resources.configuration)
        val dataDir = File(filesDir, "datastore")
        val settings = SettingsStore(File(dataDir, "settings.json"), SoundCatalog::isValidSoundPicks)
        language = combine(settings.flow, systemLanguage) { s, sys -> Language.of(s.language) ?: sys }
            .stateIn(scope, SharingStarted.Eagerly, Language.of(settings.value.language) ?: systemLanguage.value)
        val backend = Backend(this) { language.value.code }.also { it.start() }
        val art = PieceArt(assets)
        val sounds = runCatching { SoundPlayer(this) }.getOrNull()
        services = AppServices(backend, settings, LocalStore(File(dataDir, "local.json")), Strings(assets), art, sounds, Speech(this))
        // Warm the caches the first screen needs: piece bitmaps at about a phone board's square
        // size, and the selected sounds.
        scope.launch {
            val px = resources.displayMetrics.widthPixels / 8
            runCatching { art.load(settings.value.pieceSet, px) }
            runCatching { sounds?.prewarm(settings.value.soundPicks) }
        }
    }

    /** Follows the device / per-app language (Android 13+ app language picker). */
    fun syncLanguage(config: Configuration) {
        val locales = ConfigurationCompat.getLocales(config)
        systemLanguage.value = Language.fromSystem((0 until locales.size()).mapNotNull { locales[it]?.toLanguageTag() })
    }
}

val Context.app: GrandMentorApp get() = applicationContext as GrandMentorApp
