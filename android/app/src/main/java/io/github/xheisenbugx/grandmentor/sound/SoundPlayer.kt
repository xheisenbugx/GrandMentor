package io.github.xheisenbugx.grandmentor.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * GrandMentor — plays the synthesized sounds ([SoundSynth]) on Android. Mirrors the web's
 * `playSound(name, { force, style })` (web/js/components/sound.js).
 *
 * Each voice (`event:style`) is rendered once on a background thread, kept as 16-bit PCM and
 * played from a static [AudioTrack] (the data already sits in the mixer's shared memory, so a
 * play is just "rewind + start"). A voice keeps up to [TRACKS_PER_VOICE] tracks so the same sound
 * can overlap itself; different voices always overlap (a capture right after a move).
 *
 * Threads: [play] and [prewarm] only post work. All cache and track state lives on one audio
 * thread; rendering runs on a separate single render thread so a long render never delays a
 * play. Every audio call is guarded: a device without audio just stays silent.
 *
 * Memory: a bounded cache of rendered voices (the selected style of every event plus recent
 * previews, max [MAX_VOICES_CACHED]) and at most [MAX_TRACKS] live tracks.
 */
class SoundPlayer(context: Context) {
    private val appContext = context.applicationContext

    // Audio thread: owns every field below that is not @Volatile.
    private val audio = Executors.newSingleThreadExecutor { r -> Thread(r, "gm-sound").apply { isDaemon = true } }

