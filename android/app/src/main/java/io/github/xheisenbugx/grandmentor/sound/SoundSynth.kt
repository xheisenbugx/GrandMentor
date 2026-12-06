package io.github.xheisenbugx.grandmentor.sound

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * GrandMentor — synthesized sound effects, rendered offline in pure Kotlin (no audio files).
 * Port of web/js/components/sound.js: the same recipes (oscillators, noise bursts, envelopes,
 * filters, room) for every event × style, with small DSP helpers standing in for the WebAudio
 * nodes the web graph uses:
 *  - OscillatorNode → band-limited wavetables normalised like WebAudio's built-in waves;
 *  - GainNode/AudioParam automation → [Param] (setValueAtTime, linear/exponential ramps,
 *    setTargetAtTime), evaluated incrementally per sample;
 *  - BiquadFilterNode → RBJ cookbook biquads with WebAudio's coefficient formulas (lowpass and
 *    highpass take Q in dB, bandpass a plain Q);
 *  - ConvolverNode (the small room) → FFT convolution with the same impulse, normalised by the
 *    ConvolverNode rule.
 *
 * Output is mono (the web renders stereo only because of the two-channel room impulse; the mono
 * downmix is exactly dry + room × (left + right) / 2, so we convolve once with the averaged
 * impulse). Noise uses the web's LCG with the web's seeds, so the noise is the same sequence.
 *
 * Checked against Chrome's OfflineAudioContext renders of every voice: same levels and
 * envelopes. Chrome runs an oscillator at its default 440 Hz for the rest of the 128-frame
 * render quantum in which it starts, which shifts the phase of later partials. That is a
 * browser quirk (not the spec, not other browsers) and lasts under 3 ms, so it is not copied
 * here. Outside it, the renders match sample for sample.
 *
 * Rendering is synchronous and allocation-light (two voice-length buses plus FFT scratch); the
 * tables (noise, waves, room spectrum) are cached per sample rate and shared between threads.
 */
object SoundSynth {
    /** Render [event] in [style] (mono, -1..1). 'none' renders an empty buffer. */
    fun render(event: String, style: String, sampleRate: Int = 44100): FloatArray {
        require(sampleRate in 8000..192000) { "unsupported sample rate $sampleRate" }
        if (style == SoundCatalog.NONE && SoundCatalog.stylesFor(event).isNotEmpty()) return FloatArray(0)
        val r = recipe(event, style) ?: throw IllegalArgumentException("no sound $event:$style")
        val v = Voice(sampleRate, ceil(sampleRate * r.dur).toInt())
        r.play(v, 0.002)
        return v.finish(r.room, r.peak)
    }

    /** Nominal length in seconds of a voice (before trailing silence is trimmed), or null. */
    fun durationOf(event: String, style: String): Double? = recipe(event, style)?.dur

    // ------------------------------------------------------------------ recipes

    private const val DRY = 1
    private const val WET = 2
    private const val BOTH = 3

    private const val SINE = 0
    private const val SQUARE = 1
    private const val SAWTOOTH = 2
    private const val TRIANGLE = 3

    private const val LOWPASS = 0
    private const val HIGHPASS = 1
    private const val BANDPASS = 2

    /** How hard a piece touches: level, low-body weight, brightness and pitch multipliers. */
    private class Hit(val level: Double = 1.0, val weight: Double = 1.0, val bright: Double = 1.0, val pitch: Double = 1.0)

    private val PLAIN = Hit()

    /** One resonant mode: kind 'b' scales with weight (the low body), 'h' with brightness. */
    private class ModeSpec(val f: Double, val a: Double, val tau: Double, val kind: Char = ' ')

    /** Biquad-filtered noise: `pitched` follows the pitch, kind 'h' brightness. */
    private class BurstSpec(
        val type: Int, val freq: Double, val q: Double = 0.7, val amp: Double, val tau: Double,
        val pitched: Boolean = false, val kind: Char = ' ',
    )

    /** A struck object described as resonant modes + noise bursts. */
    private class StruckSpec(val modes: List<ModeSpec>, val bursts: List<BurstSpec>)

    private fun struck(v: Voice, bus: Int, t: Double, spec: StruckSpec, o: Hit) {
        for (m in spec.modes) {
            val k = when (m.kind) { 'b' -> o.weight; 'h' -> o.bright; else -> 1.0 }
            v.mode(bus, t, m.f * o.pitch, m.a * o.level * k, m.tau)
        }
        for (b in spec.bursts) {
            v.burst(bus, t, b.type, if (b.pitched) b.freq * o.pitch else b.freq, b.q, b.amp * o.level * (if (b.kind == 'h') o.bright else 1.0), b.tau)
        }
    }

    // ---- piece materials
    // land = a piece touching the board; strike = the attacker knocking the captured piece.
    // `wood` is the original GrandMentor sound: a felt-padded wooden piece on a wooden board.

    private val WOOD_LAND = StruckSpec(
        listOf(ModeSpec(150.0, 0.42, 0.030, 'b'), ModeSpec(310.0, 0.30, 0.020, 'b'), ModeSpec(720.0, 0.26, 0.013), ModeSpec(1180.0, 0.22, 0.009, 'h'), ModeSpec(1930.0, 0.13, 0.006, 'h'), ModeSpec(3150.0, 0.06, 0.0035, 'h')),
        listOf(BurstSpec(BANDPASS, 1400.0, q = 0.9, amp = 0.30, tau = 0.006, pitched = true), BurstSpec(HIGHPASS, 4200.0, amp = 0.10, tau = 0.0018, kind = 'h')),
    )
    private val WOOD_STRIKE = StruckSpec(
        listOf(ModeSpec(1650.0, 0.26, 0.007), ModeSpec(2480.0, 0.22, 0.005), ModeSpec(3720.0, 0.14, 0.0035), ModeSpec(5300.0, 0.07, 0.0022)),
        listOf(BurstSpec(HIGHPASS, 2600.0, q = 0.8, amp = 0.42, tau = 0.0028)),
    )

