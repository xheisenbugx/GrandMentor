package io.github.xheisenbugx.grandmentor.ui.a11y

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Moves read aloud with the system text-to-speech engine (web `components/speech.js`). The engine
 * starts on first use (it is slow to bind); a burst of moves never builds a backlog. Nothing
 * here throws.
 */
class Speech(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: Pair<String, String>? = null
    private val pending = AtomicInteger(0)
    private var seq = 0

    @Synchronized
    private fun engine(): TextToSpeech? {
        tts?.let { return it }
        return runCatching {
            TextToSpeech(context.applicationContext) { status ->
                synchronized(this) {
                    ready = status == TextToSpeech.SUCCESS
                    if (ready) {
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { pending.updateAndGet { maxOf(0, it - 1) } }
                            @Deprecated("Deprecated in Java")
                            override fun onError(id: String?) { pending.updateAndGet { maxOf(0, it - 1) } }
                        })
                        pendingText?.let { (t, l) -> pendingText = null; say(t, l) }
                    }
                }
            }.also { tts = it }
        }.getOrNull()
    }

    /** Whether a voice for [languageTag] is installed: true / false, or null while starting. */
    fun voiceAvailable(languageTag: String): Boolean? = synchronized(this) {
        val e = tts ?: return null
        if (!ready) return null
        runCatching { e.isLanguageAvailable(Locale.forLanguageTag(languageTag)) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
    }

    /** Say [text] in [languageTag] (e.g. "es-ES"). Returns true when queued. */
    fun speak(text: String, languageTag: String): Boolean {
        val msg = text.replace(Regex("\\s+"), " ").trim().take(MAX_LEN)
        if (msg.isEmpty()) return false
        engine() ?: return false
        synchronized(this) {
            if (!ready) { pendingText = msg to languageTag; return true }
            return say(msg, languageTag)
        }
    }

    private fun say(msg: String, languageTag: String): Boolean = runCatching {
        val e = tts ?: return false
        // Keep up with the game: drop what hasn't been said yet instead of queuing behind it.
        val mode = if (pending.get() >= MAX_PENDING) { pending.set(0); TextToSpeech.QUEUE_FLUSH } else TextToSpeech.QUEUE_ADD
        val loc = Locale.forLanguageTag(languageTag)
        if (e.voice?.locale?.language != loc.language) e.setLanguage(loc)
        pending.incrementAndGet()
        e.speak(msg, mode, null, "gm-${++seq}") == TextToSpeech.SUCCESS
    }.getOrDefault(false)

    /** Stop speaking and drop anything queued. */
    fun cancel() {
        pending.set(0)
        synchronized(this) { pendingText = null }
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        synchronized(this) {
            runCatching { tts?.shutdown() }
            tts = null
            ready = false
        }
    }

    private companion object {
        const val MAX_PENDING = 2
        const val MAX_LEN = 300
    }
}
