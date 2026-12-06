package io.github.xheisenbugx.grandmentor

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.core.os.ConfigurationCompat
import io.github.xheisenbugx.grandmentor.core.Backend
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.core.Strings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-wide objects. The backend starts here so it overlaps the first frame. */
class GrandMentorApp : Application() {
    lateinit var backend: Backend
        private set
    lateinit var strings: Strings
        private set

    private val _language = MutableStateFlow(Language.Default)
    val language: StateFlow<Language> = _language

    override fun onCreate() {
        super.onCreate()
        syncLanguage(resources.configuration)
        strings = Strings(assets)
        backend = Backend(this) { _language.value.code }.also { it.start() }
    }

    /** Follows the device / per-app language (Android 13+ app language picker). */
    fun syncLanguage(config: Configuration) {
        val locales = ConfigurationCompat.getLocales(config)
        _language.value = Language.fromSystem((0 until locales.size()).mapNotNull { locales[it]?.toLanguageTag() })
    }

    fun setLanguage(lang: Language) {
        _language.value = lang
    }
}

val Context.app: GrandMentorApp get() = applicationContext as GrandMentorApp