    // Stone: harder contact, higher and longer-ringing modes.
    private val MARBLE_LAND = StruckSpec(
        listOf(ModeSpec(190.0, 0.36, 0.022, 'b'), ModeSpec(455.0, 0.26, 0.020, 'b'), ModeSpec(1240.0, 0.24, 0.028), ModeSpec(2210.0, 0.20, 0.024, 'h'), ModeSpec(3480.0, 0.13, 0.018, 'h'), ModeSpec(5150.0, 0.07, 0.012, 'h')),
        listOf(BurstSpec(HIGHPASS, 3200.0, amp = 0.34, tau = 0.0022, kind = 'h'), BurstSpec(BANDPASS, 2000.0, q = 1.2, amp = 0.12, tau = 0.003, pitched = true)),
    )
    private val MARBLE_STRIKE = StruckSpec(
        listOf(ModeSpec(2350.0, 0.28, 0.022), ModeSpec(3640.0, 0.22, 0.017), ModeSpec(5080.0, 0.13, 0.012), ModeSpec(6900.0, 0.06, 0.008)),
        listOf(BurstSpec(HIGHPASS, 3800.0, amp = 0.40, tau = 0.0022)),
    )

    // Hollow plastic club set on a roll-up vinyl board: short, clicky, little body.
    private val PLASTIC_LAND = StruckSpec(
        listOf(ModeSpec(380.0, 0.34, 0.011, 'b'), ModeSpec(860.0, 0.32, 0.008), ModeSpec(1720.0, 0.20, 0.005, 'h'), ModeSpec(2900.0, 0.10, 0.003, 'h')),
        listOf(BurstSpec(BANDPASS, 2300.0, q = 1.4, amp = 0.36, tau = 0.0032, pitched = true), BurstSpec(HIGHPASS, 5000.0, amp = 0.08, tau = 0.0012, kind = 'h')),
    )
    private val PLASTIC_STRIKE = StruckSpec(
        listOf(ModeSpec(1900.0, 0.30, 0.006), ModeSpec(3050.0, 0.20, 0.004), ModeSpec(4400.0, 0.10, 0.0028)),
        listOf(BurstSpec(HIGHPASS, 3000.0, amp = 0.45, tau = 0.002)),
    )

    // Thick felt: a muffled thump with almost no click.
    private val FELT_LAND = StruckSpec(
        listOf(ModeSpec(118.0, 0.50, 0.034, 'b'), ModeSpec(245.0, 0.32, 0.024, 'b'), ModeSpec(510.0, 0.14, 0.012), ModeSpec(860.0, 0.05, 0.006, 'h')),
        listOf(BurstSpec(LOWPASS, 900.0, amp = 0.40, tau = 0.009, pitched = true)),
    )
    private val FELT_STRIKE = StruckSpec(
        listOf(ModeSpec(880.0, 0.16, 0.008), ModeSpec(1320.0, 0.10, 0.006)),
        listOf(BurstSpec(LOWPASS, 1900.0, amp = 0.30, tau = 0.005)),
    )

    // Glass pieces: a soft knock and a bright, ringing "tink".
    private val GLASS_LAND = StruckSpec(
        listOf(ModeSpec(210.0, 0.22, 0.014, 'b'), ModeSpec(1520.0, 0.18, 0.070), ModeSpec(3180.0, 0.13, 0.055, 'h'), ModeSpec(4890.0, 0.07, 0.040, 'h'), ModeSpec(6900.0, 0.035, 0.030, 'h')),
        listOf(BurstSpec(HIGHPASS, 5500.0, amp = 0.14, tau = 0.0014, kind = 'h')),
    )
    private val GLASS_STRIKE = StruckSpec(
        listOf(ModeSpec(2640.0, 0.22, 0.090), ModeSpec(4310.0, 0.14, 0.065), ModeSpec(6120.0, 0.07, 0.045)),
        listOf(BurstSpec(HIGHPASS, 6000.0, amp = 0.20, tau = 0.0012)),
    )

    // A tiny UI tick: present but out of the way.
    private val CLICK_LAND = StruckSpec(
        listOf(ModeSpec(2400.0, 0.18, 0.003), ModeSpec(150.0, 0.18, 0.010, 'b')),
        listOf(BurstSpec(HIGHPASS, 3000.0, amp = 0.35, tau = 0.0012)),
    )
    private val CLICK_STRIKE = StruckSpec(
        listOf(ModeSpec(3400.0, 0.18, 0.0025)),
        listOf(BurstSpec(HIGHPASS, 4500.0, amp = 0.35, tau = 0.001)),
    )

    /**
     * A piece material. room/dur scale the event's reverb send and length; accent is the waveform
     * (and level) of the little tune that check and promotion add; level evens out loudness.
     */
    private abstract class Material(
        val room: Double, val dur: Double, val accentWave: Int, val accentK: Double, val level: Double = 1.0,
    ) {
        abstract fun land(v: Voice, bus: Int, t: Double, o: Hit = PLAIN)
        abstract fun strike(v: Voice, bus: Int, t: Double, o: Hit = PLAIN)
    }

