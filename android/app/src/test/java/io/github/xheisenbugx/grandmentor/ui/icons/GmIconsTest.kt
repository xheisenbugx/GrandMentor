package io.github.xheisenbugx.grandmentor.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GmIconsTest {
    private fun ImageVector.paths(): List<VectorPath> = root.filterIsInstance<VectorPath>()

    /** Icon keys straight from web/js/ui.js, so a web change without a re-export fails here. */
    private fun webIconNames(): List<String> {
        val cwd = File(".").absoluteFile
        var dir: File? = cwd
        while (dir != null && !File(dir, "web/js/ui.js").isFile) dir = dir.parentFile
        val src = File(requireNotNull(dir) { "web/js/ui.js not found above $cwd" }, "web/js/ui.js").readText()
        val start = src.indexOf("const ICONS = {")
        val end = src.indexOf("\n};", start)
        assertTrue("ICONS object not found", start >= 0 && end > start)
        return Regex("""^\s*(?:'([^']+)'|([A-Za-z_$][\w$]*))\s*:""", RegexOption.MULTILINE)
            .findAll(src.substring(start + "const ICONS = {".length, end))
            .map { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            .toList()
    }

    @Test
    fun countMatchesWeb() {
        assertEquals(EXPECTED_COUNT, GmIcons.names.size)
        assertEquals(webIconNames(), GmIcons.names)
    }

    @Test
    fun everyWebIconResolvesWithPaths() {
        for (name in webIconNames()) {
            val icon = GmIcons.byName(name)
            assertNotNull("missing icon $name", icon)
            icon!!
            assertSame("byName($name) is not cached", icon, GmIcons.byName(name))
            assertEquals(24.dp, icon.defaultWidth)
            assertEquals(24.dp, icon.defaultHeight)
            assertEquals(24f, icon.viewportWidth)
            assertEquals(24f, icon.viewportHeight)
            val paths = icon.paths()
            assertTrue("$name has no paths", paths.isNotEmpty())
            for (p in paths) {
                assertTrue("$name has an empty path", p.pathData.isNotEmpty())
                assertTrue("$name has a path with neither fill nor stroke", p.fill != null || p.stroke != null)
            }
        }
    }

    @Test
    fun unknownNamesGiveTheFallback() {
        assertNull(GmIcons.byName("no-such-icon"))
        assertSame(GmIcons.fallback, GmIcons.icon("no-such-icon"))
        assertSame(GmIcons.xCircle, GmIcons.icon("x-circle"))
        assertEquals(1, GmIcons.fallback.paths().size)
    }

    @Test
    fun styleOverridesAreKept() {
        // board: translucent filled squares without a stroke.
        val squares = GmIcons.board.paths().last()
        assertNotNull(squares.fill)
        assertNull(squares.stroke)
        assertEquals(0.25f, squares.fillAlpha)
        // mentor: the three dots use stroke-width 3.
        assertEquals(3f, GmIcons.mentor.paths().last().strokeLineWidth)
        // default: stroke only, width 2.
        val chevron = GmIcons.chevronLeft.paths().single()
        assertNull(chevron.fill)
        assertNotNull(chevron.stroke)
        assertEquals(2f, chevron.strokeLineWidth)
    }

    private companion object {
        const val EXPECTED_COUNT = 97
    }
}
