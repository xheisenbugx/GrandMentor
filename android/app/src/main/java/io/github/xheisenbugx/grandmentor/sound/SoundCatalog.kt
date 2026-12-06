package io.github.xheisenbugx.grandmentor.sound

/**
 * GrandMentor — sound catalogue (pure data, no audio code). Port of web/js/sound-catalog.js.
 * Contract: docs/CONTRACT.md §5 "Sound".
 *
 * Every sound event belongs to a family. Piece events (a piece touching the board) pick a
 * material; chime events (UI cues) pick a timbre. The user's choices are stored in the
 * `soundPicks` setting as { event: styleId } and only hold overrides of the defaults below.
 * All ids are the web's: the setting is shared with the web backup format.
 */
object SoundCatalog {
    const val PIECE = "piece"
    const val CHIME = "chime"

    /** The style that mutes an event (in both families). */
    const val NONE = "none"

    /** Piece materials, in menu order. The first one is the default. */
    val PIECE_STYLES: List<String> = listOf("wood", "marble", "plastic", "felt", "glass", "retro", "pop", "click", NONE)

    /** Chime timbres, in menu order. The first one is the default. */
    val CHIME_STYLES: List<String> = listOf("chime", "bell", "marimba", "retro", "beep", NONE)

    data class SoundEvent(val id: String, val family: String)

    /** Sound events in menu order, with their family. */
    val SOUND_EVENTS: List<SoundEvent> = listOf(
        SoundEvent("move", PIECE),
        SoundEvent("capture", PIECE),
        SoundEvent("castle", PIECE),
        SoundEvent("check", PIECE),
        SoundEvent("promote", PIECE),
        SoundEvent("gameStart", CHIME),
        SoundEvent("gameEnd", CHIME),
        SoundEvent("lowTime", CHIME),
        SoundEvent("illegal", CHIME),
        SoundEvent("correct", CHIME),
        SoundEvent("wrong", CHIME),
        SoundEvent("notify", CHIME),
    )

    /** Event ids in menu order. */
    val SOUND_NAMES: List<String> = SOUND_EVENTS.map { it.id }

    private val FAMILY: Map<String, String> = SOUND_EVENTS.associate { it.id to it.family }

    /** Family of an event, or null for an unknown event. */
    fun familyOf(event: String?): String? = FAMILY[event]

    /** Styles available for an event (empty list for an unknown event). */
    fun stylesFor(event: String?): List<String> = when (FAMILY[event]) {
        PIECE -> PIECE_STYLES
        CHIME -> CHIME_STYLES
        else -> emptyList()
    }

    /** Default style of an event (null for an unknown event). */
    fun defaultStyle(event: String?): String? = stylesFor(event).firstOrNull()

    /** A ready-made theme: one piece material + one chime timbre for every event. */
    data class Preset(val piece: String, val chime: String) {
        fun styleFor(family: String): String = if (family == PIECE) piece else chime
    }

    /**
     * Ready-made themes, in menu order. 'classic' is the out-of-the-box sound (no overrides).
     */
    val SOUND_PRESETS: Map<String, Preset> = linkedMapOf(
        "classic" to Preset(piece = "wood", chime = "chime"),
        "marble" to Preset(piece = "marble", chime = "bell"),
        "club" to Preset(piece = "plastic", chime = "beep"),
        "cozy" to Preset(piece = "felt", chime = "marimba"),
        "crystal" to Preset(piece = "glass", chime = "bell"),
        "arcade" to Preset(piece = "retro", chime = "retro"),
        "bubbly" to Preset(piece = "pop", chime = "marimba"),
        "minimal" to Preset(piece = "click", chime = "beep"),
    )

    /** The `soundPicks` overrides a preset stands for (defaults are left out), or null if unknown. */
    fun presetPicks(presetId: String?): Map<String, String>? {
        val p = SOUND_PRESETS[presetId] ?: return null
        val picks = linkedMapOf<String, String>()
        for (e in SOUND_EVENTS) {
            val style = p.styleFor(e.family)
            if (style != defaultStyle(e.id)) picks[e.id] = style
        }
        return picks
    }

    /** The preset matching a `soundPicks` value, or null when the choices are custom. */
    fun matchPreset(picks: Map<String, *>?): String? =
        SOUND_PRESETS.entries.firstOrNull { (_, p) ->
            SOUND_EVENTS.all { e -> resolveStyle(picks, e.id) == p.styleFor(e.family) }
        }?.key

    /** Effective style of an event for a `soundPicks` value (falls back to the default). */
    fun resolveStyle(picks: Map<String, *>?, event: String): String? {
        val v = picks?.get(event)
        return if (v is String && v in stylesFor(event)) v else defaultStyle(event)
    }

    /** Validator for the `soundPicks` setting: a map of known event → allowed style. */
    fun isValidSoundPicks(v: Map<*, *>?): Boolean {
        if (v == null) return false
        return v.entries.all { (k, s) -> k is String && s is String && s in stylesFor(k) }
    }
}