    private class SpecMaterial(
        val landSpec: StruckSpec, val strikeSpec: StruckSpec, room: Double, dur: Double, accentWave: Int, accentK: Double,
    ) : Material(room, dur, accentWave, accentK) {
        override fun land(v: Voice, bus: Int, t: Double, o: Hit) = struck(v, bus, t, landSpec, o)
        override fun strike(v: Voice, bus: Int, t: Double, o: Hit) = struck(v, bus, t, strikeSpec, o)
    }

    // Square waves sound much louder at the same peak, hence the lower level.
    private object Retro : Material(room = 0.0, dur = 1.0, accentWave = SQUARE, accentK = 0.5, level = 0.5) {
        override fun land(v: Voice, bus: Int, t: Double, o: Hit) =
            v.blip(bus, t, 330 * o.pitch, 165 * o.pitch, 0.06, 0.2 * o.level * min(o.weight, 1.2), SQUARE)

        override fun strike(v: Voice, bus: Int, t: Double, o: Hit) {
            v.burst(bus, t, LOWPASS, 3000.0, 0.7, 0.3 * o.level, 0.01)
            v.blip(bus, t, 880 * o.pitch, 220 * o.pitch, 0.07, 0.14 * o.level, SQUARE)
        }
    }

    private object Pop : Material(room = 0.5, dur = 1.0, accentWave = SINE, accentK = 0.9, level = 0.65) {
        override fun land(v: Voice, bus: Int, t: Double, o: Hit) {
            v.blip(bus, t, 820 * o.pitch, 260 * o.pitch, 0.045, 0.5 * o.level, SINE)
            v.burst(bus, t, HIGHPASS, 4000.0, 0.7, 0.05 * o.level, 0.001)
        }

        override fun strike(v: Voice, bus: Int, t: Double, o: Hit) =
            v.blip(bus, t, 1300 * o.pitch, 500 * o.pitch, 0.035, 0.4 * o.level, SINE)
    }

    private val MATERIALS: Map<String, Material> = mapOf(
        "wood" to SpecMaterial(WOOD_LAND, WOOD_STRIKE, room = 1.0, dur = 1.0, accentWave = TRIANGLE, accentK = 1.0),
        "marble" to SpecMaterial(MARBLE_LAND, MARBLE_STRIKE, room = 1.4, dur = 1.3, accentWave = SINE, accentK = 1.1),
        "plastic" to SpecMaterial(PLASTIC_LAND, PLASTIC_STRIKE, room = 0.8, dur = 1.0, accentWave = TRIANGLE, accentK = 0.8),
        "felt" to SpecMaterial(FELT_LAND, FELT_STRIKE, room = 0.7, dur = 1.0, accentWave = SINE, accentK = 0.7),
        "glass" to SpecMaterial(GLASS_LAND, GLASS_STRIKE, room = 1.6, dur = 1.5, accentWave = SINE, accentK = 1.1),
        "retro" to Retro,
        "pop" to Pop,
        "click" to SpecMaterial(CLICK_LAND, CLICK_STRIKE, room = 0.5, dur = 1.0, accentWave = SINE, accentK = 0.6),
    )

    /** Piece events: what happens on the board, in terms of the material's land/strike. */
    private class PieceEvent(val dur: Double, val room: Double, val peak: Double, val play: (Material, Voice, Double) -> Unit)

    // The web plays piece hits into both the dry and the room bus; BOTH does that in one pass.
    private val PIECE_EVENTS: Map<String, PieceEvent> = mapOf(
        "move" to PieceEvent(0.45, 0.16, 0.75) { m, v, t -> m.land(v, BOTH, t) },
        "capture" to PieceEvent(0.5, 0.18, 0.9) { m, v, t ->
            // Attacker strikes the victim, then lands a little harder and brighter than a quiet move.
            m.strike(v, BOTH, t, Hit(level = 1.0))
            m.land(v, BOTH, t + 0.022, Hit(level = 1.2, weight = 1.15, bright = 1.25, pitch = 1.04))
        },
        "castle" to PieceEvent(0.6, 0.16, 0.75) { m, v, t ->
            m.land(v, BOTH, t, Hit(level = 0.95, pitch = 1.02)) // king
            m.land(v, BOTH, t + 0.105, Hit(level = 0.85, weight = 1.1, pitch = 0.94)) // rook
        },
        "check" to PieceEvent(0.6, 0.2, 0.8) { m, v, t ->
            m.land(v, BOTH, t, Hit(level = 1.1, bright = 1.35, pitch = 1.06))
            v.tone(DRY, t + 0.015, 988.0, 0.16, 0.07 * m.accentK, m.accentWave, 0.0)
            v.tone(DRY, t + 0.085, 1319.0, 0.22, 0.06 * m.accentK, m.accentWave, 0.0)
        },
        "promote" to PieceEvent(0.8, 0.2, 0.75) { m, v, t ->
            m.land(v, BOTH, t, Hit(level = 1.0, bright = 1.1))
            doubleArrayOf(523.0, 659.0, 784.0, 1047.0).forEachIndexed { i, f ->
                v.tone(DRY, t + 0.06 + i * 0.06, f, 0.18, 0.07 * m.accentK, m.accentWave, 0.0)
            }
        },
    )

    // ---- chime timbres
    // Each chime event is a short tune of notes. The waveform is what the default `chime` timbre
    // uses; the other timbres play the same notes their own way. slide = 0 means no slide.

    private class Note(val start: Double, val f: Double, val dur: Double, val gain: Double, val wave: Int, val slide: Double = 0.0)

    private class ChimeEvent(val dur: Double, val room: Double, val notes: List<Note>)

