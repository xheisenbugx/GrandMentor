package io.github.xheisenbugx.grandmentor

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Backend
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.Strings
import io.github.xheisenbugx.grandmentor.settings.SettingsStore
import io.github.xheisenbugx.grandmentor.sound.SoundPlayer
import io.github.xheisenbugx.grandmentor.ui.a11y.Speech
import io.github.xheisenbugx.grandmentor.ui.board.PieceArt

/** Process-wide services, provided to every screen through [LocalServices]. */
class AppServices(
    val backend: Backend,
    val settings: SettingsStore,
    val local: LocalStore,
    val strings: Strings,
    val pieceArt: PieceArt,
    val sounds: SoundPlayer?,
    /** Text-to-speech for moves read aloud (starts on first use). */
    val speech: Speech,
) {
    val api: Api get() = backend.api

    /** The web's `playSound(name, {force, style})` with the user's sound settings. */
    fun playSound(event: String, force: Boolean = false, style: String? = null) {
        val s = settings.value
        sounds?.play(event, s.soundPicks, s.soundVolume, s.sounds, force, style)
    }
}

val LocalServices = staticCompositionLocalOf<AppServices> { error("AppServices not provided") }
