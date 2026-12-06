package io.github.xheisenbugx.grandmentor.core

import java.io.File
import java.io.InputStream

/**
 * Unpacks the bundled `assets/data` tree (openings, puzzles, courses, endgames, classics and
 * their i18n overlays) to a directory the Rust side can read. Runs once per app version:
 * a stamp file records what is installed, so later launches skip the copy.
 */
class ContentInstaller(
    private val list: (String) -> Array<String>?,
    private val open: (String) -> InputStream,
) {
    /** Makes [target] hold the assets under [assetDir] for [stamp]. Returns true if it copied. */
    fun install(assetDir: String, target: File, stamp: String): Boolean {
        val marker = File(target, STAMP)
        if (marker.isFile && marker.readText() == stamp) return false
        val staging = File(target.parentFile, target.name + ".tmp")
        staging.deleteRecursively()
        copyTree(assetDir, staging)
        File(staging, STAMP).writeText(stamp)
        target.deleteRecursively()
        if (!staging.renameTo(target)) {
            staging.copyRecursively(target, overwrite = true)
            staging.deleteRecursively()
        }
        return true
    }

    private fun copyTree(asset: String, dest: File) {
        val children = list(asset).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            open(asset).use { input -> dest.outputStream().use { input.copyTo(it, 64 * 1024) } }
            return
        }
        dest.mkdirs()
        for (c in children) copyTree("$asset/$c", File(dest, c))
    }

    companion object {
        const val STAMP = ".installed"
    }
}