    private val CHIME_EVENTS: Map<String, ChimeEvent> = mapOf(
        "gameStart" to ChimeEvent(0.7, 0.2, listOf(Note(0.0, 523.0, 0.16, 0.09, TRIANGLE), Note(0.1, 659.0, 0.16, 0.09, TRIANGLE), Note(0.2, 784.0, 0.32, 0.1, TRIANGLE))),
        "gameEnd" to ChimeEvent(
            1.4, 0.25,
            listOf(
                Note(0.0, 392.0, 0.7, 0.08, SINE), Note(0.0, 494.0, 0.7, 0.08, SINE), Note(0.0, 587.0, 0.7, 0.08, SINE),
                Note(0.22, 523.0, 0.9, 0.07, SINE), Note(0.22, 659.0, 0.9, 0.07, SINE), Note(0.22, 784.0, 0.9, 0.07, SINE),
            ),
        ),
        "lowTime" to ChimeEvent(0.5, 0.08, listOf(Note(0.0, 1568.0, 0.07, 0.11, TRIANGLE), Note(0.14, 1568.0, 0.07, 0.11, TRIANGLE), Note(0.28, 1568.0, 0.1, 0.11, TRIANGLE))),
        "illegal" to ChimeEvent(0.25, 0.0, listOf(Note(0.0, 180.0, 0.12, 0.12, TRIANGLE, 140.0))),
        "correct" to ChimeEvent(0.45, 0.15, listOf(Note(0.0, 784.0, 0.14, 0.14, TRIANGLE), Note(0.09, 1175.0, 0.24, 0.14, TRIANGLE))),
        "wrong" to ChimeEvent(0.5, 0.1, listOf(Note(0.0, 392.0, 0.16, 0.12, SAWTOOTH, 330.0), Note(0.12, 311.0, 0.26, 0.1, SAWTOOTH, 247.0))),
        "notify" to ChimeEvent(0.5, 0.15, listOf(Note(0.0, 1319.0, 0.22, 0.1, SINE), Note(0.08, 1760.0, 0.3, 0.07, SINE))),
    )

    /** Timbres: how one note of a chime tune is played. dur scales the event's length. */
    private abstract class Timbre(val dur: Double, val room: Double) {
        abstract fun note(v: Voice, bus: Int, t: Double, n: Note)
    }

    private val BELL_PARTIALS = doubleArrayOf(1.0, 1.0, 2.76, 0.45, 5.4, 0.22, 8.93, 0.1) // ratio, amp pairs

    private val TIMBRES: Map<String, Timbre> = mapOf(
        "chime" to object : Timbre(1.0, 1.0) {
            override fun note(v: Voice, bus: Int, t: Double, n: Note) = v.tone(bus, t, n.f, n.dur, n.gain, n.wave, n.slide)
        },
        "bell" to object : Timbre(1.8, 1.3) {
            override fun note(v: Voice, bus: Int, t: Double, n: Note) {
                val r = if (n.slide > 0) n.slide / n.f else 1.0
                for (i in 0 until 4) {
                    val m = BELL_PARTIALS[2 * i]
                    val a = BELL_PARTIALS[2 * i + 1]
                    v.partial(bus, t, n.f * m, r, n.gain * a * 0.5, (n.dur * 0.9 + 0.12) / (1 + i * 0.7), n.dur * 2.4 + 0.2)
                }
            }
        },
        "marimba" to object : Timbre(0.9, 0.9) {
            override fun note(v: Voice, bus: Int, t: Double, n: Note) {
                val r = if (n.slide > 0) n.slide / n.f else 1.0
                val tau = min(0.16, 0.05 + 40 / n.f)
                v.partial(bus, t, n.f, r, n.gain * 0.6, tau, min(n.dur, 0.5) + 0.3)
                v.partial(bus, t, n.f * 3.93, r, n.gain * 0.14, tau * 0.35, 0.2)
                v.partial(bus, t, n.f * 9.9, r, n.gain * 0.025, tau * 0.15, 0.08)
            }
        },
        "retro" to object : Timbre(1.0, 0.0) {
            override fun note(v: Voice, bus: Int, t: Double, n: Note) =
                v.blip(bus, t, n.f, if (n.slide > 0) n.slide else n.f, max(0.06, n.dur), n.gain * 0.3, SQUARE)
        },
        "beep" to object : Timbre(0.8, 0.3) {
            override fun note(v: Voice, bus: Int, t: Double, n: Note) =
                v.blip(bus, t, n.f, if (n.slide > 0) n.slide else n.f, min(max(0.05, n.dur), 0.14), n.gain * 0.4, SINE)
        },
    )

    /** The recipe for an event in a style. peak = 0 means "not normalised" (chimes). */
    private class Recipe(val dur: Double, val room: Double, val peak: Double, val play: (Voice, Double) -> Unit)

    private fun recipe(event: String, style: String): Recipe? {
        PIECE_EVENTS[event]?.let { pe ->
            val m = MATERIALS[style] ?: return null
            return Recipe(pe.dur * m.dur, pe.room * m.room, pe.peak * m.level) { v, t -> pe.play(m, v, t) }
        }
        val ce = CHIME_EVENTS[event] ?: return null
        val tm = TIMBRES[style] ?: return null
        val room = ce.room * tm.room
        // The classic chime stays dry (as it always was); the other timbres get a little room.
        val bus = if (style != "chime" && room > 0) BOTH else DRY
        return Recipe(ce.dur * tm.dur + (if (style == "bell") 0.4 else 0.0), room, 0.0) { v, t ->
            for (n in ce.notes) tm.note(v, bus, t + n.start, n)
        }
    }

    // ------------------------------------------------------------------ the renderer

    /** One voice being rendered: a dry bus and a room-send bus, filled node by node. */
    private class Voice(val sr: Int, val n: Int) {
        val dry = FloatArray(n)
        val wet = FloatArray(n)
        private var wetUsed = false
        private val invSr = 1.0 / sr
        private val noise = noiseFor(sr)
        private val freq = Param()
        private val gain = Param()

