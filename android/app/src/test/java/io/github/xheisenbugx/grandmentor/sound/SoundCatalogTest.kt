package io.github.xheisenbugx.grandmentor.sound

import io.github.xheisenbugx.grandmentor.sound.SoundCatalog.CHIME_STYLES
import io.github.xheisenbugx.grandmentor.sound.SoundCatalog.PIECE_STYLES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parity with web/js/sound-catalog.js (ids are shared with the web settings/backup format). */
class SoundCatalogTest {
    @Test
    fun eventsStylesAndFamiliesMatchTheWeb() {
        assertEquals(
            listOf("move", "capture", "castle", "check", "promote", "gameStart", "gameEnd", "lowTime", "illegal", "correct", "wrong", "notify"),
            SoundCatalog.SOUND_NAMES,
        )
        assertEquals(listOf("wood", "marble", "plastic", "felt", "glass", "retro", "pop", "click", "none"), PIECE_STYLES)
        assertEquals(listOf("chime", "bell", "marimba", "retro", "beep", "none"), CHIME_STYLES)
        for (e in SoundCatalog.SOUND_EVENTS) {
            val expected = if (e.id in listOf("move", "capture", "castle", "check", "promote")) PIECE_STYLES else CHIME_STYLES
            assertEquals(expected, SoundCatalog.stylesFor(e.id))
        }
        assertEquals(emptyList<String>(), SoundCatalog.stylesFor("nope"))
        assertEquals(emptyList<String>(), SoundCatalog.stylesFor(null))
        assertEquals("wood", SoundCatalog.defaultStyle("capture"))
        assertEquals("chime", SoundCatalog.defaultStyle("notify"))
        assertNull(SoundCatalog.defaultStyle("nope"))
    }

    @Test
    fun presetsAndTheirPicks() {
        assertEquals(listOf("classic", "marble", "club", "cozy", "crystal", "arcade", "bubbly", "minimal"), SoundCatalog.SOUND_PRESETS.keys.toList())
        assertEquals(emptyMap<String, String>(), SoundCatalog.presetPicks("classic"))
        val marble = SoundCatalog.presetPicks("marble")!!
        assertEquals(12, marble.size)
        assertEquals("marble", marble["move"])
        assertEquals("bell", marble["gameEnd"])
        // Defaults are left out: 'arcade' overrides everything, but a chime-only change would not list pieces.
        assertEquals(setOf("move", "capture", "castle", "check", "promote"), SoundCatalog.presetPicks("minimal")!!.filterValues { it == "click" }.keys)
        assertNull(SoundCatalog.presetPicks("nope"))
        assertNull(SoundCatalog.presetPicks(null))
    }

    @Test
    fun matchPresetRoundTrips() {
        for (id in SoundCatalog.SOUND_PRESETS.keys) assertEquals(id, SoundCatalog.matchPreset(SoundCatalog.presetPicks(id)))
        assertEquals("classic", SoundCatalog.matchPreset(emptyMap<String, String>()))
        assertEquals("classic", SoundCatalog.matchPreset(null))
        // Explicit defaults still match.
        assertEquals("classic", SoundCatalog.matchPreset(mapOf("move" to "wood", "notify" to "chime")))
        // One custom choice makes it custom.
        assertNull(SoundCatalog.matchPreset(SoundCatalog.presetPicks("cozy")!! + ("wrong" to "beep")))
        assertNull(SoundCatalog.matchPreset(mapOf("move" to "none")))
    }

    @Test
    fun resolveStyleFallsBackToTheDefault() {
        assertEquals("glass", SoundCatalog.resolveStyle(mapOf("move" to "glass"), "move"))
        assertEquals("none", SoundCatalog.resolveStyle(mapOf("move" to "none"), "move"))
        assertEquals("wood", SoundCatalog.resolveStyle(mapOf("move" to "bell"), "move")) // other family
        assertEquals("wood", SoundCatalog.resolveStyle(mapOf("move" to "granite"), "move"))
        assertEquals("wood", SoundCatalog.resolveStyle(mapOf("move" to 3), "move"))
        assertEquals("wood", SoundCatalog.resolveStyle(null, "move"))
        assertEquals("chime", SoundCatalog.resolveStyle(mapOf("move" to "glass"), "notify"))
        assertEquals("retro", SoundCatalog.resolveStyle(mapOf("lowTime" to "retro"), "lowTime"))
        assertNull(SoundCatalog.resolveStyle(mapOf("x" to "wood"), "x"))
    }

    @Test
    fun validation() {
        assertTrue(SoundCatalog.isValidSoundPicks(emptyMap<String, String>()))
        assertTrue(SoundCatalog.isValidSoundPicks(mapOf("move" to "felt", "notify" to "none", "wrong" to "retro")))
        for (id in SoundCatalog.SOUND_PRESETS.keys) assertTrue(SoundCatalog.isValidSoundPicks(SoundCatalog.presetPicks(id)))
        assertFalse(SoundCatalog.isValidSoundPicks(null))
        assertFalse(SoundCatalog.isValidSoundPicks(mapOf("move" to "bell")))
        assertFalse(SoundCatalog.isValidSoundPicks(mapOf("notify" to "wood")))
        assertFalse(SoundCatalog.isValidSoundPicks(mapOf("jump" to "wood")))
        assertFalse(SoundCatalog.isValidSoundPicks(mapOf("move" to 1)))
        assertFalse(SoundCatalog.isValidSoundPicks(mapOf(1 to "wood")))
        // Usable as the Settings validator.
        val validator: (Map<String, String>) -> Boolean = SoundCatalog::isValidSoundPicks
        assertTrue(validator(mapOf("move" to "pop")))
    }
}
