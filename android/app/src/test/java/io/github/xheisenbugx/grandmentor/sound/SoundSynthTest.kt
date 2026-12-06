package io.github.xheisenbugx.grandmentor.sound

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

class SoundSynthTest {
    private val sr = 44100

    private fun peak(x: FloatArray): Float = x.fold(0f) { m, v -> max(m, abs(v)) }

    @Test
    fun everyEventAndStyleRendersASaneBuffer() {
        for (event in SoundCatalog.SOUND_NAMES) {
            for (style in SoundCatalog.stylesFor(event)) {
                val x = SoundSynth.render(event, style, sr)
                if (style == SoundCatalog.NONE) {
                    assertEquals("$event:$style", 0, x.size)
                    continue
                }
                assertTrue("$event:$style is empty", x.isNotEmpty())
                for (v in x) if (!v.isFinite() || v < -1f || v > 1f) fail("$event:$style has sample $v")
                val seconds = x.size.toDouble() / sr
                // The longest web voice is gameEnd in bells: 1.4 × 1.8 + 0.4 = 2.92 s.
                assertTrue("$event:$style lasts $seconds s", seconds < 3.0)
                assertTrue("$event:$style lasts $seconds s", x.size <= kotlin.math.ceil(sr * SoundSynth.durationOf(event, style)!!).toInt())
                assertTrue("$event:$style is silent", peak(x) > 0.01f)
            }
        }
    }

    @Test
    fun pieceSoundsAreNormalisedToTheWebPeaks() {
        assertEquals(0.75f, peak(SoundSynth.render("move", "wood", sr)), 1e-4f)
        assertEquals(0.9f, peak(SoundSynth.render("capture", "marble", sr)), 1e-4f)
        assertEquals(0.8f, peak(SoundSynth.render("check", "glass", sr)), 1e-4f)
        assertEquals(0.75f * 0.5f, peak(SoundSynth.render("move", "retro", sr)), 1e-4f)
        assertEquals(0.75f * 0.65f, peak(SoundSynth.render("promote", "pop", sr)), 1e-4f)
    }

    @Test
    fun differentStylesSoundDifferent() {
        for (event in SoundCatalog.SOUND_NAMES) {
            val styles = SoundCatalog.stylesFor(event).filter { it != SoundCatalog.NONE }
            val bufs = styles.map { SoundSynth.render(event, it, sr) }
            for (i in bufs.indices) for (j in i + 1 until bufs.size) {
                assertFalse("$event: ${styles[i]} == ${styles[j]}", bufs[i].contentEquals(bufs[j]))
            }
        }
        // And different events in one style differ too.
        assertFalse(SoundSynth.render("move", "wood", sr).contentEquals(SoundSynth.render("castle", "wood", sr)))
    }

    @Test
    fun renderingIsDeterministic() {
        for (event in SoundCatalog.SOUND_NAMES) {
            val style = SoundCatalog.defaultStyle(event)!!
            assertArrayEquals("$event:$style", SoundSynth.render(event, style, sr), SoundSynth.render(event, style, sr), 0f)
        }
        assertArrayEquals(SoundSynth.render("capture", "glass", 48000), SoundSynth.render("capture", "glass", 48000), 0f)
    }

    @Test
    fun otherSampleRatesWork() {
        for (rate in intArrayOf(22050, 48000)) {
            val x = SoundSynth.render("move", "wood", rate)
            assertTrue(x.size in (rate * 0.2).toInt()..(rate * 0.45).toInt() + 1)
            assertEquals(0.75f, peak(x), 1e-4f)
        }
    }

    @Test
    fun unknownSoundsAreRejected() {
        for ((e, s) in listOf("move" to "bell", "notify" to "wood", "jump" to "wood", "jump" to "none")) {
            try {
                SoundSynth.render(e, s, sr)
                fail("$e:$s rendered")
            } catch (_: IllegalArgumentException) { /* expected */ }
        }
    }

    @Test
    fun fftConvolutionMatchesDirectConvolution() {
        val rnd = Random(7)
        for ((nx, nh) in listOf(1 to 1, 5 to 3, 64 to 64, 100 to 37, 1000 to 300, 3000 to 700)) {
            val x = FloatArray(nx) { rnd.nextFloat() * 2 - 1 }
            val h = FloatArray(nh) { rnd.nextFloat() * 2 - 1 }
            val y = SoundSynth.fftConvolve(x, h, nx)
            assertEquals(nx, y.size)
            for (i in 0 until nx) {
                var s = 0.0
                for (j in 0..minOf(i, nh - 1)) s += x[i - j].toDouble() * h[j]
                assertEquals("n=$nx m=$nh i=$i", s, y[i].toDouble(), 1e-3)
            }
        }
    }

    @Test
    fun defaultStylesRenderFast() {
        val defaults = SoundCatalog.SOUND_NAMES.map { it to SoundCatalog.defaultStyle(it)!! }
        repeat(3) { for ((e, s) in defaults) SoundSynth.render(e, s, 48000) } // warm up the JIT and tables
        val t0 = System.nanoTime()
        for ((e, s) in defaults) SoundSynth.render(e, s, 48000)
        val ms = (System.nanoTime() - t0) / 1e6
        println("SoundSynth: 12 default voices at 48 kHz in %.1f ms".format(ms))
        // Generous bound for slow CI machines; a desktop JVM does this in a few ms.
        assertTrue("took $ms ms", ms < 500)
    }
}