        /** First frame at or after time t (WebAudio starts and stops nodes on frame boundaries). */
        private fun frameAt(t: Double): Int = ceil(t * sr - 1e-7).toInt()

        private fun add(bus: Int, i: Int, s: Float) {
            if ((bus and DRY) != 0) dry[i] += s
            if ((bus and WET) != 0) wet[i] += s
        }

        /** A damped sinusoid: one resonant mode of the material. tau = decay time constant (s). */
        fun mode(bus: Int, t: Double, f: Double, amp: Double, tau: Double) {
            // Real wood drops a hair in pitch as the impact energy dissipates.
            freq.reset(f).set(f, t).expTo(f * 0.985, t + tau * 4)
            gain.reset(1.0).set(0.0, t).linTo(amp, t + 0.0012).target(0.0, t + 0.0012, tau)
            osc(bus, SINE, t, t + 0.0012 + tau * 9, f)
        }

        /** A sine partial with an exponential decay (bells, marimba bars). */
        fun partial(bus: Int, t: Double, f: Double, slideRatio: Double, amp: Double, tau: Double, len: Double) {
            freq.reset(f).set(f, t)
            if (slideRatio != 1.0) freq.expTo(f * slideRatio, t + len * 0.6)
            gain.reset(1.0).set(0.0, t).linTo(amp, t + 0.002).target(0.0, t + 0.002, tau)
            osc(bus, SINE, t, t + len, max(f, f * slideRatio))
        }

        /** A soft tone with attack/decay (UI chimes). slideTo = 0: no slide. */
        fun tone(bus: Int, t: Double, f: Double, dur: Double, g: Double, wave: Int, slideTo: Double) {
            freq.reset(f).set(f, t)
            if (slideTo > 0) freq.expTo(slideTo, t + dur)
            gain.reset(1.0).set(0.0001, t).expTo(g, t + 0.01).expTo(0.0001, t + dur)
            osc(bus, wave, t, t + dur + 0.03, max(f, slideTo))
        }

        /** A tone that slides from f0 to f1 with a fast plucked envelope (8-bit blips, bubble pops). */
        fun blip(bus: Int, t: Double, f0: Double, f1: Double, dur: Double, g: Double, wave: Int) {
            val to = max(20.0, f1)
            freq.reset(f0).set(f0, t).expTo(to, t + dur)
            gain.reset(1.0).set(0.0, t).linTo(g, t + 0.002).set(g, t + dur * 0.6).linTo(0.0, t + dur)
            osc(bus, wave, t, t + dur + 0.02, max(f0, to))
        }

        /** OscillatorNode → GainNode, using the current [freq] and [gain] automation. */
        private fun osc(bus: Int, wave: Int, t: Double, stop: Double, fMax: Double) {
            val table = Waves.table(wave, (sr / 2.0 / fMax).toInt()) ?: return // above Nyquist: silent
            val start = frameAt(t)
            val end = min(frameAt(stop), n)
            if (start >= end) return
            if ((bus and WET) != 0) wetUsed = true
            freq.start(start, sr)
            gain.start(start, sr)
            var phase = 0.0 // in cycles; WebAudio oscillators start at phase 0
            for (i in start until end) {
                val f = freq.next()
                val g = gain.next()
                val x = phase * Waves.SIZE
                val k = x.toInt()
                val a = table[k]
                val s = a + (table[k + 1] - a) * (x - k).toFloat()
                add(bus, i, (s * g).toFloat())
                phase += f * invSr
                if (phase >= 1.0) phase -= floor(phase)
            }
        }

        /** A filtered noise burst: the contact "click" / felt scuff of an impact. */
        fun burst(bus: Int, t: Double, type: Int, f: Double, q: Double, amp: Double, tau: Double) {
            gain.reset(1.0).set(0.0, t).linTo(amp, t + 0.0006).target(0.0, t + 0.0006, tau)
            val start = frameAt(t)
            val stop = min(frameAt(t + tau * 10 + 0.01), start + noise.size)
            // The filter keeps ringing after the source stops; 20 ms covers it (the gain is ~0 by then).
            val end = min(stop + sr / 50, n)
            if (start >= end) return
            if ((bus and WET) != 0) wetUsed = true
            val c = biquad(type, f, q, sr) ?: return
            val b0 = c[0]; val b1 = c[1]; val b2 = c[2]; val a1 = c[3]; val a2 = c[4]
            var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
            gain.start(start, sr)
            for (i in start until end) {
                val x = if (i < stop) noise[i - start].toDouble() else 0.0
                val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x; y2 = y1; y1 = y
                add(bus, i, (y * gain.next()).toFloat())
            }
        }

        /** Mix the room in, normalise and trim. Returns the final mono buffer. */
        fun finish(room: Double, peak: Double): FloatArray {
            if (room > 0 && wetUsed) {
                val ir = Room.impulse(sr)
                val y = Room.convolve(wet, ir.data, n, ir.spectra)
                for (i in 0 until n) dry[i] += (room * y[i]).toFloat()
            }
            // Scale so the loudest sample hits `peak` (consistent levels, no clipping).
            var top = 0f
            for (x in dry) top = max(top, abs(x))
            if (peak > 0 && top > 0f) {
                val k = (peak / top).toFloat()
                for (i in 0 until n) dry[i] *= k
                top *= k
            }
            if (top > 1f) for (i in 0 until n) dry[i] = dry[i].coerceIn(-1f, 1f)
            // Drop the silent tail (below half a 16-bit step): less memory, shorter track.
            var len = n
            while (len > 0 && abs(dry[len - 1]) < SILENCE) len--
            return if (len == n) dry else dry.copyOf(len)
        }
    }

