package io.github.xheisenbugx.grandmentor.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun defaultsMatchTheWeb() {
        val d = Settings()
        assertEquals("green", d.boardTheme)
        assertEquals("cburnett", d.pieceSet)
        assertEquals(200, d.animationMs)
        assertEquals("dark", d.theme)
        assertEquals(true, d.announceMoves)
        assertEquals(false, d.speakMoves)
        assertNull(d.language)
    }

    @Test fun invalidValuesFallBackOneByOne() {
        val s = Settings.parse(
            """{"boardTheme":"pink","pieceSet":"alpha","animationMs":5000,"soundVolume":55,"uiScale":115,
               "theme":"light","sounds":"yes","language":"xx","soundPicks":{"move":"marble"},"motion":"reduce"}""",
        )
        assertEquals("green", s.boardTheme)
        assertEquals("chessnut", s.pieceSet) // renamed set
        assertEquals(200, s.animationMs)
        assertEquals(55, s.soundVolume)
        assertEquals(115, s.uiScale)
        assertEquals("light", s.theme)
        assertEquals(true, s.sounds)
        assertNull(s.language)
        assertEquals(mapOf("move" to "marble"), s.soundPicks)
        assertEquals(0, s.effectiveAnimationMs(systemReduced = false))
    }

    @Test fun garbageIsDefaults() {
        assertEquals(Settings(), Settings.parse("not json"))
        assertEquals(Settings(), Settings.parse(null))
        assertEquals(Settings(), Settings.parse("""{"soundPicks":{"move":"kazoo"}}""") { false })
    }

    @Test fun motionFollowsTheSystemOnlyWhenAsked() {
        assertEquals(0, Settings(motion = "system").effectiveAnimationMs(true))
        assertEquals(200, Settings(motion = "full").effectiveAnimationMs(true))
        assertEquals(200, Settings(motion = "system").effectiveAnimationMs(false))
    }

    @Test fun storeRoundTripsAndResetKeepsLanguage() {
        val f = File(tmp.root, "settings.json")
        val store = SettingsStore(f)
        store.update { it.copy(boardTheme = "blue", language = "es") }
        // Writes are asynchronous; a new store reading the file must eventually see them.
        repeat(50) { if (f.isFile) return@repeat; Thread.sleep(20) }
        Thread.sleep(50)
        assertEquals("blue", SettingsStore(f).value.boardTheme)
        store.reset()
        assertEquals("green", store.value.boardTheme)
        assertEquals("es", store.value.language)
        // The JSON uses the web's key names.
        Thread.sleep(100)
        assertEquals(true, f.readText().contains("\"boardTheme\":\"green\""))
    }
}
