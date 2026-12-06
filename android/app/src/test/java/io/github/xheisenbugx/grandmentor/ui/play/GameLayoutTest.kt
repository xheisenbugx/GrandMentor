package io.github.xheisenbugx.grandmentor.ui.play

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLayoutTest {
    @Test
    fun landscapePhoneGetsTheSideBySideLayout() {
        // Pixel phone in landscape: 914dp window minus sidebar and cutout leaves ~636 x 387dp.
        assertTrue(useWideGame(636.dp, 387.dp))
        assertFalse(useWideGame(411.dp, 850.dp)) // portrait phone
        assertFalse(useWideGame(800.dp, 1230.dp)) // portrait tablet
        assertTrue(useWideGame(1052.dp, 776.dp)) // landscape tablet beside the sidebar
    }

    @Test
    fun landscapePhoneBoardAndPanelFitTheWidthAndHeight() {
        val w = 636.dp
        val h = 387.dp
        val evalW = 26.dp
        val m = wideGameMetrics(w, h, evalW)
        assertTrue("board ${m.board} fits the height", m.board + 104.dp <= h + 8.dp)
        assertTrue("row fits the width", m.pad * 2 + m.board + evalW + 8.dp + m.gap + m.panelW <= w)
    }

    @Test
    fun tabletKeepsTheWebSizes() {
        val m = wideGameMetrics(1052.dp, 776.dp, 26.dp)
        assertEquals(320.dp, m.panelW)
        assertEquals(24.dp, m.pad)
        assertEquals(wideBoardSize(1052.dp, 776.dp, 320.dp, 26.dp), m.board)
    }
}