    // Render thread: a deque so a sound the user is waiting for jumps ahead of pre-rendering.
    private val renderQueue = LinkedBlockingDeque<Runnable>()
    private val renderer = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, renderQueue) { r ->
        Thread(r, "gm-sound-render").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }

    @Volatile private var released = false

    private var sampleRate = 0

    /** Rendered voices keyed "event:style", in access order (least recently played first). */
    private val voices = LinkedHashMap<String, Voice>(32, 0.75f, true)
    private val rendering = HashSet<String>()
    private val pending = HashMap<String, Pending>() // a play waiting for its voice to render
    private var selected: Set<String> = emptySet()
    private val lastPlayed = HashMap<String, Long>() // event -> uptime ms (one entry per event)

    private class Slot(val track: AudioTrack) {
        var busyUntil = 0L
    }

    private class Voice(val pcm: ShortArray, val durationMs: Long) {
        val slots = ArrayList<Slot>(TRACKS_PER_VOICE)
    }

    private class Pending(val event: String, val master: Float, val at: Long)

    /**
     * Play [event] in the user's chosen style. No-op when sounds are disabled (unless [force]),
     * the event is set to 'none', the event is unknown, or the same event just played.
     * [style] plays that style instead of the chosen one (previews in Settings).
     * [volumePercent] is the `soundVolume` setting (0..100).
     */
    fun play(
        event: String,
        picks: Map<String, String>,
        volumePercent: Int,
        enabled: Boolean,
        force: Boolean = false,
        style: String? = null,
    ) {
        if (released) return
        val styles = SoundCatalog.stylesFor(event)
        if (styles.isEmpty()) return
        val st = if (style != null && style in styles) style else SoundCatalog.resolveStyle(picks, event) ?: return
        if (st == SoundCatalog.NONE) return
        if (!force && !enabled) return
        // Same master level as the web (0.9 leaves a little headroom for stacked sounds).
        val master = 0.9f * volumePercent.coerceIn(0, 100) / 100f
        if (master <= 0f) return
        val now = SystemClock.uptimeMillis()
        post { playNow(event, st, picks, master, now) }
    }

    /** Pre-render the selected style of every event (piece sounds first: heard within a second). */
    fun prewarm(picks: Map<String, String>) {
        if (released) return
        post {
            updateSelected(picks)
            for (event in PREWARM_ORDER) {
                val st = SoundCatalog.resolveStyle(picks, event) ?: continue
                if (st != SoundCatalog.NONE && voices[key(event, st)] == null) requestRender(event, st, urgent = false)
            }
        }
    }

    /** Stop everything and free the tracks. The player can't be used afterwards. */
    fun release() {
        if (released) return
        released = true
        renderer.shutdownNow()
        try {
            audio.execute {
                for (v in voices.values) for (s in v.slots) releaseTrack(s.track)
                voices.clear()
                pending.clear()
            }
        } catch (_: Exception) { /* already shut down */ }
        audio.shutdown()
    }

    // ---------------------------------------------------------------- audio thread

    private fun post(block: () -> Unit) {
        try {
            audio.execute {
                if (released) return@execute
                try { block() } catch (t: Throwable) { Log.w(TAG, "sound failed", t) }
            }
        } catch (_: Exception) { /* shut down */ }
    }

    private fun playNow(event: String, style: String, picks: Map<String, String>, master: Float, now: Long) {
        updateSelected(picks)
        if (activeVoices(now) >= MAX_ACTIVE) return
        // De-duplicate bursts of the same sound.
        if (now - (lastPlayed[event] ?: 0L) < MIN_GAP_MS) return
        lastPlayed[event] = now
        val k = key(event, style)
        val v = voices[k]
        if (v != null) {
            start(v, event, master, now)
        } else {
            // Not rendered yet: render it first in line and play it when ready (if still timely).
            pending[k] = Pending(event, master, now)
            requestRender(event, style, urgent = true)
        }
    }

    private fun start(v: Voice, event: String, master: Float, now: Long) {
        val slot = v.slots.firstOrNull { it.busyUntil <= now }
            ?: (if (v.slots.size < TRACKS_PER_VOICE) newSlot(v) else null)
            ?: v.slots.minByOrNull { it.busyUntil } // all busy: restart the oldest
            ?: return
        // Piece sounds vary pitch and level slightly so repeated moves never sound machine-made;
        // UI chimes stay exactly in tune.
        val varied = event in VARIED
        val rate = if (varied) 0.96 + Random.nextDouble() * 0.08 else 1.0
        val gain = if (varied) 0.88f + Random.nextFloat() * 0.12f else 1f
        val t = slot.track
        try {
            if (t.playState != AudioTrack.PLAYSTATE_STOPPED) t.stop()
            t.reloadStaticData()
            // Fails harmlessly on fast tracks that can't resample: then it just plays in tune.
            t.setPlaybackRate((sampleRate * rate).roundToInt())
            t.setVolume((master * gain).coerceIn(0f, 1f))
            t.play()
            slot.busyUntil = now + (v.durationMs / rate).toLong() + 30
        } catch (e: Exception) {
            Log.w(TAG, "play failed", e)
            v.slots.remove(slot)
            releaseTrack(t)
        }
    }

    /** A new static track holding the voice's PCM, or null (no audio, or too many tracks). */
    private fun newSlot(v: Voice): Slot? {
        if (v.pcm.isEmpty()) return null
        if (trackCount() >= MAX_TRACKS && !freeTrack(v)) return null
        val track = buildTrack(v.pcm.size * 2, lowLatency = true) ?: buildTrack(v.pcm.size * 2, lowLatency = false) ?: return null
        return try {
            track.write(v.pcm, 0, v.pcm.size)
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                releaseTrack(track)
                null
            } else {
                Slot(track).also { v.slots.add(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "track write failed", e)
            releaseTrack(track)
            null
        }
    }

    private fun buildTrack(bytes: Int, lowLatency: Boolean): AudioTrack? = try {
        val b = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bytes)
        if (lowLatency) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        b.build()
    } catch (e: Exception) {
        Log.w(TAG, "AudioTrack unavailable (lowLatency=$lowLatency)", e)
        null
    }

    private fun releaseTrack(t: AudioTrack) {
        try { t.release() } catch (_: Exception) { /* ignore */ }
    }

    private fun trackCount(): Int = voices.values.sumOf { it.slots.size }

    private fun activeVoices(now: Long): Int = voices.values.sumOf { v -> v.slots.count { it.busyUntil > now } }

    /**
     * Free one idle track for [forVoice]: from the least recently played voice, preferring
     * voices that are not selected. Returns false when every track is busy.
     */
    private fun freeTrack(forVoice: Voice): Boolean {
        val now = SystemClock.uptimeMillis()
        for (pass in 0..1) {
            for ((k, v) in voices) {
                if (v === forVoice || (pass == 0 && k in selected)) continue
                val s = v.slots.firstOrNull { it.busyUntil <= now } ?: continue
                v.slots.remove(s)
                releaseTrack(s.track)
                return true
            }
        }
        return false
    }

    private fun requestRender(event: String, style: String, urgent: Boolean) {
        val k = key(event, style)
        if (!rendering.add(k)) {
            if (urgent) promote(k)
            return
        }
        if (sampleRate == 0) sampleRate = nativeSampleRate()
        val sr = sampleRate
        val task = RenderTask(k) {
            val pcm = try {
                toPcm16(SoundSynth.render(event, style, sr))
            } catch (t: Throwable) {
                Log.w(TAG, "render failed $k", t)
                null
            }
            post { onRendered(k, pcm, sr) }
        }
        try {
            renderer.prestartCoreThread()
            if (urgent) renderQueue.offerFirst(task) else renderQueue.offerLast(task)
        } catch (_: Exception) {
            rendering.remove(k)
        }
    }

    /** Move a queued render to the front (the user is waiting for it). */
    private fun promote(k: String) {
        val task = renderQueue.firstOrNull { it is RenderTask && it.key == k } ?: return
        if (renderQueue.remove(task)) renderQueue.offerFirst(task)
    }

    private class RenderTask(val key: String, val body: () -> Unit) : Runnable {
        override fun run() = body()
    }

    private fun onRendered(k: String, pcm: ShortArray?, sr: Int) {
        rendering.remove(k)
        val wanted = pending.remove(k)
        if (pcm == null || sr != sampleRate) return
        val v = Voice(pcm, pcm.size * 1000L / sr)
        voices[k] = v
        trimVoices()
        // Selected voices get their track now, so their first play needs no track setup.
        if (k in selected && v.slots.isEmpty()) newSlot(v)
        // Play the sound that was waiting, unless it would now come noticeably late.
        val now = SystemClock.uptimeMillis()
        if (wanted != null && now - wanted.at <= LATE_MS) start(v, wanted.event, wanted.master, now)
    }

    /** Keep the cache bounded: drop the least recently played voices that are not selected. */
    private fun trimVoices() {
        if (voices.size <= MAX_VOICES_CACHED) return
        val now = SystemClock.uptimeMillis()
        val it = voices.entries.iterator()
        while (voices.size > MAX_VOICES_CACHED && it.hasNext()) {
            val (k, v) = it.next()
            if (k in selected || v.slots.any { s -> s.busyUntil > now }) continue
            for (s in v.slots) releaseTrack(s.track)
            it.remove()
        }
    }

    private fun updateSelected(picks: Map<String, String>) {
        selected = SoundCatalog.SOUND_NAMES.mapNotNullTo(HashSet()) { e ->
            SoundCatalog.resolveStyle(picks, e)?.takeIf { it != SoundCatalog.NONE }?.let { key(e, it) }
        }
    }

    /** The output's native rate: no resampling in the mixer, and eligible for the fast path. */
    private fun nativeSampleRate(): Int {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val prop = try { am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() } catch (_: Exception) { null }
        if (prop != null && prop in 8000..192000) return prop
        val native = try { AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) } catch (_: Exception) { 0 }
        return if (native in 8000..192000) native else 48000
    }

    private companion object {
        const val TAG = "GmSound"
        const val MAX_VOICES_CACHED = 40 // the selected voices (12) plus recently previewed ones
        const val MAX_TRACKS = 24 // live AudioTracks across all voices
        const val TRACKS_PER_VOICE = 3 // how many times one sound can overlap itself
        const val MAX_ACTIVE = 12 // hard cap on concurrently playing voices
        const val MIN_GAP_MS = 35L // de-duplicate bursts of the same sound
        const val LATE_MS = 250L // a sound later than this after its cause is dropped

        val VARIED = setOf("move", "capture", "castle", "check", "promote")
        val PREWARM_ORDER = listOf("move", "capture", "check", "castle", "promote", "correct", "wrong", "illegal", "lowTime", "notify", "gameStart", "gameEnd")

        fun key(event: String, style: String) = "$event:$style"

        fun toPcm16(x: FloatArray): ShortArray = ShortArray(x.size) { (x[it].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort() }
    }
}