    private const val SILENCE = 1f / 65536f

    /**
     * BiquadFilterNode coefficients (WebAudio spec, RBJ cookbook) as [b0, b1, b2, a1, a2] / a0.
     * Lowpass/highpass read Q in dB, bandpass as a plain Q. Null = the filter outputs silence.
     */
    private fun biquad(type: Int, f: Double, q: Double, sr: Int): DoubleArray? {
        val fn = (f / (sr / 2.0)).coerceIn(0.0, 1.0)
        if (fn >= 1.0) return if (type == LOWPASS) doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) else null
        if (fn <= 0.0) return if (type == HIGHPASS) doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) else null
        val w0 = PI * fn
        val cw = cos(w0)
        val sw = sin(w0)
        val b0: Double; val b1: Double; val b2: Double; val a0: Double; val a2: Double
        when (type) {
            BANDPASS -> {
                val alpha = sw / (2 * q)
                b0 = alpha; b1 = 0.0; b2 = -alpha; a0 = 1 + alpha; a2 = 1 - alpha
            }
            else -> {
                val alpha = sw / (2 * 10.0.pow(q / 20))
                if (type == LOWPASS) { b0 = (1 - cw) / 2; b1 = 1 - cw; b2 = (1 - cw) / 2 } else { b0 = (1 + cw) / 2; b1 = -(1 + cw); b2 = (1 + cw) / 2 }
                a0 = 1 + alpha; a2 = 1 - alpha
            }
        }
        return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, -2 * cw / a0, a2 / a0)
    }

    // ------------------------------------------------------------------ AudioParam automation

    /**
     * A tiny AudioParam: the automation events the recipes use (setValueAtTime,
     * linearRampToValueAtTime, exponentialRampToValueAtTime, setTargetAtTime), added in time order
     * and evaluated sample by sample with WebAudio's formulas (ramps run from the previous event).
     * Reused between nodes to avoid allocations.
     */
    private class Param {
        private val kind = IntArray(MAX)
        private val at = DoubleArray(MAX)
        private val value = DoubleArray(MAX)
        private val tc = DoubleArray(MAX)
        private var count = 0
        private var default = 0.0

        private var sr = 44100.0
        private var frame = 0
        private var seg = -1 // index of the governing event, -1 = before the first one
        private var nextBoundary = Int.MAX_VALUE
        private var mode = HOLD
        private var cur = 0.0
        private var step = 0.0
        private var goal = 0.0

        fun reset(defaultValue: Double): Param { count = 0; default = defaultValue; return this }
        fun set(v: Double, t: Double) = add(SET, v, t, 0.0)
        fun linTo(v: Double, t: Double) = add(LIN, v, t, 0.0)
        fun expTo(v: Double, t: Double) = add(EXP, v, t, 0.0)
        fun target(v: Double, t: Double, tau: Double) = add(TARGET, v, t, tau)

        private fun add(k: Int, v: Double, t: Double, tau: Double): Param {
            check(count < MAX)
            kind[count] = k; value[count] = v; at[count] = t; tc[count] = tau
            count++
            return this
        }

        private fun boundary(i: Int): Int = ceil(at[i] * sr - 1e-7).toInt()

        /** Value right at the time of event i. */
        private fun startValue(i: Int): Double = when {
            i < 0 -> default
            kind[i] != TARGET -> value[i]
            // A target curve starts from wherever the previous segment left the value.
            i == 0 -> default
            kind[i - 1] == TARGET -> value[i - 1] + (startValue(i - 1) - value[i - 1]) * exp(-(at[i] - at[i - 1]) / tc[i - 1])
            else -> value[i - 1]
        }

        fun start(startFrame: Int, sampleRate: Int) {
            sr = sampleRate.toDouble()
            frame = startFrame
            seg = -1
            enter()
        }

        private fun enter() {
            while (seg + 1 < count && boundary(seg + 1) <= frame) seg++
            nextBoundary = if (seg + 1 < count) boundary(seg + 1) else Int.MAX_VALUE
            val now = frame / sr
            val t0 = if (seg >= 0) at[seg] else 0.0
            val v0 = startValue(seg)
            val nk = if (seg + 1 < count) kind[seg + 1] else -1
            val t1 = if (seg + 1 < count) at[seg + 1] else 0.0
            when {
                nk == LIN && t1 > t0 -> {
                    val v1 = value[seg + 1]
                    cur = v0 + (v1 - v0) * (now - t0) / (t1 - t0)
                    step = (v1 - v0) / ((t1 - t0) * sr)
                    mode = LIN
                }
                nk == EXP && t1 > t0 && v0 * value[seg + 1] > 0 -> {
                    val ratio = value[seg + 1] / v0
                    cur = v0 * ratio.pow((now - t0) / (t1 - t0))
                    step = exp(ln(ratio) / ((t1 - t0) * sr))
                    mode = EXP
                }
                seg >= 0 && kind[seg] == TARGET -> {
                    goal = value[seg]
                    cur = goal + (v0 - goal) * exp(-(now - t0) / tc[seg])
                    step = exp(-1 / (sr * tc[seg]))
                    mode = TARGET
                }
                else -> { cur = v0; mode = HOLD }
            }
        }

        fun next(): Double {
            if (frame >= nextBoundary) enter()
            val out = cur
            when (mode) {
                LIN -> cur += step
                EXP -> cur *= step
                TARGET -> cur = goal + (cur - goal) * step
            }
            frame++
            return out
        }

        private companion object {
            const val MAX = 5
            const val SET = 0
            const val LIN = 1
            const val EXP = 2
            const val TARGET = 3
            const val HOLD = 4
        }
    }

    // ------------------------------------------------------------------ shared tables

    /** Deterministic white noise, 0.2 s: the web's LCG and seed, so the same sequence. */
    private val noiseCache = ConcurrentHashMap<Int, FloatArray>()

    private fun noiseFor(sr: Int): FloatArray = noiseCache.getOrPut(sr) {
        val len = max(1, floor(sr * 0.2).toInt())
        val data = FloatArray(len)
        var seed = 22222
        for (i in 0 until len) {
            seed = lcg(seed)
            data[i] = (seed / 1073741823.0 - 1).toFloat()
        }
        data
    }

    /**
     * The web's `(seed * 1103515245 + 12345) & 0x7fffffff`, bit for bit: JavaScript multiplies in
     * doubles (rounding the product), then truncates to a 32-bit integer.
     */
    private fun lcg(seed: Int): Int = ((seed.toDouble() * 1103515245.0 + 12345.0).toLong().toInt()) and 0x7fffffff

    /**
     * Band-limited oscillator waveforms, built like WebAudio's: a Fourier series with only the
     * partials below Nyquist (for the node's highest frequency), normalised so the full-band wave
     * peaks at 1.
     */
    private object Waves {
        const val SIZE = 4096
        private val SIN = FloatArray(SIZE + 1) { sin(2 * PI * it / SIZE).toFloat() }
        private val cache = ConcurrentHashMap<Int, FloatArray>()

        // Peak of the full-band square/sawtooth (Gibbs overshoot, (2/π)·Si(π)); sine and triangle peak at 1.
        private const val GIBBS = 1.17898

        /** Table (SIZE + 1 samples, wrapped) for `harmonics` partials, or null when there are none. */
        fun table(wave: Int, harmonics: Int): FloatArray? {
            if (harmonics < 1) return null
            if (wave == SINE) return SIN
            val h = min(harmonics, SIZE / 2 - 1)
            return cache.getOrPut(wave * 10000 + h) { build(wave, h) }
        }

        private fun build(wave: Int, h: Int): FloatArray {
            val t = DoubleArray(SIZE)
            for (k in 1..h) {
                val b = when (wave) {
                    SQUARE -> if (k % 2 == 1) 4 / (k * PI) else 0.0
                    SAWTOOTH -> (if (k % 2 == 1) 2 else -2) / (k * PI)
                    else -> if (k % 2 == 1) (if (k % 4 == 1) 8 else -8) / (PI * PI * k * k) else 0.0 // triangle
                }
                if (b == 0.0) continue
                var idx = 0
                for (i in 0 until SIZE) {
                    t[i] += b * SIN[idx]
                    idx = (idx + k) and (SIZE - 1)
                }
            }
            val norm = if (wave == TRIANGLE) 1.0 else 1 / GIBBS
            return FloatArray(SIZE + 1) { (t[it and (SIZE - 1)] * norm).toFloat() }
        }
    }

    /** The small, warm room (ConvolverNode) and an FFT convolution for it. */
    private object Room {
        /** The room impulse at one sample rate, with its spectra per FFT size (computed once). */
        class Impulse(val data: FloatArray) {
            val spectra = ConcurrentHashMap<Long, Array<FloatArray>>()
        }

        private val impulses = ConcurrentHashMap<Int, Impulse>()

        /**
         * Decaying noise darkened with a one-pole low-pass, as in the web (two channels with their
         * own seeds), averaged to mono and scaled like a normalising ConvolverNode.
         */
        fun impulse(sr: Int): Impulse = impulses.getOrPut(sr) {
            val len = floor(sr * 0.32).toInt()
            val mono = FloatArray(len)
            var power = 0.0
            for (ch in 0 until 2) {
                var seed = 9001 + ch * 7919
                var lp = 0.0
                for (i in 0 until len) {
                    seed = lcg(seed)
                    val nz = seed / 1073741823.0 - 1
                    lp += 0.35 * (nz - lp)
                    val t = i.toDouble() / sr
                    val d = (lp * exp(-t / 0.055) * (if (t < 0.004) t / 0.004 else 1.0)).toFloat()
                    mono[i] += d * 0.5f
                    power += d.toDouble() * d
                }
            }
            // WebAudio ConvolverNode normalisation: 1 / RMS power, calibrated, sample-rate aware.
            val rms = max(sqrt(power / (2 * len)), 0.000125)
            val scale = (1 / rms * 0.00125 * 44100.0 / sr).toFloat()
            for (i in 0 until len) mono[i] *= scale
            Impulse(mono)
        }

        /**
         * First n samples of x * h (x has at least n samples), by FFT overlap-add. The FFT size is
         * capped at about twice the impulse so long voices (bells) don't need huge tables.
         * [cache] keeps the impulse spectra of [h] (the room impulse is reused by every voice).
         */
        fun convolve(x: FloatArray, h: FloatArray, n: Int, cache: ConcurrentHashMap<Long, Array<FloatArray>>? = null): FloatArray {
            val out = FloatArray(n)
            val m = min(h.size, n) // taps past n never reach the first n outputs
            if (m == 0) return out
            var size = 2
            while (size < n + m - 1 && size < 2 * m) size *= 2
            val block = size - m + 1 // input samples per FFT block (no circular wrap-around)
            val fft = Fft.of(size)
            val half = size / 2
            val spectrum = {
                val buf = FloatArray(size)
                System.arraycopy(h, 0, buf, 0, m)
                val re = FloatArray(half + 1)
                val im = FloatArray(half + 1)
                fft.forward(buf, re, im)
                arrayOf(re, im)
            }
            val hs = cache?.getOrPut((size.toLong() shl 32) or m.toLong()) { spectrum() } ?: spectrum()
            val hr = hs[0]
            val hi = hs[1]
            val buf = FloatArray(size)
            val re = FloatArray(half + 1)
            val im = FloatArray(half + 1)
            var pos = 0
            while (pos < n) {
                val len = min(block, n - pos)
                buf.fill(0f)
                System.arraycopy(x, pos, buf, 0, len)
                fft.forward(buf, re, im)
                for (k in 0..half) {
                    val a = re[k]; val b = im[k]
                    re[k] = a * hr[k] - b * hi[k]
                    im[k] = a * hi[k] + b * hr[k]
                }
                fft.inverse(re, im, buf)
                val lim = min(size, n - pos)
                for (i in 0 until lim) out[pos + i] += buf[i]
                pos += block
            }
            return out
        }
    }

    /** First n samples of the linear convolution x * h, via FFT (exposed for tests). */
    internal fun fftConvolve(x: FloatArray, h: FloatArray, n: Int): FloatArray = Room.convolve(x, h, n)

    /**
     * Real FFT of `size` points (power of two) through a complex radix-2 FFT of size / 2.
     * Spectra are bins 0..size/2 as separate re/im arrays.
     */
    private class Fft private constructor(val size: Int) {
        private val half = size / 2
        private val cosT = FloatArray(max(1, half / 2)) { cos(2 * PI * it / half).toFloat() }
        private val sinT = FloatArray(max(1, half / 2)) { (-sin(2 * PI * it / half)).toFloat() }
        private val wr = FloatArray(half + 1) { cos(2 * PI * it / size).toFloat() }
        private val wi = FloatArray(half + 1) { (-sin(2 * PI * it / size)).toFloat() }
        private val rev = IntArray(half).also { r ->
            var bits = 0
            while (1 shl bits < half) bits++
            for (i in 0 until half) r[i] = if (bits == 0) 0 else Integer.reverse(i) ushr (32 - bits)
        }

        /** x (size real samples) → re/im (half + 1 bins). */
        fun forward(x: FloatArray, re: FloatArray, im: FloatArray) {
            for (i in 0 until half) { re[i] = x[2 * i]; im[i] = x[2 * i + 1] }
            complex(re, im, inverse = false)
            // Split the packed even/odd spectra: X[k] = E + W^k·O, X[N-k] = conj(E - W^k·O).
            val z0r = re[0]; val z0i = im[0]
            re[0] = z0r + z0i; im[0] = 0f
            re[half] = z0r - z0i; im[half] = 0f
            for (k in 1..half / 2) {
                val ar = re[k]; val ai = im[k]; val br = re[half - k]; val bi = im[half - k]
                val er = (ar + br) * 0.5f; val ei = (ai - bi) * 0.5f
                val or = (ai + bi) * 0.5f; val oi = -(ar - br) * 0.5f
                val tr = wr[k] * or - wi[k] * oi; val ti = wr[k] * oi + wi[k] * or
                re[k] = er + tr; im[k] = ei + ti
                re[half - k] = er - tr; im[half - k] = -(ei - ti)
            }
        }

        /** re/im (half + 1 bins of a real signal's spectrum, consumed) → out (size real samples). */
        fun inverse(re: FloatArray, im: FloatArray, out: FloatArray) {
            // Rebuild the packed spectrum: Z[k] = E + i·O with E = (X[k] + conj X[N-k]) / 2,
            // O = (X[k] - conj X[N-k]) / 2 · W^-k, and Z[N-k] = conj(E) + i·conj(O).
            val x0 = re[0]; val xn = re[half]
            re[0] = (x0 + xn) * 0.5f; im[0] = (x0 - xn) * 0.5f
            for (k in 1..half / 2) {
                val ar = re[k]; val ai = im[k]; val br = re[half - k]; val bi = im[half - k]
                val er = (ar + br) * 0.5f; val ei = (ai - bi) * 0.5f
                val dr = (ar - br) * 0.5f; val di = (ai + bi) * 0.5f
                // O = D · conj(W^k)
                val or = dr * wr[k] + di * wi[k]; val oi = di * wr[k] - dr * wi[k]
                re[k] = er - oi; im[k] = ei + or
                re[half - k] = er + oi; im[half - k] = -ei + or
            }
            complex(re, im, inverse = true)
            val s = 1f / half
            for (i in 0 until half) { out[2 * i] = re[i] * s; out[2 * i + 1] = im[i] * s }
        }

        /** In-place iterative radix-2 FFT of the first `half` points (unscaled). */
        private fun complex(re: FloatArray, im: FloatArray, inverse: Boolean) {
            val n = half
            for (i in 0 until n) {
                val j = rev[i]
                if (j > i) {
                    val tr = re[i]; re[i] = re[j]; re[j] = tr
                    val ti = im[i]; im[i] = im[j]; im[j] = ti
                }
            }
            val sign = if (inverse) -1f else 1f
            var len = 2
            while (len <= n) {
                val h = len / 2
                val stride = n / len
                var i = 0
                while (i < n) {
                    var k = 0
                    for (j in i until i + h) {
                        val c = cosT[k]; val s = sinT[k] * sign
                        val l = j + h
                        val tr = c * re[l] - s * im[l]
                        val ti = c * im[l] + s * re[l]
                        re[l] = re[j] - tr; im[l] = im[j] - ti
                        re[j] += tr; im[j] += ti
                        k += stride
                    }
                    i += len
                }
                len *= 2
            }
        }

        companion object {
            private val cache = ConcurrentHashMap<Int, Fft>()
            fun of(size: Int): Fft = cache.getOrPut(size) { Fft(size) }
        }
    }
}
