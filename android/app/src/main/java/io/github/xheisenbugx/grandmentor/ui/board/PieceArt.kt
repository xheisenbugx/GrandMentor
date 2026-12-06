package io.github.xheisenbugx.grandmentor.ui.board

import android.content.res.AssetManager
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import java.util.concurrent.ConcurrentHashMap

/**
 * The web's piece sets (web/img/pieces/<set>/<wK>.svg), rasterized once per size. Parsed SVGs are
 * kept per set (12 small documents), bitmaps in an LRU bounded by bytes. Rendering is done off
 * the main thread by [load]; [cached] is the non-blocking lookup used while drawing.
 */
class PieceArt(private val assets: AssetManager) {
    private val docs = ConcurrentHashMap<String, SVG>()
    private val bitmaps = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private fun key(set: String, code: String, px: Int) = "$set/$code@$px"

    fun cached(set: String, code: String, px: Int): ImageBitmap? = bitmaps.get(key(set, code, px))

    /** All 12 pieces of [set] at [px] (blocking; call from a background dispatcher). */
    fun load(set: String, px: Int): Map<String, ImageBitmap> {
        val size = px.coerceIn(8, 512)
        return CODES.associateWith { code ->
            bitmaps.get(key(set, code, size)) ?: render(set, code, size).also { bitmaps.put(key(set, code, size), it) }
        }
    }

    private fun render(set: String, code: String, px: Int): ImageBitmap {
        val svg = docs.getOrPut("$set/$code") {
            assets.open("pieces/$set/$code.svg").use { SVG.getFromInputStream(it) }.apply {
                // A fixed root size (cburnett: width="45") would win over the viewport and draw the
                // piece at 45 px in the corner; fill the viewport and let the viewBox scale instead.
                if (documentViewBox == null) setDocumentViewBox(0f, 0f, documentWidth, documentHeight)
                setDocumentWidth("100%")
                setDocumentHeight("100%")
            }
        }
        val bmp = createBitmap(px, px)
        // SVG objects are not thread-safe; the viewport scales the artwork to the square.
        synchronized(svg) { svg.renderToCanvas(Canvas(bmp), RenderOptions().viewPort(0f, 0f, px.toFloat(), px.toFloat())) }
        bmp.prepareToDraw()
        return bmp.asImageBitmap()
    }

    companion object {
        val CODES = listOf("wK", "wQ", "wR", "wB", "wN", "wP", "bK", "bQ", "bR", "bB", "bN", "bP")
    }
}
