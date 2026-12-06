package io.github.xheisenbugx.grandmentor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ContentInstallerTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A fake asset tree rooted at a real directory. */
    private fun installer(root: File) = ContentInstaller(
        list = { p -> File(root, p).takeIf { it.isDirectory }?.list()?.sortedArray() ?: emptyArray() },
        open = { p -> File(root, p).inputStream() },
    )

    @Test fun copiesOncePerStamp() {
        val assets = tmp.newFolder("assets")
        File(assets, "data/i18n/es").mkdirs()
        File(assets, "data/puzzles.json").writeText("[1]")
        File(assets, "data/i18n/es/courses.json").writeText("{}")
        val target = File(tmp.root, "files/content/data")
        target.parentFile.mkdirs()
        val inst = installer(assets)

        assertTrue(inst.install("data", target, "1-100"))
        assertEquals("[1]", File(target, "puzzles.json").readText())
        assertEquals("{}", File(target, "i18n/es/courses.json").readText())
        assertFalse(inst.install("data", target, "1-100"))

        // A new app version replaces the tree (stale files go away).
        File(assets, "data/puzzles.json").writeText("[2]")
        File(target, "stale.json").writeText("x")
        assertTrue(inst.install("data", target, "2-200"))
        assertEquals("[2]", File(target, "puzzles.json").readText())
        assertFalse(File(target, "stale.json").exists())
        assertFalse(File(target.parentFile, "data.tmp").exists())
    }
}
